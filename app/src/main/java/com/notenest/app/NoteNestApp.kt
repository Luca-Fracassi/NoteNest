package com.notenest.app

import android.app.Application
import android.content.Context
import com.notenest.app.calendar.CalendarSync
import com.notenest.app.data.AppDatabase
import com.notenest.app.data.AttachmentStorage
import com.notenest.app.data.NoteRepository
import com.notenest.app.data.SettingsStore
import com.notenest.app.reminder.NotificationHelper
import com.notenest.app.reminder.ReminderScheduler
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch

class NoteNestApp : Application() {
    lateinit var container: AppContainer
        private set

    override fun onCreate() {
        super.onCreate()
        container = AppContainer(this)
        container.settings.applyThemeMode()
        NotificationHelper.createChannel(this)
        container.appScope.launch {
            container.repository.cleanOrphanFiles()
            // Cheap safety net: makes sure every pending reminder has its alarm (e.g. after an update).
            container.repository.rescheduleAllReminders()
            // Older calendar reminders keep the calendar they are in; leftover events are removed.
            container.repository.pinReminderCalendars()
            container.repository.cleanUpCalendarEvents()
        }
    }
}

/** Simple manual dependency container. */
class AppContainer(context: Context) {
    /** Scope that outlives screens: used for saves that must complete after a screen closes. */
    val appScope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    val storage = AttachmentStorage(context)
    val reminders = ReminderScheduler(context)
    val settings = SettingsStore(context)
    val calendar = CalendarSync(context)
    val places = com.notenest.app.place.PlaceInbox(context)
    val repository = NoteRepository(AppDatabase.create(context), storage, reminders, calendar) { settings.calendarId.value }
}
