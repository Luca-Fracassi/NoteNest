package com.notenest.app.ui.browser

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.AccountTree
import androidx.compose.material.icons.filled.CreateNewFolder
import androidx.compose.material.icons.filled.GridView
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.automirrored.filled.NoteAdd
import androidx.compose.material.icons.automirrored.outlined.Label
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SmallFloatingActionButton
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.foundation.layout.Box
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.notenest.app.R
import com.notenest.app.data.FolderEntity
import com.notenest.app.data.NoteEntity
import com.notenest.app.data.ViewMode
import com.notenest.app.ui.AppViewModels
import com.notenest.app.ui.components.ConfirmDialog
import com.notenest.app.ui.components.MoveDialog
import com.notenest.app.ui.components.NoteRemindersDialog
import com.notenest.app.ui.components.TagPickerDialog
import com.notenest.app.ui.components.TextInputDialog

private sealed interface BrowserDialog {
    data class NewFolder(val parentId: Long?) : BrowserDialog
    data class RenameFolder(val folder: FolderEntity) : BrowserDialog
    data class RenameNote(val note: NoteEntity) : BrowserDialog
    data class MoveFolder(val folder: FolderEntity) : BrowserDialog
    data class MoveNote(val note: NoteEntity) : BrowserDialog
    data class DeleteFolder(val folder: FolderEntity) : BrowserDialog
    data class DeleteNote(val note: NoteEntity) : BrowserDialog
    data class Tags(val noteId: Long, val tagIds: Set<Long>) : BrowserDialog
    data class Reminder(val note: NoteEntity) : BrowserDialog
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun BrowserScreen(
    onOpenNote: (id: Long, edit: Boolean) -> Unit,
    onOpenTags: () -> Unit,
    onOpenSettings: () -> Unit,
    onOpenSearch: () -> Unit,
    vm: BrowserViewModel = viewModel(factory = AppViewModels.Factory),
) {
    val state by vm.uiState.collectAsStateWithLifecycle()
    var sheetItem by remember { mutableStateOf<BrowserItem?>(null) }
    var dialog by remember { mutableStateOf<BrowserDialog?>(null) }
    var menuOpen by remember { mutableStateOf(false) }

    BackHandler(enabled = state.currentFolder != null) { vm.goUp() }

    val onItemClick: (BrowserItem) -> Unit = { item ->
        when (item) {
            is BrowserItem.FolderItem ->
                if (state.viewMode == ViewMode.TREE) vm.toggleExpanded(item.folder.id) else vm.openFolder(item.folder.id)
            is BrowserItem.NoteItem -> onOpenNote(item.note.id, false)
        }
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = {
                    Text(
                        state.currentFolder?.name ?: stringResource(R.string.app_name),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                },
                navigationIcon = {
                    if (state.currentFolder != null) {
                        IconButton(onClick = vm::goUp) {
                            Icon(Icons.AutoMirrored.Filled.ArrowBack, stringResource(R.string.back))
                        }
                    }
                },
                actions = {
                    IconButton(onClick = onOpenSearch) {
                        Icon(Icons.Filled.Search, stringResource(R.string.search))
                    }
                    if (state.viewMode == ViewMode.TREE) {
                        IconButton(onClick = { vm.setViewMode(ViewMode.GRID) }) {
                            Icon(Icons.Filled.GridView, stringResource(R.string.view_grid))
                        }
                    } else {
                        IconButton(onClick = { vm.setViewMode(ViewMode.TREE) }) {
                            Icon(Icons.Filled.AccountTree, stringResource(R.string.view_tree))
                        }
                    }
                    Box {
                        IconButton(onClick = { menuOpen = true }) {
                            Icon(Icons.Filled.MoreVert, stringResource(R.string.more_options))
                        }
                        DropdownMenu(expanded = menuOpen, onDismissRequest = { menuOpen = false }) {
                            DropdownMenuItem(
                                text = { Text(stringResource(R.string.manage_tags)) },
                                leadingIcon = { Icon(Icons.AutoMirrored.Outlined.Label, null) },
                                onClick = { menuOpen = false; onOpenTags() },
                            )
                            DropdownMenuItem(
                                text = { Text(stringResource(R.string.settings)) },
                                leadingIcon = { Icon(Icons.Outlined.Settings, null) },
                                onClick = { menuOpen = false; onOpenSettings() },
                            )
                        }
                    }
                },
            )
        },
        floatingActionButton = {
            Column(horizontalAlignment = Alignment.End, verticalArrangement = Arrangement.spacedBy(16.dp)) {
                SmallFloatingActionButton(onClick = { dialog = BrowserDialog.NewFolder(state.currentFolder?.id) }) {
                    Icon(Icons.Filled.CreateNewFolder, stringResource(R.string.new_folder))
                }
                FloatingActionButton(onClick = { vm.createNote(state.currentFolder?.id) { onOpenNote(it, true) } }) {
                    Icon(Icons.AutoMirrored.Filled.NoteAdd, stringResource(R.string.new_note))
                }
            }
        },
    ) { padding ->
        Column(Modifier.padding(padding).fillMaxSize()) {
            if (state.breadcrumb.isNotEmpty()) {
                Breadcrumbs(state.breadcrumb, onNavigate = vm::openFolder)
            }
            when {
                !state.loaded -> Unit
                state.isEmpty -> EmptyFolder()
                state.viewMode == ViewMode.TREE ->
                    TreeView(state.treeRows, onClick = onItemClick, onLongClick = { sheetItem = it })
                else ->
                    GridView(state.gridItems, onClick = onItemClick, onLongClick = { sheetItem = it })
            }
        }
    }

    sheetItem?.let { item ->
        ItemOptionsSheet(
            item = item,
            showFolderOpen = state.viewMode == ViewMode.GRID,
            onDismiss = { sheetItem = null },
            onAction = { action ->
                sheetItem = null
                when (item) {
                    is BrowserItem.FolderItem -> {
                        val f = item.folder
                        when (action) {
                            ItemAction.OPEN -> vm.openFolder(f.id)
                            ItemAction.NEW_NOTE -> vm.createNote(f.id) { onOpenNote(it, true) }
                            ItemAction.NEW_SUBFOLDER -> dialog = BrowserDialog.NewFolder(f.id)
                            ItemAction.RENAME -> dialog = BrowserDialog.RenameFolder(f)
                            ItemAction.MOVE -> dialog = BrowserDialog.MoveFolder(f)
                            ItemAction.DELETE -> dialog = BrowserDialog.DeleteFolder(f)
                            else -> Unit
                        }
                    }
                    is BrowserItem.NoteItem -> {
                        val n = item.note
                        when (action) {
                            ItemAction.VIEW -> onOpenNote(n.id, false)
                            ItemAction.EDIT -> onOpenNote(n.id, true)
                            ItemAction.RENAME -> dialog = BrowserDialog.RenameNote(n)
                            ItemAction.MOVE -> dialog = BrowserDialog.MoveNote(n)
                            ItemAction.TAGS -> dialog = BrowserDialog.Tags(n.id, item.tags.map { it.id }.toSet())
                            ItemAction.REMINDER -> dialog = BrowserDialog.Reminder(n)
                            ItemAction.DELETE -> dialog = BrowserDialog.DeleteNote(n)
                            else -> Unit
                        }
                    }
                }
            },
        )
    }

    val close = { dialog = null }
    when (val d = dialog) {
        null -> Unit
        is BrowserDialog.NewFolder -> TextInputDialog(
            title = stringResource(if (d.parentId == null) R.string.new_folder else R.string.new_subfolder),
            label = stringResource(R.string.folder_name),
            confirmLabel = stringResource(R.string.create),
            onDismiss = close,
            onConfirm = { vm.createFolder(it, d.parentId); close() },
        )
        is BrowserDialog.RenameFolder -> TextInputDialog(
            title = stringResource(R.string.rename),
            label = stringResource(R.string.folder_name),
            initial = d.folder.name,
            onDismiss = close,
            onConfirm = { vm.renameFolder(d.folder.id, it); close() },
        )
        is BrowserDialog.RenameNote -> TextInputDialog(
            title = stringResource(R.string.rename),
            label = stringResource(R.string.note_title),
            initial = d.note.title,
            onDismiss = close,
            onConfirm = { vm.renameNote(d.note.id, it); close() },
        )
        is BrowserDialog.MoveFolder -> MoveDialog(
            folders = state.allFolders,
            movingFolderId = d.folder.id,
            currentParentId = d.folder.parentId,
            onDismiss = close,
            onMove = { vm.moveFolder(d.folder.id, it); close() },
        )
        is BrowserDialog.MoveNote -> MoveDialog(
            folders = state.allFolders,
            movingFolderId = null,
            currentParentId = d.note.folderId,
            onDismiss = close,
            onMove = { vm.moveNote(d.note.id, it); close() },
        )
        is BrowserDialog.DeleteFolder -> ConfirmDialog(
            title = stringResource(R.string.delete_folder_title),
            message = stringResource(R.string.delete_folder_message, d.folder.name),
            confirmLabel = stringResource(R.string.delete),
            onDismiss = close,
            onConfirm = { vm.deleteFolder(d.folder.id); close() },
        )
        is BrowserDialog.DeleteNote -> ConfirmDialog(
            title = stringResource(R.string.delete_note_title),
            message = stringResource(R.string.delete_note_message, noteTitle(d.note)),
            confirmLabel = stringResource(R.string.delete),
            onDismiss = close,
            onConfirm = { vm.deleteNote(d.note.id); close() },
        )
        is BrowserDialog.Tags -> TagPickerDialog(
            allTags = state.allTags,
            selected = d.tagIds,
            onDismiss = close,
            onConfirm = { vm.setNoteTags(d.noteId, it); close() },
            onCreateTag = vm::createTag,
        )
        is BrowserDialog.Reminder -> {
            val reminders by remember(d.note.id) { vm.reminders(d.note.id) }.collectAsStateWithLifecycle(initialValue = null)
            reminders?.let { list ->
                NoteRemindersDialog(
                    noteId = d.note.id,
                    reminders = list,
                    onSave = vm::saveReminder,
                    onDelete = vm::deleteReminder,
                    onSetMain = { vm.setMainReminder(d.note.id, it) },
                    onDismiss = close,
                )
            }
        }
    }
}
