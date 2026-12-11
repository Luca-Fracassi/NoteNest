package com.notenest.app.data

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase

@Database(
    entities = [FolderEntity::class, NoteEntity::class, TagEntity::class, NoteTagCrossRef::class, ReminderEntity::class],
    version = 2,
    exportSchema = true,
)
abstract class AppDatabase : RoomDatabase() {
    abstract fun folderDao(): FolderDao
    abstract fun noteDao(): NoteDao
    abstract fun tagDao(): TagDao
    abstract fun reminderDao(): ReminderDao

    companion object {
        fun create(context: Context): AppDatabase =
            Room.databaseBuilder(context, AppDatabase::class.java, "notenest.db")
                .addMigrations(MIGRATION_1_2)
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
