package com.notenest.app.data

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Transaction
import androidx.room.Update
import kotlinx.coroutines.flow.Flow

@Dao
interface FolderDao {
    @Query("SELECT * FROM folders ORDER BY name COLLATE NOCASE")
    fun observeAll(): Flow<List<FolderEntity>>

    @Query("SELECT * FROM folders")
    suspend fun getAll(): List<FolderEntity>

    @Insert
    suspend fun insert(folder: FolderEntity): Long

    @Query("UPDATE folders SET name = :name WHERE id = :id")
    suspend fun rename(id: Long, name: String)

    @Query("UPDATE folders SET parentId = :parentId WHERE id = :id")
    suspend fun move(id: Long, parentId: Long?)

    /** Sub-folders and notes are removed by the ON DELETE CASCADE foreign keys. */
    @Query("DELETE FROM folders WHERE id = :id")
    suspend fun delete(id: Long)
}

@Dao
interface NoteDao {
    @Transaction
    @Query("SELECT * FROM notes ORDER BY title COLLATE NOCASE")
    fun observeAllWithTags(): Flow<List<NoteWithTags>>

    @Transaction
    @Query("SELECT * FROM notes WHERE id = :id")
    fun observeWithTags(id: Long): Flow<NoteWithTags?>

    @Query("SELECT * FROM notes WHERE id = :id")
    suspend fun get(id: Long): NoteEntity?

    @Query("SELECT * FROM notes WHERE folderId IN (:folderIds)")
    suspend fun getInFolders(folderIds: List<Long>): List<NoteEntity>

    @Query("SELECT content FROM notes")
    suspend fun getAllContents(): List<String>

    @Insert
    suspend fun insert(note: NoteEntity): Long

    @Update
    suspend fun update(note: NoteEntity)

    @Query("UPDATE notes SET title = :title, updatedAt = :now WHERE id = :id")
    suspend fun rename(id: Long, title: String, now: Long)

    @Query("UPDATE notes SET folderId = :folderId WHERE id = :id")
    suspend fun move(id: Long, folderId: Long?)

    @Query("DELETE FROM notes WHERE id = :id")
    suspend fun delete(id: Long)

    @Query("DELETE FROM note_tags WHERE noteId = :noteId")
    suspend fun clearTags(noteId: Long)

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insertTagRefs(refs: List<NoteTagCrossRef>)

    @Query("SELECT COUNT(*) FROM note_tags WHERE noteId = :noteId")
    suspend fun tagCount(noteId: Long): Int
}

@Dao
interface ReminderDao {
    @Query("SELECT * FROM reminders WHERE noteId = :noteId ORDER BY startAt")
    fun observeForNote(noteId: Long): Flow<List<ReminderEntity>>

    @Query("SELECT * FROM reminders WHERE id = :id")
    suspend fun get(id: Long): ReminderEntity?

    @Query("SELECT * FROM reminders WHERE noteId IN (:noteIds)")
    suspend fun getForNotes(noteIds: List<Long>): List<ReminderEntity>

    @Query("SELECT COUNT(*) FROM reminders WHERE noteId = :noteId")
    suspend fun countForNote(noteId: Long): Int

    @Query("SELECT * FROM reminders WHERE inCalendar = 1")
    suspend fun getInCalendar(): List<ReminderEntity>

    @Query("SELECT * FROM reminders WHERE nextAt IS NOT NULL")
    suspend fun getPending(): List<ReminderEntity>

    @Insert
    suspend fun insert(reminder: ReminderEntity): Long

    @Update
    suspend fun update(reminder: ReminderEntity)

    @Query("UPDATE reminders SET calendarEventId = :eventId WHERE id = :id")
    suspend fun setCalendarEventId(id: Long, eventId: Long?)

    @Query("UPDATE reminders SET pinned = COALESCE(id = :id, 0) WHERE noteId = :noteId")
    suspend fun setPinned(noteId: Long, id: Long?)

    @Query("UPDATE reminders SET calendarId = :calendarId WHERE id = :id")
    suspend fun setCalendarId(id: Long, calendarId: Long?)

    @Query("UPDATE reminders SET nextAt = :nextAt WHERE id = :id")
    suspend fun setNextAt(id: Long, nextAt: Long?)

    @Query("DELETE FROM reminders WHERE id = :id")
    suspend fun delete(id: Long)
}

@Dao
interface NoteVersionDao {
    @Query("SELECT * FROM note_versions WHERE noteId = :noteId ORDER BY savedAt DESC, id DESC")
    fun observeForNote(noteId: Long): Flow<List<NoteVersionEntity>>

    @Query("SELECT * FROM note_versions WHERE id = :id")
    suspend fun get(id: Long): NoteVersionEntity?

    @Query("SELECT * FROM note_versions WHERE noteId = :noteId ORDER BY savedAt DESC, id DESC LIMIT 1")
    suspend fun latest(noteId: Long): NoteVersionEntity?

    @Query("SELECT content FROM note_versions WHERE noteId IN (:noteIds)")
    suspend fun contentsForNotes(noteIds: List<Long>): List<String>

    @Query("SELECT content FROM note_versions")
    suspend fun getAllContents(): List<String>

    @Insert
    suspend fun insert(version: NoteVersionEntity): Long

    /** Keeps only the [keep] most recent versions of a note. */
    @Query(
        "DELETE FROM note_versions WHERE noteId = :noteId AND id NOT IN " +
            "(SELECT id FROM note_versions WHERE noteId = :noteId ORDER BY savedAt DESC, id DESC LIMIT :keep)"
    )
    suspend fun prune(noteId: Long, keep: Int)
}

@Dao
interface TagDao {
    @Query("SELECT * FROM tags ORDER BY name COLLATE NOCASE")
    fun observeAll(): Flow<List<TagEntity>>

    @Query(
        "SELECT tags.*, (SELECT COUNT(*) FROM note_tags WHERE note_tags.tagId = tags.id) AS noteCount " +
            "FROM tags ORDER BY name COLLATE NOCASE"
    )
    fun observeWithCounts(): Flow<List<TagWithCount>>

    @Insert
    suspend fun insert(tag: TagEntity): Long

    @Update
    suspend fun update(tag: TagEntity)

    @Query("DELETE FROM tags WHERE id = :id")
    suspend fun delete(id: Long)
}
