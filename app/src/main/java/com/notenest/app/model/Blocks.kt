package com.notenest.app.model

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.decodeFromString
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import java.util.UUID

fun newId(): String = UUID.randomUUID().toString()

/**
 * A note is an ordered list of blocks. Every block type can appear any number of times
 * and in any order, so a single note can mix text, lists, to-dos, images, tables and files.
 */
@Serializable
sealed interface Block {
    val id: String
}

/**
 * Formatted text. [text] is the plain text (used for previews and empty checks);
 * [html] holds the formatting (size, bold, italic, underline, strikethrough, colors, links).
 * Notes written before formatting existed have only [text].
 */
@Serializable
@SerialName("text")
data class TextBlock(
    override val id: String = newId(),
    val text: String = "",
    val html: String? = null,
) : Block

/** Bulleted (ordered = false) or numbered (ordered = true) list. */
@Serializable
@SerialName("list")
data class ListBlock(
    override val id: String = newId(),
    val ordered: Boolean = false,
    val items: List<ListItem> = listOf(ListItem()),
) : Block

@Serializable
@SerialName("checklist")
data class ChecklistBlock(
    override val id: String = newId(),
    val items: List<CheckItem> = listOf(CheckItem()),
) : Block

/** [path] is a file name inside the app's private attachments directory. */
@Serializable
@SerialName("image")
data class ImageBlock(
    override val id: String = newId(),
    val path: String,
    val caption: String = "",
    /** Displayed width as a fraction of the note width (0.25–1). */
    val width: Float = 1f,
) : Block

@Serializable
@SerialName("table")
data class TableBlock(
    override val id: String = newId(),
    val rows: List<List<String>> = List(3) { List(3) { "" } },
    val header: Boolean = true,
) : Block

/** [path] is a file name inside the app's private attachments directory. */
@Serializable
@SerialName("file")
data class FileBlock(
    override val id: String = newId(),
    val path: String,
    val name: String,
    val mimeType: String,
    val size: Long,
) : Block

/**
 * A place, picked in a maps app (shared to NoteNest) or pasted as a link: [name] is shown as a link that
 * opens [url] in the maps app. [name] may be empty when the maps app didn't send one.
 */
@Serializable
@SerialName("location")
data class LocationBlock(
    override val id: String = newId(),
    val name: String = "",
    val address: String = "",
    val url: String,
) : Block

@Serializable
data class ListItem(
    val id: String = newId(),
    val text: String = "",
)

@Serializable
data class CheckItem(
    val id: String = newId(),
    val text: String = "",
    val checked: Boolean = false,
)

object BlockCodec {
    private val json = Json {
        ignoreUnknownKeys = true
        encodeDefaults = true
        classDiscriminator = "type"
    }

    fun encode(blocks: List<Block>): String = json.encodeToString<List<Block>>(blocks)

    fun decodeOrNull(content: String): List<Block>? =
        runCatching { json.decodeFromString<List<Block>>(content) }.getOrNull()

    fun decode(content: String): List<Block> = decodeOrNull(content) ?: emptyList()
}

fun Block.isBlank(): Boolean = when (this) {
    is TextBlock -> text.isBlank()
    is ListBlock -> items.all { it.text.isBlank() }
    is ChecklistBlock -> items.all { it.text.isBlank() }
    is TableBlock -> rows.all { row -> row.all { it.isBlank() } }
    is ImageBlock, is FileBlock, is LocationBlock -> false
}

fun Block.filePaths(): List<String> = when (this) {
    is ImageBlock -> listOf(path)
    is FileBlock -> listOf(path)
    else -> emptyList()
}

/** Plain-text preview of the note, used e.g. in notifications. */
fun List<Block>.previewText(): String? {
    for (block in this) {
        val text = when (block) {
            is TextBlock -> block.text
            is ListBlock -> block.items.firstOrNull { it.text.isNotBlank() }?.text
            is ChecklistBlock -> block.items.firstOrNull { it.text.isNotBlank() }?.text
            else -> null
        }
        if (!text.isNullOrBlank()) return text.trim().lineSequence().first()
    }
    return null
}

// --- Table helpers ---------------------------------------------------------

val TableBlock.columnCount: Int get() = rows.maxOfOrNull { it.size } ?: 0

fun TableBlock.withCell(row: Int, col: Int, value: String): TableBlock =
    copy(rows = rows.mapIndexed { r, cells ->
        if (r != row) cells else cells.mapIndexed { c, v -> if (c == col) value else v }
    })

fun TableBlock.addRow(): TableBlock = copy(rows = rows + listOf(List(columnCount.coerceAtLeast(1)) { "" }))

fun TableBlock.addColumn(): TableBlock = copy(rows = rows.map { it + "" })

fun TableBlock.insertRow(at: Int): TableBlock =
    copy(rows = rows.toMutableList().apply { add(at.coerceIn(0, size), List(columnCount.coerceAtLeast(1)) { "" }) })

fun TableBlock.insertColumn(at: Int): TableBlock =
    copy(rows = rows.map { r -> r.toMutableList().apply { add(at.coerceIn(0, size), "") } })

/** A table always keeps at least one row. */
fun TableBlock.deleteRow(index: Int): TableBlock =
    if (rows.size <= 1 || index !in rows.indices) this else copy(rows = rows.filterIndexed { i, _ -> i != index })

/** A table always keeps at least one column. */
fun TableBlock.deleteColumn(index: Int): TableBlock =
    if (columnCount <= 1 || index !in 0 until columnCount) this
    else copy(rows = rows.map { r -> r.filterIndexed { i, _ -> i != index } })

fun TableBlock.moveRow(from: Int, to: Int): TableBlock =
    if (from == to || from !in rows.indices || to !in rows.indices) this
    else copy(rows = rows.toMutableList().apply { add(to, removeAt(from)) })

fun TableBlock.moveColumn(from: Int, to: Int): TableBlock =
    if (from == to || from !in 0 until columnCount || to !in 0 until columnCount) this
    else copy(rows = rows.map { r -> if (from < r.size && to < r.size) r.toMutableList().apply { add(to, removeAt(from)) } else r })
