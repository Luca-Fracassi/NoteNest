package com.notenest.app.ui.note

import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.material3.IconButton
import androidx.compose.material.icons.filled.HorizontalSplit
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.FormatListBulleted
import androidx.compose.material.icons.filled.Block
import androidx.compose.material.icons.filled.Checklist
import androidx.compose.material.icons.filled.FormatListNumbered
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.FormatBold
import androidx.compose.material.icons.filled.FormatColorFill
import androidx.compose.material.icons.filled.FormatColorText
import androidx.compose.material.icons.filled.FormatItalic
import androidx.compose.material.icons.filled.FormatSize
import androidx.compose.material.icons.filled.FormatStrikethrough
import androidx.compose.material.icons.filled.FormatUnderlined
import androidx.compose.material.icons.filled.InsertLink
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.IconToggleButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.mohamedrejeb.richeditor.model.RichTextState
import com.mohamedrejeb.richeditor.ui.BasicRichText
import com.mohamedrejeb.richeditor.ui.BasicRichTextEditor
import com.notenest.app.R
import kotlinx.coroutines.flow.drop

// --- Palette ------------------------------------------------------------------

/** Text sizes offered; null = the normal body size (no size span). */
private enum class TextSizeOption(val labelRes: Int, val size: TextUnit?) {
    SMALL(R.string.size_small, 14.sp),
    NORMAL(R.string.size_normal, null),
    LARGE(R.string.size_large, 20.sp),
    TITLE(R.string.size_title, 26.sp),
}

/** Mid-tone text colors, readable on both the light and the dark theme. */
private val TextColors = listOf(
    Color(0xFFE53935), Color(0xFFF57C00), Color(0xFF43A047),
    Color(0xFF1E88E5), Color(0xFF8E24AA), Color(0xFF757575),
)

/** Semi-transparent highlights, so the text stays readable on both themes. */
private val HighlightColors = listOf(
    Color(0x80FDD835), Color(0x8066BB6A), Color(0x8042A5F5),
    Color(0x80F06292), Color(0x80FFA726), Color(0x80AB47BC),
)

// --- Editor & viewer --------------------------------------------------------------

/** Editable formatted text of a text block. */
@Composable
fun RichTextField(
    state: RichTextState,
    placeholder: String,
    onChange: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = MaterialTheme.colorScheme
    val style = MaterialTheme.typography.bodyLarge.copy(color = colors.onSurface)
    SideEffect { state.config.linkColor = colors.primary }
    LaunchedEffect(state) {
        snapshotFlow { state.annotatedString }.drop(1).collect { onChange() }
    }
    BasicRichTextEditor(
        state = state,
        modifier = modifier,
        textStyle = style,
        cursorBrush = SolidColor(colors.primary),
        keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences),
        decorationBox = { inner ->
            Box {
                if (state.annotatedString.text.isEmpty()) {
                    Text(placeholder, style = style.copy(color = colors.onSurfaceVariant.copy(alpha = 0.6f)))
                }
                inner()
            }
        },
    )
}

/** Read-only formatted text; links open in the browser (or the app that handles them). */
@Composable
fun RichTextView(html: String) {
    val colors = MaterialTheme.colorScheme
    val state = remember(html) { RichTextState().setHtml(html) }
    SideEffect { state.config.linkColor = colors.primary }
    SelectionContainer {
        BasicRichText(state = state, style = MaterialTheme.typography.bodyLarge.copy(color = colors.onSurface))
    }
}

// --- Formatting bar -----------------------------------------------------------------

/** Shown under the insert bar while a text block is being edited. */
@Composable
fun TextFormatBar(state: RichTextState, onLink: () -> Unit, onToList: (NewBlockType) -> Unit, onSplit: () -> Unit) {
    val current = state.currentSpanStyle
    // The buttons share the width of the screen (36–44dp each), so all of them fit on most phones;
    // on very narrow ones the bar still scrolls.
    BoxWithConstraints(Modifier.fillMaxWidth()) {
    val buttonSize = ((maxWidth - 4.dp) / FormatButtonCount).coerceIn(36.dp, 44.dp)
    Surface(color = MaterialTheme.colorScheme.surfaceContainerHigh) {
      CompositionLocalProvider(LocalFormatButtonSize provides buttonSize) {
        Row(
            modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(horizontal = 2.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            SizeMenu(state)
            FormatToggle(Icons.Filled.FormatBold, R.string.format_bold, current.fontWeight == FontWeight.Bold) {
                state.toggleSpanStyle(SpanStyle(fontWeight = FontWeight.Bold))
            }
            FormatToggle(Icons.Filled.FormatItalic, R.string.format_italic, current.fontStyle == FontStyle.Italic) {
                state.toggleSpanStyle(SpanStyle(fontStyle = FontStyle.Italic))
            }
            FormatToggle(
                Icons.Filled.FormatUnderlined, R.string.format_underline,
                current.textDecoration?.contains(TextDecoration.Underline) == true,
            ) { state.toggleSpanStyle(SpanStyle(textDecoration = TextDecoration.Underline)) }
            FormatToggle(
                Icons.Filled.FormatStrikethrough, R.string.format_strikethrough,
                current.textDecoration?.contains(TextDecoration.LineThrough) == true,
            ) { state.toggleSpanStyle(SpanStyle(textDecoration = TextDecoration.LineThrough)) }
            ColorMenu(
                icon = Icons.Filled.FormatColorText,
                labelRes = R.string.format_text_color,
                noneRes = R.string.color_default,
                colors = TextColors,
                selected = current.color,
                onPick = { color ->
                    if (current.color != Color.Unspecified) state.removeSpanStyle(SpanStyle(color = current.color))
                    if (color != null) state.addSpanStyle(SpanStyle(color = color))
                },
            )
            ColorMenu(
                icon = Icons.Filled.FormatColorFill,
                labelRes = R.string.format_highlight,
                noneRes = R.string.color_none,
                colors = HighlightColors,
                selected = current.background,
                onPick = { color ->
                    if (current.background != Color.Unspecified) state.removeSpanStyle(SpanStyle(background = current.background))
                    if (color != null) state.addSpanStyle(SpanStyle(background = color))
                },
            )
            FormatToggle(Icons.Filled.InsertLink, R.string.format_link, state.isLink, onClick = onLink)
            ToListMenu(onToList)
            // Splits the block at the cursor, e.g. to put an image or a table in between.
            IconButton(onClick = onSplit, modifier = Modifier.size(buttonSize)) {
                Icon(Icons.Filled.HorizontalSplit, stringResource(R.string.split_text_here), Modifier.size(FormatIconSize))
            }
        }
      }
    }
    }
}

/** Buttons in the formatting bar: size, bold, italic, underline, strikethrough, 2 colours, link, list, split. */
private const val FormatButtonCount = 10
private val FormatIconSize = 22.dp
private val LocalFormatButtonSize = compositionLocalOf { 44.dp }

@Composable
private fun FormatToggle(icon: ImageVector, labelRes: Int, checked: Boolean, onClick: () -> Unit) {
    val colors = MaterialTheme.colorScheme
    IconToggleButton(
        checked = checked,
        onCheckedChange = { onClick() },
        modifier = Modifier.size(LocalFormatButtonSize.current),
        colors = IconButtonDefaults.iconToggleButtonColors(
            checkedContainerColor = colors.secondaryContainer,
            checkedContentColor = colors.onSecondaryContainer,
        ),
    ) { Icon(icon, contentDescription = stringResource(labelRes), modifier = Modifier.size(FormatIconSize)) }
}

/** Turns the selected lines into a bulleted, numbered or to-do list. */
@Composable
private fun ToListMenu(onToList: (NewBlockType) -> Unit) {
    var open by remember { mutableStateOf(false) }
    Box {
        FormatToggle(Icons.AutoMirrored.Filled.FormatListBulleted, R.string.format_to_list, false) { open = true }
        DropdownMenu(expanded = open, onDismissRequest = { open = false }) {
            listOf(
                Triple(NewBlockType.BULLETS, R.string.block_bullets, Icons.AutoMirrored.Filled.FormatListBulleted),
                Triple(NewBlockType.NUMBERED, R.string.block_numbered, Icons.Filled.FormatListNumbered),
                Triple(NewBlockType.CHECKLIST, R.string.block_checklist, Icons.Filled.Checklist),
            ).forEach { (kind, label, icon) ->
                DropdownMenuItem(
                    text = { Text(stringResource(label)) },
                    leadingIcon = { Icon(icon, null) },
                    onClick = { open = false; onToList(kind) },
                )
            }
        }
    }
}

@Composable
private fun SizeMenu(state: RichTextState) {
    var open by remember { mutableStateOf(false) }
    val currentSize = state.currentSpanStyle.fontSize
    Box {
        FormatToggle(Icons.Filled.FormatSize, R.string.format_size, currentSize != TextUnit.Unspecified) { open = true }
        DropdownMenu(expanded = open, onDismissRequest = { open = false }) {
            TextSizeOption.entries.forEach { option ->
                val selected = if (option.size == null) currentSize == TextUnit.Unspecified else currentSize == option.size
                DropdownMenuItem(
                    text = {
                        Text(
                            stringResource(option.labelRes),
                            style = MaterialTheme.typography.bodyLarge.copy(fontSize = option.size ?: 16.sp),
                        )
                    },
                    trailingIcon = { if (selected) Icon(Icons.Filled.Check, null) },
                    onClick = {
                        open = false
                        if (currentSize != TextUnit.Unspecified) state.removeSpanStyle(SpanStyle(fontSize = currentSize))
                        option.size?.let { state.addSpanStyle(SpanStyle(fontSize = it)) }
                    },
                )
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun ColorMenu(
    icon: ImageVector,
    labelRes: Int,
    noneRes: Int,
    colors: List<Color>,
    selected: Color,
    onPick: (Color?) -> Unit,
) {
    var open by remember { mutableStateOf(false) }
    Box {
        FormatToggle(icon, labelRes, selected != Color.Unspecified) { open = true }
        DropdownMenu(expanded = open, onDismissRequest = { open = false }) {
            Column(Modifier.padding(horizontal = 12.dp, vertical = 4.dp)) {
                Text(stringResource(labelRes), style = MaterialTheme.typography.labelLarge)
                Spacer(Modifier.height(8.dp))
                FlowRow(
                    modifier = Modifier.width(184.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    val noneLabel = stringResource(noneRes)
                    Swatch(Color.Transparent, selected == Color.Unspecified, noneLabel) { open = false; onPick(null) }
                    colors.forEachIndexed { i, c ->
                        Swatch(c, selected == c, stringResource(R.string.color_n, i + 1)) { open = false; onPick(c) }
                    }
                }
                Spacer(Modifier.height(4.dp))
            }
        }
    }
}

@Composable
private fun Swatch(color: Color, selected: Boolean, label: String, onClick: () -> Unit) {
    val scheme = MaterialTheme.colorScheme
    Box(
        modifier = Modifier
            .size(40.dp)
            .clip(CircleShape)
            .background(color)
            .border(if (selected) 3.dp else 1.dp, if (selected) scheme.onSurface else scheme.outlineVariant, CircleShape)
            .clickable(onClickLabel = label, onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        if (color == Color.Transparent) Icon(Icons.Filled.Block, contentDescription = label, tint = scheme.onSurfaceVariant)
        else if (selected) Icon(Icons.Filled.Check, null, tint = scheme.onSurface)
    }
}

// --- Link dialog ----------------------------------------------------------------------

/** Adds a link to the selection (or inserts a new linked text), or edits/removes an existing link. */
@Composable
fun LinkDialog(state: RichTextState, onDismiss: () -> Unit) {
    val editing = state.isLink
    val hasSelection = !state.selection.collapsed
    var text by remember { mutableStateOf("") }
    var url by remember { mutableStateOf(state.selectedLinkUrl ?: "https://") }
    val needsText = !editing && !hasSelection
    val valid = url.trim().let { it.isNotEmpty() && it != "https://" } && (!needsText || text.isNotBlank())

    fun normalized(): String = url.trim().let { if ("://" in it || it.startsWith("mailto:") || it.startsWith("tel:")) it else "https://$it" }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(if (editing) R.string.link_edit else R.string.link_add)) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                if (needsText) {
                    OutlinedTextField(
                        value = text, onValueChange = { text = it }, singleLine = true,
                        label = { Text(stringResource(R.string.link_text)) }, modifier = Modifier.fillMaxWidth(),
                    )
                }
                OutlinedTextField(
                    value = url, onValueChange = { url = it }, singleLine = true,
                    label = { Text(stringResource(R.string.link_url)) },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Uri),
                    modifier = Modifier.fillMaxWidth(),
                )
            }
        },
        confirmButton = {
            TextButton(enabled = valid, onClick = {
                when {
                    editing -> state.updateLink(normalized())
                    hasSelection -> state.addLinkToSelection(normalized())
                    else -> state.addLink(text.trim(), normalized())
                }
                onDismiss()
            }) { Text(stringResource(R.string.save)) }
        },
        dismissButton = {
            Row {
                if (editing) {
                    TextButton(onClick = { state.removeLink(); onDismiss() }) {
                        Text(stringResource(R.string.remove), color = MaterialTheme.colorScheme.error)
                    }
                }
                TextButton(onClick = onDismiss) { Text(stringResource(R.string.cancel)) }
            }
        },
    )
}
