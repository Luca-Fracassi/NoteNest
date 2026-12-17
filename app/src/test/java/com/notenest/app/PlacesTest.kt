package com.notenest.app

import com.notenest.app.model.BlockCodec
import com.notenest.app.model.LocationBlock
import com.notenest.app.model.PlaceParser
import com.notenest.app.model.searchableText
import com.notenest.app.share.ExportLabels
import com.notenest.app.share.NoteExport
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class PlacesTest {

    @Test
    fun readsWhatGoogleMapsShares() {
        val place = PlaceParser.parse("Trattoria Da Mario\nVia Roma, 1, 20121 Milano MI\nhttps://maps.app.goo.gl/AbCd123")!!
        assertEquals("Trattoria Da Mario", place.name)
        assertEquals("Via Roma, 1, 20121 Milano MI", place.address)
        assertEquals("https://maps.app.goo.gl/AbCd123", place.url)
    }

    @Test
    fun readsOtherAppsAndLinks() {
        // Only a link, with the name in the subject.
        val subject = PlaceParser.parse("https://maps.app.goo.gl/xyz", subject = "Duomo di Milano")!!
        assertEquals("Duomo di Milano", subject.name)
        assertEquals("", subject.address)
        // A geo: link with a label (OsmAnd, Organic Maps...).
        val geo = PlaceParser.parse("geo:45.4642,9.1900?z=17&q=45.4642,9.1900(Piazza%20del%20Duomo)")!!
        assertEquals("Piazza del Duomo", geo.name)
        assertEquals("geo:45.4642,9.1900?z=17&q=45.4642,9.1900(Piazza%20del%20Duomo)", geo.url)
        // A full Google Maps link: the name is in it.
        val long = PlaceParser.parse("https://www.google.com/maps/place/Castello+Sforzesco/@45.47,9.17,17z")!!
        assertEquals("Castello Sforzesco", long.name)
        // Just coordinates: no name.
        assertEquals("", PlaceParser.parse("geo:45.1,9.2")!!.name)
        // Text in quotes and the link inside a sentence.
        val sentence = PlaceParser.parse("\"Bar Centrale\" https://waze.com/ul?ll=45.1,9.2.")!!
        assertEquals("Bar Centrale", sentence.name)
        assertEquals("https://waze.com/ul?ll=45.1,9.2", sentence.url)
        // No link: nothing to add.
        assertNull(PlaceParser.parse("Ci vediamo in piazza alle 8"))
        assertNull(PlaceParser.parse(null))
    }

    @Test
    fun searchInMapsUsesGeo() {
        assertEquals("geo:0,0?q=pizzeria%20Napoli", PlaceParser.searchUri(" pizzeria Napoli "))
    }

    @Test
    fun placesAreSavedSearchedAndShared() {
        val block = LocationBlock(name = "Trattoria Da Mario", address = "Via Roma 1, Milano", url = "https://maps.app.goo.gl/AbCd123")
        assertEquals(listOf(block), BlockCodec.decode(BlockCodec.encode(listOf(block))))
        assertEquals("Trattoria Da Mario\nVia Roma 1, Milano", listOf(block).searchableText())
        val labels = ExportLabels(image = "Immagine %d", attachment = "Allegato", place = "Posizione")
        assertEquals(
            "Cena\n\n📍 Trattoria Da Mario – Via Roma 1, Milano: https://maps.app.goo.gl/AbCd123",
            NoteExport.text("Cena", listOf(block), labels),
        )
        assertEquals("📍 Posizione: geo:45.1,9.2", NoteExport.text("", listOf(LocationBlock(url = "geo:45.1,9.2")), labels))
        assertTrue(NoteExport.html("", listOf(block), labels).contains("<a href=\"https://maps.app.goo.gl/AbCd123\">Trattoria Da Mario</a>"))
    }
}
