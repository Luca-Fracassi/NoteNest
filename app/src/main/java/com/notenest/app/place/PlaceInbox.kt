package com.notenest.app.place

import android.content.Context
import com.notenest.app.model.SharedPlace
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/** A place shared to NoteNest, waiting to be added to [noteId] (null = the user chooses the note). */
data class PendingPlace(val place: SharedPlace, val noteId: Long?)

/**
 * Hands a place shared by a maps app over to the note it is for. When the user taps "Search in Maps"
 * in a note, that note is remembered (for a while, and across a restart of the app), so the place shared
 * back from the maps app lands in it.
 */
class PlaceInbox(context: Context) {
    private val prefs = context.getSharedPreferences("places", Context.MODE_PRIVATE)

    private val _pending = MutableStateFlow<PendingPlace?>(null)
    val pending: StateFlow<PendingPlace?> = _pending.asStateFlow()

    /** The note waiting for a place from the maps app. */
    fun expectFor(noteId: Long) {
        prefs.edit().putLong(KEY_NOTE, noteId).putLong(KEY_AT, System.currentTimeMillis()).apply()
    }

    /** The note waiting for a place, if the request is recent; it is used once. */
    private fun takeExpected(): Long? {
        val noteId = prefs.getLong(KEY_NOTE, -1L).takeIf { it >= 0 } ?: return null
        val at = prefs.getLong(KEY_AT, 0L)
        prefs.edit().remove(KEY_NOTE).remove(KEY_AT).apply()
        return noteId.takeIf { System.currentTimeMillis() - at in 0..MAX_WAIT_MS }
    }

    /** A place arrived from another app; returns the note it goes to, if known. */
    fun receive(place: SharedPlace): Long? {
        val noteId = takeExpected()
        _pending.value = PendingPlace(place, noteId)
        return noteId
    }

    /** The user chose the note for a place that arrived without one. */
    fun assign(noteId: Long) {
        _pending.value = _pending.value?.copy(noteId = noteId)
    }

    /** Takes the place waiting for [noteId], so that it is added only once. */
    fun take(noteId: Long): SharedPlace? {
        val current = _pending.value ?: return null
        if (current.noteId != noteId) return null
        return if (_pending.compareAndSet(current, null)) current.place else null
    }

    fun discard() {
        _pending.value = null
    }

    private companion object {
        const val KEY_NOTE = "expected_note"
        const val KEY_AT = "expected_at"
        /** After this, a place shared to NoteNest is no longer taken for the note that asked for one. */
        const val MAX_WAIT_MS = 30 * 60 * 1000L
    }
}
