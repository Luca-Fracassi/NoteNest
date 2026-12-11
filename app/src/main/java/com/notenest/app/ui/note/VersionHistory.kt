package com.notenest.app.ui.note

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.union
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.outlined.History
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ListItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.notenest.app.R
import com.notenest.app.data.NoteEntity
import com.notenest.app.data.NoteVersionEntity
import com.notenest.app.model.BlockCodec
import com.notenest.app.model.FileBlock
import com.notenest.app.model.previewText
import com.notenest.app.util.rememberDateTimeFormatter
import java.io.File

/**
 * Earlier versions of a note (saved each time an edit starts). Tap one to see it and restore it;
 * restoring keeps the current text as a version too, so it can be undone.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun VersionHistoryDialog(
    current: NoteEntity,
    versions: List<NoteVersionEntity>,
    fileFor: (String) -> File,
    onFileClick: (FileBlock) -> Unit,
    onRestore: (NoteVersionEntity) -> Unit,
    onDismiss: () -> Unit,
) {
    val formatDate = rememberDateTimeFormatter()
    // A version identical to the note as it is now is not worth listing.
    val shown = versions.filterNot { it.title == current.title && it.content == current.content }
    var preview by remember { mutableStateOf<NoteVersionEntity?>(null) }

    // Edge to edge (always so on Android 15): the content keeps clear of the system bars and the keyboard itself.
    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false),
    ) {
        Surface(
            Modifier
                .fillMaxSize()
                .windowInsetsPadding(WindowInsets.navigationBars.union(WindowInsets.ime)),
            color = MaterialTheme.colorScheme.surface,
        ) {
            val selected = preview
            if (selected == null) {
                Column(Modifier.fillMaxSize()) {
                    TopAppBar(
                        title = { Text(stringResource(R.string.versions_title)) },
                        navigationIcon = {
                            IconButton(onClick = onDismiss) { Icon(Icons.Filled.Close, stringResource(R.string.back)) }
                        },
                    )
                    if (shown.isEmpty()) {
                        Column(Modifier.fillMaxSize().padding(32.dp), verticalArrangement = Arrangement.Center) {
                            Icon(Icons.Outlined.History, null, tint = MaterialTheme.colorScheme.onSurfaceVariant)
                            Spacer(Modifier.height(12.dp))
                            Text(stringResource(R.string.versions_empty), color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                    } else {
                        Text(
                            stringResource(R.string.versions_hint),
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.padding(horizontal = 16.dp, vertical = 4.dp),
                        )
                        LazyColumn {
                            items(shown, key = { it.id }) { v ->
                                val text = remember(v.content) { BlockCodec.decode(v.content).previewText() }
                                ListItem(
                                    headlineContent = { Text(formatDate(v.savedAt)) },
                                    supportingContent = {
                                        Text(
                                            listOfNotNull(v.title.ifBlank { null }, text).joinToString(" — "),
                                            maxLines = 2,
                                            overflow = TextOverflow.Ellipsis,
                                        )
                                    },
                                    leadingContent = { Icon(Icons.Outlined.History, null) },
                                    modifier = Modifier.clickable { preview = v },
                                )
                            }
                        }
                    }
                }
            } else {
                VersionPreview(
                    version = selected,
                    title = formatDate(selected.savedAt),
                    fileFor = fileFor,
                    onFileClick = onFileClick,
                    onBack = { preview = null },
                    onRestore = { onRestore(selected) },
                )
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun VersionPreview(
    version: NoteVersionEntity,
    title: String,
    fileFor: (String) -> File,
    onFileClick: (FileBlock) -> Unit,
    onBack: () -> Unit,
    onRestore: () -> Unit,
) {
    val blocks = remember(version.content) { BlockCodec.decode(version.content) }
    Column(Modifier.fillMaxSize()) {
        TopAppBar(
            title = { Text(title, maxLines = 1, overflow = TextOverflow.Ellipsis) },
            navigationIcon = {
                IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Filled.ArrowBack, stringResource(R.string.back)) }
            },
            actions = { TextButton(onClick = onRestore) { Text(stringResource(R.string.version_restore)) } },
        )
        Column(
            Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 20.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Text(
                version.title.ifBlank { stringResource(R.string.untitled) },
                style = MaterialTheme.typography.headlineMedium,
            )
            blocks.forEach { block ->
                BlockView(
                    block = block,
                    fileFor = fileFor,
                    onToggleItem = { _, _ -> }, // a past version is read-only
                    onImageClick = {},
                    onFileClick = onFileClick,
                )
            }
            Spacer(Modifier.height(48.dp))
        }
    }
}
