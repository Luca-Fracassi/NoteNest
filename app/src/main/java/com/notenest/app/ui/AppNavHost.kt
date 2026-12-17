package com.notenest.app.ui

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.lifecycle.Lifecycle
import androidx.navigation.NavBackStackEntry
import androidx.navigation.NavController
import androidx.navigation.NavType
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.rememberNavController
import androidx.navigation.navArgument
import com.notenest.app.ui.browser.BrowserScreen
import com.notenest.app.ui.note.NoteScreen
import com.notenest.app.ui.place.PlaceTargetScreen
import com.notenest.app.ui.search.SearchScreen
import com.notenest.app.ui.settings.SettingsScreen
import com.notenest.app.ui.tags.TagsScreen

private object Routes {
    const val BROWSER = "browser"
    const val NOTE = "note/{noteId}?edit={edit}"
    const val TAGS = "tags"
    const val SETTINGS = "settings"
    const val SEARCH = "search"
    const val PLACE_TARGET = "place-target"
    fun note(id: Long, edit: Boolean = false) = "note/$id?edit=$edit"
}

@Composable
fun AppNavHost(
    noteToOpen: Long?,
    onNoteOpened: () -> Unit,
    choosePlaceNote: Boolean = false,
    onPlaceNoteChooserOpened: () -> Unit = {},
) {
    val nav = rememberNavController()

    NavHost(navController = nav, startDestination = Routes.BROWSER) {
        composable(Routes.BROWSER) {
            BrowserScreen(
                onOpenNote = { id, edit -> nav.navigate(Routes.note(id, edit)) },
                onOpenTags = { nav.navigate(Routes.TAGS) },
                onOpenSettings = { nav.navigate(Routes.SETTINGS) },
                onOpenSearch = { nav.navigate(Routes.SEARCH) },
            )
        }
        composable(Routes.SEARCH) { entry ->
            SearchScreen(
                onBack = { nav.popIfResumed(entry) },
                onOpenNote = { id -> nav.navigate(Routes.note(id)) },
            )
        }
        composable(
            Routes.NOTE,
            arguments = listOf(
                navArgument("noteId") { type = NavType.LongType },
                navArgument("edit") { type = NavType.BoolType; defaultValue = false },
            ),
        ) { entry ->
            NoteScreen(onBack = { nav.popIfResumed(entry) })
        }
        composable(Routes.PLACE_TARGET) { entry ->
            PlaceTargetScreen(
                // The chooser is replaced by the note, so Back from the note goes where the user was.
                onOpenNote = { id -> nav.navigate(Routes.note(id)) { popUpTo(Routes.PLACE_TARGET) { inclusive = true } } },
                onCancel = { nav.popIfResumed(entry) },
            )
        }
        composable(Routes.TAGS) { entry ->
            TagsScreen(onBack = { nav.popIfResumed(entry) })
        }
        composable(Routes.SETTINGS) { entry ->
            SettingsScreen(
                onBack = { nav.popIfResumed(entry) },
                onOpenTags = { nav.navigate(Routes.TAGS) },
            )
        }
    }

    // Placed after NavHost so that the graph is already set when navigating.
    LaunchedEffect(choosePlaceNote) {
        if (choosePlaceNote) {
            nav.navigate(Routes.PLACE_TARGET) { launchSingleTop = true }
            onPlaceNoteChooserOpened()
        }
    }
    LaunchedEffect(noteToOpen) {
        if (noteToOpen != null) {
            nav.navigate(Routes.note(noteToOpen)) { launchSingleTop = true }
            onNoteOpened()
        }
    }
}

/** Avoids popping twice (and leaving an empty screen) on a fast double tap. */
private fun NavController.popIfResumed(entry: NavBackStackEntry) {
    if (entry.lifecycle.currentState == Lifecycle.State.RESUMED) popBackStack()
}
