package com.notenest.app.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Folder
import androidx.compose.material.icons.filled.Home
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.notenest.app.R
import com.notenest.app.data.FolderEntity
import com.notenest.app.data.descendantIds

/** Folders in depth-first order with their depth, for showing the hierarchy. */
fun flattenFolders(folders: List<FolderEntity>): List<Pair<FolderEntity, Int>> {
    val byParent = folders.groupBy { it.parentId }
    val result = mutableListOf<Pair<FolderEntity, Int>>()
    fun visit(parent: Long?, depth: Int) {
        if (depth > 64) return
        byParent[parent].orEmpty().sortedBy { it.name.lowercase() }.forEach {
            result += it to depth
            visit(it.id, depth + 1)
        }
    }
    visit(null, 0)
    return result
}

/**
 * Destination picker for moving a note or folder.
 * When moving a folder ([movingFolderId] != null) the folder itself and its sub-folders are disabled.
 */
@Composable
fun MoveDialog(
    folders: List<FolderEntity>,
    movingFolderId: Long?,
    currentParentId: Long?,
    onDismiss: () -> Unit,
    onMove: (Long?) -> Unit,
) {
    val disabled = remember(folders, movingFolderId) {
        if (movingFolderId == null) emptySet() else descendantIds(folders, movingFolderId) + movingFolderId
    }
    val rows = remember(folders) { flattenFolders(folders) }
    var selected by remember { mutableStateOf(currentParentId) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.move_to)) },
        text = {
            LazyColumn(Modifier.heightIn(max = 420.dp)) {
                item(key = "home") {
                    FolderPickRow(stringResource(R.string.home), Icons.Filled.Home, 0, selected == null, true) { selected = null }
                }
                items(rows, key = { it.first.id }) { (folder, depth) ->
                    FolderPickRow(folder.name, Icons.Filled.Folder, depth + 1, selected == folder.id, folder.id !in disabled) {
                        selected = folder.id
                    }
                }
            }
        },
        confirmButton = {
            TextButton(enabled = selected != currentParentId, onClick = { onMove(selected) }) {
                Text(stringResource(R.string.move))
            }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.cancel)) } },
    )
}

@Composable
private fun FolderPickRow(
    name: String,
    icon: ImageVector,
    depth: Int,
    selected: Boolean,
    enabled: Boolean,
    onClick: () -> Unit,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(8.dp))
            .background(if (selected) MaterialTheme.colorScheme.secondaryContainer else Color.Transparent)
            .clickable(enabled = enabled, onClick = onClick)
            .alpha(if (enabled) 1f else 0.38f)
            .padding(start = (8 + depth * 16).dp, end = 8.dp, top = 10.dp, bottom = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(icon, null, tint = MaterialTheme.colorScheme.primary)
        Spacer(Modifier.width(12.dp))
        Text(name, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}
