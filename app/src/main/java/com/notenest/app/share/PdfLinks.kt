package com.notenest.app.share

/** A clickable area of a PDF page, in points from the top-left corner of the page. */
data class PdfLink(val page: Int, val left: Float, val top: Float, val right: Float, val bottom: Float, val url: String)

/**
 * Adds clickable links to a PDF made by Android's PdfDocument (which can draw text but not links),
 * as a standard incremental update: link annotations and new versions of the pages that hold them
 * are appended, with their own cross-reference section. The original bytes are left untouched.
 */
object PdfLinks {

    fun addLinks(pdf: ByteArray, links: List<PdfLink>, pageHeight: Float): ByteArray {
        if (links.isEmpty()) return pdf
        val text = String(pdf, Charsets.ISO_8859_1) // one char per byte: offsets stay byte offsets
        val startXref = Regex("startxref\\s+(\\d+)\\s+%%EOF\\s*$").find(text)?.groupValues?.get(1)?.toInt()
            ?: error("startxref not found")
        val offsets = readXref(text, startXref)
        val trailer = text.substring(text.indexOf("trailer", startXref))
        val root = Regex("/Root\\s+(\\d+)\\s+0\\s+R").find(trailer)?.groupValues?.get(1)?.toInt() ?: error("no /Root")
        val info = Regex("/Info\\s+(\\d+)\\s+0\\s+R").find(trailer)?.groupValues?.get(1)
        val size = Regex("/Size\\s+(\\d+)").find(trailer)?.groupValues?.get(1)?.toInt() ?: error("no /Size")

        fun objectBody(num: Int): String {
            val at = offsets[num] ?: error("object $num not in xref")
            val start = text.indexOf("obj", at) + 3
            return text.substring(start, text.indexOf("endobj", start)).trim()
        }
        fun refs(body: String, key: String): List<Int> =
            Regex("/$key\\s*\\[([^\\]]*)]").find(body)?.groupValues?.get(1)
                ?.let { Regex("(\\d+)\\s+0\\s+R").findAll(it).map { m -> m.groupValues[1].toInt() }.toList() } ?: emptyList()

        // Pages in reading order, from the page tree.
        val pagesRoot = Regex("/Pages\\s+(\\d+)\\s+0\\s+R").find(objectBody(root))?.groupValues?.get(1)?.toInt() ?: error("no /Pages")
        val pages = mutableListOf<Int>()
        fun walk(num: Int, depth: Int) {
            require(depth < 32) { "page tree too deep" }
            val body = objectBody(num)
            if (Regex("/Type\\s*/Pages\\b").containsMatchIn(body)) refs(body, "Kids").forEach { walk(it, depth + 1) }
            else pages += num
        }
        walk(pagesRoot, 0)

        val out = StringBuilder()
        val newOffsets = sortedMapOf<Int, Int>()
        var next = size
        out.append('\n')
        for ((pageIndex, pageLinks) in links.groupBy { it.page }) {
            val page = pages.getOrNull(pageIndex) ?: continue
            val annots = pageLinks.map { link ->
                val num = next++
                newOffsets[num] = pdf.size + out.length
                out.append("$num 0 obj\n<</Type /Annot /Subtype /Link /Border [0 0 0] /Rect [")
                    .append(fmt(link.left)).append(' ').append(fmt(pageHeight - link.bottom)).append(' ')
                    .append(fmt(link.right)).append(' ').append(fmt(pageHeight - link.top))
                    .append("] /A <</Type /Action /S /URI /URI <").append(hex(asciiUrl(link.url))).append(">>>>>\nendobj\n")
                num
            }
            val body = objectBody(page)
            require(body.startsWith("<<") && "/Annots" !in body) { "unexpected page object" }
            newOffsets[page] = pdf.size + out.length
            out.append("$page 0 obj\n<</Annots [").append(annots.joinToString(" ") { "$it 0 R" }).append("] ")
                .append(body.removePrefix("<<").trimStart()).append("\nendobj\n")
        }
        val xrefAt = pdf.size + out.length
        out.append("xref\n")
        // One subsection per run of consecutive object numbers.
        val entries = newOffsets.entries.toList()
        var i = 0
        while (i < entries.size) {
            var j = i
            while (j + 1 < entries.size && entries[j + 1].key == entries[j].key + 1) j++
            out.append("${entries[i].key} ${j - i + 1}\n")
            for (k in i..j) out.append("%010d 00000 n \n".format(entries[k].value))
            i = j + 1
        }
        out.append("trailer\n<</Size $next /Root $root 0 R")
        if (info != null) out.append(" /Info $info 0 R")
        out.append(" /Prev $startXref>>\nstartxref\n$xrefAt\n%%EOF\n")
        return pdf + out.toString().toByteArray(Charsets.ISO_8859_1)
    }

    /** Object number → byte offset, from a classic cross-reference table. */
    private fun readXref(text: String, at: Int): Map<Int, Int> {
        require(text.startsWith("xref", at)) { "only classic cross-reference tables are supported" }
        val result = mutableMapOf<Int, Int>()
        val lines = text.substring(at, text.indexOf("trailer", at)).lines().map { it.trim() }.filter { it.isNotEmpty() }.drop(1)
        var n = 0
        var number = 0
        while (n < lines.size) {
            val (first, count) = lines[n++].split(Regex("\\s+")).map { it.toInt() }
            number = first
            repeat(count) {
                val parts = lines[n++].split(Regex("\\s+"))
                if (parts[2] == "n") result[number] = parts[0].toInt()
                number++
            }
        }
        return result
    }

    private fun fmt(v: Float) = "%.2f".format(java.util.Locale.ROOT, v)

    /** Non-ASCII characters percent-encoded, as URLs in PDF must be ASCII. */
    private fun asciiUrl(url: String): String = buildString {
        for (b in url.toByteArray(Charsets.UTF_8)) {
            val c = b.toInt() and 0xFF
            if (c in 0x21..0x7E) append(c.toChar()) else append("%%%02X".format(c))
        }
    }

    private fun hex(s: String) = s.toByteArray(Charsets.US_ASCII).joinToString("") { "%02X".format(it) }
}
