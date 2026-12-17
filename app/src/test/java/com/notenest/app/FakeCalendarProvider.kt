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

    /** Simulates a provider that doesn't answer queries for a single event. */
    var singleEventQueriesFail = false

    override fun onCreate() = true

    private fun idOf(uri: Uri): Long? = uri.lastPathSegment?.toLongOrNull()

    private fun row(id: Long, values: ContentValues, columns: Array<out String>): Array<Any?> =
        columns.map { col -> if (col == CalendarContract.Events._ID) id else values.get(col) }.toTypedArray()

    /** Calendars that accept events: id to name. */
    val calendars = mutableMapOf(1L to "Personale", 2L to "Lavoro", 3L to "Famiglia")

    override fun query(uri: Uri, projection: Array<out String>?, selection: String?, args: Array<out String>?, sort: String?): Cursor {
        val columns = projection ?: arrayOf(CalendarContract.Events._ID)
        val cursor = MatrixCursor(columns)
        if (uri.pathSegments.firstOrNull() == "calendars") {
            for ((id, name) in calendars) {
                cursor.addRow(columns.map<String, Any> { col ->
                    when (col) {
                        CalendarContract.Calendars._ID -> id
                        CalendarContract.Calendars.CALENDAR_DISPLAY_NAME -> name
                        CalendarContract.Calendars.ACCOUNT_NAME -> "test"
                        else -> 0
                    }
                }.toTypedArray())
            }
            return cursor
        }
        val id = idOf(uri)
        if (id != null) {
            if (singleEventQueriesFail) throw IllegalArgumentException("not readable")
            events[id]?.let { cursor.addRow(row(id, it, columns)) }
            return cursor
        }
        // The only collection query the app makes: its own events (by package, or by description).
        for ((eventId, v) in events) {
            val description = v.getAsString(CalendarContract.Events.DESCRIPTION) ?: ""
            val ours = v.getAsString(CalendarContract.Events.CUSTOM_APP_PACKAGE) == args?.getOrNull(0) ||
                description == args?.getOrNull(1) || description.startsWith((args?.getOrNull(1) ?: "\u0000") + " – ")
            if (ours) cursor.addRow(row(eventId, v, columns))
        }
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
