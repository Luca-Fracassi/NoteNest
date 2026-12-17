package com.notenest.app.model

import java.text.Normalizer
import java.util.Locale

/**
 * All the text of a note that search looks at: text blocks, list and to-do items, table cells,
 * image captions, attachment names and places, one per line.
 */
fun List<Block>.searchableText(): String = buildString {
    for (block in this@searchableText) {
        val lines: List<String> = when (block) {
            is TextBlock -> listOf(block.text)
            is ListBlock -> block.items.map { it.text }
            is ChecklistBlock -> block.items.map { it.text }
            is TableBlock -> block.rows.map { row -> row.filter { it.isNotBlank() }.joinToString(" | ") }
            is ImageBlock -> listOf(block.caption)
            is FileBlock -> listOf(block.name)
            is LocationBlock -> listOf(block.name, block.address)
        }
        lines.filter { it.isNotBlank() }.forEach { appendLine(it.trim()) }
    }
}.trimEnd()

/**
 * Text prepared for matching: lower case and without accents ("Perché" → "perche"), with a map
 * from each character back to its position in the original text.
 */
class NormalizedText(val original: String) {
    val normalized: String
    private val origin: IntArray

    init {
        val sb = StringBuilder(original.length)
        val map = ArrayList<Int>(original.length)
        original.forEachIndexed { i, ch ->
            for (c in Normalizer.normalize(ch.toString(), Normalizer.Form.NFD)) {
                if (Character.getType(c) == Character.NON_SPACING_MARK.toInt()) continue
                for (lower in c.toString().lowercase(Locale.ROOT)) {
                    sb.append(lower)
                    map.add(i)
                }
            }
        }
        normalized = sb.toString()
        origin = map.toIntArray()
    }

    /** The range in [original] of the normalized characters [start, end). */
    fun originalRange(start: Int, end: Int): IntRange = origin[start]..origin[end - 1]

    fun indexOf(term: String, from: Int = 0): Int = normalized.indexOf(term, from)
}

/** A short extract of a note around the first match, with the matched words to highlight. */
data class Snippet(val text: String, val highlights: List<IntRange>)

object Search {
    /** The words of a query, normalized like [NormalizedText]. */
    fun terms(query: String): List<String> =
        NormalizedText(query).normalized.split(Regex("\\s+")).filter { it.isNotEmpty() }.distinct()

    /** True if every term appears somewhere in [texts]. */
    fun matches(terms: List<String>, vararg texts: NormalizedText): Boolean =
        terms.isNotEmpty() && terms.all { term -> texts.any { it.normalized.contains(term) } }

    /** Where the terms appear in [text], as ranges of the original text. */
    fun highlights(text: NormalizedText, terms: List<String>, from: Int = 0, to: Int = text.normalized.length): List<IntRange> {
        val ranges = mutableListOf<IntRange>()
        for (term in terms) {
            var at = text.indexOf(term, from)
            while (at >= 0 && at + term.length <= to) {
                ranges += text.originalRange(at, at + term.length)
                at = text.indexOf(term, at + term.length)
            }
        }
        return ranges.sortedBy { it.first }
    }

    /**
     * About [before] characters before the first match and [after] after it, cut at word boundaries,
     * on one line; the beginning of the text if nothing matches in it.
     */
    fun snippet(text: NormalizedText, terms: List<String>, before: Int = 40, after: Int = 110): Snippet {
        val original = text.original
        if (original.isEmpty()) return Snippet("", emptyList())
        val first = terms.mapNotNull { t -> text.indexOf(t).takeIf { it >= 0 } }.minOrNull()
        val anchor = first?.let { text.originalRange(it, it + 1).first } ?: 0
        var start = (anchor - before).coerceAtLeast(0)
        var end = (anchor + after).coerceAtMost(original.length)
        if (start > 0) {
            val space = original.lastIndexOf(' ', start)
            start = if (space >= 0 && anchor - space < before * 2) space + 1 else start
        }
        if (end < original.length) {
            val space = original.indexOf(' ', end)
            if (space in end..(end + 20)) end = space
        }
        val prefix = if (start > 0) "…" else ""
        val suffix = if (end < original.length) "…" else ""
        val body = original.substring(start, end).replace('\n', ' ')
        val ranges = highlights(text, terms)
            .filter { it.first >= start && it.last < end }
            .map { (it.first - start + prefix.length)..(it.last - start + prefix.length) }
        return Snippet(prefix + body + suffix, ranges)
    }
}
