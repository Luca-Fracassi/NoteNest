package com.notenest.app.ui.note

import android.net.Uri
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.ui.text.TextRange
import com.mohamedrejeb.richeditor.model.RichTextState
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.notenest.app.AppContainer
import com.notenest.app.data.FolderEntity
import com.notenest.app.data.NoteEntity
import com.notenest.app.data.NoteVersionEntity
import com.notenest.app.model.UndoHistory
import com.notenest.app.data.ReminderEntity
import com.notenest.app.data.TagEntity
import com.notenest.app.model.Block
import com.notenest.app.model.BlockCodec
import com.notenest.app.model.CheckItem
import com.notenest.app.model.ChecklistBlock
import com.notenest.app.model.FileBlock
import com.notenest.app.model.ImageBlock
import com.notenest.app.model.ListBlock
import com.notenest.app.model.ListItem
import com.notenest.app.model.SharedPlace
import com.notenest.app.model.TableBlock
import com.notenest.app.model.TextBlock
import com.notenest.app.model.isBlank
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import java.io.File

enum class NewBlockType { TEXT, BULLETS, NUMBERED, CHECKLIST, IMAGE, TABLE, FILE, LOCATION }

data class NoteUi(val note: NoteEntity, val tags: List<TagEntity>, val blocks: List<Block>, val reminders: List<ReminderEntity>)

sealed interface NoteState {
    data object Loading : NoteState
    data object Missing : NoteState
    data class Loaded(val ui: NoteUi) : NoteState
}

const val TITLE_FOCUS_ID = "title"

/** Pause in typing after which an undo step is recorded. */
private const val TYPING_PAUSE_MS = 700L

class NoteViewModel(
    private val container: AppContainer,
    savedState: SavedStateHandle,
) : ViewModel() {

    private val repo = container.repository
    private val storage = container.storage
    val noteId: Long = checkNotNull(savedState["noteId"])

    val state: StateFlow<NoteState> = repo.observeNote(noteId)
        .map { nwt ->
            if (nwt == null) NoteState.Missing
            else NoteState.Loaded(
                NoteUi(nwt.note, nwt.tags.sortedBy { it.name.lowercase() }, BlockCodec.decode(nwt.note.content), nwt.reminders.sortedBy { it.nextAt ?: Long.MAX_VALUE })
            )
        }
        .stateIn(viewModelScope, SharingStarted.Eagerly, NoteState.Loading)

    val allTags: StateFlow<List<TagEntity>> = repo.tags.stateIn(viewModelScope, SharingStarted.Eagerly, emptyList())
    val allFolders: StateFlow<List<FolderEntity>> = repo.folders.stateIn(viewModelScope, SharingStarted.Eagerly, emptyList())

    /** Whether the bar for inserting blocks is shown while editing (remembered across notes). */
    val blockBarVisible: StateFlow<Boolean> = container.settings.blockBarVisible
    fun setBlockBarVisible(visible: Boolean) = container.settings.setBlockBarVisible(visible)

    private val _errors = MutableSharedFlow<Unit>(extraBufferCapacity = 1)
    /** Emits when importing an image or file fails. */
    val importErrors: SharedFlow<Unit> = _errors

    // --- Edit-mode draft -----------------------------------------------------

    var isEditing by mutableStateOf(false)
        private set
    var title by mutableStateOf("")
        private set
    val blocks = mutableStateListOf<Block>()

    /** Formatting state of each text block being edited (created on demand). */
    private val richStates = mutableMapOf<String, RichTextState>()

    /** The text block the formatting bar applies to (the last focused one), or null. */
    var activeTextBlockId by mutableStateOf<String?>(null)
        private set

    fun richState(block: TextBlock): RichTextState = richStates.getOrPut(block.id) {
        RichTextState().apply { if (block.html != null) setHtml(block.html) else setText(block.text) }
    }

    fun activeRichState(): RichTextState? {
        val block = blocks.firstOrNull { it.id == activeTextBlockId } as? TextBlock ?: return null
        return richState(block)
    }

    /** Called whenever the text or formatting of a text block changes. */
    fun markDirty() = onChanged()

    // --- Undo / redo -----------------------------------------------------------

    private val history = UndoHistory<Snapshot>(limit = 100)
    private var checkpointJob: Job? = null
    private var restoring = false

    var canUndo by mutableStateOf(false)
        private set
    var canRedo by mutableStateOf(false)
        private set

    /**
     * Every change goes through here. Typing is grouped: a step is recorded once the user pauses;
     * structural changes (blocks added, moved, removed, converted) are recorded right away.
     */
    private fun onChanged(immediate: Boolean = false) {
        dirty = true
        if (restoring || !isEditing) return
        checkpointJob?.cancel()
        if (immediate) {
            checkpoint()
        } else {
            canUndo = true // the pending change can already be undone
            checkpointJob = viewModelScope.launch {
                delay(TYPING_PAUSE_MS)
                checkpoint()
            }
        }
    }

    private fun currentSnapshot(): Snapshot {
        syncRichText()
        return Snapshot(title, blocks.toList())
    }

    private fun checkpoint() {
        checkpointJob?.cancel()
        checkpointJob = null
        history.record(currentSnapshot())
        updateUndoFlags()
    }

    private fun updateUndoFlags() {
        canUndo = history.canUndo
        canRedo = history.canRedo
    }

    fun undo() {
        if (checkpointJob != null) checkpoint()
        history.undo()?.let(::restore)
    }

    fun redo() {
        if (checkpointJob != null) checkpoint()
        history.redo()?.let(::restore)
    }

    private fun restore(snapshot: Snapshot) {
        restoring = true
        title = snapshot.title
        blocks.clear()
        blocks.addAll(snapshot.blocks)
        // Text editors are recreated from the restored formatting.
        richStates.clear()
        activeTextBlockId = null
        focusRequest = null
        dirty = true
        restoring = false
        updateUndoFlags()
    }

    /** Copies text and formatting from the editors into [blocks]. */
    private fun syncRichText() {
        for (i in blocks.indices) {
            val block = blocks[i] as? TextBlock ?: continue
            val state = richStates[block.id] ?: continue
            val updated = block.copy(text = state.toText().trimEnd('\n'), html = state.toHtml())
            if (updated != block) blocks[i] = updated
        }
    }

    /** Id of a block / list item / [TITLE_FOCUS_ID] that should receive focus. */
    var focusRequest by mutableStateOf<String?>(null)
        private set
    private var focusedBlockId: String? = null

    private var dirty = false
    private var deleted = false

    private data class Snapshot(val title: String, val blocks: List<Block>)

    @Volatile
    private var pending: Snapshot? = null
    private val saveMutex = Mutex()

    init {
        if (savedState.get<Boolean>("edit") == true) {
            viewModelScope.launch { repo.getNote(noteId)?.let(::beginEditing) }
        }
    }

    fun startEditing() {
        val loaded = state.value as? NoteState.Loaded ?: return
        beginEditing(loaded.ui.note)
    }

    private fun beginEditing(note: NoteEntity) {
        if (isEditing) return
        title = note.title
        blocks.clear()
        blocks.addAll(BlockCodec.decode(note.content))
        if (blocks.isEmpty()) blocks.add(TextBlock())
        richStates.clear()
        activeTextBlockId = null
        dirty = false
        focusedBlockId = null
        isEditing = true
        focusRequest = if (note.title.isBlank()) TITLE_FOCUS_ID else null
        // Undo starts from the note as it was opened (formatting normalised by the editor, so that
        // just opening the editor doesn't count as a change).
        blocks.filterIsInstance<TextBlock>().forEach { richState(it) }
        checkpointJob?.cancel()
        checkpointJob = null
        history.reset(currentSnapshot())
        updateUndoFlags()
        // The note as it was before this edit goes into its version history.
        viewModelScope.launch { repo.snapshotVersion(noteId) }
    }

    /** True if leaving now would leave an empty note behind (it is then discarded on exit). */
    fun isDraftBlank(): Boolean {
        val ui = (state.value as? NoteState.Loaded)?.ui ?: return false
        if (isEditing) syncRichText()
        return title.isBlank() && blocks.all { it.isBlank() } && ui.tags.isEmpty() && ui.reminders.isEmpty()
    }

    fun finishEditing() {
        checkpointJob?.cancel()
        checkpointJob = null
        save()
        isEditing = false
        focusRequest = null
        activeTextBlockId = null
    }

    /** Persists the draft (if changed). Safe to call often, e.g. when the app goes to background. */
    fun save() {
        if (!isEditing || !dirty || deleted) return
        syncRichText()
        pending = Snapshot(title.trim(), blocks.toList().withoutBlankBlocks())
        dirty = false
        container.appScope.launch { persist() }
    }

    private suspend fun persist() = saveMutex.withLock {
        val snapshot = pending ?: return@withLock
        pending = null
        repo.saveNote(noteId, snapshot.title, snapshot.blocks)
    }

    private fun List<Block>.withoutBlankBlocks(): List<Block> =
        filterNot { (it is TextBlock || it is ListBlock || it is ChecklistBlock) && it.isBlank() }

    override fun onCleared() {
        if (deleted) return
        if (isEditing && dirty) syncRichText()
        if (isEditing && dirty) pending = Snapshot(title.trim(), blocks.toList().withoutBlankBlocks())
        // Same coroutine: the draft is written before checking whether the note is empty.
        container.appScope.launch {
            persist()
            repo.deleteIfEmpty(noteId)
        }
    }

    // --- Draft editing -------------------------------------------------------

    fun updateTitle(value: String) {
        title = value
        onChanged()
    }

    fun consumeFocus() {
        focusRequest = null
    }

    fun requestFocus(id: String) {
        focusRequest = id
    }

    fun onBlockFocused(id: String?) {
        focusedBlockId = id
        activeTextBlockId = id?.takeIf { bid -> blocks.any { it.id == bid && it is TextBlock } }
    }

    fun firstFocusTarget(): String? = blocks.firstOrNull()?.focusTarget()

    fun updateBlock(block: Block) {
        val i = blocks.indexOfFirst { it.id == block.id }
        if (i >= 0) {
            blocks[i] = block
            onChanged()
        }
    }

    fun removeBlock(id: String) {
        blocks.removeAll { it.id == id }
        richStates.remove(id)
        if (activeTextBlockId == id) activeTextBlockId = null
        onChanged(immediate = true)
    }

    fun moveBlock(id: String, delta: Int) {
        val i = blocks.indexOfFirst { it.id == id }
        val j = i + delta
        if (i < 0 || j !in blocks.indices) return
        val block = blocks.removeAt(i)
        blocks.add(j, block)
        onChanged(immediate = true)
    }

    fun addBlock(type: NewBlockType) {
        val block = when (type) {
            NewBlockType.TEXT -> TextBlock()
            NewBlockType.BULLETS -> ListBlock(ordered = false)
            NewBlockType.NUMBERED -> ListBlock(ordered = true)
            NewBlockType.CHECKLIST -> ChecklistBlock()
            NewBlockType.TABLE -> TableBlock()
            NewBlockType.IMAGE, NewBlockType.FILE, NewBlockType.LOCATION -> return // need a picker, see addImages / addFiles / addPlace
        }
        insertBlock(block)
        focusRequest = block.focusTarget()
    }

    /** Inserts after the block the user was last working on, or at the end. */
    private fun insertBlock(block: Block) {
        val i = blocks.indexOfFirst { it.id == focusedBlockId }
        // Replace an empty text block instead of leaving it dangling above the new one.
        if (i >= 0 && blocks[i] is TextBlock && blocks[i].isBlank() && block !is TextBlock) {
            blocks[i] = block
        } else if (i >= 0) {
            blocks.add(i + 1, block)
        } else {
            blocks.add(block)
        }
        focusedBlockId = block.id
        onChanged(immediate = true)
    }

    fun addImages(uris: List<Uri>) = viewModelScope.launch {
        uris.forEach { uri ->
            runCatching { storage.import(uri) }
                .onSuccess { insertBlock(ImageBlock(path = it.path)) }
                .onFailure { _errors.tryEmit(Unit) }
        }
    }

    fun addFiles(uris: List<Uri>) = viewModelScope.launch {
        uris.forEach { uri ->
            runCatching { storage.import(uri) }
                .onSuccess { insertBlock(FileBlock(path = it.path, name = it.displayName, mimeType = it.mimeType, size = it.size)) }
                .onFailure { _errors.tryEmit(Unit) }
        }
    }

    // --- Text <-> lists --------------------------------------------------------

    /**
     * Turns the selected lines of the active text block (or the line with the cursor) into a list.
     * The text before and after the selection stays in text blocks, with its formatting.
     */
    fun convertSelectionToList(kind: NewBlockType) {
        val block = blocks.firstOrNull { it.id == activeTextBlockId } as? TextBlock ?: return
        val state = richState(block)
        val text = state.toText()
        // The editor separates paragraphs with one character, as toText() does with '\n': indexes match.
        val consistent = text.length == state.annotatedString.text.length
        val selMin = if (consistent) state.selection.min.coerceIn(0, text.length) else 0
        var selMax = if (consistent) state.selection.max.coerceIn(0, text.length) else text.length
        if (selMax > selMin && text[selMax - 1] == '\n') selMax--
        val lineStart = if (selMin == 0) 0 else text.lastIndexOf('\n', selMin - 1) + 1
        val lineEnd = text.indexOf('\n', selMax).let { if (it < 0) text.length else it }
        val lines = text.substring(lineStart, lineEnd).split('\n').map { it.trim() }.filter { it.isNotEmpty() }.ifEmpty { listOf("") }

        val list: Block = when (kind) {
            NewBlockType.CHECKLIST -> ChecklistBlock(items = lines.map { CheckItem(text = it) })
            else -> ListBlock(ordered = kind == NewBlockType.NUMBERED, items = lines.map { ListItem(text = it) })
        }
        fun textBlockFrom(part: RichTextState): TextBlock =
            TextBlock(text = part.toText(), html = part.toHtml()).also { richStates[it.id] = part }
        val replacement = buildList {
            if (lineStart > 0) add(textBlockFrom(state.copy().apply { removeTextRange(TextRange(lineStart - 1, text.length)) }))
            add(list)
            if (lineEnd < text.length) add(textBlockFrom(state.copy().apply { removeTextRange(TextRange(0, lineEnd + 1)) }))
        }
        val index = blocks.indexOfFirst { it.id == block.id }
        blocks.removeAt(index)
        blocks.addAll(index, replacement)
        richStates.remove(block.id)
        activeTextBlockId = null
        focusedBlockId = list.id
        focusRequest = list.focusTarget()
        onChanged(immediate = true)
    }

    // --- Splitting and joining text blocks ----------------------------------------

    /**
     * Where [block] would be split at its cursor: the end of the first part and the start of the second
     * (the line break at the cursor, if any, is dropped). Null when one part would be empty.
     */
    private fun splitPoint(block: TextBlock): Pair<Int, Int>? {
        val state = richState(block)
        val text = state.toText()
        // The editor separates paragraphs with one character, as toText() does with '\n': indexes match.
        if (text.length != state.annotatedString.text.length) return null
        val cursor = state.selection.min.coerceIn(0, text.length)
        var end = cursor
        var start = cursor
        if (end > 0 && text[end - 1] == '\n') end-- else if (start < text.length && text[start] == '\n') start++
        if (text.substring(0, end).isBlank() || text.substring(start).isBlank()) return null
        return end to start
    }

    fun canSplit(blockId: String): Boolean = (blocks.firstOrNull { it.id == blockId } as? TextBlock)?.let(::splitPoint) != null

    /**
     * Splits a text block in two at the cursor, both keeping their formatting. A block added next (from the
     * insert bar) goes between the two parts.
     */
    fun splitTextBlock(blockId: String) {
        val index = blocks.indexOfFirst { it.id == blockId }
        val block = blocks.getOrNull(index) as? TextBlock ?: return
        val (end, start) = splitPoint(block) ?: return
        val state = richState(block)
        val length = state.toText().length
        fun textBlockFrom(part: RichTextState): TextBlock =
            TextBlock(text = part.toText(), html = part.toHtml()).also { richStates[it.id] = part }
        val first = textBlockFrom(state.copy().apply { removeTextRange(TextRange(end, length)) })
        val second = textBlockFrom(state.copy().apply { removeTextRange(TextRange(0, start)) })
        blocks.removeAt(index)
        blocks.addAll(index, listOf(first, second))
        richStates.remove(block.id)
        activeTextBlockId = first.id
        focusedBlockId = first.id
        onChanged(immediate = true)
    }

    /** The text block that [blockId] can be joined with: the one just above (up) or below, if it is text. */
    fun joinableNeighbour(blockId: String, up: Boolean): Boolean {
        val index = blocks.indexOfFirst { it.id == blockId }
        if (index < 0 || blocks[index] !is TextBlock) return false
        return blocks.getOrNull(if (up) index - 1 else index + 1) is TextBlock
    }

    /** Joins a text block with the text block above or below it, into one block with both formattings. */
    fun joinTextBlock(blockId: String, up: Boolean) {
        val index = blocks.indexOfFirst { it.id == blockId }
        val upperIndex = if (up) index - 1 else index
        val upper = blocks.getOrNull(upperIndex) as? TextBlock ?: return
        val lower = blocks.getOrNull(upperIndex + 1) as? TextBlock ?: return
        val upperState = richState(upper)
        val lowerState = richState(lower)
        // An empty part adds nothing (not even an empty line).
        val joined = when {
            lowerState.toText().isBlank() -> upperState
            upperState.toText().isBlank() -> lowerState
            else -> RichTextState().apply { setHtml(upperState.toHtml() + lowerState.toHtml()) }
        }
        val block = TextBlock(text = joined.toText(), html = joined.toHtml())
        richStates.remove(upper.id)
        richStates.remove(lower.id)
        richStates[block.id] = joined
        blocks.removeAt(upperIndex + 1)
        blocks[upperIndex] = block
        activeTextBlockId = block.id
        focusedBlockId = block.id
        focusRequest = block.id
        onChanged(immediate = true)
    }

    /** Turns a list or to-do list into a text block, one item per line. */
    fun convertListToText(blockId: String) {
        val index = blocks.indexOfFirst { it.id == blockId }
        if (index < 0) return
        val lines = when (val b = blocks[index]) {
            is ListBlock -> b.items.map { it.text }
            is ChecklistBlock -> b.items.map { it.text }
            else -> return
        }.filter { it.isNotBlank() }
        val text = TextBlock(text = lines.joinToString("\n"))
        blocks[index] = text
        focusedBlockId = text.id
        focusRequest = text.id
        onChanged(immediate = true)
    }

    // --- List / checklist items ----------------------------------------------

    /**
     * Handles typing in a list item. A newline (Enter, or pasted text) splits the item into
     * several items; Enter on an empty last item leaves the list and continues with a text block.
     */
    fun onItemTextChange(blockId: String, itemId: String, text: String) {
        val block = blocks.firstOrNull { it.id == blockId } ?: return
        val ids = block.itemIds()
        val idx = ids.indexOf(itemId)
        if (idx < 0) return

        if ('\n' !in text) {
            updateBlock(block.mapItems(itemId) { _, checked -> text to checked })
            return
        }
        val lines = text.split('\n')
        val currentText = block.itemText(itemId)
        if (currentText.isEmpty() && lines.all { it.isEmpty() } && idx == ids.lastIndex) {
            exitList(block, itemId)
            return
        }
        val (newBlock, lastNewId) = block.splitItem(idx, lines)
        updateBlock(newBlock)
        focusRequest = lastNewId
    }

    private fun exitList(block: Block, emptyItemId: String) {
        val remaining = block.removeItem(emptyItemId)
        val text = TextBlock()
        val i = blocks.indexOfFirst { it.id == block.id }
        if (remaining == null) {
            blocks[i] = text
        } else {
            blocks[i] = remaining
            blocks.add(i + 1, text)
        }
        focusedBlockId = text.id
        focusRequest = text.id
        onChanged(immediate = true)
    }

    /** Backspace on an empty item: remove it and move to the previous one. */
    fun onItemBackspaceEmpty(blockId: String, itemId: String) {
        val block = blocks.firstOrNull { it.id == blockId } ?: return
        val ids = block.itemIds()
        val idx = ids.indexOf(itemId)
        if (idx < 0) return
        removeItem(blockId, itemId)
        if (idx > 0) {
            focusRequest = ids[idx - 1]
        } else {
            val blockIndex = blocks.indexOfFirst { it.id == blockId }
            val previous = blocks.getOrNull((if (blockIndex >= 0) blockIndex else blocks.size) - 1)
            previous?.lastFocusTarget()?.let { focusRequest = it }
        }
    }

    fun removeItem(blockId: String, itemId: String) {
        val block = blocks.firstOrNull { it.id == blockId } ?: return
        val updated = block.removeItem(itemId)
        if (updated == null) removeBlock(blockId) else updateBlock(updated)
    }

    fun toggleDraftItem(blockId: String, itemId: String) {
        val block = blocks.firstOrNull { it.id == blockId } as? ChecklistBlock ?: return
        updateBlock(block.copy(items = block.items.map { if (it.id == itemId) it.copy(checked = !it.checked) else it }))
    }

    // --- Read mode -----------------------------------------------------------

    /** Checking a to-do works in read mode too, and is saved immediately. */
    fun toggleSavedItem(blockId: String, itemId: String) {
        val loaded = state.value as? NoteState.Loaded ?: return
        val updated = loaded.ui.blocks.map { b ->
            if (b is ChecklistBlock && b.id == blockId) {
                b.copy(items = b.items.map { if (it.id == itemId) it.copy(checked = !it.checked) else it })
            } else b
        }
        viewModelScope.launch { repo.saveNote(noteId, loaded.ui.note.title, updated) }
    }

    // --- Version history -------------------------------------------------------

    val versions: StateFlow<List<NoteVersionEntity>> =
        repo.observeVersions(noteId).stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    fun restoreVersion(versionId: Long, onDone: () -> Unit) = viewModelScope.launch {
        repo.restoreVersion(versionId)
        onDone()
    }

    // --- Note-level actions --------------------------------------------------

    fun setTags(tagIds: Set<Long>) = viewModelScope.launch { repo.setNoteTags(noteId, tagIds) }

    fun createTag(name: String, color: Int, onCreated: (Long) -> Unit) = viewModelScope.launch {
        onCreated(repo.createTag(name, color))
    }

    fun saveReminder(reminder: ReminderEntity) = viewModelScope.launch { repo.saveReminder(reminder) }
    fun deleteReminder(reminder: ReminderEntity) = viewModelScope.launch { repo.deleteReminder(reminder.id) }
    fun setMainReminder(reminder: ReminderEntity?) = viewModelScope.launch { repo.setMainReminder(noteId, reminder?.id) }

    fun move(folderId: Long?) = viewModelScope.launch { repo.moveNote(noteId, folderId) }

    fun delete(onDone: () -> Unit) {
        deleted = true
        isEditing = false
        viewModelScope.launch {
            repo.deleteNote(noteId)
            onDone()
        }
    }

    fun fileFor(path: String): File = storage.file(path)
    fun uriFor(path: String): Uri = storage.uriFor(path)

    // --- Places ------------------------------------------------------------------

    /** The next place shared to NoteNest goes to this note (the user is about to pick one in a maps app). */
    fun expectPlace() {
        save()
        container.places.expectFor(noteId)
    }

    /** Adds a place: to the draft while editing (it can be undone), else straight to the saved note. */
    fun addPlace(place: SharedPlace) {
        if (isEditing) {
            insertBlock(place.toBlock())
            return
        }
        val loaded = state.value as? NoteState.Loaded ?: return
        viewModelScope.launch { repo.saveNote(noteId, loaded.ui.note.title, loaded.ui.blocks + place.toBlock()) }
    }

    // Last in the class, so that everything it uses is initialised: places shared from a maps app for
    // this note are added as soon as the note is loaded.
    init {
        viewModelScope.launch {
            container.places.pending.collect { pending ->
                if (pending?.noteId != noteId) return@collect
                if (state.first { it !is NoteState.Loading } !is NoteState.Loaded) return@collect
                container.places.take(noteId)?.let(::addPlace)
            }
        }
    }
}

// --- Helpers working on list-like blocks -------------------------------------

private fun Block.focusTarget(): String = when (this) {
    is ListBlock -> items.firstOrNull()?.id ?: id
    is ChecklistBlock -> items.firstOrNull()?.id ?: id
    else -> id
}

private fun Block.lastFocusTarget(): String? = when (this) {
    is TextBlock -> id
    is ListBlock -> items.lastOrNull()?.id
    is ChecklistBlock -> items.lastOrNull()?.id
    else -> null
}

private fun Block.itemIds(): List<String> = when (this) {
    is ListBlock -> items.map { it.id }
    is ChecklistBlock -> items.map { it.id }
    else -> emptyList()
}

private fun Block.itemText(itemId: String): String = when (this) {
    is ListBlock -> items.firstOrNull { it.id == itemId }?.text.orEmpty()
    is ChecklistBlock -> items.firstOrNull { it.id == itemId }?.text.orEmpty()
    else -> ""
}

private fun Block.mapItems(itemId: String, transform: (String, Boolean) -> Pair<String, Boolean>): Block = when (this) {
    is ListBlock -> copy(items = items.map {
        if (it.id == itemId) it.copy(text = transform(it.text, false).first) else it
    })
    is ChecklistBlock -> copy(items = items.map {
        if (it.id == itemId) transform(it.text, it.checked).let { (t, c) -> it.copy(text = t, checked = c) } else it
    })
    else -> this
}

/** Puts lines[0] in item [idx] and inserts the other lines as new items after it. */
private fun Block.splitItem(idx: Int, lines: List<String>): Pair<Block, String> = when (this) {
    is ListBlock -> {
        val list = items.toMutableList()
        list[idx] = list[idx].copy(text = lines.first())
        val created = lines.drop(1).map { ListItem(text = it) }
        list.addAll(idx + 1, created)
        copy(items = list) to created.last().id
    }
    is ChecklistBlock -> {
        val list = items.toMutableList()
        list[idx] = list[idx].copy(text = lines.first())
        val created = lines.drop(1).map { CheckItem(text = it) }
        list.addAll(idx + 1, created)
        copy(items = list) to created.last().id
    }
    else -> this to id
}

/** Returns the block without the item, or null if no items are left. */
private fun Block.removeItem(itemId: String): Block? = when (this) {
    is ListBlock -> items.filterNot { it.id == itemId }.takeIf { it.isNotEmpty() }?.let { copy(items = it) }
    is ChecklistBlock -> items.filterNot { it.id == itemId }.takeIf { it.isNotEmpty() }?.let { copy(items = it) }
    else -> this
}
