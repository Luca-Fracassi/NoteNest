package com.notenest.app.data

import android.content.Context
import androidx.appcompat.app.AppCompatDelegate
import androidx.core.os.LocaleListCompat
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

enum class ViewMode { TREE, GRID }

enum class ThemeMode { SYSTEM, LIGHT, DARK }

class SettingsStore(context: Context) {
    private val prefs = context.getSharedPreferences("settings", Context.MODE_PRIVATE)

    private val _viewMode = MutableStateFlow(
        runCatching { ViewMode.valueOf(prefs.getString(KEY_VIEW_MODE, null) ?: "") }.getOrDefault(ViewMode.TREE)
    )
    val viewMode: StateFlow<ViewMode> = _viewMode.asStateFlow()

    fun setViewMode(mode: ViewMode) {
        prefs.edit().putString(KEY_VIEW_MODE, mode.name).apply()
        _viewMode.value = mode
    }

    private val _themeMode = MutableStateFlow(
        runCatching { ThemeMode.valueOf(prefs.getString(KEY_THEME, null) ?: "") }.getOrDefault(ThemeMode.SYSTEM)
    )
    val themeMode: StateFlow<ThemeMode> = _themeMode.asStateFlow()

    fun setThemeMode(mode: ThemeMode) {
        prefs.edit().putString(KEY_THEME, mode.name).apply()
        _themeMode.value = mode
        applyThemeMode()
    }

    /** AppCompat switches the activities to night resources, so isSystemInDarkTheme() follows the choice. */
    fun applyThemeMode() {
        AppCompatDelegate.setDefaultNightMode(
            when (_themeMode.value) {
                ThemeMode.SYSTEM -> AppCompatDelegate.MODE_NIGHT_FOLLOW_SYSTEM
                ThemeMode.LIGHT -> AppCompatDelegate.MODE_NIGHT_NO
                ThemeMode.DARK -> AppCompatDelegate.MODE_NIGHT_YES
            }
        )
    }

    /** Whether the bar for inserting blocks is shown while editing a note. */
    private val _blockBarVisible = MutableStateFlow(prefs.getBoolean(KEY_BLOCK_BAR, true))
    val blockBarVisible: StateFlow<Boolean> = _blockBarVisible.asStateFlow()

    fun setBlockBarVisible(visible: Boolean) {
        prefs.edit().putBoolean(KEY_BLOCK_BAR, visible).apply()
        _blockBarVisible.value = visible
    }

    /** Device calendar where reminders are added as events (-1 = none chosen yet). */
    private val _calendarId = MutableStateFlow(prefs.getLong(KEY_CALENDAR, -1L))
    val calendarId: StateFlow<Long> = _calendarId.asStateFlow()

    fun setCalendarId(id: Long) {
        prefs.edit().putLong(KEY_CALENDAR, id).apply()
        _calendarId.value = id
    }

    /** Language tag chosen in the app ("en", "it"), or null to follow the system. */
    val language: String?
        get() = AppCompatDelegate.getApplicationLocales().let { if (it.isEmpty) null else it[0]?.language }

    fun setLanguage(tag: String?) {
        AppCompatDelegate.setApplicationLocales(
            if (tag == null) LocaleListCompat.getEmptyLocaleList() else LocaleListCompat.forLanguageTags(tag)
        )
    }

    private companion object {
        const val KEY_VIEW_MODE = "view_mode"
        const val KEY_THEME = "theme"
        const val KEY_BLOCK_BAR = "block_bar"
        const val KEY_CALENDAR = "calendar_id"
    }
}
