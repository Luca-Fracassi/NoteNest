package com.notenest.app.ui.note

import androidx.compose.material.icons.filled.VerticalAlignBottom
import androidx.compose.material.icons.filled.VerticalAlignTop
import androidx.compose.material.icons.filled.HorizontalSplit
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.OpenInFull
import kotlin.math.abs
import kotlin.math.roundToInt
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.DragIndicator
import androidx.compose.material3.TextButton
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.zIndex
import androidx.compose.foundation.border
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.outlined.Delete
import androidx.compose.material.icons.outlined.KeyboardArrowDown
import androidx.compose.material.icons.outlined.KeyboardArrowUp
import androidx.compose.material3.Checkbox
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.unit.dp
import coil.compose.AsyncImage
import com.notenest.app.R
import com.notenest.app.model.Block
import com.notenest.app.model.ChecklistBlock
import com.notenest.app.model.FileBlock
import com.notenest.app.model.ImageBlock
import com.notenest.app.model.LocationBlock
import com.notenest.app.model.ListBlock
import com.notenest.app.model.TableBlock
import com.notenest.app.model.TextBlock
import com.notenest.app.model.addColumn
import com.notenest.app.model.addRow
import com.notenest.app.model.columnCount
import com.notenest.app.model.deleteColumn
import com.notenest.app.model.deleteRow
import com.notenest.app.model.insertColumn
import com.notenest.app.model.insertRow
import com.notenest.app.model.moveColumn
import com.notenest.app.model.moveRow
import com.notenest.app.model.withCell
import com.notenest.app.ui.components.FocusOnRequest
import com.notenest.app.ui.components.PlainTextField

private val SentenceKeyboard = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences)

/** Editable block with its "more" menu (move, convert, delete...). */
@Composable
fun BlockEditor(
    block: Block,
    index: Int,
    count: Int,
    vm: NoteViewModel,
    onFileClick: (FileBlock) -> Unit,
) {
    var menuOpen by remember { mutableStateOf(false) }
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .onFocusChanged { if (it.hasFocus) vm.onBlockFocused(block.id) },
        verticalAlignment = Alignment.Top,
    ) {
        Box(Modifier.weight(1f)) {
            when (block) {
                is TextBlock -> TextEditor(block, vm)
                is ListBlock -> ListEditor(block, vm)
                is ChecklistBlock -> ChecklistEditor(block, vm)
                is ImageBlock -> ImageEditor(block, vm)
                is TableBlock -> TableEditor(block, onChange = vm::updateBlock)
                is FileBlock -> FileCard(block, onClick = { onFileClick(block) })
                is LocationBlock -> PlaceEditor(block, onChange = vm::updateBlock)
            }
        }
        Box {
            IconButton(onClick = { menuOpen = true }, modifier = Modifier.size(36.dp)) {
                Icon(
                    Icons.Filled.MoreVert,
                    contentDescription = stringResource(R.string.more_options),
                    tint = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.7f),
                    modifier = Modifier.size(20.dp),
                )
            }
            DropdownMenu(expanded = menuOpen, onDismissRequest = { menuOpen = false }) {
                val close = { menuOpen = false }
                when (block) {
                    is ListBlock -> {
                        DropdownMenuItem(
                            text = { Text(stringResource(if (block.ordered) R.string.to_bullets else R.string.to_numbered)) },
                            onClick = { vm.updateBlock(block.copy(ordered = !block.ordered)); close() },
                        )
                        DropdownMenuItem(
                            text = { Text(stringResource(R.string.to_text)) },
                            onClick = { vm.convertListToText(block.id); close() },
                        )
                    }
                    is ChecklistBlock -> DropdownMenuItem(
                        text = { Text(stringResource(R.string.to_text)) },
                        onClick = { vm.convertListToText(block.id); close() },
                    )
                    is TextBlock -> {
                        DropdownMenuItem(
                            text = { Text(stringResource(R.string.split_text_here)) },
                            leadingIcon = { Icon(Icons.Filled.HorizontalSplit, null) },
                            enabled = vm.canSplit(block.id),
                            onClick = { vm.splitTextBlock(block.id); close() },
                        )
                        if (vm.joinableNeighbour(block.id, up = true)) DropdownMenuItem(
                            text = { Text(stringResource(R.string.join_with_above)) },
                            leadingIcon = { Icon(Icons.Filled.VerticalAlignTop, null) },
                            onClick = { vm.joinTextBlock(block.id, up = true); close() },
                        )
                        if (vm.joinableNeighbour(block.id, up = false)) DropdownMenuItem(
                            text = { Text(stringResource(R.string.join_with_below)) },
                            leadingIcon = { Icon(Icons.Filled.VerticalAlignBottom, null) },
                            onClick = { vm.joinTextBlock(block.id, up = false); close() },
                        )
                    }
                    is ImageBlock -> listOf(
                        R.string.image_small to 0.33f,
                        R.string.image_medium to 0.5f,
                        R.string.image_large to 0.75f,
                        R.string.image_full to 1f,
                    ).forEach { (label, w) ->
                        DropdownMenuItem(
                            text = { Text(stringResource(label)) },
                            trailingIcon = { if (abs(block.width - w) < 0.01f) Icon(Icons.Filled.Check, null) },
                            onClick = { vm.updateBlock(block.copy(width = w)); close() },
                        )
                    }
                    is TableBlock -> {
                        DropdownMenuItem(
                            text = { Text(stringResource(R.string.table_header)) },
                            leadingIcon = { Checkbox(checked = block.header, onCheckedChange = null) },
                            onClick = { vm.updateBlock(block.copy(header = !block.header)); close() },
                        )
                    }
                    else -> Unit
                }
                if (block is ListBlock || block is ChecklistBlock || block is TableBlock || block is ImageBlock || block is TextBlock) HorizontalDivider()
                DropdownMenuItem(
                    text = { Text(stringResource(R.string.move_up)) },
                    leadingIcon = { Icon(Icons.Outlined.KeyboardArrowUp, null) },
                    enabled = index > 0,
                    onClick = { vm.moveBlock(block.id, -1); close() },
                )
                DropdownMenuItem(
                    text = { Text(stringResource(R.string.move_down)) },
                    leadingIcon = { Icon(Icons.Outlined.KeyboardArrowDown, null) },
                    enabled = index < count - 1,
                    onClick = { vm.moveBlock(block.id, 1); close() },
                )
                DropdownMenuItem(
                    text = { Text(stringResource(R.string.delete_block), color = MaterialTheme.colorScheme.error) },
                    leadingIcon = { Icon(Icons.Outlined.Delete, null, tint = MaterialTheme.colorScheme.error) },
                    onClick = { vm.removeBlock(block.id); close() },
                )
            }
        }
    }
}

@Composable
private fun TextEditor(block: TextBlock, vm: NoteViewModel) {
    val requester = remember { FocusRequester() }
    RichTextField(
        state = vm.richState(block),
        placeholder = stringResource(R.string.write_something),
        onChange = vm::markDirty,
        modifier = Modifier.fillMaxWidth().focusRequester(requester).padding(vertical = 8.dp),
    )
    FocusOnRequest(block.id, vm.focusRequest, requester, vm::consumeFocus)
}

@Composable
private fun ListEditor(block: ListBlock, vm: NoteViewModel) {
    Column {
        block.items.forEachIndexed { i, item ->
            key(item.id) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        if (block.ordered) "${i + 1}." else "•",
                        style = MaterialTheme.typography.bodyLarge,
                        color = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.width(28.dp),
                    )
                    ItemField(
                        itemId = item.id,
                        text = item.text,
                        placeholder = stringResource(R.string.list_item),
                        vm = vm,
                        onTextChange = { vm.onItemTextChange(block.id, item.id, it) },
                        onBackspaceEmpty = { vm.onItemBackspaceEmpty(block.id, item.id) },
                        onRemove = { vm.removeItem(block.id, item.id) },
                        modifier = Modifier.weight(1f),
                    )
                }
            }
        }
    }
}

@Composable
private fun ChecklistEditor(block: ChecklistBlock, vm: NoteViewModel) {
    Column {
        block.items.forEach { item ->
            key(item.id) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Checkbox(checked = item.checked, onCheckedChange = { vm.toggleDraftItem(block.id, item.id) })
                    ItemField(
                        itemId = item.id,
                        text = item.text,
                        placeholder = stringResource(R.string.todo_item),
                        vm = vm,
                        onTextChange = { vm.onItemTextChange(block.id, item.id, it) },
                        onBackspaceEmpty = { vm.onItemBackspaceEmpty(block.id, item.id) },
                        onRemove = { vm.removeItem(block.id, item.id) },
                        textStyle = MaterialTheme.typography.bodyLarge.copy(
                            textDecoration = if (item.checked) TextDecoration.LineThrough else null,
                            color = if (item.checked) MaterialTheme.colorScheme.onSurfaceVariant else MaterialTheme.colorScheme.onSurface,
                        ),
                        modifier = Modifier.weight(1f),
                    )
                }
            }
        }
    }
}

@Composable
private fun ItemField(
    itemId: String,
    text: String,
    placeholder: String,
    vm: NoteViewModel,
    onTextChange: (String) -> Unit,
    onBackspaceEmpty: () -> Unit,
    onRemove: () -> Unit,
    modifier: Modifier = Modifier,
    textStyle: TextStyle = MaterialTheme.typography.bodyLarge,
) {
    val requester = remember { FocusRequester() }
    var focused by remember { mutableStateOf(false) }
    Row(modifier, verticalAlignment = Alignment.CenterVertically) {
        PlainTextField(
            value = text,
            onValueChange = onTextChange,
            placeholder = placeholder,
            textStyle = textStyle,
            keyboardOptions = SentenceKeyboard,
            modifier = Modifier
                .weight(1f)
                .focusRequester(requester)
                .onFocusChanged { focused = it.isFocused }
                .onPreviewKeyEvent {
                    if (it.type == KeyEventType.KeyDown && it.key == Key.Backspace && text.isEmpty()) {
                        onBackspaceEmpty()
                        true
                    } else false
                }
                .padding(vertical = 6.dp),
        )
        if (focused) {
            IconButton(onClick = onRemove, modifier = Modifier.size(28.dp)) {
                Icon(Icons.Filled.Close, stringResource(R.string.remove), modifier = Modifier.size(16.dp))
            }
        }
    }
    FocusOnRequest(itemId, vm.focusRequest, requester, vm::consumeFocus)
}

@Composable
private fun ImageEditor(block: ImageBlock, vm: NoteViewModel) {
    val current by rememberUpdatedState(block)
    // Width while the handle is being dragged; committed to the note when the drag ends.
    var dragWidth by remember { mutableStateOf<Float?>(null) }
    val width = dragWidth ?: block.width
    val colors = MaterialTheme.colorScheme
    Column(Modifier.fillMaxWidth().padding(vertical = 4.dp)) {
        BoxWithConstraints(Modifier.fillMaxWidth(), contentAlignment = Alignment.TopStart) {
            val fullPx = constraints.maxWidth.toFloat()
            Box(Modifier.fillMaxWidth(width.coerceIn(MinImageWidth, 1f))) {
                AsyncImage(
                    model = vm.fileFor(block.path),
                    contentDescription = null,
                    contentScale = ContentScale.FillWidth,
                    modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)),
                )
                // Drag the corner handle to resize the image.
                Box(
                    Modifier
                        .align(Alignment.BottomEnd)
                        .padding(6.dp)
                        .size(36.dp)
                        .clip(CircleShape)
                        .background(colors.primary)
                        .pointerInput(fullPx) {
                            detectDragGestures(
                                onDragStart = { dragWidth = current.width },
                                onDragEnd = {
                                    dragWidth?.let { vm.updateBlock(current.copy(width = it)) }
                                    dragWidth = null
                                },
                                onDragCancel = { dragWidth = null },
                                onDrag = { change, amount ->
                                    change.consume()
                                    val w = dragWidth ?: current.width
                                    // The image is aligned to the left, so its right edge follows the finger.
                                    dragWidth = ((w * fullPx + amount.x) / fullPx).coerceIn(MinImageWidth, 1f)
                                },
                            )
                        },
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(
                        Icons.Filled.OpenInFull,
                        contentDescription = stringResource(R.string.image_resize),
                        tint = colors.onPrimary,
                        modifier = Modifier.size(18.dp),
                    )
                }
                if (dragWidth != null) {
                    Text(
                        "${(width * 100).roundToInt()}%",
                        style = MaterialTheme.typography.labelLarge,
                        color = colors.onPrimary,
                        modifier = Modifier
                            .align(Alignment.TopStart)
                            .padding(8.dp)
                            .clip(RoundedCornerShape(8.dp))
                            .background(colors.primary)
                            .padding(horizontal = 8.dp, vertical = 2.dp),
                    )
                }
            }
        }
        PlainTextField(
            value = block.caption,
            onValueChange = { vm.updateBlock(block.copy(caption = it.replace("\n", " "))) },
            placeholder = stringResource(R.string.caption),
            textStyle = MaterialTheme.typography.bodySmall,
            modifier = Modifier.fillMaxWidth().padding(top = 6.dp),
        )
    }
}

private val HandleSize = 32.dp

private data class TableSelection(val isRow: Boolean, val index: Int)
private data class TableDrag(val isRow: Boolean, val index: Int, val offset: Float)

/** Where a row/column dragged by [offset] px from [start] lands, given the sizes of all rows/columns. */
private fun dropIndex(start: Int, offset: Float, sizes: List<Float>): Int {
    var index = start
    var remaining = offset
    if (offset > 0) {
        while (index < sizes.lastIndex && remaining > sizes[index + 1] / 2) { remaining -= sizes[index + 1]; index++ }
    } else {
        while (index > 0 && -remaining > sizes[index - 1] / 2) { remaining += sizes[index - 1]; index-- }
    }
    return index
}

/**
 * Editable table. Each row and column has a grip handle: tap it to select the row/column and open its
 * menu (insert before/after, move, delete), or drag it to move the row/column elsewhere.
 */
@Composable
fun TableEditor(block: TableBlock, onChange: (TableBlock) -> Unit) {
    val current by rememberUpdatedState(block)
    val change by rememberUpdatedState(onChange)
    var selection by remember { mutableStateOf<TableSelection?>(null) }
    var drag by remember { mutableStateOf<TableDrag?>(null) }
    val rowHeights = remember { mutableStateMapOf<Int, Float>() }
    val cellWidthPx = with(LocalDensity.current) { TableCellWidth.toPx() }
    val colors = MaterialTheme.colorScheme
    val columns = block.columnCount

    fun handleCallbacks(isRow: Boolean, index: Int) = HandleCallbacks(
        onSelect = { selection = TableSelection(isRow, index) },
        onDismiss = { selection = null },
        onDragStart = { selection = null; drag = TableDrag(isRow, index, 0f) },
        onDrag = { delta -> drag?.let { drag = it.copy(offset = it.offset + delta) } },
        onDragEnd = {
            drag?.let { d ->
                val sizes = if (d.isRow) List(current.rows.size) { rowHeights[it] ?: 0f } else List(current.columnCount) { cellWidthPx }
                val to = dropIndex(d.index, d.offset, sizes)
                if (to != d.index) change(if (d.isRow) current.moveRow(d.index, to) else current.moveColumn(d.index, to))
            }
            drag = null
        },
        onDragCancel = { drag = null },
        onInsertBefore = { selection = null; change(if (isRow) current.insertRow(index) else current.insertColumn(index)) },
        onInsertAfter = { selection = null; change(if (isRow) current.insertRow(index + 1) else current.insertColumn(index + 1)) },
        onMoveBefore = { selection = null; change(if (isRow) current.moveRow(index, index - 1) else current.moveColumn(index, index - 1)) },
        onMoveAfter = { selection = null; change(if (isRow) current.moveRow(index, index + 1) else current.moveColumn(index, index + 1)) },
        onDelete = { selection = null; change(if (isRow) current.deleteRow(index) else current.deleteColumn(index)) },
    )

    Column(Modifier.padding(vertical = 4.dp)) {
        Box(Modifier.horizontalScroll(rememberScrollState())) {
            Column {
                // Column handles
                Row {
                    Spacer(Modifier.width(HandleSize))
                    for (c in 0 until columns) {
                        val dragging = drag?.let { !it.isRow && it.index == c } == true
                        TableHandle(
                            isRow = false, index = c, count = columns,
                            selected = selection == TableSelection(false, c), dragging = dragging,
                            callbacks = handleCallbacks(false, c),
                            modifier = Modifier
                                .width(TableCellWidth)
                                .height(HandleSize)
                                .zIndex(if (dragging) 1f else 0f)
                                .graphicsLayer { translationX = if (dragging) drag?.offset ?: 0f else 0f },
                        )
                    }
                }
                block.rows.forEachIndexed { r, row ->
                    val rowDragging = drag?.let { it.isRow && it.index == r } == true
                    val rowSelected = selection == TableSelection(true, r)
                    Row(
                        Modifier
                            .height(IntrinsicSize.Min)
                            .onSizeChanged { rowHeights[r] = it.height.toFloat() }
                            .zIndex(if (rowDragging) 1f else 0f)
                            .graphicsLayer {
                                translationY = if (rowDragging) drag?.offset ?: 0f else 0f
                                shadowElevation = if (rowDragging) 8f else 0f
                            }
                    ) {
                        TableHandle(
                            isRow = true, index = r, count = block.rows.size,
                            selected = rowSelected, dragging = rowDragging,
                            callbacks = handleCallbacks(true, r),
                            modifier = Modifier.width(HandleSize).fillMaxHeight(),
                        )
                        row.forEachIndexed { c, cell ->
                            val colDragging = drag?.let { !it.isRow && it.index == c } == true
                            val highlighted = rowSelected || rowDragging || colDragging || selection == TableSelection(false, c)
                            val isHeader = block.header && r == 0
                            Box(
                                Modifier
                                    .width(TableCellWidth)
                                    .fillMaxHeight()
                                    .zIndex(if (colDragging) 1f else 0f)
                                    .graphicsLayer { translationX = if (colDragging) drag?.offset ?: 0f else 0f }
                                    .background(
                                        when {
                                            highlighted -> colors.primaryContainer
                                            isHeader -> colors.surfaceVariant
                                            else -> colors.surface
                                        }
                                    )
                                    .border(0.5.dp, colors.outlineVariant)
                            ) {
                                PlainTextField(
                                    value = cell,
                                    onValueChange = { onChange(block.withCell(r, c, it)) },
                                    textStyle = MaterialTheme.typography.bodyMedium.copy(
                                        fontWeight = if (isHeader) FontWeight.Bold else null,
                                    ),
                                    modifier = Modifier.fillMaxWidth().padding(8.dp),
                                )
                            }
                        }
                    }
                }
            }
        }
        Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
            TextButton(onClick = { onChange(block.addRow()) }) {
                Icon(Icons.Filled.Add, null, modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(6.dp))
                Text(stringResource(R.string.add_row))
            }
            TextButton(onClick = { onChange(block.addColumn()) }) {
                Icon(Icons.Filled.Add, null, modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(6.dp))
                Text(stringResource(R.string.add_column))
            }
        }
    }
}

private class HandleCallbacks(
    val onSelect: () -> Unit,
    val onDismiss: () -> Unit,
    val onDragStart: () -> Unit,
    val onDrag: (Float) -> Unit,
    val onDragEnd: () -> Unit,
    val onDragCancel: () -> Unit,
    val onInsertBefore: () -> Unit,
    val onInsertAfter: () -> Unit,
    val onMoveBefore: () -> Unit,
    val onMoveAfter: () -> Unit,
    val onDelete: () -> Unit,
)

@Composable
private fun TableHandle(
    isRow: Boolean,
    index: Int,
    count: Int,
    selected: Boolean,
    dragging: Boolean,
    callbacks: HandleCallbacks,
    modifier: Modifier = Modifier,
) {
    val colors = MaterialTheme.colorScheme
    val cb by rememberUpdatedState(callbacks)
    val label = stringResource(if (isRow) R.string.table_row_n else R.string.table_column_n, index + 1)
    Box(modifier) {
        Box(
            Modifier
                .fillMaxSize()
                .pointerInput(isRow) {
                    detectDragGestures(
                        onDragStart = { cb.onDragStart() },
                        onDragEnd = { cb.onDragEnd() },
                        onDragCancel = { cb.onDragCancel() },
                        onDrag = { change, amount ->
                            change.consume()
                            cb.onDrag(if (isRow) amount.y else amount.x)
                        },
                    )
                }
                .clickable(onClickLabel = label) { cb.onSelect() }
                .background(if (selected || dragging) colors.primaryContainer else Color.Transparent),
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                Icons.Filled.DragIndicator,
                contentDescription = label,
                tint = if (selected || dragging) colors.onPrimaryContainer else colors.onSurfaceVariant,
                modifier = Modifier.size(18.dp).rotate(if (isRow) 0f else 90f),
            )
        }
        DropdownMenu(expanded = selected, onDismissRequest = { cb.onDismiss() }) {
            DropdownMenuItem(
                text = { Text(stringResource(if (isRow) R.string.row_insert_above else R.string.col_insert_left)) },
                onClick = { cb.onInsertBefore() },
            )
            DropdownMenuItem(
                text = { Text(stringResource(if (isRow) R.string.row_insert_below else R.string.col_insert_right)) },
                onClick = { cb.onInsertAfter() },
            )
            HorizontalDivider()
            DropdownMenuItem(
                text = { Text(stringResource(if (isRow) R.string.row_move_up else R.string.col_move_left)) },
                enabled = index > 0,
                onClick = { cb.onMoveBefore() },
            )
            DropdownMenuItem(
                text = { Text(stringResource(if (isRow) R.string.row_move_down else R.string.col_move_right)) },
                enabled = index < count - 1,
                onClick = { cb.onMoveAfter() },
            )
            HorizontalDivider()
            DropdownMenuItem(
                text = { Text(stringResource(if (isRow) R.string.row_delete else R.string.col_delete), color = colors.error) },
                leadingIcon = { Icon(Icons.Outlined.Delete, null, tint = colors.error) },
                enabled = count > 1,
                onClick = { cb.onDelete() },
            )
        }
    }
}
