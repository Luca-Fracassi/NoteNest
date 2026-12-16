package com.notenest.app.data

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase

@Database(
    entities = [
        FolderEntity::class, NoteEntity::class, TagEntity::class, NoteTagCrossRef::class,
        ReminderEntity::class, NoteVersionEntity::class,
    ],
    version = 6,
    exportSchema = true,
)
abstract class AppDatabase : RoomDatabase() {
    abstract fun folderDao(): FolderDao
    abstract fun noteDao(): NoteDao
    abstract fun tagDao(): TagDao
    abstract fun reminderDao(): ReminderDao
    abstract fun noteVersionDao(): NoteVersionDao

    companion object {
        fun create(context: Context): AppDatabase =
            Room.databaseBuilder(context, AppDatabase::class.java, "notenest.db")
                .addMigrations(MIGRATION_1_2, MIGRATION_2_3, MIGRATION_3_4, MIGRATION_4_5, MIGRATION_5_6)
                .build()
    }
}

/** Version 2: several (and repeating) reminders per note, in their own table. */
val MIGRATION_1_2 = object : Migration(1, 2) {
    override fun migrate(db: SupportSQLiteDatabase) {
        db.execSQL(
            "CREATE TABLE IF NOT EXISTS `reminders` (`id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, " +
                "`noteId` INTEGER NOT NULL, `startAt` INTEGER NOT NULL, `message` TEXT, `repeatType` TEXT NOT NULL, " +
                "`repeatInterval` INTEGER NOT NULL, `weekDays` INTEGER NOT NULL, `repeatEnd` TEXT NOT NULL, " +
                "`endCount` INTEGER NOT NULL, `endEpochDay` INTEGER, `nextAt` INTEGER, " +
                "FOREIGN KEY(`noteId`) REFERENCES `notes`(`id`) ON UPDATE NO ACTION ON DELETE CASCADE )"
        )
        db.execSQL("CREATE INDEX IF NOT EXISTS `index_reminders_noteId` ON `reminders` (`noteId`)")
        // Existing reminders become one-time reminders; those already past are kept as "over".
        db.execSQL(
            "INSERT INTO reminders (noteId, startAt, message, repeatType, repeatInterval, weekDays, repeatEnd, endCount, endEpochDay, nextAt) " +
                "SELECT id, reminderAt, NULL, 'NONE', 1, 0, 'NEVER', 1, NULL, " +
                "CASE WHEN reminderAt > ? THEN reminderAt ELSE NULL END FROM notes WHERE reminderAt IS NOT NULL",
            arrayOf<Any>(System.currentTimeMillis()),
        )
        db.execSQL("UPDATE notes SET reminderAt = NULL")
    }
}

/** Version 3: note version history, and reminders that can also be calendar events. */
val MIGRATION_2_3 = object : Migration(2, 3) {
    override fun migrate(db: SupportSQLiteDatabase) {
        db.execSQL(
            "CREATE TABLE IF NOT EXISTS `note_versions` (`id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, " +
                "`noteId` INTEGER NOT NULL, `title` TEXT NOT NULL, `content` TEXT NOT NULL, `savedAt` INTEGER NOT NULL, " +
                "FOREIGN KEY(`noteId`) REFERENCES `notes`(`id`) ON UPDATE NO ACTION ON DELETE CASCADE )"
        )
        db.execSQL("CREATE INDEX IF NOT EXISTS `index_note_versions_noteId` ON `note_versions` (`noteId`)")
        db.execSQL("ALTER TABLE `reminders` ADD COLUMN `inCalendar` INTEGER NOT NULL DEFAULT 0")
        db.execSQL("ALTER TABLE `reminders` ADD COLUMN `calendarEventId` INTEGER")
    }
}

/** Version 4: length of the calendar event of a reminder (or all day). */
val MIGRATION_3_4 = object : Migration(3, 4) {
    override fun migrate(db: SupportSQLiteDatabase) {
        db.execSQL("ALTER TABLE `reminders` ADD COLUMN `eventMinutes` INTEGER NOT NULL DEFAULT 30")
        db.execSQL("ALTER TABLE `reminders` ADD COLUMN `eventAllDay` INTEGER NOT NULL DEFAULT 0")
    }
}

/** Version 5: each reminder can have its event in its own calendar. */
val MIGRATION_4_5 = object : Migration(4, 5) {
    override fun migrate(db: SupportSQLiteDatabase) {
        db.execSQL("ALTER TABLE `reminders` ADD COLUMN `calendarId` INTEGER")
    }
}

/** Version 6: the main reminder of a note. */
val MIGRATION_5_6 = object : Migration(5, 6) {
    override fun migrate(db: SupportSQLiteDatabase) {
        db.execSQL("ALTER TABLE `reminders` ADD COLUMN `pinned` INTEGER NOT NULL DEFAULT 0")
    }
}
