package com.notenest.app.ui.tags

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.outlined.Delete
import androidx.compose.material.icons.automirrored.outlined.Label
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ListItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.compose.viewModel
import com.notenest.app.R
import com.notenest.app.data.NoteRepository
import com.notenest.app.data.TagEntity
import com.notenest.app.data.TagWithCount
import com.notenest.app.ui.AppViewModels
import com.notenest.app.ui.components.ConfirmDialog
import com.notenest.app.ui.components.TagChip
import com.notenest.app.ui.components.TagEditDialog
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

class TagsViewModel(private val repo: NoteRepository) : ViewModel() {
    val tags = repo.tagsWithCounts.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)

    fun create(name: String, color: Int) = viewModelScope.launch { repo.createTag(name, color) }
    fun update(tag: TagEntity) = viewModelScope.launch { repo.updateTag(tag) }
    fun delete(tag: TagEntity) = viewModelScope.launch { repo.deleteTag(tag.id) }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun TagsScreen(
    onBack: () -> Unit,
    vm: TagsViewModel = viewModel(factory = AppViewModels.Factory),
) {
    val tags by vm.tags.collectAsStateWithLifecycle()
    var editing by remember { mutableStateOf<TagEntity?>(null) }
    var creating by remember { mutableStateOf(false) }
    var deleting by remember { mutableStateOf<TagWithCount?>(null) }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(stringResource(R.string.manage_tags)) },
                navigationIcon = {
                    IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Filled.ArrowBack, stringResource(R.string.back)) }
                },
            )
        },
        floatingActionButton = {
            FloatingActionButton(onClick = { creating = true }) { Icon(Icons.Filled.Add, stringResource(R.string.new_tag)) }
        },
    ) { padding ->
        val list = tags
        if (list != null && list.isEmpty()) {
            Column(
                Modifier.padding(padding).fillMaxSize().padding(32.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.Center,
            ) {
                Icon(Icons.AutoMirrored.Outlined.Label, null, tint = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.size(72.dp))
                Spacer(Modifier.height(12.dp))
                Text(stringResource(R.string.no_tags), style = MaterialTheme.typography.titleMedium)
                Text(
                    stringResource(R.string.no_tags_hint),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    textAlign = TextAlign.Center,
                )
            }
        } else {
            LazyColumn(Modifier.padding(padding).fillMaxSize(), contentPadding = PaddingValues(bottom = 96.dp)) {
                items(list.orEmpty(), key = { it.tag.id }) { item ->
                    ListItem(
                        headlineContent = { TagChip(item.tag) },
                        supportingContent = {
                            Text(pluralStringResource(R.plurals.tag_note_count, item.noteCount, item.noteCount))
                        },
                        trailingContent = {
                            // A tag in use asks for confirmation first; an unused one is deleted right away.
                            IconButton(onClick = { if (item.noteCount > 0) deleting = item else vm.delete(item.tag) }) {
                                Icon(Icons.Outlined.Delete, stringResource(R.string.delete))
                            }
                        },
                        modifier = Modifier.clickable { editing = item.tag },
                    )
                }
            }
        }
    }

    if (creating) {
        TagEditDialog(tag = null, onDismiss = { creating = false }, onConfirm = { name, color ->
            vm.create(name, color)
            creating = false
        })
    }
    editing?.let { tag ->
        TagEditDialog(tag = tag, onDismiss = { editing = null }, onConfirm = { name, color ->
            vm.update(tag.copy(name = name, color = color))
            editing = null
        })
    }
    deleting?.let { item ->
        ConfirmDialog(
            title = stringResource(R.string.delete_tag_title),
            message = pluralStringResource(R.plurals.delete_tag_in_use, item.noteCount, item.tag.name, item.noteCount),
            confirmLabel = stringResource(R.string.delete),
            onDismiss = { deleting = null },
            onConfirm = { vm.delete(item.tag); deleting = null },
        )
    }
}
