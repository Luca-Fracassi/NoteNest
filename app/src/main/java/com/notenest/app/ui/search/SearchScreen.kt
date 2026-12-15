package com.notenest.app.ui.search

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.outlined.Description
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ListItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.compose.viewModel
import com.notenest.app.R
import com.notenest.app.data.NoteRepository
import com.notenest.app.data.TagEntity
import com.notenest.app.model.BlockCodec
import com.notenest.app.model.NormalizedText
import com.notenest.app.model.Search
import com.notenest.app.model.Snippet
import com.notenest.app.model.searchableText
import com.notenest.app.ui.AppViewModels
import com.notenest.app.ui.components.TagRow
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.FlowPreview
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.debounce
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.stateIn

data class SearchResult(
    val noteId: Long,
    val title: Snippet,
    /** Folder path, e.g. "Lavoro › Riunioni"; empty for notes in Home. */
    val path: String,
    val tags: List<TagEntity>,
    val snippet: Snippet,
)

/** A note ready to be searched: its text extracted and normalized once, not at every keystroke. */
private class IndexedNote(
    val id: Long,
    val title: NormalizedText,
    val body: NormalizedText,
    val path: String,
    val tags: List<TagEntity>,
    val updatedAt: Long,
)

@OptIn(FlowPreview::class)
class SearchViewModel(repo: NoteRepository) : ViewModel() {
    private val _query = MutableStateFlow("")
    val query: StateFlow<String> = _query.asStateFlow()

    fun setQuery(value: String) {
        _query.value = value
    }

    private val index: StateFlow<List<IndexedNote>> = combine(repo.notes, repo.folders) { notes, folders ->
        val byId = folders.associateBy { it.id }
        notes.map { n ->
            val path = generateSequence(n.note.folderId?.let(byId::get)) { f -> f.parentId?.let(byId::get) }
                .take(64).toList().asReversed().joinToString(" › ") { it.name }
            IndexedNote(
                id = n.note.id,
                title = NormalizedText(n.note.title),
                body = NormalizedText(BlockCodec.decode(n.note.content).searchableText()),
                path = path,
                tags = n.tags.sortedBy { it.name.lowercase() },
                updatedAt = n.note.updatedAt,
            )
        }
    }.flowOn(Dispatchers.Default).stateIn(viewModelScope, SharingStarted.Eagerly, emptyList())

    /** Null while there is no query; notes whose title matches come first, then the most recently edited. */
    val results: StateFlow<List<SearchResult>?> = combine(_query.debounce(150), index) { q, notes ->
        val terms = Search.terms(q)
        if (terms.isEmpty()) return@combine null
        notes.filter { Search.matches(terms, it.title, it.body) }
            .sortedWith(
                compareByDescending<IndexedNote> { n -> terms.any { n.title.normalized.contains(it) } }
                    .thenByDescending { it.updatedAt }
            )
            .map { n ->
                SearchResult(
                    noteId = n.id,
                    title = Snippet(n.title.original, Search.highlights(n.title, terms)),
                    path = n.path,
                    tags = n.tags,
                    snippet = Search.snippet(n.body, terms),
                )
            }
    }.flowOn(Dispatchers.Default).stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SearchScreen(
    onBack: () -> Unit,
    onOpenNote: (Long) -> Unit,
    vm: SearchViewModel = viewModel(factory = AppViewModels.Factory),
) {
    val query by vm.query.collectAsStateWithLifecycle()
    val results by vm.results.collectAsStateWithLifecycle()
    val focus = remember { FocusRequester() }
    val keyboard = LocalSoftwareKeyboardController.current
    val colors = MaterialTheme.colorScheme
    LaunchedEffect(Unit) {
        withFrameNanos { }
        if (query.isEmpty()) runCatching { focus.requestFocus() }
    }

    Scaffold(
        topBar = {
            TopAppBar(
                navigationIcon = {
                    IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Filled.ArrowBack, stringResource(R.string.back)) }
                },
                title = {
                    val style = MaterialTheme.typography.titleLarge.copy(color = colors.onSurface)
                    BasicTextField(
                        value = query,
                        onValueChange = vm::setQuery,
                        singleLine = true,
                        textStyle = style,
                        cursorBrush = SolidColor(colors.primary),
                        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                        keyboardActions = KeyboardActions(onSearch = { keyboard?.hide() }),
                        modifier = Modifier.fillMaxWidth().focusRequester(focus),
                        decorationBox = { inner ->
                            Box {
                                if (query.isEmpty()) {
                                    Text(stringResource(R.string.search_hint), style = style.copy(color = colors.onSurfaceVariant))
                                }
                                inner()
                            }
                        },
                    )
                },
                actions = {
                    if (query.isNotEmpty()) {
                        IconButton(onClick = { vm.setQuery(""); runCatching { focus.requestFocus() } }) {
                            Icon(Icons.Filled.Close, stringResource(R.string.search_clear))
                        }
                    }
                },
            )
        },
    ) { padding ->
        val list = results
        when {
            list == null -> Text(
                stringResource(R.string.search_intro),
                style = MaterialTheme.typography.bodyMedium,
                color = colors.onSurfaceVariant,
                modifier = Modifier.padding(padding).padding(24.dp),
            )
            list.isEmpty() -> Text(
                stringResource(R.string.search_none, query.trim()),
                style = MaterialTheme.typography.bodyLarge,
                color = colors.onSurfaceVariant,
                modifier = Modifier.padding(padding).padding(24.dp),
            )
            else -> LazyColumn(Modifier.padding(padding).fillMaxSize(), contentPadding = PaddingValues(bottom = 24.dp)) {
                item {
                    Text(
                        pluralStringResource(R.plurals.search_results, list.size, list.size),
                        style = MaterialTheme.typography.labelLarge,
                        color = colors.onSurfaceVariant,
                        modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp),
                    )
                }
                items(list, key = { it.noteId }) { r ->
                    ListItem(
                        headlineContent = {
                            Text(
                                if (r.title.text.isBlank()) AnnotatedString(stringResource(R.string.untitled)) else highlighted(r.title),
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis,
                            )
                        },
                        supportingContent = {
                            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                if (r.snippet.text.isNotBlank()) {
                                    Text(highlighted(r.snippet), maxLines = 3, overflow = TextOverflow.Ellipsis)
                                }
                                Text(
                                    r.path.ifEmpty { stringResource(R.string.home) },
                                    style = MaterialTheme.typography.labelMedium,
                                    color = colors.primary,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                                if (r.tags.isNotEmpty()) TagRow(r.tags, small = true)
                            }
                        },
                        leadingContent = { Icon(Icons.Outlined.Description, null, tint = colors.secondary) },
                        modifier = Modifier.clickable { keyboard?.hide(); onOpenNote(r.noteId) },
                    )
                }
            }
        }
    }
}

/** The text with the searched words in bold on a highlight. */
@Composable
private fun highlighted(s: Snippet): AnnotatedString {
    val colors = MaterialTheme.colorScheme
    val style = SpanStyle(fontWeight = FontWeight.Bold, background = colors.primaryContainer, color = colors.onPrimaryContainer)
    return buildAnnotatedString {
        append(s.text)
        s.highlights.forEach { r -> if (r.first >= 0 && r.last < s.text.length) addStyle(style, r.first, r.last + 1) }
    }
}
