package com.notenest.app.share

/** A piece of formatted text from a text block. [sizeSp] null = normal size; colours are ARGB. */
data class RichRun(
    val text: String,
    val bold: Boolean = false,
    val italic: Boolean = false,
    val underline: Boolean = false,
    val strike: Boolean = false,
    val color: Int? = null,
    val background: Int? = null,
    val sizeSp: Float? = null,
    val href: String? = null,
)

/**
 * Reads the HTML written by the text editor (paragraphs, b/i/u/s, spans with colour, background and
 * size, links) into styled runs; paragraphs are separated by "\n".
 */
object RichHtml {
    private val tagRegex = Regex("<(/?)([a-zA-Z0-9]+)([^>]*)>")
    private val attrRegex = Regex("([a-zA-Z-]+)\\s*=\\s*\"([^\"]*)\"")

    fun parse(html: String): List<RichRun> {
        val runs = mutableListOf<RichRun>()
        val stack = ArrayDeque<Pair<String, RichRun>>() // tag name, style inside it
        var style = RichRun("")
        var pos = 0
        var paragraphs = 0

        fun text(raw: String) {
            if (raw.isEmpty()) return
            val decoded = decodeEntities(raw)
            if (decoded.isNotEmpty()) runs += style.copy(text = decoded)
        }

        for (m in tagRegex.findAll(html)) {
            text(html.substring(pos, m.range.first))
            pos = m.range.last + 1
            val closing = m.groupValues[1] == "/"
            val tag = m.groupValues[2].lowercase()
            val attrs = attrRegex.findAll(m.groupValues[3]).associate { it.groupValues[1].lowercase() to decodeEntities(it.groupValues[2]) }
            when {
                tag == "br" -> runs += style.copy(text = "\n")
                tag == "p" || tag == "li" || tag == "div" -> if (!closing) {
                    if (paragraphs++ > 0) runs += RichRun("\n")
                }
                closing -> {
                    // Pop up to the matching tag.
                    while (stack.isNotEmpty()) {
                        val (name, previous) = stack.removeLast()
                        style = previous
                        if (name == tag) break
                    }
                }
                m.groupValues[3].trimEnd().endsWith("/") -> Unit
                else -> {
                    stack.addLast(tag to style)
                    style = when (tag) {
                        "b", "strong" -> style.copy(bold = true)
                        "i", "em" -> style.copy(italic = true)
                        "u" -> style.copy(underline = true)
                        "s", "strike", "del" -> style.copy(strike = true)
                        "a" -> style.copy(href = attrs["href"])
                        "mark" -> style.copy(background = style.background ?: 0x80FFEB3B.toInt())
                        else -> style
                    }.let { s -> attrs["style"]?.let { applyCss(s, it) } ?: s }
                }
            }
        }
        text(html.substring(pos))
        return merge(runs)
    }

    private fun applyCss(style: RichRun, css: String): RichRun {
        var s = style
        for (decl in css.split(';')) {
            val name = decl.substringBefore(':').trim().lowercase()
            val value = decl.substringAfter(':', "").trim()
            when (name) {
                "color" -> parseColor(value)?.let { s = s.copy(color = it) }
                "background", "background-color" -> parseColor(value)?.let { s = s.copy(background = it) }
                "font-size" -> value.removeSuffix("px").removeSuffix("sp").trim().toFloatOrNull()?.let { s = s.copy(sizeSp = it) }
                "font-weight" -> s = s.copy(bold = value == "bold" || (value.toIntOrNull() ?: 400) >= 600)
                "font-style" -> s = s.copy(italic = value == "italic")
                "text-decoration", "text-decoration-line" -> s = s.copy(
                    underline = s.underline || "underline" in value,
                    strike = s.strike || "line-through" in value,
                )
            }
        }
        return s
    }

    /** rgb(r, g, b), rgba(r, g, b, a) or #rrggbb, as ARGB. */
    fun parseColor(value: String): Int? {
        val v = value.trim()
        Regex("rgba?\\(\\s*(\\d+)\\s*,\\s*(\\d+)\\s*,\\s*(\\d+)\\s*(?:,\\s*([\\d.]+)\\s*)?\\)").matchEntire(v)?.let { m ->
            val (r, g, b) = m.destructured
            val a = m.groupValues[4].takeIf { it.isNotEmpty() }?.toFloatOrNull() ?: 1f
            return ((a * 255).toInt().coerceIn(0, 255) shl 24) or (r.toInt() shl 16) or (g.toInt() shl 8) or b.toInt()
        }
        Regex("#([0-9a-fA-F]{6})").matchEntire(v)?.let { return (0xFF000000 or it.groupValues[1].toLong(16)).toInt() }
        return null
    }

    private fun merge(runs: List<RichRun>): List<RichRun> {
        val out = mutableListOf<RichRun>()
        for (r in runs) {
            val last = out.lastOrNull()
            if (last != null && last.copy(text = "") == r.copy(text = "")) out[out.lastIndex] = last.copy(text = last.text + r.text)
            else out += r
        }
        return out
    }

    private val named = mapOf(
        "amp" to "&", "lt" to "<", "gt" to ">", "quot" to "\"", "apos" to "'", "nbsp" to "\u00A0",
        "hellip" to "…", "ndash" to "–", "mdash" to "—", "lsquo" to "‘", "rsquo" to "’", "ldquo" to "“", "rdquo" to "”",
        "laquo" to "«", "raquo" to "»", "euro" to "€", "copy" to "©", "reg" to "®", "trade" to "™", "deg" to "°",
        "middot" to "·", "bull" to "•", "times" to "×", "divide" to "÷", "plusmn" to "±", "sect" to "§", "para" to "¶",
        "pound" to "£", "yen" to "¥", "cent" to "¢", "iexcl" to "¡", "iquest" to "¿", "ordf" to "ª", "ordm" to "º",
        "szlig" to "ß", "AElig" to "Æ", "aelig" to "æ", "Oslash" to "Ø", "oslash" to "ø", "Ccedil" to "Ç", "ccedil" to "ç",
        "Ntilde" to "Ñ", "ntilde" to "ñ",
    )
    private val accents = mapOf("grave" to '\u0300', "acute" to '\u0301', "circ" to '\u0302', "tilde" to '\u0303', "uml" to '\u0308', "ring" to '\u030A')

    /** Named (HTML 4 Latin-1, e.g. &egrave;), decimal and hexadecimal entities. */
    fun decodeEntities(s: String): String {
        if ('&' !in s) return s
        return Regex("&(#x[0-9a-fA-F]+|#\\d+|[a-zA-Z]+);").replace(s) { m ->
            val e = m.groupValues[1]
            when {
                e.startsWith("#x") -> e.drop(2).toIntOrNull(16)?.let { String(Character.toChars(it)) }
                e.startsWith("#") -> e.drop(1).toIntOrNull()?.let { String(Character.toChars(it)) }
                else -> named[e] ?: accents.entries.firstOrNull { e.length == it.key.length + 1 && e.endsWith(it.key) }?.let { (_, mark) ->
                    java.text.Normalizer.normalize("${e[0]}$mark", java.text.Normalizer.Form.NFC)
                }
            } ?: m.value
        }
    }
}
