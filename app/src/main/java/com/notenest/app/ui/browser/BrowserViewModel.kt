package com.notenest.app.ui.browser

import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.notenest.app.data.FolderEntity
import com.notenest.app.data.NoteEntity
import com.notenest.app.data.NoteRepository
import com.notenest.app.data.NoteWithTags
import com.notenest.app.data.ReminderEntity
import com.notenest.app.data.SettingsStore
import com.notenest.app.data.TagEntity
import com.notenest.app.data.ViewMode
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

sealed interface BrowserItem {
    val key: String

    data class FolderItem(val folder: FolderEntity, val childCount: Int) : BrowserItem {
        override val key get() = "f${folder.id}"
    }

    data class NoteItem(val note: NoteEntity, val tags: List<TagEntity>, val hasReminder: Boolean) : BrowserItem {
        override val key get() = "n${note.id}"
    }
}

/** One visible line of the tree view. */
data class TreeRow(val item: BrowserItem, val depth: Int, val expanded: Boolean)

data class BrowserUiState(
    val loaded: Boolean = false,
    val currentFolder: FolderEntity? = null,
    /** Path from the root to the current folder (excluding "Home"). */
    val breadcrumb: List<FolderEntity> = emptyList(),
    val viewMode: ViewMode = ViewMode.TREE,
    val treeRows: List<TreeRow> = emptyList(),
    val gridItems: List<BrowserItem> = emptyList(),
    val allFolders: List<FolderEntity> = emptyList(),
    val allTags: List<TagEntity> = emptyList(),
) {
    val isEmpty: Boolean get() = if (viewMode == ViewMode.TREE) treeRows.isEmpty() else gridItems.isEmpty()
}

private data class Data(
    val folders: List<FolderEntity>,
    val notes: List<NoteWithTags>,
    val tags: List<TagEntity>,
)

class BrowserViewModel(
    private val repo: NoteRepository,
    private val settings: SettingsStore,
    private val savedState: SavedStateHandle,
) : ViewModel() {

    private val currentFolderId: StateFlow<Long?> = savedState.getStateFlow(KEY_FOLDER, null)
    private val expanded = MutableStateFlow(savedState.get<LongArray>(KEY_EXPANDED)?.toSet() ?: emptySet())

    private val data = combine(repo.folders, repo.notes, repo.tags) { f, n, t -> Data(f, n, t) }

    val uiState: StateFlow<BrowserUiState> =
        combine(data, currentFolderId, expanded, settings.viewMode) { d, cur, exp, mode -> buildState(d, cur, exp, mode) }
            .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), BrowserUiState())

    private fun buildState(d: Data, currentId: Long?, exp: Set<Long>, mode: ViewMode): BrowserUiState {
        val foldersById = d.folders.associateBy { it.id }
        val current = currentId?.let { foldersById[it] }
        val foldersByParent = d.folders.groupBy { it.parentId }
        val notesByFolder = d.notes.groupBy { it.note.folderId }

        fun itemsOf(parent: Long?): List<BrowserItem> {
            val folders = foldersByParent[parent].orEmpty().sortedBy { it.name.lowercase() }.map {
                BrowserItem.FolderItem(it, foldersByParent[it.id].orEmpty().size + notesByFolder[it.id].orEmpty().size)
            }
            val notes = notesByFolder[parent].orEmpty().sortedBy { it.note.title.lowercase() }.map {
                BrowserItem.NoteItem(it.note, it.tags.sortedBy { t -> t.name.lowercase() }, it.hasUpcomingReminder)
            }
            return folders + notes
        }

        val rows = mutableListOf<TreeRow>()
        fun addRows(parent: Long?, depth: Int) {
            if (depth > 64) return
            for (item in itemsOf(parent)) {
                if (item is BrowserItem.FolderItem) {
                    val isExpanded = item.folder.id in exp
                    rows += TreeRow(item, depth, isExpanded)
                    if (isExpanded) addRows(item.folder.id, depth + 1)
                } else {
                    rows += TreeRow(item, depth, false)
                }
            }
        }
        if (mode == ViewMode.TREE) addRows(current?.id, 0)

        val breadcrumb = generateSequence(current) { f -> f.parentId?.let { foldersById[it] } }
            .take(64).toList().reversed()

        return BrowserUiState(
            loaded = true,
            currentFolder = current,
            breadcrumb = breadcrumb,
            viewMode = mode,
            treeRows = rows,
            gridItems = if (mode == ViewMode.GRID) itemsOf(current?.id) else emptyList(),
            allFolders = d.folders,
            allTags = d.tags,
        )
    }

    // --- Navigation --------------------------------------------------------

    fun openFolder(id: Long?) {
        savedState[KEY_FOLDER] = id
    }

    fun goUp() = openFolder(uiState.value.currentFolder?.parentId)

    fun toggleExpanded(id: Long) {
        expanded.update { if (id in it) it - id else it + id }
        savedState[KEY_EXPANDED] = expanded.value.toLongArray()
    }

    private fun expand(id: Long) {
        expanded.update { it + id }
        savedState[KEY_EXPANDED] = expanded.value.toLongArray()
    }

    fun setViewMode(mode: ViewMode) = settings.setViewMode(mode)

    // --- Actions -----------------------------------------------------------

    fun createFolder(name: String, parentId: Long?) = viewModelScope.launch {
        repo.createFolder(name, parentId)
        parentId?.let(::expand)
    }

    fun createNote(folderId: Long?, onCreated: (Long) -> Unit) = viewModelScope.launch {
        folderId?.let(::expand)
        onCreated(repo.createNote(folderId))
    }

    fun renameFolder(id: Long, name: String) = viewModelScope.launch { repo.renameFolder(id, name) }
    fun renameNote(id: Long, title: String) = viewModelScope.launch { repo.renameNote(id, title) }
    fun moveFolder(id: Long, parentId: Long?) = viewModelScope.launch { repo.moveFolder(id, parentId) }
    fun moveNote(id: Long, folderId: Long?) = viewModelScope.launch { repo.moveNote(id, folderId) }
    fun deleteFolder(id: Long) = viewModelScope.launch { repo.deleteFolder(id) }
    fun deleteNote(id: Long) = viewModelScope.launch { repo.deleteNote(id) }
    fun setNoteTags(noteId: Long, tagIds: Set<Long>) = viewModelScope.launch { repo.setNoteTags(noteId, tagIds) }
    fun reminders(noteId: Long): Flow<List<ReminderEntity>> = repo.observeReminders(noteId)
    fun saveReminder(reminder: ReminderEntity) = viewModelScope.launch { repo.saveReminder(reminder) }
    fun deleteReminder(reminder: ReminderEntity) = viewModelScope.launch { repo.deleteReminder(reminder.id) }
    fun setMainReminder(noteId: Long, reminder: ReminderEntity?) = viewModelScope.launch { repo.setMainReminder(noteId, reminder?.id) }

    fun createTag(name: String, color: Int, onCreated: (Long) -> Unit) = viewModelScope.launch {
        onCreated(repo.createTag(name, color))
    }

    private companion object {
        const val KEY_FOLDER = "folder"
        const val KEY_EXPANDED = "expanded"
    }
}
