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
        val rrule = reminder.recurrence.toRRule(start, zone)
        val values = ContentValues().apply {
            put(CalendarContract.Events.CALENDAR_ID, calendarId)
            put(CalendarContract.Events.TITLE, title)
            put(CalendarContract.Events.DESCRIPTION, description)
            put(CalendarContract.Events.DTSTART, reminder.startAt)
            put(CalendarContract.Events.EVENT_TIMEZONE, zone.id)
            put(CalendarContract.Events.HAS_ALARM, 0) // NoteNest already notifies
            if (rrule != null) {
                // Repeating events have a duration instead of an end time.
                put(CalendarContract.Events.RRULE, rrule)
                put(CalendarContract.Events.DURATION, "PT${EVENT_MINUTES}M")
                putNull(CalendarContract.Events.DTEND)
            } else {
                put(CalendarContract.Events.DTEND, reminder.startAt + EVENT_MINUTES * 60_000L)
                putNull(CalendarContract.Events.RRULE)
                putNull(CalendarContract.Events.DURATION)
            }
        }
        return runCatching {
            val resolver = context.contentResolver
            val existing = reminder.calendarEventId
            if (existing != null) {
                when (calendarOf(existing)) {
                    calendarId -> {
                        val uri = ContentUris.withAppendedId(CalendarContract.Events.CONTENT_URI, existing)
                        if (resolver.update(uri, values, null, null) > 0) return@runCatching existing
                    }
                    // Android doesn't let an app move an event to another calendar: delete it there and create it again.
                    null -> Unit // deleted from the calendar meanwhile: create it again
                    else -> delete(existing)
                }
            }
            resolver.insert(CalendarContract.Events.CONTENT_URI, values)?.let { ContentUris.parseId(it) }
        }.getOrNull()
    }

    /** The calendar an event is in, or null if it no longer exists (or is being deleted). */
    fun calendarOf(eventId: Long): Long? = runCatching {
        context.contentResolver.query(
            ContentUris.withAppendedId(CalendarContract.Events.CONTENT_URI, eventId),
            arrayOf(CalendarContract.Events.CALENDAR_ID, CalendarContract.Events.DELETED),
            null, null, null,
        )?.use { c -> if (c.moveToFirst() && c.getInt(1) == 0) c.getLong(0) else null }
    }.getOrNull()

    fun delete(eventId: Long) {
        if (!hasPermission()) return
        runCatching {
            context.contentResolver.delete(ContentUris.withAppendedId(CalendarContract.Events.CONTENT_URI, eventId), null, null)
        }
    }

    companion object {
        val PERMISSIONS = arrayOf(Manifest.permission.READ_CALENDAR, Manifest.permission.WRITE_CALENDAR)
        private const val EVENT_MINUTES = 30
    }
}
