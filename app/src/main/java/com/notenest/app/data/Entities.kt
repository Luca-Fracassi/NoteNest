package com.notenest.app.data

import androidx.room.ColumnInfo
import androidx.room.Embedded
import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.Junction
import androidx.room.PrimaryKey
import androidx.room.Relation
import com.notenest.app.model.Recurrence
import com.notenest.app.model.RepeatEnd
import com.notenest.app.model.RepeatType
import java.time.LocalDate

/** A folder; [parentId] == null means the folder lives in the root ("Home"). */
@Entity(
    tableName = "folders",
    foreignKeys = [
        ForeignKey(
            entity = FolderEntity::class,
            parentColumns = ["id"],
            childColumns = ["parentId"],
            onDelete = ForeignKey.CASCADE,
        ),
    ],
    indices = [Index("parentId")],
)
data class FolderEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val name: String,
    val parentId: Long?,
    val createdAt: Long = System.currentTimeMillis(),
)

/** A note; [content] is the JSON-encoded list of blocks (see BlockCodec). */
@Entity(
    tableName = "notes",
    foreignKeys = [
        ForeignKey(
            entity = FolderEntity::class,
            parentColumns = ["id"],
            childColumns = ["folderId"],
            onDelete = ForeignKey.CASCADE,
        ),
    ],
    indices = [Index("folderId")],
)
data class NoteEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val title: String,
    val folderId: Long?,
    val content: String = "[]",
    val createdAt: Long = System.currentTimeMillis(),
    val updatedAt: Long = System.currentTimeMillis(),
    /** Single reminder of database version 1; moved to [ReminderEntity] by the migration, no longer used. */
    @ColumnInfo(name = "reminderAt") val legacyReminderAt: Long? = null,
)

/**
 * A reminder of a note. A note can have several; each one can repeat.
 * [nextAt] is the next time it fires (null once it is over).
 */
@Entity(
    tableName = "reminders",
    foreignKeys = [
        ForeignKey(
            entity = NoteEntity::class,
            parentColumns = ["id"],
            childColumns = ["noteId"],
            onDelete = ForeignKey.CASCADE,
        ),
    ],
    indices = [Index("noteId")],
)
data class ReminderEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val noteId: Long,
    /** First occurrence (epoch millis); later ones keep its time of day. */
    val startAt: Long,
    /** Text shown in the notification; null or blank = the beginning of the note. */
    val message: String? = null,
    val repeatType: RepeatType = RepeatType.NONE,
    val repeatInterval: Int = 1,
    val weekDays: Int = 0,
    val repeatEnd: RepeatEnd = RepeatEnd.NEVER,
    val endCount: Int = 1,
    /** Last day for [RepeatEnd.UNTIL], as epoch day. */
    val endEpochDay: Long? = null,
    val nextAt: Long? = null,
    /** Whether the reminder is also an event in the device calendar (e.g. Google Calendar). */
    @ColumnInfo(defaultValue = "0") val inCalendar: Boolean = false,
    /** Id of that event in the device calendar, once created. */
    val calendarEventId: Long? = null,
    /** Length of the calendar event, in minutes (ignored for all-day events). */
    @ColumnInfo(defaultValue = "30") val eventMinutes: Int = DEFAULT_EVENT_MINUTES,
    /** Whether the calendar event takes the whole day (e.g. a deadline). */
    @ColumnInfo(defaultValue = "0") val eventAllDay: Boolean = false,
    /** Device calendar of this reminder's event; null = the default calendar from the settings. */
    val calendarId: Long? = null,
    /** The note's main reminder, shown first in the note (at most one per note); none = the next one due. */
    @ColumnInfo(defaultValue = "0") val pinned: Boolean = false,
) {
    companion object {
        const val DEFAULT_EVENT_MINUTES = 30
    }

    val recurrence: Recurrence
        get() = Recurrence(
            type = repeatType,
            interval = repeatInterval,
            weekDays = weekDays,
            end = repeatEnd,
            count = endCount,
            until = endEpochDay?.let(LocalDate::ofEpochDay),
        )

    val isRecurring: Boolean get() = repeatType != RepeatType.NONE
}

/** [color] is an ARGB color int. */
@Entity(tableName = "tags")
data class TagEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val name: String,
    val color: Int,
)

@Entity(
    tableName = "note_tags",
    primaryKeys = ["noteId", "tagId"],
    foreignKeys = [
        ForeignKey(
            entity = NoteEntity::class,
            parentColumns = ["id"],
            childColumns = ["noteId"],
            onDelete = ForeignKey.CASCADE,
        ),
        ForeignKey(
            entity = TagEntity::class,
            parentColumns = ["id"],
            childColumns = ["tagId"],
            onDelete = ForeignKey.CASCADE,
        ),
    ],
    indices = [Index("tagId")],
)
data class NoteTagCrossRef(
    val noteId: Long,
    val tagId: Long,
)

/** A previous state of a note, kept so it can be restored. [savedAt] is when that state was saved. */
@Entity(
    tableName = "note_versions",
    foreignKeys = [
        ForeignKey(
            entity = NoteEntity::class,
            parentColumns = ["id"],
            childColumns = ["noteId"],
            onDelete = ForeignKey.CASCADE,
        ),
    ],
    indices = [Index("noteId")],
)
data class NoteVersionEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val noteId: Long,
    val title: String,
    val content: String,
    val savedAt: Long,
)

/** A tag with the number of notes that use it. */
data class TagWithCount(
    @Embedded val tag: TagEntity,
    val noteCount: Int,
)

data class NoteWithTags(
    @Embedded val note: NoteEntity,
    @Relation(
        parentColumn = "id",
        entityColumn = "id",
        associateBy = Junction(
            value = NoteTagCrossRef::class,
            parentColumn = "noteId",
            entityColumn = "tagId",
        ),
    )
    val tags: List<TagEntity>,
    @Relation(parentColumn = "id", entityColumn = "noteId")
    val reminders: List<ReminderEntity>,
) {
    val hasUpcomingReminder: Boolean get() = reminders.any { it.nextAt != null }
}
