package com.notenest.app.ui.browser

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.Folder
import androidx.compose.material.icons.filled.FolderOpen
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.outlined.Alarm
import androidx.compose.material.icons.outlined.Description
import androidx.compose.material.icons.outlined.FolderOpen
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.notenest.app.R
import com.notenest.app.data.FolderEntity
import com.notenest.app.data.NoteEntity
import com.notenest.app.ui.components.TagRow

private val IndentStep = 20.dp
private val RowStartPadding = 8.dp

@Composable
fun noteTitle(note: NoteEntity): String = note.title.ifBlank { stringResource(R.string.untitled) }

// --- Tree view ---------------------------------------------------------------

@Composable
fun TreeView(
    rows: List<TreeRow>,
    onClick: (BrowserItem) -> Unit,
    onLongClick: (BrowserItem) -> Unit,
    modifier: Modifier = Modifier,
) {
    LazyColumn(modifier = modifier.fillMaxSize(), contentPadding = PaddingValues(bottom = 160.dp)) {
        items(rows, key = { it.item.key }) { row ->
            TreeRowView(row, onClick, onLongClick, Modifier.animateItem())
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun TreeRowView(
    row: TreeRow,
    onClick: (BrowserItem) -> Unit,
    onLongClick: (BrowserItem) -> Unit,
    modifier: Modifier = Modifier,
) {
    val guideColor = MaterialTheme.colorScheme.outlineVariant
    Row(
        modifier = modifier
            .fillMaxWidth()
            .heightIn(min = 56.dp)
            .combinedClickable(onClick = { onClick(row.item) }, onLongClick = { onLongClick(row.item) })
            // Vertical guide lines make the folder hierarchy easy to follow.
            .drawBehind {
                val step = IndentStep.toPx()
                val start = RowStartPadding.toPx() + 12.dp.toPx()
                for (level in 0 until row.depth) {
                    val x = start + level * step
                    drawLine(guideColor, Offset(x, 0f), Offset(x, size.height), strokeWidth = 1.dp.toPx())
                }
            }
            .padding(start = RowStartPadding + IndentStep * row.depth, end = 16.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        when (val item = row.item) {
            is BrowserItem.FolderItem -> {
                val rotation by animateFloatAsState(if (row.expanded) 90f else 0f, label = "chevron")
                Icon(
                    Icons.AutoMirrored.Filled.KeyboardArrowRight,
                    contentDescription = null,
                    tint = if (item.childCount > 0) MaterialTheme.colorScheme.onSurfaceVariant else Color.Transparent,
                    modifier = Modifier.size(24.dp).rotate(rotation),
                )
                Icon(
                    if (row.expanded) Icons.Filled.FolderOpen else Icons.Filled.Folder,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.padding(start = 4.dp).size(26.dp),
                )
                Text(
                    item.folder.name,
                    style = MaterialTheme.typography.bodyLarge,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f).padding(start = 12.dp),
                )
                Text(
                    item.childCount.toString(),
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            is BrowserItem.NoteItem -> {
                Spacer(Modifier.width(24.dp))
                Icon(
                    Icons.Outlined.Description,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.secondary,
                    modifier = Modifier.padding(start = 4.dp).size(26.dp),
                )
                Column(Modifier.weight(1f).padding(start = 12.dp, top = 8.dp, bottom = 8.dp)) {
                    Text(
                        noteTitle(item.note),
                        style = MaterialTheme.typography.bodyLarge,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    if (item.tags.isNotEmpty()) {
                        Spacer(Modifier.height(4.dp))
                        TagRow(item.tags, small = true)
                    }
                }
                if (item.hasReminder) {
                    Icon(
                        Icons.Outlined.Alarm,
                        contentDescription = stringResource(R.string.reminder),
                        tint = MaterialTheme.colorScheme.tertiary,
                        modifier = Modifier.size(18.dp),
                    )
                }
            }
        }
    }
}

// --- Icon (grid) view ------------------------------------------------------

@Composable
fun GridView(
    items: List<BrowserItem>,
    onClick: (BrowserItem) -> Unit,
    onLongClick: (BrowserItem) -> Unit,
    modifier: Modifier = Modifier,
) {
    LazyVerticalGrid(
        columns = GridCells.Adaptive(minSize = 108.dp),
        modifier = modifier.fillMaxSize(),
        contentPadding = PaddingValues(start = 12.dp, end = 12.dp, top = 8.dp, bottom = 160.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        items(items, key = { it.key }) { item ->
            GridCell(item, onClick, onLongClick, Modifier.animateItem())
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun GridCell(
    item: BrowserItem,
    onClick: (BrowserItem) -> Unit,
    onLongClick: (BrowserItem) -> Unit,
    modifier: Modifier = Modifier,
) {
    val shape = RoundedCornerShape(16.dp)
    Surface(
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        shape = shape,
        modifier = modifier
            .fillMaxWidth()
            .heightIn(min = 132.dp)
            .clip(shape)
            .combinedClickable(onClick = { onClick(item) }, onLongClick = { onLongClick(item) }),
    ) {
        Box {
            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                modifier = Modifier.fillMaxWidth().padding(10.dp),
            ) {
                when (item) {
                    is BrowserItem.FolderItem -> {
                        Icon(Icons.Filled.Folder, null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(52.dp))
                        Spacer(Modifier.height(6.dp))
                        CellTitle(item.folder.name)
                        Text(
                            item.childCount.toString(),
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    is BrowserItem.NoteItem -> {
                        Icon(Icons.Outlined.Description, null, tint = MaterialTheme.colorScheme.secondary, modifier = Modifier.size(52.dp))
                        Spacer(Modifier.height(6.dp))
                        CellTitle(noteTitle(item.note))
                        if (item.tags.isNotEmpty()) {
                            Spacer(Modifier.height(6.dp))
                            TagRow(
                                item.tags,
                                small = true,
                                maxTags = 2,
                                horizontalArrangement = Arrangement.spacedBy(4.dp, Alignment.CenterHorizontally),
                            )
                        }
                    }
                }
            }
            if (item is BrowserItem.NoteItem && item.hasReminder) {
                Icon(
                    Icons.Outlined.Alarm,
                    contentDescription = stringResource(R.string.reminder),
                    tint = MaterialTheme.colorScheme.tertiary,
                    modifier = Modifier.align(Alignment.TopEnd).padding(8.dp).size(16.dp),
                )
            }
        }
    }
}

@Composable
private fun CellTitle(text: String) {
    Text(
        text,
        style = MaterialTheme.typography.bodyMedium,
        textAlign = TextAlign.Center,
        maxLines = 2,
        overflow = TextOverflow.Ellipsis,
    )
}

// --- Breadcrumbs & empty state -----------------------------------------------

@Composable
fun Breadcrumbs(path: List<FolderEntity>, onNavigate: (Long?) -> Unit) {
    Row(
        modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(horizontal = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        TextButton(onClick = { onNavigate(null) }) {
            Icon(Icons.Filled.Home, contentDescription = stringResource(R.string.home), modifier = Modifier.size(18.dp))
        }
        path.forEachIndexed { i, folder ->
            Icon(
                Icons.AutoMirrored.Filled.KeyboardArrowRight,
                null,
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.size(18.dp),
            )
            val isLast = i == path.lastIndex
            TextButton(onClick = { onNavigate(folder.id) }, enabled = !isLast) {
                Text(folder.name, maxLines = 1, color = if (isLast) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.primary)
            }
        }
    }
}

@Composable
fun EmptyFolder(modifier: Modifier = Modifier) {
    Column(
        modifier = modifier.fillMaxSize().padding(32.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
    ) {
        Icon(
            Icons.Outlined.FolderOpen,
            null,
            tint = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.size(72.dp),
        )
        Spacer(Modifier.height(12.dp))
        Text(stringResource(R.string.empty_folder), style = MaterialTheme.typography.titleMedium)
        Spacer(Modifier.height(4.dp))
        Text(
            stringResource(R.string.empty_folder_hint),
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = TextAlign.Center,
        )
    }
}
