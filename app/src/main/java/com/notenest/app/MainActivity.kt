package com.notenest.app

import android.content.Intent
import android.os.Bundle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.appcompat.app.AppCompatActivity
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.notenest.app.place.PlaceShareActivity
import com.notenest.app.reminder.EXTRA_NOTE_ID
import com.notenest.app.ui.AppNavHost
import com.notenest.app.ui.theme.NoteNestTheme

// AppCompatActivity (rather than ComponentActivity) is needed for per-app language switching.
class MainActivity : AppCompatActivity() {

    /** Note to open, e.g. when the user taps a reminder notification. */
    private var noteToOpen by mutableStateOf<Long?>(null)

    /** Whether a place shared from a maps app waits for the user to choose its note. */
    private var choosePlaceNote by mutableStateOf(false)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        // After super.onCreate, so the system bar icons follow the app's light/dark choice.
        enableEdgeToEdge()
        if (savedInstanceState == null) {
            noteToOpen = intent.noteIdExtra()
            choosePlaceNote = intent.choosesPlaceNote()
        }
        setContent {
            NoteNestTheme {
                AppNavHost(
                    noteToOpen = noteToOpen,
                    onNoteOpened = { noteToOpen = null },
                    choosePlaceNote = choosePlaceNote,
                    onPlaceNoteChooserOpened = { choosePlaceNote = false },
                )
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        intent.noteIdExtra()?.let { noteToOpen = it }
        if (intent.choosesPlaceNote()) choosePlaceNote = true
    }

    private fun Intent.choosesPlaceNote(): Boolean = getBooleanExtra(PlaceShareActivity.EXTRA_CHOOSE_NOTE_FOR_PLACE, false)

    private fun Intent.noteIdExtra(): Long? = getLongExtra(EXTRA_NOTE_ID, -1L).takeIf { it >= 0 }
}
