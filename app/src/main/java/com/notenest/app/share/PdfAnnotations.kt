package com.notenest.app.share

/** A clickable area of a PDF page, in points from the top-left corner of the page. */
data class PdfLink(val page: Int, val left: Float, val top: Float, val right: Float, val bottom: Float, val url: String)

/** A to-do checkbox that can be ticked in the PDF viewer; [left]/[top] in points from the top-left corner. */
data class PdfCheckbox(val page: Int, val left: Float, val top: Float, val size: Float, val checked: Boolean)

/**
 * Adds what Android's PdfDocument can't write (it only draws) to the PDFs it makes: clickable links
 * and to-do checkboxes that can be ticked (form fields). It is a standard incremental update: the
 * annotations, the new versions of the pages that hold them and of the document catalog (for the form)
 * are appended with their own cross-reference section; the original bytes are left untouched.
 */
object PdfAnnotations {

    /** Grey of the checkboxes, as in the app's other PDF details (RGB 0–1). */
    private const val BOX_COLOR = "0.4 0.431 0.471"

    fun add(pdf: ByteArray, links: List<PdfLink>, checkboxes: List<PdfCheckbox>, pageHeight: Float): ByteArray {
        if (links.isEmpty() && checkboxes.isEmpty()) return pdf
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
        fun startObject(): Int {
            val num = next++
            newOffsets[num] = pdf.size + out.length
            out.append("$num 0 obj\n")
            return num
        }
        fun rect(left: Float, top: Float, right: Float, bottom: Float) =
            "[${fmt(left)} ${fmt(pageHeight - bottom)} ${fmt(right)} ${fmt(pageHeight - top)}]"

        // Looks of a checkbox, ticked and not, shared by all of them (drawn in a 10 × 10 box, scaled to each).
        var boxOn = 0
        var boxOff = 0
        if (checkboxes.isNotEmpty()) {
            val on = "q $BOX_COLOR rg 0 0 10 10 re f 1 1 1 RG 1.6 w 1 J 1 j 2.2 4.8 m 4.3 2.6 l 7.9 7.2 l S Q"
            val off = "q 1 1 1 rg 0 0 10 10 re f $BOX_COLOR RG 1 w 0.5 0.5 9 9 re S Q"
            boxOn = startObject()
            out.append("<</Type /XObject /Subtype /Form /BBox [0 0 10 10] /Length ${on.length}>>\nstream\n$on\nendstream\nendobj\n")
            boxOff = startObject()
            out.append("<</Type /XObject /Subtype /Form /BBox [0 0 10 10] /Length ${off.length}>>\nstream\n$off\nendstream\nendobj\n")
        }

        val fields = mutableListOf<Int>()
        val pageIndexes = (links.map { it.page } + checkboxes.map { it.page }).distinct().sorted()
        for (pageIndex in pageIndexes) {
            val page = pages.getOrNull(pageIndex) ?: continue
            val annots = mutableListOf<Int>()
            for (link in links.filter { it.page == pageIndex }) {
                annots += startObject()
                out.append("<</Type /Annot /Subtype /Link /Border [0 0 0] /Rect ")
                    .append(rect(link.left, link.top, link.right, link.bottom))
                    .append(" /A <</Type /Action /S /URI /URI <").append(hex(asciiUrl(link.url))).append(">>>>>\nendobj\n")
            }
            for (box in checkboxes.filter { it.page == pageIndex }) {
                val num = startObject()
                annots += num
                fields += num
                val state = if (box.checked) "/Yes" else "/Off"
                // A checkbox field and its widget in one object; /F 4 = printed.
                out.append("<</Type /Annot /Subtype /Widget /FT /Btn /T (todo${fields.size}) /F 4 /P $page 0 R")
                    .append(" /Rect ").append(rect(box.left, box.top, box.left + box.size, box.top + box.size))
                    .append(" /V $state /AS $state /MK <</CA (4)>> /AP <</N <</Yes $boxOn 0 R /Off $boxOff 0 R>>>>>>\nendobj\n")
            }
            val body = objectBody(page)
            require(body.startsWith("<<") && "/Annots" !in body) { "unexpected page object" }
            newOffsets[page] = pdf.size + out.length
            out.append("$page 0 obj\n<</Annots [").append(annots.joinToString(" ") { "$it 0 R" }).append("] ")
                .append(body.removePrefix("<<").trimStart()).append("\nendobj\n")
        }
        if (fields.isNotEmpty()) {
            // The form: the catalog gets the list of fields.
            val catalog = objectBody(root)
            require(catalog.startsWith("<<") && "/AcroForm" !in catalog) { "unexpected catalog" }
            newOffsets[root] = pdf.size + out.length
            out.append("$root 0 obj\n<</AcroForm <</Fields [").append(fields.joinToString(" ") { "$it 0 R" }).append("]>> ")
                .append(catalog.removePrefix("<<").trimStart()).append("\nendobj\n")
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
