package com.notenest.app.ui.note

import androidx.compose.material.icons.outlined.Place
import androidx.compose.material.icons.filled.PushPin
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.material.icons.filled.ExpandMore
import androidx.compose.material.icons.filled.ExpandLess
import androidx.compose.animation.animateContentSize
import android.widget.Toast
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.imePadding
import androidx.compose.material.icons.outlined.AddBox
import androidx.compose.material.icons.automirrored.filled.Redo
import androidx.compose.material.icons.automirrored.filled.Undo
import androidx.compose.material.icons.outlined.History
import androidx.compose.material3.FilledTonalIconToggleButton
import androidx.compose.material3.Surface
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.outlined.Alarm
import androidx.compose.material.icons.outlined.AttachFile
import androidx.compose.material.icons.outlined.Checklist
import androidx.compose.material.icons.outlined.Delete
import androidx.compose.material.icons.automirrored.outlined.DriveFileMove
import androidx.compose.material.icons.automirrored.outlined.FormatListBulleted
import androidx.compose.material.icons.outlined.FormatListNumbered
import androidx.compose.material.icons.outlined.Image
import androidx.compose.material.icons.automirrored.outlined.Label
import androidx.compose.material.icons.outlined.TableChart
import androidx.compose.material.icons.outlined.TextFields
import androidx.compose.material3.AssistChip
import androidx.compose.material3.AssistChipDefaults
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.notenest.app.R
import com.notenest.app.model.FileBlock
import com.notenest.app.model.isBlank
import com.notenest.app.ui.AppViewModels
import com.notenest.app.ui.components.ConfirmDialog
import com.notenest.app.ui.components.FocusOnRequest
import com.notenest.app.ui.components.MoveDialog
import com.notenest.app.ui.components.PlainTextField
import com.notenest.app.ui.components.NoteRemindersDialog
import com.notenest.app.ui.components.TagPickerDialog
import com.notenest.app.ui.components.TagRow
import com.notenest.app.ui.components.rememberWhenFormatter
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.material.icons.outlined.Repeat
import androidx.compose.material.icons.outlined.Share
import java.time.Instant
import java.time.ZoneId
import com.notenest.app.util.openWithExternalApp
import com.notenest.app.util.rememberDateTimeFormatter

private enum class NoteDialog { TAGS, REMINDER, MOVE, DELETE, VERSIONS, SHARE, PLACE }

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun NoteScreen(
    onBack: () -> Unit,
    vm: NoteViewModel = viewModel(factory = AppViewModels.Factory),
) {
    val state by vm.state.collectAsStateWithLifecycle()
    val allTags by vm.allTags.collectAsStateWithLifecycle()
    val allFolders by vm.allFolders.collectAsStateWithLifecycle()
    val context = LocalContext.current
    var dialog by remember { mutableStateOf<NoteDialog?>(null) }
    var viewerPath by remember { mutableStateOf<String?>(null) }
    var menuOpen by remember { mutableStateOf(false) }
    val blockBarVisible by vm.blockBarVisible.collectAsStateWithLifecycle()
    var linkDialogOpen by remember { mutableStateOf(false) }

    val imagePicker = rememberLauncherForActivityResult(ActivityResultContracts.PickMultipleVisualMedia(10)) { uris ->
        if (uris.isNotEmpty()) vm.addImages(uris)
    }
    val filePicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenMultipleDocuments()) { uris ->
        if (uris.isNotEmpty()) vm.addFiles(uris)
    }
    val openFile: (FileBlock) -> Unit = { openWithExternalApp(context, vm.uriFor(it.path), it.mimeType) }

    LaunchedEffect(Unit) {
        vm.importErrors.collect { Toast.makeText(context, R.string.import_error, Toast.LENGTH_SHORT).show() }
    }
    LifecycleEventEffect(Lifecycle.Event.ON_STOP) { vm.save() }
    // Leaving an empty draft goes straight back to the list (the empty note is discarded).
    val leaveEditing = { if (vm.isDraftBlank()) onBack() else vm.finishEditing() }
    BackHandler(enabled = vm.isEditing) { leaveEditing() }
    if (state is NoteState.Missing) {
        LaunchedEffect(Unit) { onBack() }
        return
    }
    val ui = (state as? NoteState.Loaded)?.ui

    Scaffold(
        topBar = {
          Column {
            TopAppBar(
                title = { if (vm.isEditing) Text(stringResource(R.string.editing)) },
                navigationIcon = {
                    IconButton(onClick = { if (vm.isEditing) leaveEditing() else onBack() }) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, stringResource(R.string.back))
                    }
                },
                actions = {
                    if (vm.isEditing) {
                        IconButton(onClick = vm::undo, enabled = vm.canUndo) {
                            Icon(Icons.AutoMirrored.Filled.Undo, stringResource(R.string.undo))
                        }
                        IconButton(onClick = vm::redo, enabled = vm.canRedo) {
                            Icon(Icons.AutoMirrored.Filled.Redo, stringResource(R.string.redo))
                        }
                        // Shows / hides the bar for inserting blocks; it stays at the top, never under the keyboard.
                        FilledTonalIconToggleButton(checked = blockBarVisible, onCheckedChange = vm::setBlockBarVisible) {
                            Icon(
                                Icons.Outlined.AddBox,
                                stringResource(if (blockBarVisible) R.string.hide_insert_bar else R.string.show_insert_bar),
                            )
                        }
                        IconButton(onClick = leaveEditing) { Icon(Icons.Filled.Check, stringResource(R.string.done)) }
                    } else if (ui != null) {
                        IconButton(onClick = { dialog = NoteDialog.SHARE }) {
                            Icon(Icons.Outlined.Share, stringResource(R.string.share))
                        }
                        IconButton(onClick = { dialog = NoteDialog.REMINDER }) {
                            Icon(Icons.Outlined.Alarm, stringResource(R.string.reminder))
                        }
                        IconButton(onClick = { dialog = NoteDialog.TAGS }) {
                            Icon(Icons.AutoMirrored.Outlined.Label, stringResource(R.string.tags))
                        }
                        IconButton(onClick = { menuOpen = true }) {
                            Icon(Icons.Filled.MoreVert, stringResource(R.string.more_options))
                        }
                        DropdownMenu(expanded = menuOpen, onDismissRequest = { menuOpen = false }) {
                            DropdownMenuItem(
                                text = { Text(stringResource(R.string.versions_title)) },
                                leadingIcon = { Icon(Icons.Outlined.History, null) },
                                onClick = { menuOpen = false; dialog = NoteDialog.VERSIONS },
                            )
                            DropdownMenuItem(
                                text = { Text(stringResource(R.string.move)) },
                                leadingIcon = { Icon(Icons.AutoMirrored.Outlined.DriveFileMove, null) },
                                onClick = { menuOpen = false; dialog = NoteDialog.MOVE },
                            )
                            DropdownMenuItem(
                                text = { Text(stringResource(R.string.delete), color = MaterialTheme.colorScheme.error) },
                                leadingIcon = { Icon(Icons.Outlined.Delete, null, tint = MaterialTheme.colorScheme.error) },
                                onClick = { menuOpen = false; dialog = NoteDialog.DELETE },
                            )
                        }
                    }
                },
            )
            val richState = if (vm.isEditing) vm.activeRichState() else null
            AnimatedVisibility(visible = vm.isEditing && blockBarVisible) {
                EditToolbar(onAdd = { type ->
                    when (type) {
                        NewBlockType.IMAGE -> imagePicker.launch(
                            PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)
                        )
                        NewBlockType.FILE -> filePicker.launch(arrayOf("*/*"))
                        NewBlockType.LOCATION -> dialog = NoteDialog.PLACE
                        else -> vm.addBlock(type)
                    }
                })
            }
            // Formatting tools for the text block being edited.
            AnimatedVisibility(visible = richState != null) {
                if (richState != null) TextFormatBar(richState, onLink = { linkDialogOpen = true }, onToList = vm::convertSelectionToList,
                    onSplit = {
                        val id = vm.activeTextBlockId
                        if (id != null && vm.canSplit(id)) vm.splitTextBlock(id)
                        else Toast.makeText(context, R.string.split_text_hint, Toast.LENGTH_SHORT).show()
                    },
                )
            }
          }
        },
        floatingActionButton = {
            if (!vm.isEditing && ui != null) {
                FloatingActionButton(onClick = vm::startEditing) { Icon(Icons.Filled.Edit, stringResource(R.string.edit)) }
            }
        },
    ) { padding ->
        Column(
            Modifier
                .padding(padding)
                .consumeWindowInsets(padding)
                .imePadding()
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp, vertical = 8.dp)
        ) {
            if (vm.isEditing) {
                NoteEditor(vm, openFile)
            } else if (ui != null) {
                NoteReader(
                    ui = ui,
                    vm = vm,
                    onTagsClick = { dialog = NoteDialog.TAGS },
                    onReminderClick = { dialog = NoteDialog.REMINDER },
                    onImageClick = { viewerPath = it },
                    onFileClick = openFile,
                )
            }
            Spacer(Modifier.height(96.dp))
        }
    }

    viewerPath?.let { path -> ImageViewerDialog(vm.fileFor(path), onDismiss = { viewerPath = null }) }
    if (linkDialogOpen) {
        val target = vm.activeRichState()
        if (target != null) LinkDialog(target, onDismiss = { linkDialogOpen = false })
        else LaunchedEffect(Unit) { linkDialogOpen = false }
    }

    if (ui != null) {
        val close = { dialog = null }
        when (dialog) {
            null -> Unit
            NoteDialog.TAGS -> TagPickerDialog(
                allTags = allTags,
                selected = ui.tags.map { it.id }.toSet(),
                onDismiss = close,
                onConfirm = { vm.setTags(it); close() },
                onCreateTag = vm::createTag,
            )
            NoteDialog.REMINDER -> NoteRemindersDialog(
                noteId = ui.note.id,
                reminders = ui.reminders,
                onSave = vm::saveReminder,
                onDelete = vm::deleteReminder,
                onSetMain = vm::setMainReminder,
                onDismiss = close,
            )
            NoteDialog.PLACE -> AddPlaceDialog(
                onSearchInMaps = { query ->
                    close()
                    vm.expectPlace()
                    if (!openMapsApp(context, query)) Toast.makeText(context, R.string.place_no_maps_app, Toast.LENGTH_LONG).show()
                },
                onAdd = { place -> close(); vm.addPlace(place) },
                onDismiss = close,
            )
            NoteDialog.SHARE -> ShareNoteDialog(
                title = ui.note.title,
                blocks = ui.blocks,
                fileFor = vm::fileFor,
                onDismiss = close,
            )
            NoteDialog.MOVE -> MoveDialog(
                folders = allFolders,
                movingFolderId = null,
                currentParentId = ui.note.folderId,
                onDismiss = close,
                onMove = { vm.move(it); close() },
            )
            NoteDialog.VERSIONS -> {
                val versions by vm.versions.collectAsStateWithLifecycle()
                VersionHistoryDialog(
                    current = ui.note,
                    versions = versions,
                    fileFor = vm::fileFor,
                    onFileClick = openFile,
                    onRestore = { v ->
                        vm.restoreVersion(v.id) {
                            Toast.makeText(context, R.string.version_restored, Toast.LENGTH_SHORT).show()
                        }
                        close()
                    },
                    onDismiss = close,
                )
            }
            NoteDialog.DELETE -> ConfirmDialog(
                title = stringResource(R.string.delete_note_title),
                message = stringResource(R.string.delete_note_message, ui.note.title.ifBlank { stringResource(R.string.untitled) }),
                confirmLabel = stringResource(R.string.delete),
                onDismiss = close,
                onConfirm = { close(); vm.delete(onDone = onBack) },
            )
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun NoteReader(
    ui: NoteUi,
    vm: NoteViewModel,
    onTagsClick: () -> Unit,
    onReminderClick: () -> Unit,
    onImageClick: (String) -> Unit,
    onFileClick: (FileBlock) -> Unit,
) {
    val formatDate = rememberDateTimeFormatter()
    Text(
        ui.note.title.ifBlank { stringResource(R.string.untitled) },
        style = MaterialTheme.typography.headlineMedium,
        color = if (ui.note.title.isBlank()) MaterialTheme.colorScheme.onSurfaceVariant else MaterialTheme.colorScheme.onSurface,
    )
    Spacer(Modifier.height(8.dp))
    if (ui.tags.isNotEmpty()) {
        TagRow(ui.tags, modifier = Modifier.clickable(onClick = onTagsClick))
        Spacer(Modifier.height(8.dp))
    }
    // The main reminder (chosen in the list of reminders; if none, the next one due) as a chip; the others
    // are folded away behind a "+N more" chip that pulls them all down, in order of time.
    val upcoming = ui.reminders.filter { it.nextAt != null }.sortedBy { it.nextAt }
    if (upcoming.isNotEmpty()) {
        val formatWhen = rememberWhenFormatter()
        var expanded by rememberSaveable { mutableStateOf(false) }
        val main = upcoming.firstOrNull { it.pinned } ?: upcoming.first()
        val markMain = upcoming.size > 1 && main.pinned
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.animateContentSize()) {
            (if (expanded) upcoming else listOf(main)).forEach { r ->
                val isMain = markMain && r.id == main.id
                AssistChip(
                    onClick = onReminderClick,
                    label = { Text(formatWhen(Instant.ofEpochMilli(r.nextAt!!).atZone(ZoneId.systemDefault()).toLocalDateTime())) },
                    leadingIcon = {
                        if (isMain) Icon(Icons.Filled.PushPin, stringResource(R.string.reminder_main), modifier = Modifier.size(18.dp))
                        else Icon(Icons.Outlined.Alarm, null, modifier = Modifier.size(18.dp))
                    },
                    trailingIcon = if (r.isRecurring) {
                        { Icon(Icons.Outlined.Repeat, stringResource(R.string.repeat_label), modifier = Modifier.size(18.dp)) }
                    } else null,
                    colors = if (isMain) {
                        AssistChipDefaults.assistChipColors(
                            containerColor = MaterialTheme.colorScheme.secondaryContainer,
                            labelColor = MaterialTheme.colorScheme.onSecondaryContainer,
                            leadingIconContentColor = MaterialTheme.colorScheme.primary,
                        )
                    } else {
                        AssistChipDefaults.assistChipColors(leadingIconContentColor = MaterialTheme.colorScheme.tertiary)
                    },
                    border = if (isMain) null else AssistChipDefaults.assistChipBorder(enabled = true),
                )
            }
            if (upcoming.size > 1) {
                val others = upcoming.size - 1
                AssistChip(
                    onClick = { expanded = !expanded },
                    label = {
                        Text(if (expanded) stringResource(R.string.reminders_fold) else pluralStringResource(R.plurals.reminders_more, others, others))
                    },
                    trailingIcon = {
                        Icon(if (expanded) Icons.Filled.ExpandLess else Icons.Filled.ExpandMore, null, modifier = Modifier.size(18.dp))
                    },
                )
            }
        }
    }
    Text(
        stringResource(R.string.edited_at, formatDate(ui.note.updatedAt)),
        style = MaterialTheme.typography.labelSmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
    )
    Spacer(Modifier.height(20.dp))

    if (ui.blocks.all { it.isBlank() }) {
        Text(
            stringResource(R.string.note_empty),
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        ui.blocks.forEach { block ->
            key(block.id) {
                BlockView(
                    block = block,
                    fileFor = vm::fileFor,
                    onToggleItem = vm::toggleSavedItem,
                    onImageClick = onImageClick,
                    onFileClick = onFileClick,
                )
            }
        }
    }
}

@Composable
private fun NoteEditor(vm: NoteViewModel, onFileClick: (FileBlock) -> Unit) {
    val titleRequester = remember { FocusRequester() }
    PlainTextField(
        value = vm.title,
        onValueChange = { value ->
            if ('\n' in value) {
                vm.updateTitle(value.replace("\n", ""))
                vm.firstFocusTarget()?.let(vm::requestFocus)
            } else {
                vm.updateTitle(value)
            }
        },
        placeholder = stringResource(R.string.note_title),
        textStyle = MaterialTheme.typography.headlineMedium,
        keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences),
        modifier = Modifier
            .fillMaxWidth()
            .focusRequester(titleRequester)
            .onFocusChanged { if (it.isFocused) vm.onBlockFocused(null) }
            .padding(vertical = 8.dp),
    )
    FocusOnRequest(TITLE_FOCUS_ID, vm.focusRequest, titleRequester, vm::consumeFocus)
    Spacer(Modifier.height(12.dp))
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        val count = vm.blocks.size
        vm.blocks.forEachIndexed { index, block ->
            key(block.id) { BlockEditor(block, index, count, vm, onFileClick) }
        }
    }
}

private data class ToolbarEntry(val type: NewBlockType, val icon: ImageVector, val label: Int)

private val ToolbarEntries = listOf(
    ToolbarEntry(NewBlockType.TEXT, Icons.Outlined.TextFields, R.string.block_text),
    ToolbarEntry(NewBlockType.BULLETS, Icons.AutoMirrored.Outlined.FormatListBulleted, R.string.block_bullets),
    ToolbarEntry(NewBlockType.NUMBERED, Icons.Outlined.FormatListNumbered, R.string.block_numbered),
    ToolbarEntry(NewBlockType.CHECKLIST, Icons.Outlined.Checklist, R.string.block_checklist),
    ToolbarEntry(NewBlockType.IMAGE, Icons.Outlined.Image, R.string.block_image),
    ToolbarEntry(NewBlockType.TABLE, Icons.Outlined.TableChart, R.string.block_table),
    ToolbarEntry(NewBlockType.FILE, Icons.Outlined.AttachFile, R.string.block_file),
    ToolbarEntry(NewBlockType.LOCATION, Icons.Outlined.Place, R.string.block_location),
)

/** Inserts a new block after the one being edited. */
@Composable
private fun EditToolbar(onAdd: (NewBlockType) -> Unit) {
    Surface(color = MaterialTheme.colorScheme.surfaceContainer) {
        Row(
            modifier = Modifier.fillMaxWidth().padding(horizontal = 4.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            ToolbarEntries.forEach { entry ->
                // 44dp each, so that all eight fit on narrow phones too.
                IconButton(onClick = { onAdd(entry.type) }, modifier = Modifier.size(44.dp)) {
                    Icon(entry.icon, contentDescription = stringResource(entry.label))
                }
            }
        }
    }
}
