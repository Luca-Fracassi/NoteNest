package com.notenest.app.ui.components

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
 * Access to the device calendars: the default calendar for reminders (chosen in the settings), the list
 * of calendars, and [pick], which asks for the permission if needed and then shows the calendar picker.
 */
class CalendarAccess(
    val defaultId: Long,
    val calendars: List<DeviceCalendar>,
    val permissionDenied: Boolean,
    /** Shows the picker titled [title] with [preselect] (or the default) marked; [onPicked] gets the choice. */
    val pick: (title: Int, preselect: Long?, onPicked: (DeviceCalendar) -> Unit) -> Unit,
) {
    fun calendar(id: Long?): DeviceCalendar? = calendars.firstOrNull { it.id == id }
    val default: DeviceCalendar? get() = calendar(defaultId)
}

private class PickRequest(val title: Int, val preselect: Long?, val onPicked: (DeviceCalendar) -> Unit)

@Composable
fun rememberCalendarAccess(): CalendarAccess {
    val context = LocalContext.current
    val container = (context.applicationContext as NoteNestApp).container
    val sync = container.calendar
    val settings = container.settings
    val scope = rememberCoroutineScope()
    val defaultId by settings.calendarId.collectAsStateWithLifecycle()
    var calendars by remember { mutableStateOf(emptyList<DeviceCalendar>()) }
    var denied by remember { mutableStateOf(false) }
    var pending by remember { mutableStateOf<PickRequest?>(null) }
    var picking by remember { mutableStateOf(false) }

    suspend fun load(): List<DeviceCalendar> {
        val list = withContext(Dispatchers.IO) { sync.calendars() }
        calendars = list
        return list
    }

    val launcher = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) { result ->
        if (result.values.all { it }) {
            denied = false
            scope.launch { load(); picking = true }
        } else {
            denied = true
            pending = null
        }
    }
    LaunchedEffect(Unit) { if (sync.hasPermission()) load() }

    val request = pending
    if (picking && request != null) {
        CalendarPickerDialog(
            title = stringResource(request.title),
            calendars = calendars,
            selectedId = request.preselect?.takeIf { id -> calendars.any { it.id == id } } ?: defaultId,
            onPick = { cal ->
                // The first calendar ever chosen also becomes the default one.
                if (calendars.none { it.id == defaultId }) settings.setCalendarId(cal.id)
                picking = false
                pending = null
                request.onPicked(cal)
            },
            onDismiss = { picking = false; pending = null },
        )
    }

    return CalendarAccess(
        defaultId = defaultId,
        calendars = calendars,
        permissionDenied = denied,
        pick = { title, preselect, onPicked ->
            pending = PickRequest(title, preselect, onPicked)
            if (sync.hasPermission()) scope.launch { load(); picking = true }
            else launcher.launch(CalendarSync.PERMISSIONS)
        },
    )
}

@Composable
fun CalendarPickerDialog(
    title: String,
    calendars: List<DeviceCalendar>,
    selectedId: Long,
    onPick: (DeviceCalendar) -> Unit,
    onDismiss: () -> Unit,
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title) },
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
