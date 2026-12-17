package com.notenest.app

import androidx.compose.ui.text.TextRange
import com.mohamedrejeb.richeditor.model.RichTextState
import com.notenest.app.share.RichHtml
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** The editor operations that splitting and joining text blocks rely on keep text and formatting. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], application = android.app.Application::class)
class SplitJoinTest {
    private val html = "<p>Primo <b>paragrafo</b></p><p>Secondo <i>paragrafo</i></p><p>Terzo</p>"

    @Test
    fun splittingKeepsBothPartsWithTheirFormatting() {
        val state = RichTextState().apply { setHtml(html) }
        val text = state.toText()
        assertEquals("Primo paragrafo\nSecondo paragrafo\nTerzo", text)
        assertEquals(text.length, state.annotatedString.text.length)
        // Cursor at the start of the second paragraph: the line break goes away.
        val cut = text.indexOf("Secondo")
        val first = state.copy().apply { removeTextRange(TextRange(cut - 1, text.length)) }
        val second = state.copy().apply { removeTextRange(TextRange(0, cut)) }
        assertEquals("Primo paragrafo", first.toText())
        assertEquals("Secondo paragrafo\nTerzo", second.toText())
        assertTrue(RichHtml.parse(first.toHtml()).single { it.text == "paragrafo" }.bold)
        assertTrue(RichHtml.parse(second.toHtml()).single { it.text == "paragrafo" }.italic)
    }

    @Test
    fun joiningKeepsParagraphsAndFormatting() {
        val upper = RichTextState().apply { setHtml("<p>Sopra <b>grassetto</b></p>") }
        val lower = RichTextState().apply { setHtml("<p>Sotto <i>corsivo</i></p><p>Fine</p>") }
        val joined = RichTextState().apply { setHtml(upper.toHtml() + lower.toHtml()) }
        assertEquals("Sopra grassetto\nSotto corsivo\nFine", joined.toText())
        val runs = RichHtml.parse(joined.toHtml())
        assertTrue(runs.single { it.text == "grassetto" }.bold)
        assertTrue(runs.single { it.text == "corsivo" }.italic)
    }
}
