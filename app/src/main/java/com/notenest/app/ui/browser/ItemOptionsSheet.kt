package com.notenest.app.ui.browser

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Folder
import androidx.compose.material.icons.outlined.Alarm
import androidx.compose.material.icons.outlined.CreateNewFolder
import androidx.compose.material.icons.outlined.Delete
import androidx.compose.material.icons.outlined.Description
import androidx.compose.material.icons.automirrored.outlined.DriveFileMove
import androidx.compose.material.icons.outlined.DriveFileRenameOutline
import androidx.compose.material.icons.outlined.Edit
import androidx.compose.material.icons.outlined.FolderOpen
import androidx.compose.material.icons.automirrored.outlined.Label
import androidx.compose.material.icons.automirrored.outlined.NoteAdd
import androidx.compose.material.icons.outlined.Visibility
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.ListItem
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.notenest.app.R
import com.notenest.app.ui.components.TagRow

enum class ItemAction(val labelRes: Int, val icon: ImageVector, val destructive: Boolean = false) {
    OPEN(R.string.open, Icons.Outlined.FolderOpen),
    VIEW(R.string.open, Icons.Outlined.Visibility),
    EDIT(R.string.edit, Icons.Outlined.Edit),
    NEW_NOTE(R.string.new_note_here, Icons.AutoMirrored.Outlined.NoteAdd),
    NEW_SUBFOLDER(R.string.new_subfolder, Icons.Outlined.CreateNewFolder),
    RENAME(R.string.rename, Icons.Outlined.DriveFileRenameOutline),
    MOVE(R.string.move, Icons.AutoMirrored.Outlined.DriveFileMove),
    TAGS(R.string.tags, Icons.AutoMirrored.Outlined.Label),
    REMINDER(R.string.reminder, Icons.Outlined.Alarm),
    DELETE(R.string.delete, Icons.Outlined.Delete, destructive = true),
}

private val FolderActions = listOf(
    ItemAction.OPEN, ItemAction.NEW_NOTE, ItemAction.NEW_SUBFOLDER,
    ItemAction.RENAME, ItemAction.MOVE, ItemAction.DELETE,
)
private val NoteActions = listOf(
    ItemAction.VIEW, ItemAction.EDIT, ItemAction.RENAME, ItemAction.MOVE,
    ItemAction.TAGS, ItemAction.REMINDER, ItemAction.DELETE,
)

/** Options shown when the user long-presses a note or a folder. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ItemOptionsSheet(
    item: BrowserItem,
    showFolderOpen: Boolean,
    onDismiss: () -> Unit,
    onAction: (ItemAction) -> Unit,
) {
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth().padding(horizontal = 24.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            val (icon, tint) = when (item) {
                is BrowserItem.FolderItem -> Icons.Filled.Folder to MaterialTheme.colorScheme.primary
                is BrowserItem.NoteItem -> Icons.Outlined.Description to MaterialTheme.colorScheme.secondary
            }
            Icon(icon, null, tint = tint, modifier = Modifier.size(32.dp))
            Spacer(Modifier.width(16.dp))
            Column(Modifier.weight(1f)) {
                Text(
                    when (item) {
                        is BrowserItem.FolderItem -> item.folder.name
                        is BrowserItem.NoteItem -> noteTitle(item.note)
                    },
                    style = MaterialTheme.typography.titleMedium,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
                if (item is BrowserItem.NoteItem && item.tags.isNotEmpty()) {
                    Spacer(Modifier.height(4.dp))
                    TagRow(item.tags, small = true)
                }
            }
        }
        HorizontalDivider(Modifier.padding(vertical = 8.dp))
        // In the tree view a tap already opens/closes a folder, so "Open" is only offered in the icon view.
        val actions = when {
            item is BrowserItem.NoteItem -> NoteActions
            showFolderOpen -> FolderActions
            else -> FolderActions - ItemAction.OPEN
        }
        actions.forEach { action ->
            val color = if (action.destructive) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurface
            ListItem(
                headlineContent = { Text(stringResource(action.labelRes), color = color) },
                leadingContent = { Icon(action.icon, null, tint = color) },
                colors = ListItemDefaults.colors(containerColor = Color.Transparent),
                modifier = Modifier.clickable { onAction(action) }.padding(horizontal = 8.dp),
            )
        }
        Spacer(Modifier.height(16.dp))
    }
}
