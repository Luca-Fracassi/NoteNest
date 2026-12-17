package com.notenest.app.ui.settings

import androidx.compose.material.icons.automirrored.outlined.OpenInNew
import android.os.Build
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.outlined.Alarm
import androidx.compose.material.icons.outlined.CalendarMonth
import androidx.compose.material.icons.outlined.Info
import androidx.compose.material.icons.automirrored.outlined.Label
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ListItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.notenest.app.BuildConfig
import com.notenest.app.NoteNestApp
import com.notenest.app.R
import com.notenest.app.data.ThemeMode
import com.notenest.app.data.ViewMode
import com.notenest.app.ui.components.OptionRow
import com.notenest.app.ui.components.rememberCalendarAccess
import com.notenest.app.ui.components.canScheduleExactAlarms
import com.notenest.app.ui.components.openExactAlarmSettings

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SettingsScreen(onBack: () -> Unit, onOpenTags: () -> Unit) {
    val context = LocalContext.current
    val settings = remember { (context.applicationContext as NoteNestApp).container.settings }
    val viewMode by settings.viewMode.collectAsStateWithLifecycle()
    val themeMode by settings.themeMode.collectAsStateWithLifecycle()
    var language by remember { mutableStateOf(settings.language) }
    var canExact by remember { mutableStateOf(canScheduleExactAlarms(context)) }
    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) { canExact = canScheduleExactAlarms(context) }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(stringResource(R.string.settings)) },
                navigationIcon = {
                    IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Filled.ArrowBack, stringResource(R.string.back)) }
                },
            )
        },
    ) { padding ->
        Column(Modifier.padding(padding).fillMaxSize().verticalScroll(rememberScrollState())) {
            SectionTitle(stringResource(R.string.settings_language))
            listOf(
                null to stringResource(R.string.language_system),
                "en" to stringResource(R.string.language_en),
                "it" to stringResource(R.string.language_it),
            ).forEach { (tag, label) ->
                OptionRow(label, selected = language == tag) {
                    language = tag
                    settings.setLanguage(tag) // the activity is recreated with the new language
                }
            }

            HorizontalDivider(Modifier.padding(vertical = 8.dp))
            SectionTitle(stringResource(R.string.settings_theme))
            listOf(
                ThemeMode.SYSTEM to stringResource(R.string.theme_system),
                ThemeMode.LIGHT to stringResource(R.string.theme_light),
                ThemeMode.DARK to stringResource(R.string.theme_dark),
            ).forEach { (mode, label) ->
                OptionRow(label, selected = themeMode == mode) { settings.setThemeMode(mode) }
            }

            HorizontalDivider(Modifier.padding(vertical = 8.dp))
            SectionTitle(stringResource(R.string.settings_view))
            OptionRow(stringResource(R.string.view_tree), viewMode == ViewMode.TREE) { settings.setViewMode(ViewMode.TREE) }
            OptionRow(stringResource(R.string.view_grid), viewMode == ViewMode.GRID) { settings.setViewMode(ViewMode.GRID) }

            HorizontalDivider(Modifier.padding(vertical = 8.dp))
            ListItem(
                headlineContent = { Text(stringResource(R.string.manage_tags)) },
                leadingContent = { Icon(Icons.AutoMirrored.Outlined.Label, null) },
                modifier = Modifier.clickable(onClick = onOpenTags),
            )
            // Not a setting of the app: whether Android lets it ring at the exact time ("Alarms & reminders"
            // permission), with a way to the system page where it is changed (Android 12 and later).
            val systemPage = Build.VERSION.SDK_INT >= Build.VERSION_CODES.S
            ListItem(
                headlineContent = { Text(stringResource(R.string.precise_reminders)) },
                supportingContent = {
                    Text(
                        stringResource(
                            when {
                                !systemPage -> R.string.precise_reminders_always
                                canExact -> R.string.precise_reminders_on
                                else -> R.string.precise_reminders_off
                            }
                        ),
                        color = if (canExact) MaterialTheme.colorScheme.onSurfaceVariant else MaterialTheme.colorScheme.error,
                    )
                },
                leadingContent = { Icon(Icons.Outlined.Alarm, null) },
                trailingContent = if (systemPage) {
                    { Icon(Icons.AutoMirrored.Outlined.OpenInNew, stringResource(R.string.open_system_settings)) }
                } else null,
                modifier = if (systemPage) Modifier.clickable { openExactAlarmSettings(context) } else Modifier,
            )
            val calendarAccess = rememberCalendarAccess()
            ListItem(
                headlineContent = { Text(stringResource(R.string.calendar_setting)) },
                supportingContent = {
                    Column {
                        Text(calendarAccess.default?.let { "${it.name} · ${it.account}" } ?: stringResource(R.string.calendar_not_chosen))
                        Text(
                            stringResource(R.string.calendar_default_hint),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                },
                leadingContent = { Icon(Icons.Outlined.CalendarMonth, null) },
                modifier = Modifier.clickable {
                    calendarAccess.pick(R.string.calendar_setting, calendarAccess.defaultId) { settings.setCalendarId(it.id) }
                },
            )
            ListItem(
                headlineContent = { Text(stringResource(R.string.about)) },
                supportingContent = { Text(stringResource(R.string.version, BuildConfig.VERSION_NAME)) },
                leadingContent = { Icon(Icons.Outlined.Info, null) },
            )
        }
    }
}

@Composable
private fun SectionTitle(text: String) {
    Text(
        text,
        style = MaterialTheme.typography.titleSmall,
        color = MaterialTheme.colorScheme.primary,
        modifier = Modifier.padding(start = 16.dp, end = 16.dp, top = 16.dp, bottom = 4.dp),
    )
}
