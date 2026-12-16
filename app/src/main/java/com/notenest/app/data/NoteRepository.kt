package com.notenest.app.data

import androidx.room.withTransaction
import com.notenest.app.calendar.CalendarSync
import com.notenest.app.model.Block
import com.notenest.app.model.BlockCodec
import com.notenest.app.model.RecurrenceCalc
import com.notenest.app.model.filePaths
import com.notenest.app.model.isBlank
import com.notenest.app.reminder.ReminderScheduler
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

class NoteRepository(
    private val db: AppDatabase,
    private val storage: AttachmentStorage,
    private val reminders: ReminderScheduler,
    private val calendar: CalendarSync,
    /** Id of the device calendar chosen for reminders, or -1. */
    private val calendarId: () -> Long,
) {
    private val folderDao = db.folderDao()
    private val noteDao = db.noteDao()
    private val tagDao = db.tagDao()
    private val reminderDao = db.reminderDao()
    private val versionDao = db.noteVersionDao()

    /** Calendar changes one at a time, so that two of them can't both create an event for the same reminder. */
    private val calendarLock = Mutex()

    val folders: Flow<List<FolderEntity>> = folderDao.observeAll()
    val notes: Flow<List<NoteWithTags>> = noteDao.observeAllWithTags()
    val tags: Flow<List<TagEntity>> = tagDao.observeAll()
    val tagsWithCounts: Flow<List<TagWithCount>> = tagDao.observeWithCounts()

    fun observeNote(id: Long): Flow<NoteWithTags?> = noteDao.observeWithTags(id)

    suspend fun getNote(id: Long): NoteEntity? = noteDao.get(id)

    // --- Folders -----------------------------------------------------------

    suspend fun createFolder(name: String, parentId: Long?): Long =
        folderDao.insert(FolderEntity(name = name.trim(), parentId = parentId))

    suspend fun renameFolder(id: Long, name: String) = folderDao.rename(id, name.trim())

    /** Returns false if the move would put a folder inside itself or one of its sub-folders. */
    suspend fun moveFolder(id: Long, newParentId: Long?): Boolean {
        if (newParentId != null) {
            if (newParentId == id || newParentId in descendantIds(folderDao.getAll(), id)) return false
        }
        folderDao.move(id, newParentId)
        return true
    }

    suspend fun deleteFolder(id: Long) {
        val ids = descendantIds(folderDao.getAll(), id) + id
        val notes = noteDao.getInFolders(ids.toList())
        cancelReminders(notes.map { it.id })
        deleteFiles(notes)
        folderDao.delete(id)
    }

    // --- Notes -------------------------------------------------------------

    suspend fun createNote(folderId: Long?, title: String = ""): Long =
        noteDao.insert(NoteEntity(title = title, folderId = folderId))

    suspend fun saveNote(id: Long, title: String, blocks: List<Block>) {
        val old = noteDao.get(id) ?: return
        val content = BlockCodec.encode(blocks)
        if (old.title == title && old.content == content) return
        noteDao.update(old.copy(title = title, content = content, updatedAt = System.currentTimeMillis()))
        // Files removed from the note are not deleted here: undo and older versions may still show them.
        // cleanOrphanFiles() deletes them once nothing references them.
    }

    // --- Version history ----------------------------------------------------

    fun observeVersions(noteId: Long): Flow<List<NoteVersionEntity>> = versionDao.observeForNote(noteId)

    /** Stores the note as it is now in its history (when an edit starts, and before a restore). */
    suspend fun snapshotVersion(noteId: Long) {
        val note = noteDao.get(noteId) ?: return
        if (note.title.isBlank() && BlockCodec.decode(note.content).all { it.isBlank() }) return
        val last = versionDao.latest(noteId)
        if (last != null && last.title == note.title && last.content == note.content) return
        versionDao.insert(NoteVersionEntity(noteId = noteId, title = note.title, content = note.content, savedAt = note.updatedAt))
        versionDao.prune(noteId, MAX_VERSIONS)
    }

    /** Puts an older version back; the current state is kept in the history, so this can be undone too. */
    suspend fun restoreVersion(versionId: Long) {
        val version = versionDao.get(versionId) ?: return
        val note = noteDao.get(version.noteId) ?: return
        snapshotVersion(note.id)
        noteDao.update(note.copy(title = version.title, content = version.content, updatedAt = System.currentTimeMillis()))
    }

    suspend fun renameNote(id: Long, title: String) = noteDao.rename(id, title.trim(), System.currentTimeMillis())

    suspend fun moveNote(id: Long, folderId: Long?) = noteDao.move(id, folderId)

    suspend fun deleteNote(id: Long) {
        val note = noteDao.get(id) ?: return
        cancelReminders(listOf(id))
        deleteFiles(listOf(note))
        noteDao.delete(id)
    }

    /** Deletes a note the user created and then left completely empty. */
    suspend fun deleteIfEmpty(id: Long) {
        val note = noteDao.get(id) ?: return
        val empty = note.title.isBlank() &&
            reminderDao.countForNote(id) == 0 &&
            BlockCodec.decode(note.content).all { it.isBlank() } &&
            noteDao.tagCount(id) == 0
        if (empty) deleteNote(id)
    }

    suspend fun setNoteTags(noteId: Long, tagIds: Set<Long>) = db.withTransaction {
        noteDao.clearTags(noteId)
        noteDao.insertTagRefs(tagIds.map { NoteTagCrossRef(noteId, it) })
    }

    // --- Reminders -------------------------------------------------------

    fun observeReminders(noteId: Long): Flow<List<ReminderEntity>> = reminderDao.observeForNote(noteId)

    /** Inserts or updates a reminder and schedules its next occurrence. Returns its id. */
    suspend fun saveReminder(reminder: ReminderEntity): Long {
        val next = RecurrenceCalc.next(reminder.startAt, reminder.recurrence, after = System.currentTimeMillis())
        val toSave = reminder.copy(nextAt = next)
        val id = if (reminder.id == 0L) reminderDao.insert(toSave) else reminderDao.update(toSave).let { reminder.id }
        if (next != null) reminders.schedule(id, next) else reminders.cancel(id)
        syncCalendar(toSave.copy(id = id))
        return id
    }

    /**
     * Gives every calendar reminder its own calendar: reminders from before calendars were chosen per
     * reminder get the calendar their event is in (or the default one), so that changing the default
     * later doesn't move them.
     */
    suspend fun pinReminderCalendars() = calendarLock.withLock {
        withContext(Dispatchers.IO) {
            val default = calendarId().takeIf { it >= 0 }
            for (r in reminderDao.getInCalendar()) {
                if (r.calendarId != null) continue
                val id = r.calendarEventId?.let(calendar::calendarOf) ?: default ?: continue
                reminderDao.setCalendarId(r.id, id)
            }
        }
    }

    /**
     * Deletes the NoteNest events that no reminder uses any more (leftovers of a calendar change, of a
     * reminder deleted while the calendar permission was off...). Returns how many were deleted.
     */
    suspend fun cleanUpCalendarEvents(): Int = calendarLock.withLock {
        withContext(Dispatchers.IO) {
            val used = reminderDao.getInCalendar().mapNotNull { it.calendarEventId }.toSet()
            var deleted = 0
            for (event in calendar.appEvents()) {
                if (event.id !in used) {
                    calendar.delete(event.id)
                    deleted++
                }
            }
            deleted
        }
    }

    /** Adds / updates / removes the reminder's event in the device calendar, as it asks. Returns true if it is there. */
    private suspend fun syncCalendar(reminder: ReminderEntity): Boolean = calendarLock.withLock {
        withContext(Dispatchers.IO) { syncCalendarNow(reminder) }
    }

    private suspend fun syncCalendarNow(reminder: ReminderEntity): Boolean {
        val eventId = reminder.calendarEventId
        if (!reminder.inCalendar) {
            if (eventId != null) {
                calendar.delete(eventId)
                reminderDao.setCalendarEventId(reminder.id, null)
            }
            return false
        }
        // The reminder's own calendar if it's still there (an account may have been removed), else the default.
        val calendarId = reminder.calendarId?.takeIf { id -> calendar.calendars().any { it.id == id } }
            ?: calendarId().takeIf { it >= 0 }
            ?: return false
        val noteTitle = noteDao.get(reminder.noteId)?.title?.takeIf { it.isNotBlank() }
        val title = reminder.message?.takeIf { it.isNotBlank() } ?: noteTitle ?: "NoteNest"
        val description = CalendarSync.LEGACY_DESCRIPTION + (noteTitle?.let { " – $it" } ?: "")
        val newId = calendar.upsert(reminder, calendarId, title, description)
        if (newId != null && newId != eventId) reminderDao.setCalendarEventId(reminder.id, newId)
        if (newId != null && calendarId != reminder.calendarId) reminderDao.setCalendarId(reminder.id, calendarId)
        return newId != null
    }

    /** Makes [reminderId] the note's main reminder (the others stop being it); null = none, the next one due shows. */
    suspend fun setMainReminder(noteId: Long, reminderId: Long?) = reminderDao.setPinned(noteId, reminderId)

    suspend fun deleteReminder(id: Long) {
        reminders.cancel(id)
        reminderDao.get(id)?.calendarEventId?.let { withContext(Dispatchers.IO) { calendar.delete(it) } }
        reminderDao.delete(id)
    }

    /**
     * Called when a reminder's alarm fires: schedules the following occurrence (if any)
     * and returns the reminder with its note, to build the notification.
     */
    suspend fun onReminderFired(id: Long): Pair<ReminderEntity, NoteEntity>? {
        val reminder = reminderDao.get(id) ?: return null
        val note = noteDao.get(reminder.noteId) ?: return null
        val after = maxOf(System.currentTimeMillis(), reminder.nextAt ?: 0L)
        val next = RecurrenceCalc.next(reminder.startAt, reminder.recurrence, after)
        reminderDao.setNextAt(id, next)
        if (next != null) reminders.schedule(id, next)
        return reminder to note
    }

    /** Alarms are lost on reboot: schedule all pending reminders again (missed ones fire right away). */
    suspend fun rescheduleAllReminders() {
        val now = System.currentTimeMillis()
        reminderDao.getPending().forEach { r ->
            val at = r.nextAt ?: return@forEach
            reminders.schedule(r.id, if (at > now) at else now + 5_000)
        }
    }

    private suspend fun cancelReminders(noteIds: List<Long>) {
        if (noteIds.isEmpty()) return
        reminderDao.getForNotes(noteIds).forEach { r ->
            reminders.cancel(r.id)
            r.calendarEventId?.let(calendar::delete)
        }
    }

    /** Deletes the files of notes about to be deleted, including those only their older versions use. */
    private suspend fun deleteFiles(notes: List<NoteEntity>) {
        if (notes.isEmpty()) return
        val contents = notes.map { it.content } + versionDao.contentsForNotes(notes.map { it.id })
        contents.flatMap { BlockCodec.decode(it).flatMap { b -> b.filePaths() } }.toSet().forEach(storage::delete)
    }

    // --- Tags --------------------------------------------------------------

    suspend fun createTag(name: String, color: Int): Long = tagDao.insert(TagEntity(name = name.trim(), color = color))

    suspend fun updateTag(tag: TagEntity) = tagDao.update(tag.copy(name = tag.name.trim()))

    suspend fun deleteTag(id: Long) = tagDao.delete(id)

    // --- Maintenance -------------------------------------------------------

    suspend fun cleanOrphanFiles() {
        val referenced = mutableSetOf<String>()
        for (content in noteDao.getAllContents() + versionDao.getAllContents()) {
            // If a note can't be decoded, don't risk deleting files it might reference.
            val blocks = BlockCodec.decodeOrNull(content) ?: return
            blocks.flatMapTo(referenced) { it.filePaths() }
        }
        storage.deleteUnreferenced(referenced, olderThanMillis = 24L * 60 * 60 * 1000)
    }
}

/** How many older versions of each note are kept. */
private const val MAX_VERSIONS = 30

/** Ids of all folders contained (directly or indirectly) in [rootId]. */
fun descendantIds(all: List<FolderEntity>, rootId: Long): Set<Long> {
    val byParent = all.groupBy { it.parentId }
    val result = mutableSetOf<Long>()
    val stack = ArrayDeque<Long>().apply { add(rootId) }
    while (stack.isNotEmpty()) {
        val current = stack.removeLast()
        byParent[current]?.forEach { if (result.add(it.id)) stack.add(it.id) }
    }
    return result
}
