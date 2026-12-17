package com.notenest.app.place

import android.app.Activity
import android.content.Intent
import android.os.Bundle
import android.widget.Toast
import com.notenest.app.MainActivity
import com.notenest.app.NoteNestApp
import com.notenest.app.R
import com.notenest.app.model.PlaceParser
import com.notenest.app.reminder.EXTRA_NOTE_ID

/**
 * Receives a place shared by a maps app ("Share" › NoteNest) and opens NoteNest on the note it goes to,
 * or on the list of notes to choose one. It has no screen of its own.
 */
class PlaceShareActivity : Activity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val place = if (intent?.action == Intent.ACTION_SEND) {
            PlaceParser.parse(
                intent.getCharSequenceExtra(Intent.EXTRA_TEXT)?.toString(),
                intent.getCharSequenceExtra(Intent.EXTRA_SUBJECT)?.toString(),
            )
        } else null
        if (place == null) {
            Toast.makeText(this, R.string.place_not_found, Toast.LENGTH_LONG).show()
        } else {
            val noteId = (application as NoteNestApp).container.places.receive(place)
            startActivity(
                Intent(this, MainActivity::class.java)
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP)
                    .apply { if (noteId != null) putExtra(EXTRA_NOTE_ID, noteId) else putExtra(EXTRA_CHOOSE_NOTE_FOR_PLACE, true) }
            )
        }
        finish()
    }

    companion object {
        const val EXTRA_CHOOSE_NOTE_FOR_PLACE = "com.notenest.app.CHOOSE_NOTE_FOR_PLACE"
    }
}
