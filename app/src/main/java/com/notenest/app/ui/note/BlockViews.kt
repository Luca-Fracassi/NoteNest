package com.notenest.app.ui.note

import android.text.format.Formatter
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTransformGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.automirrored.outlined.InsertDriveFile
import androidx.compose.material.icons.automirrored.outlined.OpenInNew
import androidx.compose.material3.Checkbox
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedCard
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import coil.compose.AsyncImage
import com.notenest.app.model.Block
import com.notenest.app.model.ChecklistBlock
import com.notenest.app.model.FileBlock
import com.notenest.app.model.ImageBlock
import com.notenest.app.model.LocationBlock
import com.notenest.app.model.ListBlock
import com.notenest.app.model.TableBlock
import com.notenest.app.model.TextBlock
import java.io.File

val TableCellWidth = 140.dp

/** Smallest width an image can be resized to, as a fraction of the note width. */
const val MinImageWidth = 0.25f

/** Read-only rendering of a block. */
@Composable
fun BlockView(
    block: Block,
    fileFor: (String) -> File,
    onToggleItem: (blockId: String, itemId: String) -> Unit,
    onImageClick: (path: String) -> Unit,
    onFileClick: (FileBlock) -> Unit,
) {
    when (block) {
        is TextBlock -> if (block.text.isNotBlank()) {
            if (block.html != null) RichTextView(block.html)
            else SelectionContainer { Text(block.text, style = MaterialTheme.typography.bodyLarge) }
        }
        is ListBlock -> Column {
            block.items.filter { it.text.isNotBlank() }.forEachIndexed { i, item ->
                Row(Modifier.padding(vertical = 2.dp)) {
                    Text(
                        if (block.ordered) "${i + 1}." else "•",
                        style = MaterialTheme.typography.bodyLarge,
                        color = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.width(28.dp),
                    )
                    SelectionContainer { Text(item.text, style = MaterialTheme.typography.bodyLarge) }
                }
            }
        }
        is ChecklistBlock -> Column {
            block.items.filter { it.text.isNotBlank() }.forEach { item ->
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(8.dp))
                        .clickable { onToggleItem(block.id, item.id) },
                ) {
                    Checkbox(checked = item.checked, onCheckedChange = { onToggleItem(block.id, item.id) })
                    Text(
                        item.text,
                        style = MaterialTheme.typography.bodyLarge.copy(
                            textDecoration = if (item.checked) TextDecoration.LineThrough else null,
                            color = if (item.checked) MaterialTheme.colorScheme.onSurfaceVariant else MaterialTheme.colorScheme.onSurface,
                        ),
                    )
                }
            }
        }
        // Aligned to the left like the other blocks, with the caption under it.
        is ImageBlock -> Column(Modifier.fillMaxWidth(block.width.coerceIn(MinImageWidth, 1f))) {
            AsyncImage(
                model = fileFor(block.path),
                contentDescription = block.caption.ifBlank { null },
                contentScale = ContentScale.FillWidth,
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(12.dp))
                    .clickable { onImageClick(block.path) },
            )
            if (block.caption.isNotBlank()) {
                Text(
                    block.caption,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(top = 4.dp),
                )
            }
        }
        is TableBlock -> TableView(block)
        is FileBlock -> FileCard(block, onClick = { onFileClick(block) })
        is LocationBlock -> PlaceView(block)
    }
}

@Composable
private fun TableView(block: TableBlock) {
    val border = MaterialTheme.colorScheme.outlineVariant
    Box(Modifier.horizontalScroll(rememberScrollState())) {
        Column(Modifier.clip(RoundedCornerShape(8.dp)).border(1.dp, border, RoundedCornerShape(8.dp))) {
            block.rows.forEachIndexed { r, row ->
                val isHeader = block.header && r == 0
                Row(
                    Modifier
                        .height(IntrinsicSize.Min)
                        .background(if (isHeader) MaterialTheme.colorScheme.surfaceVariant else Color.Transparent)
                ) {
                    row.forEach { cell ->
                        Box(Modifier.width(TableCellWidth).fillMaxHeight().border(0.5.dp, border)) {
                            Text(
                                cell,
                                style = MaterialTheme.typography.bodyMedium,
                                fontWeight = if (isHeader) FontWeight.Bold else null,
                                modifier = Modifier.padding(8.dp),
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
fun FileCard(block: FileBlock, onClick: () -> Unit) {
    val context = LocalContext.current
    OutlinedCard(onClick = onClick, modifier = Modifier.fillMaxWidth()) {
        Row(Modifier.padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
            Icon(Icons.AutoMirrored.Outlined.InsertDriveFile, null, tint = MaterialTheme.colorScheme.primary)
            Column(Modifier.weight(1f).padding(horizontal = 12.dp)) {
                Text(block.name, maxLines = 1, overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.bodyLarge)
                Text(
                    Formatter.formatShortFileSize(context, block.size),
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            Icon(Icons.AutoMirrored.Outlined.OpenInNew, null, tint = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

/** Full-screen image with pinch-to-zoom. */
@Composable
fun ImageViewerDialog(file: File, onDismiss: () -> Unit) {
    Dialog(onDismissRequest = onDismiss, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        var scale by remember { mutableFloatStateOf(1f) }
        var offset by remember { mutableStateOf(Offset.Zero) }
        Box(
            Modifier
                .fillMaxSize()
                .background(Color.Black)
                .pointerInput(Unit) {
                    detectTransformGestures { _, pan, zoom, _ ->
                        scale = (scale * zoom).coerceIn(1f, 5f)
                        offset = if (scale == 1f) Offset.Zero else offset + pan
                    }
                }
        ) {
            AsyncImage(
                model = file,
                contentDescription = null,
                contentScale = ContentScale.Fit,
                modifier = Modifier.fillMaxSize().graphicsLayer {
                    scaleX = scale
                    scaleY = scale
                    translationX = offset.x
                    translationY = offset.y
                },
            )
            IconButton(onClick = onDismiss, modifier = Modifier.align(Alignment.TopEnd).statusBarsPadding().padding(8.dp)) {
                Icon(Icons.Filled.Close, null, tint = Color.White)
            }
        }
    }
}
