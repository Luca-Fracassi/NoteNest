package com.notenest.app

import android.content.ContentValues
import android.content.Context
import android.database.sqlite.SQLiteDatabase
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.notenest.app.data.AppDatabase
import com.notenest.app.data.AttachmentStorage
import com.notenest.app.calendar.CalendarSync
import com.notenest.app.data.MIGRATION_1_2
import com.notenest.app.data.MIGRATION_2_3
import com.notenest.app.data.MIGRATION_3_4
import com.notenest.app.data.MIGRATION_4_5
import com.notenest.app.data.MIGRATION_5_6
import com.notenest.app.model.BlockCodec
import com.notenest.app.model.TextBlock
import com.notenest.app.data.NoteEntity
import com.notenest.app.data.NoteRepository
import com.notenest.app.data.ReminderEntity
import com.notenest.app.model.RepeatType
import com.notenest.app.model.bit
import com.notenest.app.reminder.ReminderScheduler
import kotlinx.coroutines.runBlocking
import org.json.JSONObject
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import java.io.File
import java.time.DayOfWeek
import java.time.LocalDateTime
import java.time.ZoneId

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], application = android.app.Application::class)
class DatabaseTest {
    private val context: Context = ApplicationProvider.getApplicationContext()
    private val dbName = "migration-test.db"
    private var db: AppDatabase? = null
    private var calendarId = -1L

    @After
    fun tearDown() {
        db?.close()
        context.deleteDatabase(dbName)
    }

    /** Creates a database exactly as version 1 of the app did, from the exported schema. */
    private fun createVersion1(fill: (SQLiteDatabase) -> Unit) = createVersion(1, fill)

    /** Creates a database exactly as the given version of the app did, from the exported schema. */
    private fun createVersion(version: Int, fill: (SQLiteDatabase) -> Unit) {
        val schema = JSONObject(File("schemas/com.notenest.app.data.AppDatabase/$version.json").readText()).getJSONObject("database")
        val file = context.getDatabasePath(dbName).apply { parentFile?.mkdirs() }
        SQLiteDatabase.openOrCreateDatabase(file, null).use { sql ->
            val entities = schema.getJSONArray("entities")
            for (i in 0 until entities.length()) {
                val e = entities.getJSONObject(i)
                val table = e.getString("tableName")
                sql.execSQL(e.getString("createSql").replace("\${TABLE_NAME}", table))
                val indices = e.optJSONArray("indices")
                if (indices != null) for (j in 0 until indices.length()) {
                    sql.execSQL(indices.getJSONObject(j).getString("createSql").replace("\${TABLE_NAME}", table))
                }
            }
            val setup = schema.getJSONArray("setupQueries")
            for (i in 0 until setup.length()) sql.execSQL(setup.getString(i))
            fill(sql)
            sql.version = version
        }
    }

    private fun open(): AppDatabase =
        Room.databaseBuilder(context, AppDatabase::class.java, dbName)
            .addMigrations(MIGRATION_1_2, MIGRATION_2_3, MIGRATION_3_4, MIGRATION_4_5, MIGRATION_5_6)
            .allowMainThreadQueries()
            .build()
            .also { db = it }

    private fun repository(database: AppDatabase) =
        NoteRepository(database, AttachmentStorage(context), ReminderScheduler(context), CalendarSync(context)) { calendarId }

    @Test
    fun migrationKeepsNotesTagsAndReminders() = runBlocking {
        val future = System.currentTimeMillis() + 86_400_000L
        val past = System.currentTimeMillis() - 86_400_000L
        createVersion1 { sql ->
            sql.execSQL("INSERT INTO folders (id, name, parentId, createdAt) VALUES (1, 'Lavoro', NULL, 0)")
            sql.execSQL("INSERT INTO notes (id, title, folderId, content, createdAt, updatedAt, reminderAt) VALUES (1, 'Futura', 1, '[]', 0, 0, $future)")
            sql.execSQL("INSERT INTO notes (id, title, folderId, content, createdAt, updatedAt, reminderAt) VALUES (2, 'Passata', NULL, '[]', 0, 0, $past)")
            sql.execSQL("INSERT INTO notes (id, title, folderId, content, createdAt, updatedAt, reminderAt) VALUES (3, 'Senza', NULL, '[{\"type\":\"text\",\"id\":\"a\",\"text\":\"ciao\"}]', 0, 0, NULL)")
            sql.execSQL("INSERT INTO tags (id, name, color) VALUES (1, 'Urgente', -1)")
            sql.execSQL("INSERT INTO note_tags (noteId, tagId) VALUES (1, 1)")
        }
        val database = open()
        val reminders = database.reminderDao().getForNotes(listOf(1, 2, 3)).associateBy { it.noteId }
        assertEquals(setOf(1L, 2L), reminders.keys)
        assertEquals(future, reminders.getValue(1).startAt)
        assertEquals(future, reminders.getValue(1).nextAt)
        assertNull("a past reminder is kept as finished", reminders.getValue(2).nextAt)
        assertEquals(RepeatType.NONE, reminders.getValue(1).repeatType)
        assertNull(database.noteDao().get(1)!!.legacyReminderAt)
        assertEquals("Futura", database.noteDao().get(1)!!.title)
        assertEquals(1, database.noteDao().tagCount(1))
        // Old text blocks (without formatting) still decode.
        assertEquals("ciao", (com.notenest.app.model.BlockCodec.decode(database.noteDao().get(3)!!.content).single() as com.notenest.app.model.TextBlock).text)
    }

    @Test
    fun remindersAreScheduledRepeatedAndDeletedWithTheirNote() = runBlocking {
        createVersion1 { }
        val database = open()
        val repo = repository(database)
        val noteId = repo.createNote(null, "Palestra")
        val zone = ZoneId.systemDefault()
        val start = LocalDateTime.now().plusDays(1).withHour(15).withMinute(0).withSecond(0).withNano(0)
        val id = repo.saveReminder(
            ReminderEntity(
                noteId = noteId,
                startAt = start.atZone(zone).toInstant().toEpochMilli(),
                message = "Porta l'asciugamano",
                repeatType = RepeatType.WEEKLY,
                weekDays = start.dayOfWeek.bit() or DayOfWeek.MONDAY.bit(),
            )
        )
        val saved = database.reminderDao().get(id)!!
        assertEquals(start.atZone(zone).toInstant().toEpochMilli(), saved.nextAt)
        val alarms = shadowOf(context.getSystemService(android.app.AlarmManager::class.java)).scheduledAlarms
        assertTrue("an alarm is scheduled", alarms.any { it.triggerAtTime == saved.nextAt })

        // When it fires, the next occurrence is scheduled and the custom text is available for the notification.
        val (reminder, note) = repo.onReminderFired(id)!!
        assertEquals("Porta l'asciugamano", reminder.message)
        assertEquals("Palestra", note.title)
        val next = database.reminderDao().get(id)!!.nextAt
        assertNotNull(next)
        assertTrue(next!! > saved.nextAt!!)

        // Several reminders per note; deleting the note deletes them all.
        repo.saveReminder(ReminderEntity(noteId = noteId, startAt = System.currentTimeMillis() + 3_600_000))
        assertEquals(2, database.reminderDao().countForNote(noteId))
        repo.deleteNote(noteId)
        assertEquals(0, database.reminderDao().countForNote(noteId))
    }

    @Test
    fun deletingAFolderDeletesSubfoldersNotesAndReminders() = runBlocking {
        createVersion1 { }
        val database = open()
        val repo = repository(database)
        val work = repo.createFolder("Lavoro", null)
        val projects = repo.createFolder("Progetti", work)
        val noteId = repo.createNote(projects, "Roadmap")
        repo.saveReminder(ReminderEntity(noteId = noteId, startAt = System.currentTimeMillis() + 3_600_000))
        val tag = repo.createTag("Idee", -1)
        repo.setNoteTags(noteId, setOf(tag))
        repo.deleteFolder(work)
        assertTrue(database.folderDao().getAll().isEmpty())
        assertNull(database.noteDao().get(noteId))
        assertEquals(0, database.reminderDao().countForNote(noteId))
    }

    @Test
    fun migrationFromVersion2KeepsRemindersAndAddsCalendarFields() = runBlocking {
        val future = System.currentTimeMillis() + 86_400_000L
        createVersion(2) { sql ->
            sql.execSQL("INSERT INTO notes (id, title, folderId, content, createdAt, updatedAt, reminderAt) VALUES (1, 'Palestra', NULL, '[]', 0, 0, NULL)")
            sql.execSQL(
                "INSERT INTO reminders (id, noteId, startAt, message, repeatType, repeatInterval, weekDays, repeatEnd, endCount, endEpochDay, nextAt) " +
                    "VALUES (7, 1, $future, 'Borsa', 'WEEKLY', 1, 1, 'NEVER', 1, NULL, $future)"
            )
        }
        val database = open()
        val r = database.reminderDao().get(7)!!
        assertEquals("Borsa", r.message)
        assertEquals(RepeatType.WEEKLY, r.repeatType)
        assertEquals(false, r.inCalendar)
        assertNull(r.calendarEventId)
        assertEquals(0, database.noteVersionDao().contentsForNotes(listOf(1)).size)
    }

    @Test
    fun versionHistorySavesRestoresAndKeepsTheLatest30() = runBlocking {
        createVersion1 { }
        val database = open()
        val repo = repository(database)
        val noteId = repo.createNote(null, "Lista")
        repo.saveNote(noteId, "Lista", listOf(TextBlock(text = "uno")))
        repo.snapshotVersion(noteId) // edit starts: "uno" is kept
        repo.snapshotVersion(noteId) // nothing changed: no duplicate
        repo.saveNote(noteId, "Lista", listOf(TextBlock(text = "uno due")))
        val versions = database.noteVersionDao().contentsForNotes(listOf(noteId))
        assertEquals(1, versions.size)
        assertEquals("uno", (BlockCodec.decode(versions.single()).single() as TextBlock).text)

        val versionId = database.noteVersionDao().latest(noteId)!!.id
        repo.restoreVersion(versionId)
        assertEquals("uno", (BlockCodec.decode(database.noteDao().get(noteId)!!.content).single() as TextBlock).text)
        // The text replaced by the restore ("uno due") is in the history too, so the restore can be undone.
        val texts = database.noteVersionDao().contentsForNotes(listOf(noteId))
            .map { (BlockCodec.decode(it).single() as TextBlock).text }.toSet()
        assertEquals(setOf("uno", "uno due"), texts)

        repeat(40) { i ->
            repo.saveNote(noteId, "Lista", listOf(TextBlock(text = "versione $i")))
            repo.snapshotVersion(noteId)
        }
        assertEquals(30, database.noteVersionDao().contentsForNotes(listOf(noteId)).size)

        repo.deleteNote(noteId)
        assertEquals(0, database.noteVersionDao().contentsForNotes(listOf(noteId)).size)
    }

    @Test
    fun calendarReminderWithoutPermissionIsStillSaved() = runBlocking {
        createVersion1 { }
        val database = open()
        val repo = repository(database)
        calendarId = 3L // a calendar was chosen, but the permission is not granted
        val noteId = repo.createNote(null, "Dentista")
        val id = repo.saveReminder(
            ReminderEntity(noteId = noteId, startAt = System.currentTimeMillis() + 3_600_000, inCalendar = true)
        )
        val saved = database.reminderDao().get(id)!!
        assertTrue(saved.inCalendar)
        assertNull("no event can be written without the permission", saved.calendarEventId)
        assertNotNull(saved.nextAt)
    }

    @Test
    fun eachReminderKeepsItsOwnCalendar() = runBlocking {
        shadowOf(context as android.app.Application).grantPermissions(*CalendarSync.PERMISSIONS)
        val provider = org.robolectric.Robolectric.buildContentProvider(FakeCalendarProvider::class.java)
            .create(android.provider.CalendarContract.AUTHORITY).get()
        val calendarOf = { eventId: Long -> provider.events.getValue(eventId).getAsLong(android.provider.CalendarContract.Events.CALENDAR_ID) }
        createVersion1 { }
        val database = open()
        val repo = repository(database)
        val noteId = repo.createNote(null, "Dentista")
        val start = System.currentTimeMillis() + 3_600_000

        // Without a calendar of its own, a reminder goes to the default calendar, and keeps it.
        calendarId = 1L
        val a = repo.saveReminder(ReminderEntity(noteId = noteId, startAt = start, message = "Controllo", inCalendar = true))
        assertEquals(1L, database.reminderDao().get(a)!!.calendarId)
        val firstEvent = database.reminderDao().get(a)!!.calendarEventId!!
        assertEquals(1L, calendarOf(firstEvent))
        assertEquals("Controllo", provider.events.getValue(firstEvent).getAsString(android.provider.CalendarContract.Events.TITLE))

        // Another reminder in another calendar.
        val b = repo.saveReminder(ReminderEntity(noteId = noteId, startAt = start, inCalendar = true, calendarId = 2L))
        assertEquals(2L, calendarOf(database.reminderDao().get(b)!!.calendarEventId!!))

        // Changing the default calendar doesn't move existing events.
        calendarId = 3L
        repo.saveReminder(database.reminderDao().get(a)!!.copy(message = "Controllo annuale"))
        assertEquals(firstEvent, database.reminderDao().get(a)!!.calendarEventId)
        assertEquals(1L, calendarOf(firstEvent))
        assertEquals("Controllo annuale", provider.events.getValue(firstEvent).getAsString(android.provider.CalendarContract.Events.TITLE))
        assertEquals(2, provider.events.size)

        // Choosing another calendar for one reminder moves its event there (deleted and created again).
        repo.saveReminder(database.reminderDao().get(a)!!.copy(calendarId = 2L))
        val movedEvent = database.reminderDao().get(a)!!.calendarEventId!!
        assertTrue("the old event is gone", firstEvent !in provider.events)
        assertEquals(2L, calendarOf(movedEvent))
        assertEquals(2, provider.events.size)

        // A calendar that no longer exists (account removed): the default one is used.
        repo.saveReminder(database.reminderDao().get(a)!!.copy(calendarId = 9L))
        assertEquals(3L, database.reminderDao().get(a)!!.calendarId)
        assertEquals(3L, calendarOf(database.reminderDao().get(a)!!.calendarEventId!!))
        assertEquals(2, provider.events.size)

        // Turning the option off removes the event.
        repo.saveReminder(database.reminderDao().get(a)!!.copy(inCalendar = false))
        assertEquals(1, provider.events.size)
        assertNull(database.reminderDao().get(a)!!.calendarEventId)
    }

    @Test
    fun calendarChangesNeverLeaveDuplicates() = runBlocking {
        shadowOf(context as android.app.Application).grantPermissions(*CalendarSync.PERMISSIONS)
        val provider = org.robolectric.Robolectric.buildContentProvider(FakeCalendarProvider::class.java)
            .create(android.provider.CalendarContract.AUTHORITY).get()
        val events = provider.events
        createVersion1 { }
        val database = open()
        val repo = repository(database)
        val noteId = repo.createNote(null, "Dentista")
        calendarId = 1L
        val id = repo.saveReminder(ReminderEntity(noteId = noteId, startAt = System.currentTimeMillis() + 3_600_000, inCalendar = true))
        val event = database.reminderDao().get(id)!!.calendarEventId!!
        assertEquals(packageNameOf(), events.getValue(event).getAsString(android.provider.CalendarContract.Events.CUSTOM_APP_PACKAGE))

        // Even when the provider doesn't say which calendar the event is in, changing calendar replaces it.
        provider.singleEventQueriesFail = true
        repo.saveReminder(database.reminderDao().get(id)!!.copy(calendarId = 2L))
        assertEquals("exactly one event", 1, events.size)
        assertEquals(2L, events.values.single().getAsLong(android.provider.CalendarContract.Events.CALENDAR_ID))
        provider.singleEventQueriesFail = false

        // Leftovers of earlier versions (recognised by their description) are removed; other events are not.
        val leftover = ContentValues().apply {
            put(android.provider.CalendarContract.Events.CALENDAR_ID, 1L)
            put(android.provider.CalendarContract.Events.DESCRIPTION, "NoteNest – Dentista")
        }
        val usersOwn = ContentValues().apply {
            put(android.provider.CalendarContract.Events.CALENDAR_ID, 1L)
            put(android.provider.CalendarContract.Events.DESCRIPTION, "Pranzo con Anna")
        }
        val resolver = context.contentResolver
        resolver.insert(android.provider.CalendarContract.Events.CONTENT_URI, leftover)
        resolver.insert(android.provider.CalendarContract.Events.CONTENT_URI, usersOwn)
        assertEquals(1, repo.cleanUpCalendarEvents())
        val descriptions = events.values.map { it.getAsString(android.provider.CalendarContract.Events.DESCRIPTION) }
        assertEquals(2, events.size)
        assertTrue("Pranzo con Anna" in descriptions)
        assertTrue(database.reminderDao().get(id)!!.calendarEventId in events.keys)
    }

    private fun packageNameOf() = context.packageName

    @Test
    fun migrationFromVersion3GivesRemindersADefaultEventLength() = runBlocking {
        val future = System.currentTimeMillis() + 86_400_000L
        createVersion(3) { sql ->
            sql.execSQL("INSERT INTO notes (id, title, folderId, content, createdAt, updatedAt, reminderAt) VALUES (1, 'Dentista', NULL, '[]', 0, 0, NULL)")
            sql.execSQL(
                "INSERT INTO reminders (id, noteId, startAt, message, repeatType, repeatInterval, weekDays, repeatEnd, endCount, endEpochDay, nextAt, inCalendar, calendarEventId) " +
                    "VALUES (3, 1, $future, NULL, 'NONE', 1, 0, 'NEVER', 1, NULL, $future, 1, 55)"
            )
        }
        val r = open().reminderDao().get(3)!!
        assertEquals(30, r.eventMinutes)
        assertEquals(false, r.eventAllDay)
        assertEquals(55L, r.calendarEventId)
    }

    @Test
    fun remindersFromVersion4KeepTheCalendarTheyAreIn() = runBlocking {
        val future = System.currentTimeMillis() + 86_400_000L
        createVersion(4) { sql ->
            sql.execSQL("INSERT INTO notes (id, title, folderId, content, createdAt, updatedAt, reminderAt) VALUES (1, 'Dentista', NULL, '[]', 0, 0, NULL)")
            sql.execSQL(
                "INSERT INTO reminders (id, noteId, startAt, message, repeatType, repeatInterval, weekDays, repeatEnd, endCount, endEpochDay, nextAt, inCalendar, calendarEventId, eventMinutes, eventAllDay) " +
                    "VALUES (3, 1, $future, NULL, 'NONE', 1, 0, 'NEVER', 1, NULL, $future, 1, 55, 45, 0)"
            )
            sql.execSQL(
                "INSERT INTO reminders (id, noteId, startAt, message, repeatType, repeatInterval, weekDays, repeatEnd, endCount, endEpochDay, nextAt, inCalendar, calendarEventId, eventMinutes, eventAllDay) " +
                    "VALUES (4, 1, $future, NULL, 'NONE', 1, 0, 'NEVER', 1, NULL, $future, 0, NULL, 30, 0)"
            )
        }
        val database = open()
        assertNull(database.reminderDao().get(3)!!.calendarId)
        assertEquals(45, database.reminderDao().get(3)!!.eventMinutes)
        calendarId = 2L
        repository(database).pinReminderCalendars()
        assertEquals("the calendar used until now", 2L, database.reminderDao().get(3)!!.calendarId)
        assertNull("not in the calendar", database.reminderDao().get(4)!!.calendarId)
    }

    @Test
    fun oneMainReminderPerNote() = runBlocking {
        createVersion(5) { sql ->
            sql.execSQL("INSERT INTO notes (id, title, folderId, content, createdAt, updatedAt, reminderAt) VALUES (1, 'Dentista', NULL, '[]', 0, 0, NULL)")
            sql.execSQL("INSERT INTO notes (id, title, folderId, content, createdAt, updatedAt, reminderAt) VALUES (2, 'Palestra', NULL, '[]', 0, 0, NULL)")
            for ((id, note) in listOf(1 to 1, 2 to 1, 3 to 2)) sql.execSQL(
                "INSERT INTO reminders (id, noteId, startAt, message, repeatType, repeatInterval, weekDays, repeatEnd, endCount, endEpochDay, nextAt, inCalendar, calendarEventId, eventMinutes, eventAllDay, calendarId) " +
                    "VALUES ($id, $note, 0, NULL, 'NONE', 1, 0, 'NEVER', 1, NULL, NULL, 0, NULL, 30, 0, NULL)"
            )
        }
        val database = open()
        val repo = repository(database)
        val dao = database.reminderDao()
        assertEquals("none is main after the migration", 0, dao.getForNotes(listOf(1, 2)).count { it.pinned })

        repo.setMainReminder(1, 2)
        repo.setMainReminder(2, 3)
        assertEquals(listOf(2L, 3L), dao.getForNotes(listOf(1, 2)).filter { it.pinned }.map { it.id }.sorted())
        // Choosing another one replaces it, in that note only.
        repo.setMainReminder(1, 1)
        assertEquals(listOf(1L, 3L), dao.getForNotes(listOf(1, 2)).filter { it.pinned }.map { it.id }.sorted())
        // Editing a reminder keeps it main.
        repo.saveReminder(dao.get(1)!!.copy(message = "Controllo"))
        assertTrue(dao.get(1)!!.pinned)
        repo.setMainReminder(1, null)
        assertEquals(listOf(3L), dao.getForNotes(listOf(1, 2)).filter { it.pinned }.map { it.id })
    }

    @Test
    fun calendarEventsHaveTheChosenLength() = runBlocking {
        shadowOf(context as android.app.Application).grantPermissions(*CalendarSync.PERMISSIONS)
        val provider = org.robolectric.Robolectric.buildContentProvider(FakeCalendarProvider::class.java)
            .create(android.provider.CalendarContract.AUTHORITY).get()
        createVersion1 { }
        val database = open()
        val repo = repository(database)
        calendarId = 1L
        val noteId = repo.createNote(null, "Esame")
        val start = System.currentTimeMillis() + 86_400_000L

        // A 90-minute event.
        val timed = repo.saveReminder(ReminderEntity(noteId = noteId, startAt = start, inCalendar = true, eventMinutes = 90))
        val timedEvent = provider.events.getValue(database.reminderDao().get(timed)!!.calendarEventId!!)
        assertEquals(start + 90 * 60_000L, timedEvent.getAsLong(android.provider.CalendarContract.Events.DTEND))
        assertEquals(0, timedEvent.getAsInteger(android.provider.CalendarContract.Events.ALL_DAY))

        // A deadline over the whole day: from midnight UTC of its date, one day long.
        val allDay = repo.saveReminder(ReminderEntity(noteId = noteId, startAt = start, inCalendar = true, eventAllDay = true))
        val dayEvent = provider.events.getValue(database.reminderDao().get(allDay)!!.calendarEventId!!)
        val dayStart = java.time.Instant.ofEpochMilli(start).atZone(java.time.ZoneId.systemDefault()).toLocalDate()
            .atStartOfDay(java.time.ZoneOffset.UTC).toInstant().toEpochMilli()
        assertEquals(1, dayEvent.getAsInteger(android.provider.CalendarContract.Events.ALL_DAY))
        assertEquals(dayStart, dayEvent.getAsLong(android.provider.CalendarContract.Events.DTSTART))
        assertEquals(dayStart + 86_400_000L, dayEvent.getAsLong(android.provider.CalendarContract.Events.DTEND))
        assertEquals("UTC", dayEvent.getAsString(android.provider.CalendarContract.Events.EVENT_TIMEZONE))

        // Repeating events have a duration instead of an end.
        val weekly = repo.saveReminder(
            ReminderEntity(noteId = noteId, startAt = start, inCalendar = true, eventMinutes = 45, repeatType = RepeatType.WEEKLY)
        )
        val weeklyEvent = provider.events.getValue(database.reminderDao().get(weekly)!!.calendarEventId!!)
        assertEquals("PT45M", weeklyEvent.getAsString(android.provider.CalendarContract.Events.DURATION))
        assertNull(weeklyEvent.getAsLong(android.provider.CalendarContract.Events.DTEND))
    }
}
