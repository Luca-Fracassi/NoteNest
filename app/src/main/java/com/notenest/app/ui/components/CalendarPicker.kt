package com.notenest.app.ui.components

import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.notenest.app.NoteNestApp
import com.notenest.app.R
import com.notenest.app.calendar.CalendarSync
import com.notenest.app.calendar.DeviceCalendar
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * Access to the device calendars for reminders: the chosen calendar, the list of calendars,
 * and [request], which asks for the permission (if needed) and makes sure a calendar is chosen.
 */
class CalendarAccess(
    val selected: DeviceCalendar?,
    val calendars: List<DeviceCalendar>,
    val permissionDenied: Boolean,
    val request: (onReady: () -> Unit) -> Unit,
    val choose: () -> Unit,
)

@Composable
fun rememberCalendarAccess(): CalendarAccess {
    val context = LocalContext.current
    val container = (context.applicationContext as NoteNestApp).container
    val sync = container.calendar
    val settings = container.settings
    val scope = rememberCoroutineScope()
    val calendarId by settings.calendarId.collectAsStateWithLifecycle()
    var calendars by remember { mutableStateOf(emptyList<DeviceCalendar>()) }
    var denied by remember { mutableStateOf(false) }
    var picking by remember { mutableStateOf(false) }
    var onReady by remember { mutableStateOf<(() -> Unit)?>(null) }

    suspend fun load(): List<DeviceCalendar> {
        val list = withContext(Dispatchers.IO) { sync.calendars() }
        calendars = list
        return list
    }

    fun proceed(list: List<DeviceCalendar>) {
        if (list.any { it.id == calendarId }) {
            onReady?.invoke()
            onReady = null
        } else {
            picking = true
        }
    }

    val launcher = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) { result ->
        if (result.values.all { it }) {
            denied = false
            scope.launch { proceed(load()) }
        } else {
            denied = true
            onReady = null
        }
    }
    LaunchedEffect(Unit) { if (sync.hasPermission()) load() }

    if (picking) {
        CalendarPickerDialog(
            calendars = calendars,
            selectedId = calendarId,
            onPick = { cal ->
                settings.setCalendarId(cal.id)
                // Events already created move to the chosen calendar.
                container.appScope.launch {
                    val moved = container.repository.moveCalendarEvents(recreateMissing = true)
                    container.repository.cleanUpCalendarEvents()
                    if (moved > 0) withContext(Dispatchers.Main) {
                        Toast.makeText(
                            context,
                            context.resources.getQuantityString(R.plurals.calendar_events_moved, moved, moved, cal.name),
                            Toast.LENGTH_SHORT,
                        ).show()
                    }
                }
                picking = false
                onReady?.invoke()
                onReady = null
            },
            onDismiss = { picking = false; onReady = null },
        )
    }

    return CalendarAccess(
        selected = calendars.firstOrNull { it.id == calendarId },
        calendars = calendars,
        permissionDenied = denied,
        request = { ready ->
            onReady = ready
            if (sync.hasPermission()) scope.launch { proceed(load()) } else launcher.launch(CalendarSync.PERMISSIONS)
        },
        choose = {
            if (sync.hasPermission()) scope.launch { load(); picking = true }
            else {
                onReady = null
                launcher.launch(CalendarSync.PERMISSIONS)
                picking = false
            }
        },
    )
}

@Composable
fun CalendarPickerDialog(
    calendars: List<DeviceCalendar>,
    selectedId: Long,
    onPick: (DeviceCalendar) -> Unit,
    onDismiss: () -> Unit,
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.calendar_choose)) },
        text = {
            if (calendars.isEmpty()) {
                Text(stringResource(R.string.calendar_none))
            } else {
                Column(Modifier.heightIn(max = 400.dp).verticalScroll(rememberScrollState())) {
                    calendars.forEach { cal ->
                        Row(
                            modifier = Modifier.fillMaxWidth().clickable { onPick(cal) }.padding(vertical = 4.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            RadioButton(selected = cal.id == selectedId, onClick = { onPick(cal) })
                            Box(Modifier.size(14.dp).clip(CircleShape).background(Color(cal.color)))
                            Spacer(Modifier.width(12.dp))
                            Column(Modifier.weight(1f)) {
                                Text(cal.name, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                Text(
                                    cal.account,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            }
                        }
                    }
                }
            }
        },
        confirmButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.cancel)) } },
    )
}
