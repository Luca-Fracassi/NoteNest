package com.notenest.app.ui.components

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.union
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier

/**
 * A full-screen panel drawn over the current screen, in the activity's own window (not a dialog window,
 * which doesn't reliably get the system bar sizes): the content keeps clear of the navigation bar and the
 * keyboard, and Back closes it. Call it after the screen's Scaffold so that it is drawn on top.
 */
@Composable
fun FullScreenPanel(onBack: () -> Unit, content: @Composable () -> Unit) {
    BackHandler(onBack = onBack)
    // Surface also stops touches from reaching the screen underneath.
    Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.surface) {
        Box(Modifier.fillMaxSize().windowInsetsPadding(WindowInsets.navigationBars.union(WindowInsets.ime))) {
            content()
        }
    }
}
