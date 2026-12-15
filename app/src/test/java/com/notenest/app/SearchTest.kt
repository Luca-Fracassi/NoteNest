package com.notenest.app

import com.notenest.app.model.CheckItem
import com.notenest.app.model.ChecklistBlock
import com.notenest.app.model.FileBlock
import com.notenest.app.model.ImageBlock
import com.notenest.app.model.ListBlock
import com.notenest.app.model.ListItem
import com.notenest.app.model.NormalizedText
import com.notenest.app.model.Search
import com.notenest.app.model.TableBlock
import com.notenest.app.model.TextBlock
import com.notenest.app.model.searchableText
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class SearchTest {
    private val note = listOf(
        TextBlock(text = "Riunione con il cliente: perché il lancio slitta a marzo."),
        ListBlock(items = listOf(ListItem(text = "Budget approvato"))),
        ChecklistBlock(items = listOf(CheckItem(text = "Inviare il verbale"))),
        TableBlock(rows = listOf(listOf("Attività", "Chi"), listOf("Wireframe", "Anna"))),
        ImageBlock(path = "x.jpg", caption = "Lavagna della riunione"),
        FileBlock(path = "f.pdf", name = "Brief di progetto.pdf", mimeType = "application/pdf", size = 1),
    )
    private val body = NormalizedText(note.searchableText())

    private fun finds(query: String) = Search.matches(Search.terms(query), NormalizedText("Kick-off"), body)

    @Test
    fun searchesEveryKindOfText() {
        assertTrue(finds("budget"))      // list item
        assertTrue(finds("verbale"))     // to-do item
        assertTrue(finds("wireframe"))   // table cell
        assertTrue(finds("lavagna"))     // image caption
        assertTrue(finds("brief"))       // attachment name
        assertTrue(finds("kick"))        // title
        assertFalse(finds("pizza"))
    }

    @Test
    fun ignoresCaseAndAccentsAndNeedsAllWords() {
        assertTrue(finds("PERCHE"))
        assertTrue(finds("attivita"))
        assertTrue(finds("marzo cliente"))     // any order
        assertFalse(finds("marzo pizza"))      // every word must be there
        assertFalse(finds("   "))
    }

    @Test
    fun snippetHighlightsTheOriginalWords() {
        val text = NormalizedText("Tanto testo prima. " + "x".repeat(80) + " Qui c'è il perché della scelta, e poi altro testo ancora.")
        val s = Search.snippet(text, Search.terms("perche"))
        assertTrue(s.text.startsWith("…"))
        val hl = s.highlights.single()
        assertEquals("perché", s.text.substring(hl.first, hl.last + 1))
    }

    @Test
    fun snippetOfATextWithoutMatchesIsItsBeginning() {
        val s = Search.snippet(NormalizedText("Inizio della nota\nseconda riga"), Search.terms("titolo"))
        assertEquals("Inizio della nota seconda riga", s.text)
        assertTrue(s.highlights.isEmpty())
    }
}
