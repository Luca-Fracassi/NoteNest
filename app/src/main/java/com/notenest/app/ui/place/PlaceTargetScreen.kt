package com.notenest.app.ui.place

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.Note
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.outlined.Place
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ListItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.notenest.app.NoteNestApp
import com.notenest.app.R
import com.notenest.app.model.NormalizedText
import com.notenest.app.model.Search
import kotlinx.coroutines.launch

/**
 * A place was shared to NoteNest from a maps app without a note waiting for it: the user picks the note
 * (most recently edited first, with a search) or makes a new one named after the place.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun PlaceTargetScreen(onOpenNote: (Long) -> Unit, onCancel: () -> Unit) {
    val container = (LocalContext.current.applicationContext as NoteNestApp).container
    val pending by container.places.pending.collectAsStateWithLifecycle()
    val notes by container.repository.notes.collectAsStateWithLifecycle(initialValue = emptyList())
    val folders by container.repository.folders.collectAsStateWithLifecycle(initialValue = emptyList())
    val scope = rememberCoroutineScope()
    var query by rememberSaveable { mutableStateOf("") }
    val place = pending?.place

    // Nothing to add (e.g. the screen is shown again after the place was added): leave.
    LaunchedEffect(place == null) { if (place == null) onCancel() }
    if (place == null) return

    val cancel = { container.places.discard(); onCancel() }
    BackHandler(onBack = cancel)
    fun choose(noteId: Long) {
        container.places.assign(noteId)
        onOpenNote(noteId)
    }

    val folderNames = remember(folders) { folders.associate { it.id to it.name } }
    val terms = remember(query) { Search.terms(query) }
    val shown = remember(notes, terms) {
        notes.map { it.note }
            .filter { note -> terms.isEmpty() || Search.matches(terms, NormalizedText(note.title)) }
            .sortedByDescending { it.updatedAt }
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(stringResource(R.string.place_choose_note)) },
                navigationIcon = { IconButton(onClick = cancel) { Icon(Icons.Filled.Close, stringResource(R.string.cancel)) } },
            )
        },
    ) { padding ->
        Column(Modifier.fillMaxSize().padding(padding)) {
            ListItem(
                headlineContent = { Text(place.name.ifBlank { stringResource(R.string.place_default_name) }) },
                supportingContent = place.address.takeIf { it.isNotBlank() }?.let { { Text(it, maxLines = 2, overflow = TextOverflow.Ellipsis) } },
                leadingContent = { Icon(Icons.Outlined.Place, null, tint = MaterialTheme.colorScheme.primary) },
            )
            HorizontalDivider()
            OutlinedTextField(
                value = query,
                onValueChange = { query = it },
                placeholder = { Text(stringResource(R.string.place_search_notes)) },
                leadingIcon = { Icon(Icons.Outlined.Search, null) },
                singleLine = true,
                modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp),
            )
            LazyColumn(Modifier.fillMaxSize()) {
                item {
                    ListItem(
                        headlineContent = { Text(stringResource(R.string.place_new_note), color = MaterialTheme.colorScheme.primary) },
                        leadingContent = { Icon(Icons.Filled.Add, null, tint = MaterialTheme.colorScheme.primary) },
                        modifier = Modifier.clickable {
                            scope.launch { choose(container.repository.createNote(null, place.name.trim())) }
                        },
                    )
                }
                items(shown, key = { it.id }) { note ->
                    ListItem(
                        headlineContent = { Text(note.title.ifBlank { stringResource(R.string.untitled) }, maxLines = 1, overflow = TextOverflow.Ellipsis) },
                        supportingContent = note.folderId?.let(folderNames::get)?.let { { Text(it, maxLines = 1) } },
                        leadingContent = { Icon(Icons.AutoMirrored.Outlined.Note, null) },
                        modifier = Modifier.clickable { choose(note.id) },
                    )
                }
            }
        }
    }
}
