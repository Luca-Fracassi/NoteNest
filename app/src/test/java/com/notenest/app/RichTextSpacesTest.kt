package com.notenest.app

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextRange
import com.mohamedrejeb.richeditor.model.RichTextState
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * Spaces around highlighted (and otherwise formatted) text survive saving and opening the note again
 * (the text editor before version 1.0 dropped a space standing alone between two formatted parts).
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], application = android.app.Application::class)
class RichTextSpacesTest {
    private val bg = "background: rgba(255, 245, 157, 1.0);"

    private fun reopened(html: String) = RichTextState().apply { setHtml(html) }.toText()

    @Test
    fun spacesBetweenFormattedPartsAreKept() {
        assertEquals("due tre", reopened("<p><span style=\"$bg\">due</span> <span style=\"$bg\">tre</span></p>"))
        assertEquals("uno due fine", reopened("<p><b>uno</b> <span style=\"$bg\">due</span> fine</p>"))
        assertEquals("uno\u00A0due\u00A0fine", reopened("<p>uno&nbsp;<span style=\"$bg\">due</span>&nbsp;fine</p>"))
    }

    @Test
    fun highlightingWordsKeepsTheSpacesAroundThem() {
        val state = RichTextState().apply { setText("uno due  tre") }
        state.selection = TextRange(4, 7)
        state.addSpanStyle(SpanStyle(background = Color(0xFFFFF59D)))
        state.selection = TextRange(9, 12)
        state.addSpanStyle(SpanStyle(background = Color(0xFFFFF59D)))
        assertEquals("uno due  tre", reopened(state.toHtml()))
    }
}
