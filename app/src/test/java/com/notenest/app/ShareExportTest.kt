package com.notenest.app

import com.notenest.app.model.CheckItem
import com.notenest.app.model.ChecklistBlock
import com.notenest.app.model.FileBlock
import com.notenest.app.model.ImageBlock
import com.notenest.app.model.ListBlock
import com.notenest.app.model.ListItem
import com.notenest.app.model.TableBlock
import com.notenest.app.model.TextBlock
import com.notenest.app.share.ExportLabels
import com.notenest.app.share.NoteExport
import com.notenest.app.share.PdfLink
import com.notenest.app.share.PdfAnnotations
import com.notenest.app.share.PdfCheckbox
import com.notenest.app.share.RichHtml
import com.notenest.app.share.RichRun
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

class ShareExportTest {
    private val labels = ExportLabels(image = "Immagine %d", attachment = "Allegato")

    // As written by the rich text editor.
    private val editorHtml = "<p>Avvio del <b>portale</b> &egrave; <span style=\"color: rgba(229, 57, 53, 1.0); font-size: 20.0px\">urgente</span></p>" +
        "<p>Vedi <a href=\"https://example.com/brief\" target=\"_blank\">il <b>brief</b></a> e https://example.com</p>"

    @Test
    fun readsTheEditorHtml() {
        val runs = RichHtml.parse(editorHtml)
        assertEquals("Avvio del portale è urgente\nVedi il brief e https://example.com", runs.joinToString("") { it.text })
        assertTrue(runs.single { it.text == "portale" }.bold)
        val urgent = runs.single { it.text == "urgente" }
        assertEquals(0xFFE53935.toInt(), urgent.color)
        assertEquals(20f, urgent.sizeSp)
        assertEquals("https://example.com/brief", runs.single { it.text == "brief" }.href)
        assertTrue(runs.single { it.text == "brief" }.bold)
    }

    @Test
    fun linksKeepTheirAddressInPlainText() {
        val text = NoteExport.plainText(RichHtml.parse(editorHtml))
        assertEquals("Avvio del portale è urgente\nVedi il brief: https://example.com/brief e https://example.com", text)
        // A link whose text is the address itself isn't repeated.
        assertEquals("https://x.it", NoteExport.plainText(listOf(RichRun("https://x.it", href = "https://x.it"))))
    }

    @Test
    fun wholeNoteAsText() {
        val blocks = listOf(
            TextBlock(text = "Introduzione"),
            ListBlock(ordered = true, items = listOf(ListItem(text = "uno"), ListItem(text = "due"))),
            ChecklistBlock(items = listOf(CheckItem(text = "fatto", checked = true), CheckItem(text = "da fare"))),
            TableBlock(rows = listOf(listOf("Voce", "Costo"), listOf("Volo", "180 €"))),
            ImageBlock(path = "a.jpg", caption = "La lavagna"),
            ImageBlock(path = "b.jpg"),
            FileBlock(path = "f", name = "brief.pdf", mimeType = "application/pdf", size = 1),
        )
        assertEquals(
            "Riunione\n\nIntroduzione\n\n1. uno\n2. due\n\n☑ fatto\n☐ da fare\n\nVoce | Costo\nVolo | 180 €\n\n" +
                "[Immagine 1: La lavagna]\n\n[Immagine 2]\n\n[Allegato: brief.pdf]",
            NoteExport.text("Riunione", blocks, labels),
        )
        val html = NoteExport.html("Riunione", blocks, labels)
        assertTrue(html.contains("<ol><li>uno</li><li>due</li></ol>"))
        assertTrue(html.contains("<th>Voce</th>"))
    }

    @Test
    fun addsLinksAndTickableCheckboxesToASkiaPdf() {
        val original = javaClass.classLoader!!.getResourceAsStream("skia-sample.pdf")!!.readBytes()
        val links = listOf(
            PdfLink(page = 0, left = 50f, top = 100f, right = 200f, bottom = 115f, url = "https://example.com/brief"),
            PdfLink(page = 0, left = 50f, top = 120f, right = 120f, bottom = 135f, url = "https://example.com/perché"),
            PdfLink(page = 11, left = 50f, top = 700f, right = 300f, bottom = 714f, url = "https://example.org"),
        )
        val boxes = listOf(
            PdfCheckbox(page = 0, left = 48f, top = 200f, size = 10f, checked = true),
            PdfCheckbox(page = 0, left = 48f, top = 220f, size = 10f, checked = false),
            PdfCheckbox(page = 3, left = 48f, top = 60f, size = 10f, checked = false),
        )
        val result = PdfAnnotations.add(original, links, boxes, pageHeight = 842.88f)
        // The original bytes are untouched; the update is appended.
        assertTrue(result.copyOf(original.size).contentEquals(original))
        val tail = String(result, original.size, result.size - original.size, Charsets.ISO_8859_1)
        assertTrue(tail.contains("/Subtype /Link"))
        assertTrue(tail.contains("/Prev "))
        assertTrue(tail.contains("/AcroForm <</Fields ["))
        assertEquals(3, Regex("/Subtype /Widget").findAll(tail).count())
        // For an external check (pypdf) when run by hand.
        File("build/test-out").mkdirs()
        File("build/test-out/links.pdf").writeBytes(result)
    }
}
