package com.notenest.app.calendar

import android.Manifest
import android.content.ContentUris
import android.content.ContentValues
import android.content.Context
import android.content.pm.PackageManager
import android.provider.CalendarContract
import androidx.core.content.ContextCompat
import com.notenest.app.data.ReminderEntity
import com.notenest.app.model.toRRule
import java.time.Instant
import java.time.ZoneId
import java.time.ZoneOffset

/** An event NoteNest created, found in the device calendars; [reminderId] is null for events of versions before 0.3.3. */
data class AppEvent(val id: Long, val calendarId: Long, val reminderId: Long?)

/** A calendar available on the device (Google accounts' calendars included). */
data class DeviceCalendar(
    val id: Long,
    val name: String,
    val account: String,
    val color: Int,
    val isPrimary: Boolean,
)

/**
 * Writes reminders as events into a calendar of the device through Android's calendar provider;
 * Android then syncs them to the account (e.g. Google Calendar). The app only ever changes or
 * deletes events it created, by the id it stored.
 */
class CalendarSync(private val context: Context) {

    fun hasPermission(): Boolean = PERMISSIONS.all {
        ContextCompat.checkSelfPermission(context, it) == PackageManager.PERMISSION_GRANTED
    }

    /** Calendars the user can add events to; the primary Google calendar comes first. */
    fun calendars(): List<DeviceCalendar> {
        if (!hasPermission()) return emptyList()
        val projection = arrayOf(
            CalendarContract.Calendars._ID,
            CalendarContract.Calendars.CALENDAR_DISPLAY_NAME,
            CalendarContract.Calendars.ACCOUNT_NAME,
            CalendarContract.Calendars.CALENDAR_COLOR,
            CalendarContract.Calendars.IS_PRIMARY,
        )
        val selection = "${CalendarContract.Calendars.VISIBLE} = 1 AND " +
            "${CalendarContract.Calendars.CALENDAR_ACCESS_LEVEL} >= ${CalendarContract.Calendars.CAL_ACCESS_CONTRIBUTOR}"
        val result = mutableListOf<DeviceCalendar>()
        runCatching {
            context.contentResolver.query(CalendarContract.Calendars.CONTENT_URI, projection, selection, null, null)?.use { c ->
                while (c.moveToNext()) {
                    result += DeviceCalendar(
                        id = c.getLong(0),
                        name = c.getString(1) ?: "",
                        account = c.getString(2) ?: "",
                        color = c.getInt(3),
                        isPrimary = c.getInt(4) == 1,
                    )
                }
            }
        }
        return result.sortedWith(compareByDescending<DeviceCalendar> { it.isPrimary }.thenBy { it.account }.thenBy { it.name })
    }

    /**
     * Creates or updates the event of [reminder] in [calendarId]. Returns the event id, or null if it
     * could not be written (no permission, calendar removed...).
     */
    fun upsert(reminder: ReminderEntity, calendarId: Long, title: String, description: String): Long? {
        if (!hasPermission()) return null
        val zone = ZoneId.systemDefault()
        val start = Instant.ofEpochMilli(reminder.startAt).atZone(zone).toLocalDateTime()
        val allDay = reminder.eventAllDay
        val rrule = reminder.recurrence.toRRule(start, zone, allDay)
        // All-day events start at midnight UTC of their date, as the calendar provider requires.
        val dtStart = if (allDay) start.toLocalDate().atStartOfDay(ZoneOffset.UTC).toInstant().toEpochMilli() else reminder.startAt
        val minutes = reminder.eventMinutes.coerceIn(1, MAX_EVENT_MINUTES)
        val values = ContentValues().apply {
            put(CalendarContract.Events.CALENDAR_ID, calendarId)
            put(CalendarContract.Events.TITLE, title)
            put(CalendarContract.Events.DESCRIPTION, description)
            put(CalendarContract.Events.ALL_DAY, if (allDay) 1 else 0)
            put(CalendarContract.Events.DTSTART, dtStart)
            put(CalendarContract.Events.EVENT_TIMEZONE, if (allDay) "UTC" else zone.id)
            put(CalendarContract.Events.HAS_ALARM, 0) // NoteNest already notifies
            // Marks the event as NoteNest's, so that leftovers can be found and removed.
            put(CalendarContract.Events.CUSTOM_APP_PACKAGE, context.packageName)
            put(CalendarContract.Events.CUSTOM_APP_URI, "$URI_PREFIX${reminder.id}")
            if (rrule != null) {
                // Repeating events have a duration instead of an end time.
                put(CalendarContract.Events.RRULE, rrule)
                put(CalendarContract.Events.DURATION, if (allDay) "P1D" else "PT${minutes}M")
                putNull(CalendarContract.Events.DTEND)
            } else {
                put(CalendarContract.Events.DTEND, dtStart + if (allDay) DAY_MILLIS else minutes * 60_000L)
                putNull(CalendarContract.Events.RRULE)
                putNull(CalendarContract.Events.DURATION)
            }
        }
        return runCatching {
            val resolver = context.contentResolver
            val existing = reminder.calendarEventId
            if (existing != null) {
                if (calendarOf(existing) == calendarId) {
                    val uri = ContentUris.withAppendedId(CalendarContract.Events.CONTENT_URI, existing)
                    val changes = ContentValues(values).apply { remove(CalendarContract.Events.CALENDAR_ID) }
                    if (resolver.update(uri, changes, null, null) > 0) return@runCatching existing
                }
                // In another calendar (Android doesn't let an app move an event), gone, or not readable:
                // delete it - harmless if it no longer exists - and create it again, so there are never two.
                delete(existing)
            }
            resolver.insert(CalendarContract.Events.CONTENT_URI, values)?.let { ContentUris.parseId(it) }
        }.getOrNull()
    }

    /** The calendar an event is in, or null if it doesn't exist or can't be read. */
    fun calendarOf(eventId: Long): Long? = runCatching {
        context.contentResolver.query(
            ContentUris.withAppendedId(CalendarContract.Events.CONTENT_URI, eventId),
            arrayOf(CalendarContract.Events.CALENDAR_ID),
            null, null, null,
        )?.use { c -> if (c.moveToFirst()) c.getLong(0) else null }
    }.getOrNull()

    /**
     * Every event NoteNest created, in any calendar: those marked as NoteNest's, and those of earlier
     * versions, recognised by their description ("NoteNest" or "NoteNest – <note title>").
     */
    fun appEvents(): List<AppEvent> {
        if (!hasPermission()) return emptyList()
        val selection = "(${CalendarContract.Events.CUSTOM_APP_PACKAGE} = ?) OR " +
            "(${CalendarContract.Events.DESCRIPTION} = ?) OR (${CalendarContract.Events.DESCRIPTION} LIKE ?)"
        val args = arrayOf(context.packageName, LEGACY_DESCRIPTION, "$LEGACY_DESCRIPTION – %")
        val projection = arrayOf(
            CalendarContract.Events._ID,
            CalendarContract.Events.CALENDAR_ID,
            CalendarContract.Events.CUSTOM_APP_URI,
        )
        val result = mutableListOf<AppEvent>()
        runCatching {
            context.contentResolver.query(CalendarContract.Events.CONTENT_URI, projection, selection, args, null)?.use { c ->
                while (c.moveToNext()) {
                    val reminderId = c.getString(2)?.removePrefix(URI_PREFIX)?.toLongOrNull()
                    result += AppEvent(c.getLong(0), c.getLong(1), reminderId)
                }
            }
        }
        return result
    }

    fun delete(eventId: Long) {
        if (!hasPermission()) return
        runCatching {
            context.contentResolver.delete(ContentUris.withAppendedId(CalendarContract.Events.CONTENT_URI, eventId), null, null)
        }
    }

    companion object {
        val PERMISSIONS = arrayOf(Manifest.permission.READ_CALENDAR, Manifest.permission.WRITE_CALENDAR)
        private const val MAX_EVENT_MINUTES = 14 * 24 * 60
        private const val DAY_MILLIS = 24 * 60 * 60 * 1000L
        private const val URI_PREFIX = "notenest://reminder/"
        /** Description of the events (followed by " – note title"); also how events of versions before 0.3.3 are recognised. */
        const val LEGACY_DESCRIPTION = "NoteNest"
    }
}
