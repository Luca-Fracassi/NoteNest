package com.notenest.app

import android.content.Context
import android.database.sqlite.SQLiteDatabase
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.notenest.app.data.AppDatabase
import com.notenest.app.data.AttachmentStorage
import com.notenest.app.data.MIGRATION_1_2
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

    @After
    fun tearDown() {
        db?.close()
        context.deleteDatabase(dbName)
    }

    /** Creates a database exactly as version 1 of the app did, from the exported schema. */
    private fun createVersion1(fill: (SQLiteDatabase) -> Unit) {
        val schema = JSONObject(File("schemas/com.notenest.app.data.AppDatabase/1.json").readText()).getJSONObject("database")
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
            sql.version = 1
        }
    }

    private fun open(): AppDatabase =
        Room.databaseBuilder(context, AppDatabase::class.java, dbName)
            .addMigrations(MIGRATION_1_2)
            .allowMainThreadQueries()
            .build()
            .also { db = it }

    private fun repository(database: AppDatabase) =
        NoteRepository(database, AttachmentStorage(context), ReminderScheduler(context))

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
}
