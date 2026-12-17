package com.notenest.app.share

import com.notenest.app.model.Block
import com.notenest.app.model.ChecklistBlock
import com.notenest.app.model.FileBlock
import com.notenest.app.model.ImageBlock
import com.notenest.app.model.ListBlock
import com.notenest.app.model.LocationBlock
import com.notenest.app.model.TableBlock
import com.notenest.app.model.TextBlock

/** Words used in shared text, in the app language. */
data class ExportLabels(
    /** e.g. "Image %d" — %d is the number of the image in the note. */
    val image: String,
    /** e.g. "Attachment" */
    val attachment: String,
    /** Name of a place that has none, e.g. "Location". */
    val place: String = "Location",
)

/**
 * A note as text for sharing with any app: lists with • and numbers, to-dos with ☐ ☑, tables row by row,
 * links as "text: address" (apps turn the address into a link), images as "[Image 1: caption]" in place.
 */
object NoteExport {

    fun runsOf(block: TextBlock): List<RichRun> = block.html?.let(RichHtml::parse) ?: listOf(RichRun(block.text))

    /** Plain text of formatted runs; a link keeps its text, followed by its address when they differ. */
    fun plainText(runs: List<RichRun>): String = buildString {
        var i = 0
        while (i < runs.size) {
            val href = runs[i].href
            if (href == null) {
                append(runs[i].text)
                i++
                continue
            }
            val label = StringBuilder()
            while (i < runs.size && runs[i].href == href) label.append(runs[i++].text)
            val text = label.toString()
            append(text)
            if (text.trim() != href && text.trim() != href.removePrefix("https://").removePrefix("http://")) append(": ").append(href)
        }
    }.replace('\u00A0', ' ').trim('\n')

    fun text(title: String, blocks: List<Block>, labels: ExportLabels): String {
        val parts = mutableListOf<String>()
        if (title.isNotBlank()) parts += title.trim()
        var imageNumber = 0
        for (block in blocks) {
            val part = when (block) {
                is TextBlock -> plainText(runsOf(block))
                is ListBlock -> block.items.filter { it.text.isNotBlank() }
                    .mapIndexed { i, it -> (if (block.ordered) "${i + 1}. " else "• ") + it.text.trim() }.joinToString("\n")
                is ChecklistBlock -> block.items.filter { it.text.isNotBlank() }
                    .joinToString("\n") { (if (it.checked) "☑ " else "☐ ") + it.text.trim() }
                is TableBlock -> block.rows.filter { row -> row.any { it.isNotBlank() } }
                    .joinToString("\n") { row -> row.joinToString(" | ") { it.trim() } }
                is ImageBlock -> {
                    imageNumber++
                    "[" + labels.image.format(imageNumber) + (if (block.caption.isNotBlank()) ": " + block.caption.trim() else "") + "]"
                }
                is FileBlock -> "[" + labels.attachment + ": " + block.name + "]"
                // "📍 Name – address: link"; apps make the link clickable.
                is LocationBlock -> "📍 " + block.name.trim().ifEmpty { labels.place } +
                    (if (block.address.isNotBlank()) " – " + block.address.trim() else "") + ": " + block.url
            }
            if (part.isNotBlank()) parts += part
        }
        return parts.joinToString("\n\n")
    }

    private fun esc(s: String) = s.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;").replace("\"", "&quot;")

    /** The same note as simple HTML, for apps that accept it (some email apps): formatting and links kept. */
    fun html(title: String, blocks: List<Block>, labels: ExportLabels): String = buildString {
        if (title.isNotBlank()) append("<h2>").append(esc(title.trim())).append("</h2>")
        var imageNumber = 0
        for (block in blocks) {
            when (block) {
                is TextBlock -> append(runsHtml(runsOf(block)))
                is ListBlock -> {
                    val tag = if (block.ordered) "ol" else "ul"
                    append("<$tag>")
                    block.items.filter { it.text.isNotBlank() }.forEach { append("<li>").append(esc(it.text)).append("</li>") }
                    append("</$tag>")
                }
                is ChecklistBlock -> {
                    append("<p>")
                    append(block.items.filter { it.text.isNotBlank() }.joinToString("<br>") { (if (it.checked) "☑ " else "☐ ") + esc(it.text) })
                    append("</p>")
                }
                is TableBlock -> {
                    append("<table border=\"1\" cellpadding=\"4\" style=\"border-collapse: collapse\">")
                    block.rows.forEachIndexed { r, row ->
                        val cell = if (block.header && r == 0) "th" else "td"
                        append("<tr>")
                        row.forEach { append("<$cell>").append(esc(it)).append("</$cell>") }
                        append("</tr>")
                    }
                    append("</table>")
                }
                is ImageBlock -> {
                    imageNumber++
                    append("<p><i>[").append(esc(labels.image.format(imageNumber)))
                    if (block.caption.isNotBlank()) append(": ").append(esc(block.caption.trim()))
                    append("]</i></p>")
                }
                is FileBlock -> append("<p><i>[").append(esc(labels.attachment)).append(": ").append(esc(block.name)).append("]</i></p>")
                is LocationBlock -> {
                    append("<p>📍 <a href=\"").append(esc(block.url)).append("\">").append(esc(block.name.trim().ifEmpty { labels.place })).append("</a>")
                    if (block.address.isNotBlank()) append("<br><small>").append(esc(block.address.trim())).append("</small>")
                    append("</p>")
                }
            }
        }
    }

    private fun runsHtml(runs: List<RichRun>): String = buildString {
        append("<p>")
        for (r in runs) {
            var t = esc(r.text).replace("\n", "</p><p>")
            if (r.bold) t = "<b>$t</b>"
            if (r.italic) t = "<i>$t</i>"
            if (r.underline) t = "<u>$t</u>"
            if (r.strike) t = "<s>$t</s>"
            val css = listOfNotNull(
                r.color?.let { "color: #%06X".format(it and 0xFFFFFF) },
                r.background?.let { "background-color: #%06X".format(it and 0xFFFFFF) },
            )
            if (css.isNotEmpty()) t = "<span style=\"${css.joinToString("; ")}\">$t</span>"
            if (r.href != null) t = "<a href=\"${esc(r.href)}\">$t</a>"
            append(t)
        }
        append("</p>")
    }
}
