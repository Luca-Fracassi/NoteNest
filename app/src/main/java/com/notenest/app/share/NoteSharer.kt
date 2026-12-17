package com.notenest.app.share

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.webkit.MimeTypeMap
import androidx.core.content.FileProvider
import com.notenest.app.R
import com.notenest.app.model.Block
import com.notenest.app.model.FileBlock
import com.notenest.app.model.ImageBlock
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File

/**
 * Shares a note with another app through the system chooser: as text with its images attached
 * (messages, email, notes apps), or as a PDF document.
 */
class NoteSharer(private val context: Context, private val attachment: (String) -> File) {

    private val labels = ExportLabels(
        image = context.getString(R.string.share_image_label),
        attachment = context.getString(R.string.share_attachment_label),
        place = context.getString(R.string.place_default_name),
    )

    /**
     * Text (with links as "text: address") plus, with [withImages], the note's images in the order they
     * appear. Some apps (Telegram with several images, for one) keep only the images: so when images are
     * sent, the text is also copied to the clipboard, ready to paste. Returns whether it was.
     */
    suspend fun shareText(title: String, blocks: List<Block>, withImages: Boolean = true): Boolean {
        val text = NoteExport.text(title, blocks, labels)
        val html = NoteExport.html(title, blocks, labels)
        val dir = freshDir()
        val images = if (!withImages) emptyList() else withContext(Dispatchers.IO) {
            blocks.filterIsInstance<ImageBlock>().mapIndexedNotNull { i, image ->
                val source = attachment(image.path)
                if (!source.exists()) return@mapIndexedNotNull null
                val extension = source.extension.ifEmpty { "jpg" }
                val target = File(dir, fileName(title, i + 1) + "." + extension)
                source.copyTo(target, overwrite = true)
                target
            }
        }
        val uris = images.map(::uriFor)
        val intent = when (uris.size) {
            0 -> Intent(Intent.ACTION_SEND).setType("text/plain")
            1 -> Intent(Intent.ACTION_SEND).setType(mimeOf(images[0]))
                .putExtra(Intent.EXTRA_STREAM, uris[0]).addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            else -> Intent(Intent.ACTION_SEND_MULTIPLE).setType("image/*")
                .putParcelableArrayListExtra(Intent.EXTRA_STREAM, ArrayList(uris)).addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        intent.putExtra(Intent.EXTRA_TEXT, text)
            .putExtra(Intent.EXTRA_HTML_TEXT, html)
        if (title.isNotBlank()) intent.putExtra(Intent.EXTRA_SUBJECT, title.trim())
        val copied = uris.isNotEmpty() && text.isNotBlank()
        if (copied) {
            val clipboard = context.getSystemService(ClipboardManager::class.java)
            clipboard?.setPrimaryClip(ClipData.newPlainText(title.ifBlank { "NoteNest" }, text))
        }
        launch(intent, uris, title)
        return copied
    }

    /** A paginated PDF with images, formatting and clickable links. */
    suspend fun sharePdf(title: String, blocks: List<Block>, withFiles: Boolean = false) {
        val dir = freshDir()
        val pdf = withContext(Dispatchers.Default) {
            val bytes = NotePdf(attachment, labels).render(title, blocks)
            File(dir, fileName(title, null) + ".pdf").apply { writeBytes(bytes) }
        }
        // The note's attached files go along with the PDF, under their own names.
        val files = if (!withFiles) emptyList() else withContext(Dispatchers.IO) {
            val used = mutableSetOf(pdf.name.lowercase())
            blocks.filterIsInstance<FileBlock>().mapNotNull { block ->
                val source = attachment(block.path)
                if (!source.exists()) return@mapNotNull null
                val target = File(dir, uniqueName(block.name, used))
                source.copyTo(target, overwrite = true)
                target to block.mimeType
            }
        }
        val uris = listOf(uriFor(pdf)) + files.map { uriFor(it.first) }
        val types = (listOf("application/pdf") + files.map { it.second }).distinct()
        val intent = if (uris.size == 1) {
            Intent(Intent.ACTION_SEND).setType("application/pdf").putExtra(Intent.EXTRA_STREAM, uris[0]).addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        } else {
            val type = types.singleOrNull()
                ?: types.map { it.substringBefore('/') }.distinct().singleOrNull()?.let { "$it/*" }
                ?: "*/*"
            Intent(Intent.ACTION_SEND_MULTIPLE).setType(type).putParcelableArrayListExtra(Intent.EXTRA_STREAM, ArrayList(uris))
                .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        if (title.isNotBlank()) intent.putExtra(Intent.EXTRA_SUBJECT, title.trim())
        launch(intent, uris, title)
    }

    /** A safe file name, made different from those already [used] ("brief (2).pdf"). */
    private fun uniqueName(name: String, used: MutableSet<String>): String {
        val clean = name.replace(Regex("""[\\/:*?"<>|\n\r\t]"""), "_").trim().take(100).ifEmpty { "file" }
        val base = clean.substringBeforeLast('.', clean)
        val extension = clean.substringAfterLast('.', "").let { if (it.isEmpty()) "" else ".$it" }
        var candidate = clean
        var n = 2
        while (!used.add(candidate.lowercase())) candidate = "$base (${n++})$extension"
        return candidate
    }

    private fun launch(intent: Intent, uris: List<Uri>, title: String) {
        if (uris.isNotEmpty()) {
            val clip = ClipData.newRawUri(title, uris[0])
            uris.drop(1).forEach { clip.addItem(ClipData.Item(it)) }
            intent.clipData = clip
            intent.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        val chooser = Intent.createChooser(intent, context.getString(R.string.share_chooser_title))
        if (uris.isNotEmpty()) chooser.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        if (context !is android.app.Activity) chooser.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        context.startActivity(chooser)
    }

    /**
     * Files are copied to a folder of their own with readable names ("Trip - 1.jpg"); folders from earlier
     * shares are removed after a day, so the receiving app has had all the time it needs to read them.
     */
    private suspend fun freshDir(): File = withContext(Dispatchers.IO) {
        val root = File(context.cacheDir, "shared").apply { mkdirs() }
        val dayAgo = System.currentTimeMillis() - 24 * 60 * 60 * 1000L
        root.listFiles()?.filter { it.lastModified() < dayAgo }?.forEach { it.deleteRecursively() }
        File(root, System.currentTimeMillis().toString()).apply { mkdirs() }
    }

    private fun fileName(title: String, number: Int?): String {
        val base = title.trim().replace(Regex("""[\\/:*?"<>|\n\r\t]"""), " ").replace(Regex("\\s+"), " ").take(60).trim()
            .ifEmpty { context.getString(R.string.untitled) }
        return if (number == null) base else "$base - $number"
    }

    private fun uriFor(file: File): Uri = FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", file)

    private fun mimeOf(file: File): String =
        MimeTypeMap.getSingleton().getMimeTypeFromExtension(file.extension.lowercase()) ?: "image/*"
}
