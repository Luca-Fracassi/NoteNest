package com.notenest.app.reminder

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import com.notenest.app.NoteNestApp
import kotlinx.coroutines.launch

/** Fires when a note's reminder is due and shows the notification. */
class ReminderReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        // Alarms set by version 1 carry only a note id: they were rescheduled as reminders after the update.
        val reminderId = intent.getLongExtra(EXTRA_REMINDER_ID, -1L)
        if (reminderId < 0) return
        val app = context.applicationContext as NoteNestApp
        val pending = goAsync()
        app.container.appScope.launch {
            try {
                app.container.repository.onReminderFired(reminderId)?.let { (reminder, note) ->
                    NotificationHelper.showReminder(context, note, reminder)
                }
            } finally {
                pending.finish()
            }
        }
    }
}

/** Alarms are lost on reboot (and may be after an update): schedule them again. */
class BootReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action !in HANDLED_ACTIONS) return
        val app = context.applicationContext as NoteNestApp
        val pending = goAsync()
        app.container.appScope.launch {
            try {
                app.container.repository.rescheduleAllReminders()
            } finally {
                pending.finish()
            }
        }
    }

    private companion object {
        val HANDLED_ACTIONS = setOf(
            Intent.ACTION_BOOT_COMPLETED,
            Intent.ACTION_MY_PACKAGE_REPLACED,
            "android.app.action.SCHEDULE_EXACT_ALARM_PERMISSION_STATE_CHANGED",
        )
    }
}
