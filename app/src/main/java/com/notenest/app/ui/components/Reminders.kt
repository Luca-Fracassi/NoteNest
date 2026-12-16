package com.notenest.app.ui.components

import androidx.compose.material.icons.outlined.PushPin
import androidx.compose.material.icons.filled.PushPin
import android.Manifest
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.provider.Settings
import android.text.format.DateFormat
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.outlined.Alarm
import androidx.compose.material.icons.outlined.CalendarToday
import androidx.compose.material.icons.outlined.Delete
import androidx.compose.material.icons.outlined.Repeat
import androidx.compose.material.icons.outlined.Schedule
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.DatePicker
import androidx.compose.material3.DatePickerDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ListItem
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
import androidx.compose.material3.SelectableDates
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TimePicker
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.rememberDatePickerState
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.material3.rememberTimePickerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import com.notenest.app.NoteNestApp
import com.notenest.app.R
import com.notenest.app.data.ReminderEntity
import com.notenest.app.model.Recurrence
import com.notenest.app.model.RecurrenceCalc
import com.notenest.app.model.RepeatEnd
import com.notenest.app.model.RepeatType
import com.notenest.app.model.bit
import java.time.DayOfWeek
import java.time.Instant
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime
import java.time.ZoneId
import java.time.ZoneOffset
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle
import java.time.format.TextStyle
import java.time.temporal.WeekFields
import java.util.Locale

// --- Texts ----------------------------------------------------------------------------

private fun LocalDateTime.atSystemZone(): Long = atZone(ZoneId.systemDefault()).toInstant().toEpochMilli()
private fun Long.toLocalDateTime(): LocalDateTime = Instant.ofEpochMilli(this).atZone(ZoneId.systemDefault()).toLocalDateTime()

@Composable
private fun locale(): Locale = LocalConfiguration.current.locales[0]

/** "Mon 14 Dec 2026, 15:00" in the app language. */
@Composable
fun rememberWhenFormatter(): (LocalDateTime) -> String {
    val locale = locale()
    return remember(locale) {
        val weekday = DateTimeFormatter.ofPattern("EEE", locale)
        val dateTime = DateTimeFormatter.ofLocalizedDateTime(FormatStyle.MEDIUM, FormatStyle.SHORT).withLocale(locale)
        val fn: (LocalDateTime) -> String = { "${weekday.format(it)} ${dateTime.format(it)}" }
        fn
    }
}

/** Week days in the order of the locale (Monday first in Italy, Sunday first in the US). */
@Composable
private fun orderedWeekDays(): List<DayOfWeek> {
    val first = WeekFields.of(locale()).firstDayOfWeek
    return List(7) { first.plus(it.toLong()) }
}

/** Short description of how a reminder repeats, e.g. "Every week: Mon, Thu · 3 times"; null if it doesn't. */
@Composable
fun repeatSummary(reminder: ReminderEntity): String? {
    if (!reminder.isRecurring) return null
    val locale = locale()
    val n = reminder.repeatInterval
    val start = reminder.startAt.toLocalDateTime().toLocalDate()
    val days = orderedWeekDays()
    val base = when (reminder.repeatType) {
        RepeatType.DAILY -> pluralStringResource(R.plurals.repeat_daily, n, n)
        RepeatType.WEEKLY -> {
            val mask = if (reminder.weekDays != 0) reminder.weekDays else start.dayOfWeek.bit()
            pluralStringResource(R.plurals.repeat_weekly, n, n) + ": " +
                days.filter { mask and it.bit() != 0 }.joinToString(", ") { it.getDisplayName(TextStyle.SHORT, locale) }
        }
        RepeatType.MONTHLY -> pluralStringResource(R.plurals.repeat_monthly, n, n, start.dayOfMonth)
        RepeatType.YEARLY -> pluralStringResource(R.plurals.repeat_yearly, n, n)
        RepeatType.NONE -> ""
    }
    val end = when (reminder.repeatEnd) {
        RepeatEnd.NEVER -> null
        RepeatEnd.AFTER_COUNT -> pluralStringResource(R.plurals.repeat_times, reminder.endCount, reminder.endCount)
        RepeatEnd.UNTIL -> reminder.endEpochDay?.let {
            stringResource(
                R.string.repeat_until,
                DateTimeFormatter.ofLocalizedDate(FormatStyle.MEDIUM).withLocale(locale).format(LocalDate.ofEpochDay(it)),
            )
        }
    }
    return listOfNotNull(base, end).joinToString(" · ")
}

// --- List of a note's reminders -------------------------------------------------------

/**
 * The reminders of a note, with add / edit / delete. When the note has none, the editor opens right away.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun NoteRemindersDialog(
    noteId: Long,
    reminders: List<ReminderEntity>,
    onSave: (ReminderEntity) -> Unit,
    onDelete: (ReminderEntity) -> Unit,
    /** Makes a reminder the main one, shown first in the note; null = back to the next one due. */
    onSetMain: (ReminderEntity?) -> Unit,
    onDismiss: () -> Unit,
) {
    var editor by remember { mutableStateOf<EditorTarget?>(if (reminders.isEmpty()) EditorTarget(null) else null) }
    val startedEmpty = remember { reminders.isEmpty() }
    val requestNotificationPermission = rememberNotificationPermissionRequest()
    val formatWhen = rememberWhenFormatter()
    val calendarAccess = rememberCalendarAccess()

    // The list sheet is its own window: hidden while the editor (drawn in the app's window) is open.
    if (editor == null) {
        ModalBottomSheet(onDismissRequest = onDismiss, sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)) {
            Text(
                stringResource(R.string.reminders_title),
                style = MaterialTheme.typography.titleLarge,
                modifier = Modifier.padding(horizontal = 24.dp, vertical = 8.dp),
            )
            // With several reminders to come, one can be chosen to be shown first in the note.
            val canChooseMain = reminders.count { it.nextAt != null } > 1
            if (canChooseMain) {
                Text(
                    stringResource(R.string.reminder_main_hint),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(horizontal = 24.dp),
                )
            }
            if (reminders.isEmpty()) {
                Text(
                    stringResource(R.string.reminders_empty),
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(horizontal = 24.dp, vertical = 8.dp),
                )
            }
            Column(Modifier.heightIn(max = 420.dp).verticalScroll(rememberScrollState())) {
                reminders.forEach { r ->
                    val summary = repeatSummary(r)
                    val message = r.message?.takeIf { it.isNotBlank() }
                    ListItem(
                        headlineContent = {
                            Text(r.nextAt?.let { formatWhen(it.toLocalDateTime()) } ?: stringResource(R.string.reminder_done))
                        },
                        supportingContent = {
                            val lines = listOfNotNull(
                                summary,
                                message?.let { "“$it”" },
                                if (r.inCalendar) {
                                    listOfNotNull(
                                        calendarAccess.calendar(r.calendarId ?: calendarAccess.defaultId)?.name ?: stringResource(R.string.calendar_in),
                                        if (r.eventAllDay) stringResource(R.string.event_all_day) else formatDuration(r.eventMinutes),
                                    ).joinToString(" · ")
                                } else null,
                            )
                            if (lines.isNotEmpty()) Text(lines.joinToString("\n"), maxLines = 3, overflow = TextOverflow.Ellipsis)
                        },
                        leadingContent = {
                            Icon(
                                if (r.isRecurring) Icons.Outlined.Repeat else Icons.Outlined.Alarm, null,
                                tint = if (r.nextAt != null) MaterialTheme.colorScheme.tertiary else MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        },
                        trailingContent = {
                            Row {
                                if (canChooseMain && r.nextAt != null) {
                                    val main = r.pinned
                                    IconButton(onClick = { onSetMain(if (main) null else r) }) {
                                        Icon(
                                            if (main) Icons.Filled.PushPin else Icons.Outlined.PushPin,
                                            stringResource(if (main) R.string.reminder_main_unset else R.string.reminder_main_set),
                                            tint = if (main) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                                        )
                                    }
                                }
                                IconButton(onClick = { onDelete(r) }) {
                                    Icon(Icons.Outlined.Delete, stringResource(R.string.delete_reminder))
                                }
                            }
                        },
                        colors = ListItemDefaults.colors(containerColor = Color.Transparent),
                        modifier = Modifier.clickable { editor = EditorTarget(r) },
                    )
                }
            }
            TextButton(onClick = { editor = EditorTarget(null) }, modifier = Modifier.padding(horizontal = 12.dp)) {
                Icon(Icons.Filled.Add, null)
                Spacer(Modifier.width(8.dp))
                Text(stringResource(R.string.add_reminder))
            }
            Spacer(Modifier.height(24.dp))
        }
    }

    editor?.let { target ->
        val close: () -> Unit = { if (startedEmpty) onDismiss() else { editor = null } }
        ReminderEditor(
            noteId = noteId,
            initial = target.reminder,
            onDismiss = close,
            onSave = { onSave(it); requestNotificationPermission(); close() },
            onDelete = target.reminder?.let { r -> { onDelete(r); close() } },
        )
    }
}

private class EditorTarget(val reminder: ReminderEntity?)

/** Event lengths offered as chips, in minutes. */
private val DurationPresets = listOf(15, 30, 60, 120)

/** "15 min", "1 h", "1 h 30 min". */
fun formatDuration(minutes: Int): String = when {
    minutes < 60 -> "$minutes min"
    minutes % 60 == 0 -> "${minutes / 60} h"
    else -> "${minutes / 60} h ${minutes % 60} min"
}

// --- Editor -----------------------------------------------------------------------------

private enum class PickerKind { DATE, TIME, UNTIL }

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun ReminderEditor(
    noteId: Long,
    initial: ReminderEntity?,
    onDismiss: () -> Unit,
    onSave: (ReminderEntity) -> Unit,
    onDelete: (() -> Unit)?,
) {
    val context = LocalContext.current
    val locale = locale()
    val startInit = remember {
        initial?.startAt?.toLocalDateTime()
            ?: LocalDateTime.now().plusHours(1).withMinute(0).withSecond(0).withNano(0)
    }
    var date by remember { mutableStateOf(startInit.toLocalDate()) }
    var time by remember { mutableStateOf(startInit.toLocalTime().withSecond(0).withNano(0)) }
    var message by remember { mutableStateOf(initial?.message ?: "") }
    var type by remember { mutableStateOf(initial?.repeatType ?: RepeatType.NONE) }
    var intervalText by remember { mutableStateOf((initial?.repeatInterval ?: 1).toString()) }
    var weekDays by remember { mutableIntStateOf(initial?.weekDays?.takeIf { it != 0 } ?: startInit.dayOfWeek.bit()) }
    var end by remember { mutableStateOf(initial?.repeatEnd ?: RepeatEnd.NEVER) }
    var countText by remember { mutableStateOf((initial?.endCount ?: 3).toString()) }
    var until by remember { mutableStateOf(initial?.endEpochDay?.let(LocalDate::ofEpochDay) ?: startInit.toLocalDate().plusMonths(3)) }
    var picker by remember { mutableStateOf<PickerKind?>(null) }
    var inCalendar by remember { mutableStateOf(initial?.inCalendar ?: false) }
    var calendarId by remember { mutableStateOf(initial?.calendarId) }
    var eventAllDay by remember { mutableStateOf(initial?.eventAllDay ?: false) }
    var eventMinutes by remember { mutableIntStateOf(initial?.eventMinutes ?: ReminderEntity.DEFAULT_EVENT_MINUTES) }
    var customDuration by remember { mutableStateOf(initial != null && !initial.eventAllDay && initial.eventMinutes !in DurationPresets) }
    var hoursText by remember { mutableStateOf((eventMinutes / 60).toString()) }
    var minutesText by remember { mutableStateOf((eventMinutes % 60).toString()) }
    val calendarAccess = rememberCalendarAccess()
    var canExact by remember { mutableStateOf(canScheduleExactAlarms(context)) }
    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) { canExact = canScheduleExactAlarms(context) }

    val interval = intervalText.toIntOrNull()?.coerceIn(1, 999) ?: 1
    val count = countText.toIntOrNull()?.coerceIn(1, 9999) ?: 1
    val rule = Recurrence(
        type = type,
        interval = interval,
        weekDays = if (type == RepeatType.WEEKLY) weekDays else 0,
        end = if (type == RepeatType.NONE) RepeatEnd.NEVER else end,
        count = count,
        until = until,
    )
    val start = LocalDateTime.of(date, time)
    val preview = remember(rule, start) { RecurrenceCalc.upcoming(start, rule, LocalDateTime.now(), 3) }
    val canSave = preview.isNotEmpty() && (type != RepeatType.WEEKLY || weekDays != 0)
    val dateFormat = remember(locale) { DateTimeFormatter.ofLocalizedDate(FormatStyle.FULL).withLocale(locale) }
    val shortDateFormat = remember(locale) { DateTimeFormatter.ofLocalizedDate(FormatStyle.MEDIUM).withLocale(locale) }
    val timeFormat = remember(locale) { DateTimeFormatter.ofLocalizedTime(FormatStyle.SHORT).withLocale(locale) }
    val formatWhen = rememberWhenFormatter()

    fun build() = ReminderEntity(
        id = initial?.id ?: 0,
        noteId = noteId,
        startAt = start.atSystemZone(),
        message = message.trim().ifBlank { null },
        repeatType = type,
        repeatInterval = interval,
        weekDays = rule.weekDays,
        repeatEnd = rule.end,
        endCount = count,
        endEpochDay = if (rule.end == RepeatEnd.UNTIL) until.toEpochDay() else null,
        inCalendar = inCalendar,
        calendarEventId = initial?.calendarEventId,
        calendarId = if (inCalendar) calendarId ?: calendarAccess.defaultId.takeIf { it >= 0 } else initial?.calendarId,
        pinned = initial?.pinned ?: false,
        eventMinutes = eventMinutes.coerceAtLeast(1),
        eventAllDay = eventAllDay,
    )

    FullScreenPanel(onBack = onDismiss) {
        Box(Modifier.fillMaxSize()) {
            Column(Modifier.fillMaxSize()) {
                TopAppBar(
                    title = { Text(stringResource(if (initial == null) R.string.reminder_new else R.string.reminder_edit)) },
                    navigationIcon = {
                        IconButton(onClick = onDismiss) { Icon(Icons.Filled.Close, stringResource(R.string.cancel)) }
                    },
                    actions = {
                        TextButton(enabled = canSave, onClick = { onSave(build()) }) { Text(stringResource(R.string.save)) }
                    },
                )
                Column(
                    Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(horizontal = 24.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    SectionLabel(stringResource(R.string.reminder_when))
                    OutlinedButton(onClick = { picker = PickerKind.DATE }, modifier = Modifier.fillMaxWidth()) {
                        Icon(Icons.Outlined.CalendarToday, null, Modifier.size(18.dp))
                        Spacer(Modifier.width(8.dp))
                        Text(dateFormat.format(date), modifier = Modifier.weight(1f))
                    }
                    OutlinedButton(onClick = { picker = PickerKind.TIME }, modifier = Modifier.fillMaxWidth()) {
                        Icon(Icons.Outlined.Schedule, null, Modifier.size(18.dp))
                        Spacer(Modifier.width(8.dp))
                        Text(timeFormat.format(time), modifier = Modifier.weight(1f))
                    }

                    OutlinedTextField(
                        value = message,
                        onValueChange = { message = it },
                        label = { Text(stringResource(R.string.reminder_message)) },
                        supportingText = { Text(stringResource(R.string.reminder_message_hint)) },
                        keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences),
                        minLines = 2,
                        modifier = Modifier.fillMaxWidth(),
                    )

                    // Also as an event in a calendar of the phone (e.g. the Google account's), synced by Android.
                    val chosenCalendar = calendarAccess.calendar(calendarId) ?: calendarAccess.default
                    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
                        Column(Modifier.weight(1f)) {
                            Text(stringResource(R.string.calendar_add))
                            Text(
                                chosenCalendar?.takeIf { inCalendar }?.let { "${it.name} · ${it.account}" }
                                    ?: stringResource(R.string.calendar_add_hint),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                        Switch(
                            checked = inCalendar,
                            onCheckedChange = { on ->
                                if (on) {
                                    // Which calendar: the default one is already marked, one tap confirms it.
                                    calendarAccess.pick(R.string.calendar_for_reminder, calendarId) { cal ->
                                        calendarId = cal.id
                                        inCalendar = true
                                    }
                                } else {
                                    inCalendar = false
                                }
                            },
                        )
                    }
                    if (inCalendar) {
                        TextButton(onClick = {
                            calendarAccess.pick(R.string.calendar_for_reminder, chosenCalendar?.id) { calendarId = it.id }
                        }) { Text(stringResource(R.string.calendar_change)) }
                        // Length of the calendar event.
                        Text(stringResource(R.string.event_duration), style = MaterialTheme.typography.bodyMedium)
                        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            DurationPresets.forEach { m ->
                                FilterChip(
                                    selected = !eventAllDay && !customDuration && eventMinutes == m,
                                    onClick = {
                                        eventAllDay = false
                                        customDuration = false
                                        eventMinutes = m
                                        hoursText = (m / 60).toString()
                                        minutesText = (m % 60).toString()
                                    },
                                    label = { Text(formatDuration(m)) },
                                )
                            }
                            FilterChip(
                                selected = eventAllDay,
                                onClick = { eventAllDay = true; customDuration = false },
                                label = { Text(stringResource(R.string.event_all_day)) },
                            )
                            FilterChip(
                                selected = customDuration && !eventAllDay,
                                onClick = { eventAllDay = false; customDuration = true },
                                label = { Text(stringResource(R.string.event_custom)) },
                            )
                        }
                        if (customDuration && !eventAllDay) {
                            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                NumberField(hoursText, { v ->
                                    hoursText = v
                                    eventMinutes = (v.toIntOrNull() ?: 0) * 60 + (minutesText.toIntOrNull() ?: 0)
                                })
                                Text("h")
                                NumberField(minutesText, { v ->
                                    minutesText = v
                                    eventMinutes = (hoursText.toIntOrNull() ?: 0) * 60 + (v.toIntOrNull() ?: 0)
                                })
                                Text("min")
                            }
                        }
                    }
                    if (calendarAccess.permissionDenied) {
                        Text(stringResource(R.string.calendar_permission_denied), color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall)
                    }

                    SectionLabel(stringResource(R.string.repeat_label))
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        listOf(
                            RepeatType.NONE to R.string.repeat_opt_none,
                            RepeatType.DAILY to R.string.repeat_opt_daily,
                            RepeatType.WEEKLY to R.string.repeat_opt_weekly,
                            RepeatType.MONTHLY to R.string.repeat_opt_monthly,
                            RepeatType.YEARLY to R.string.repeat_opt_yearly,
                        ).forEach { (option, label) ->
                            FilterChip(selected = type == option, onClick = { type = option }, label = { Text(stringResource(label)) })
                        }
                    }
                    if (type != RepeatType.NONE) {
                        val unit = when (type) {
                            RepeatType.DAILY -> R.plurals.unit_days
                            RepeatType.WEEKLY -> R.plurals.unit_weeks
                            RepeatType.MONTHLY -> R.plurals.unit_months
                            else -> R.plurals.unit_years
                        }
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                            Text(stringResource(R.string.repeat_every))
                            NumberField(intervalText, { intervalText = it })
                            Text(pluralStringResource(unit, interval))
                        }
                        if (type == RepeatType.WEEKLY) {
                            Text(stringResource(R.string.repeat_on_days), style = MaterialTheme.typography.bodyMedium)
                            FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                orderedWeekDays().forEach { day ->
                                    val on = weekDays and day.bit() != 0
                                    FilterChip(
                                        selected = on,
                                        onClick = { weekDays = if (on) weekDays and day.bit().inv() else weekDays or day.bit() },
                                        label = { Text(day.getDisplayName(TextStyle.SHORT, locale)) },
                                    )
                                }
                            }
                        }
                        if (type == RepeatType.MONTHLY) {
                            Text(
                                stringResource(R.string.repeat_monthly_day, date.dayOfMonth) +
                                    if (date.dayOfMonth > 28) " " + stringResource(R.string.repeat_monthly_short) else "",
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }

                        SectionLabel(stringResource(R.string.end_label))
                        RadioLine(end == RepeatEnd.NEVER, { end = RepeatEnd.NEVER }) { Text(stringResource(R.string.end_never)) }
                        RadioLine(end == RepeatEnd.AFTER_COUNT, { end = RepeatEnd.AFTER_COUNT }) {
                            Text(stringResource(R.string.end_after))
                            NumberField(countText, { countText = it; end = RepeatEnd.AFTER_COUNT })
                            Text(pluralStringResource(R.plurals.unit_times, count))
                        }
                        RadioLine(end == RepeatEnd.UNTIL, { end = RepeatEnd.UNTIL }) {
                            Text(stringResource(R.string.end_on))
                            TextButton(onClick = { end = RepeatEnd.UNTIL; picker = PickerKind.UNTIL }) { Text(shortDateFormat.format(until)) }
                        }
                    }

                    HorizontalDivider()
                    SectionLabel(stringResource(R.string.preview_label))
                    if (preview.isEmpty()) {
                        Text(stringResource(R.string.no_future), color = MaterialTheme.colorScheme.error)
                    } else {
                        preview.forEach { Text("• " + formatWhen(it), style = MaterialTheme.typography.bodyMedium) }
                    }
                    if (!canExact && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                        Text(stringResource(R.string.exact_alarm_hint), style = MaterialTheme.typography.bodySmall)
                        TextButton(onClick = { openExactAlarmSettings(context) }) { Text(stringResource(R.string.allow)) }
                    }
                    if (onDelete != null) {
                        OutlinedButton(
                            onClick = onDelete,
                            colors = ButtonDefaults.outlinedButtonColors(contentColor = MaterialTheme.colorScheme.error),
                        ) {
                            Icon(Icons.Outlined.Delete, null, Modifier.size(18.dp))
                            Spacer(Modifier.width(8.dp))
                            Text(stringResource(R.string.delete_reminder))
                        }
                    }
                    Spacer(Modifier.height(32.dp))
                }
            }
        }
    }

    when (picker) {
        PickerKind.DATE -> DateDialog(date, LocalDate.now(), onDismiss = { picker = null }) { picked ->
            // A weekly reminder that only had the old start weekday follows the new date.
            if (weekDays == date.dayOfWeek.bit()) weekDays = picked.dayOfWeek.bit()
            date = picked
            picker = null
        }
        PickerKind.UNTIL -> DateDialog(until, date, onDismiss = { picker = null }) { until = it; picker = null }
        PickerKind.TIME -> TimeDialog(time, onDismiss = { picker = null }) { time = it; picker = null }
        null -> Unit
    }
}

@Composable
private fun SectionLabel(text: String) {
    Text(text, style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.primary, modifier = Modifier.padding(top = 8.dp))
}

@Composable
private fun NumberField(value: String, onChange: (String) -> Unit) {
    OutlinedTextField(
        value = value,
        onValueChange = { v -> onChange(v.filter(Char::isDigit).take(4)) },
        singleLine = true,
        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
        modifier = Modifier.width(80.dp),
    )
}

@Composable
private fun RadioLine(selected: Boolean, onSelect: () -> Unit, content: @Composable () -> Unit) {
    Row(
        modifier = Modifier.fillMaxWidth().clickable(onClick = onSelect),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        RadioButton(selected = selected, onClick = onSelect)
        content()
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun DateDialog(initial: LocalDate, min: LocalDate, onDismiss: () -> Unit, onPick: (LocalDate) -> Unit) {
    val minUtc = remember(min) { min.atStartOfDay(ZoneOffset.UTC).toInstant().toEpochMilli() }
    val state = rememberDatePickerState(
        initialSelectedDateMillis = initial.atStartOfDay(ZoneOffset.UTC).toInstant().toEpochMilli(),
        selectableDates = object : SelectableDates {
            override fun isSelectableDate(utcTimeMillis: Long): Boolean = utcTimeMillis >= minUtc
        },
    )
    DatePickerDialog(
        onDismissRequest = onDismiss,
        confirmButton = {
            TextButton(enabled = state.selectedDateMillis != null, onClick = {
                state.selectedDateMillis?.let { onPick(Instant.ofEpochMilli(it).atZone(ZoneOffset.UTC).toLocalDate()) }
            }) { Text(stringResource(R.string.ok)) }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.cancel)) } },
    ) { DatePicker(state = state) }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun TimeDialog(initial: LocalTime, onDismiss: () -> Unit, onPick: (LocalTime) -> Unit) {
    val context = LocalContext.current
    val state = rememberTimePickerState(initial.hour, initial.minute, DateFormat.is24HourFormat(context))
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.reminder_pick_time)) },
        text = { TimePicker(state = state) },
        confirmButton = { TextButton(onClick = { onPick(LocalTime.of(state.hour, state.minute)) }) { Text(stringResource(R.string.ok)) } },
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.cancel)) } },
    )
}

// --- Permissions ------------------------------------------------------------------------

fun canScheduleExactAlarms(context: Context): Boolean =
    (context.applicationContext as NoteNestApp).container.reminders.canScheduleExact()

fun openExactAlarmSettings(context: Context) {
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
        runCatching {
            context.startActivity(
                Intent(Settings.ACTION_REQUEST_SCHEDULE_EXACT_ALARM, Uri.parse("package:${context.packageName}"))
            )
        }
    }
}

/** Returns a function that asks for the notification permission (Android 13+) if not yet granted. */
@Composable
fun rememberNotificationPermissionRequest(): () -> Unit {
    val context = LocalContext.current
    val launcher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { }
    return remember(launcher) {
        {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
                ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) !=
                PackageManager.PERMISSION_GRANTED
            ) {
                launcher.launch(Manifest.permission.POST_NOTIFICATIONS)
            }
        }
    }
}
