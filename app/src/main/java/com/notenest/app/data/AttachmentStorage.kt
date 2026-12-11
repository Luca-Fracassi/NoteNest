package com.notenest.app.data

import android.content.Context
import android.net.Uri
import android.provider.OpenableColumns
import androidx.core.content.FileProvider
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.util.UUID

data class StoredFile(
    val path: String,
    val displayName: String,
    val mimeType: String,
    val size: Long,
)

/**
 * Images and attachments are copied into the app's private storage, so a note keeps
 * working even if the original file is moved or deleted.
 */
class AttachmentStorage(private val context: Context) {

    private val dir: File = File(context.filesDir, "attachments").apply { mkdirs() }

    fun file(path: String): File = File(dir, path)

    fun uriFor(path: String): Uri =
        FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", file(path))

    suspend fun import(uri: Uri): StoredFile = withContext(Dispatchers.IO) {
        val resolver = context.contentResolver
        var name = "file"
        resolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { c ->
            if (c.moveToFirst()) {
                val idx = c.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                if (idx >= 0) c.getString(idx)?.let { name = it }
            }
        }
        val mime = resolver.getType(uri) ?: "application/octet-stream"
        val safeName = name.replace(Regex("[^A-Za-z0-9._-]"), "_").takeLast(80)
        val target = File(dir, "${UUID.randomUUID()}_$safeName")
        val input = resolver.openInputStream(uri) ?: error("Cannot open $uri")
        input.use { inp -> target.outputStream().use { out -> inp.copyTo(out) } }
        StoredFile(target.name, name, mime, target.length())
    }

    fun delete(path: String) {
        runCatching { file(path).delete() }
    }

    /** Removes files that no note references anymore (e.g. added during an edit that was never saved). */
    suspend fun deleteUnreferenced(referenced: Set<String>, olderThanMillis: Long) = withContext(Dispatchers.IO) {
        val limit = System.currentTimeMillis() - olderThanMillis
        dir.listFiles()?.forEach { f ->
            if (f.name !in referenced && f.lastModified() < limit) f.delete()
        }
    }
}
