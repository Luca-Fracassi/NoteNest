package com.notenest.app.model

import java.net.URLDecoder

/** A place received from a maps app (or pasted): what a location block is made of. */
data class SharedPlace(val name: String, val address: String, val url: String) {
    fun toBlock() = LocationBlock(name = name, address = address, url = url)
}

/**
 * Reads the text that maps apps share. Google Maps sends the place's name, its address and a link, one per
 * line; other apps send a link (https or geo:), sometimes with a name. Anything with a link is accepted,
 * so that any maps app works.
 */
object PlaceParser {
    private val linkRegex = Regex("""(?:https?://|geo:)[^\s<>"]+""", RegexOption.IGNORE_CASE)

    fun parse(text: String?, subject: String? = null): SharedPlace? {
        val body = text.orEmpty()
        val url = linkRegex.find(body)?.value?.let(::trimLink) ?: return null
        val lines = body.replace(linkRegex, "\n").lines()
            .map { it.trim().trim('"', '“', '”').trim() }
            .filter { it.isNotEmpty() }
            .toMutableList()
        val cleanSubject = subject?.trim()?.takeIf { it.isNotEmpty() && !linkRegex.containsMatchIn(it) }
        val name = when {
            cleanSubject != null -> {
                lines.remove(cleanSubject)
                cleanSubject
            }
            lines.isNotEmpty() -> lines.removeAt(0)
            else -> nameFromUrl(url).orEmpty()
        }
        return SharedPlace(name = name, address = lines.joinToString(", "), url = url)
    }

    /** Drops punctuation that ends the sentence around a link, but not the ")" of "geo:…(Name)". */
    private fun trimLink(link: String): String {
        var s = link
        while (s.isNotEmpty()) {
            val last = s.last()
            val unbalanced = (last == ')' && s.count { it == ')' } > s.count { it == '(' }) ||
                (last == ']' && s.count { it == ']' } > s.count { it == '[' })
            if (last in ".,;:!?\"'" || unbalanced) s = s.dropLast(1) else break
        }
        return s
    }

    /** A name found in the link itself: geo:…?q=…(Name), geo:0,0?q=Name, google.com/maps/place/Name/… */
    fun nameFromUrl(url: String): String? {
        if (url.startsWith("geo:", ignoreCase = true)) {
            val q = Regex("""[?&]q=([^&]*)""").find(url)?.groupValues?.get(1)?.takeIf { it.isNotEmpty() } ?: return null
            val decoded = decode(q)
            Regex("""\(([^)]*)\)\s*$""").find(decoded)?.let { return it.groupValues[1].trim().ifEmpty { null } }
            return decoded.takeUnless { Regex("""^-?[\d.]+\s*,\s*-?[\d.]+$""").matches(it) }
        }
        val place = Regex("""/maps/place/([^/@?]+)""").find(url)?.groupValues?.get(1) ?: return null
        return decode(place).trim().ifEmpty { null }
    }

    /** Opens a search for [query] in the maps app (the geo: scheme is understood by all of them). */
    fun searchUri(query: String): String = "geo:0,0?q=" + java.net.URLEncoder.encode(query.trim(), "UTF-8").replace("+", "%20")

    private fun decode(s: String) = runCatching { URLDecoder.decode(s.replace("+", "%20"), "UTF-8") }.getOrDefault(s)
}
