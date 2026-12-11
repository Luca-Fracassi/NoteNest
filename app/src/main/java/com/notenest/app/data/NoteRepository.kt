package com.notenest.app.data

import androidx.room.withTransaction
import com.notenest.app.model.Block
import com.notenest.app.model.BlockCodec
import com.notenest.app.model.RecurrenceCalc
import com.notenest.app.model.filePaths
import com.notenest.app.model.isBlank
import com.notenest.app.reminder.ReminderScheduler
import kotlinx.coroutines.flow.Flow

class NoteRepository(
    private val db: AppDatabase,
    private val storage: AttachmentStorage,
    private val reminders: ReminderScheduler,
) {
    private val folderDao = db.folderDao()
    private val noteDao = db.noteDao()
    private val tagDao = db.tagDao()
    private val reminderDao = db.reminderDao()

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
        notes.forEach { deleteFiles(it) }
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
        // Delete files of images / attachments that were removed from the note.
        val oldPaths = BlockCodec.decode(old.content).flatMap { it.filePaths() }.toSet()
        val newPaths = blocks.flatMap { it.filePaths() }.toSet()
        (oldPaths - newPaths).forEach(storage::delete)
    }

    suspend fun renameNote(id: Long, title: String) = noteDao.rename(id, title.trim(), System.currentTimeMillis())

    suspend fun moveNote(id: Long, folderId: Long?) = noteDao.move(id, folderId)

    suspend fun deleteNote(id: Long) {
        val note = noteDao.get(id) ?: return
        cancelReminders(listOf(id))
        deleteFiles(note)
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
        return id
    }

    suspend fun deleteReminder(id: Long) {
        reminders.cancel(id)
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
        reminderDao.getForNotes(noteIds).forEach { reminders.cancel(it.id) }
    }

    private fun deleteFiles(note: NoteEntity) {
        BlockCodec.decode(note.content).flatMap { it.filePaths() }.forEach(storage::delete)
    }

    // --- Tags --------------------------------------------------------------

    suspend fun createTag(name: String, color: Int): Long = tagDao.insert(TagEntity(name = name.trim(), color = color))

    suspend fun updateTag(tag: TagEntity) = tagDao.update(tag.copy(name = tag.name.trim()))

    suspend fun deleteTag(id: Long) = tagDao.delete(id)

    // --- Maintenance -------------------------------------------------------

    suspend fun cleanOrphanFiles() {
        val referenced = mutableSetOf<String>()
        for (content in noteDao.getAllContents()) {
            // If a note can't be decoded, don't risk deleting files it might reference.
            val blocks = BlockCodec.decodeOrNull(content) ?: return
            blocks.flatMapTo(referenced) { it.filePaths() }
        }
        storage.deleteUnreferenced(referenced, olderThanMillis = 24L * 60 * 60 * 1000)
    }
}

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
