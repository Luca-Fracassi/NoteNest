package com.notenest.app

import android.content.ContentProvider
import android.content.ContentUris
import android.content.ContentValues
import android.database.Cursor
import android.database.MatrixCursor
import android.net.Uri
import android.provider.CalendarContract

/** In-memory stand-in for Android's calendar provider (events only), for tests. */
class FakeCalendarProvider : ContentProvider() {
    val events = mutableMapOf<Long, ContentValues>()
    private var nextId = 100L

    override fun onCreate() = true

    private fun idOf(uri: Uri): Long? = uri.lastPathSegment?.toLongOrNull()

    override fun query(uri: Uri, projection: Array<out String>?, selection: String?, args: Array<out String>?, sort: String?): Cursor {
        val columns = projection ?: arrayOf(CalendarContract.Events._ID)
        val cursor = MatrixCursor(columns)
        val id = idOf(uri) ?: return cursor
        val row = events[id] ?: return cursor
        cursor.addRow(columns.map { col ->
            when (col) {
                CalendarContract.Events.DELETED -> 0
                CalendarContract.Events._ID -> id
                else -> row.get(col)
            }
        }.toTypedArray())
        return cursor
    }

    override fun insert(uri: Uri, values: ContentValues?): Uri {
        val id = nextId++
        events[id] = ContentValues(values)
        return ContentUris.withAppendedId(CalendarContract.Events.CONTENT_URI, id)
    }

    override fun update(uri: Uri, values: ContentValues?, selection: String?, args: Array<out String>?): Int {
        val row = events[idOf(uri) ?: return 0] ?: return 0
        // Like the real provider for apps: an event can't be moved to another calendar.
        values?.keySet()?.filter { it != CalendarContract.Events.CALENDAR_ID }?.forEach { key -> row.put(key, values.getAsString(key)) }
        return 1
    }

    override fun delete(uri: Uri, selection: String?, args: Array<out String>?): Int {
        val id = idOf(uri) ?: return 0
        return if (events.remove(id) != null) 1 else 0
    }

    override fun getType(uri: Uri): String? = null
}
