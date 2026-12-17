package com.notenest.app.share

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.Typeface
import android.graphics.pdf.PdfDocument
import androidx.exifinterface.media.ExifInterface
import android.text.Layout
import android.text.SpannableStringBuilder
import android.text.Spanned
import android.text.StaticLayout
import android.text.TextPaint
import android.text.style.AbsoluteSizeSpan
import android.text.style.BackgroundColorSpan
import android.text.style.ForegroundColorSpan
import android.text.style.StrikethroughSpan
import android.text.style.StyleSpan
import android.text.style.URLSpan
import android.text.style.UnderlineSpan
import com.notenest.app.model.Block
import com.notenest.app.model.ChecklistBlock
import com.notenest.app.model.FileBlock
import com.notenest.app.model.ImageBlock
import com.notenest.app.model.ListBlock
import com.notenest.app.model.LocationBlock
import com.notenest.app.model.TableBlock
import com.notenest.app.model.TextBlock
import java.io.ByteArrayOutputStream
import java.io.File

/**
 * Lays a note out on A4 pages: formatted text, lists, to-dos, tables, images with captions and the names of
 * attached files. Links and to-do checkboxes that can be ticked are added afterwards with [PdfAnnotations],
 * since Android's PDF writer can only draw. With [tickableBoxes] false the checkboxes are just drawn.
 */
class NotePdf(
    private val imageFile: (String) -> File,
    private val labels: ExportLabels,
    private val tickableBoxes: Boolean = true,
) {

    private val pageWidth = 595
    private val pageHeight = 842
    private val margin = 48f
    private val contentWidth = pageWidth - 2 * margin
    private val bottom = pageHeight - margin

    // The app shows body text at 16sp; on paper that becomes 11pt.
    private val bodySize = 11f
    private val spToPt = bodySize / 16f
    private val textColor = Color.rgb(0x1F, 0x23, 0x28)
    private val mutedColor = Color.rgb(0x66, 0x6E, 0x78)
    private val lineColor = Color.rgb(0xC8, 0xCD, 0xD3)
    private val headerFill = Color.rgb(0xEE, 0xF1, 0xF4)
    private val linkColor = Color.rgb(0x1A, 0x5F, 0xB4)
    private val blockGap = 10f

    private val document = PdfDocument()
    private var page: PdfDocument.Page? = null
    private var pageIndex = -1
    private var y = margin
    private val links = mutableListOf<PdfLink>()
    private val checkboxes = mutableListOf<PdfCheckbox>()

    private val canvas: Canvas get() = page!!.canvas

    fun render(title: String, blocks: List<Block>): ByteArray {
        try {
            newPage()
            if (title.isNotBlank()) {
                val paint = textPaint(18f).apply { typeface = Typeface.DEFAULT_BOLD }
                drawLayout(layout(title.trim(), paint, contentWidth), margin)
                y += blockGap + 4f
            }
            var imageNumber = 0
            blocks.forEachIndexed { i, block ->
                if (i > 0) y += blockGap
                when (block) {
                    is TextBlock -> drawLayout(layout(spanned(NoteExport.runsOf(block)), textPaint(bodySize), contentWidth), margin)
                    is ListBlock -> drawList(block)
                    is ChecklistBlock -> drawChecklist(block)
                    is TableBlock -> drawTable(block)
                    is ImageBlock -> drawImage(block, ++imageNumber)
                    is LocationBlock -> drawPlace(block)
                    is FileBlock -> {
                        val paint = textPaint(bodySize).apply { color = mutedColor; typeface = Typeface.create(Typeface.DEFAULT, Typeface.ITALIC) }
                        drawLayout(layout("${labels.attachment}: ${block.name}", paint, contentWidth), margin)
                    }
                }
            }
            finishPage()
            val bytes = ByteArrayOutputStream().also { document.writeTo(it) }.toByteArray()
            document.close()
            if (links.isEmpty() && checkboxes.isEmpty()) return bytes
            return try {
                PdfAnnotations.add(bytes, links, checkboxes, pageHeight.toFloat())
            } catch (e: Exception) {
                // Without links the PDF is still fine; without the tickable checkboxes it has none, so it is
                // made again with drawn ones.
                if (checkboxes.isEmpty()) bytes
                else NotePdf(imageFile, labels, tickableBoxes = false).render(title, blocks)
            }
        } finally {
            document.close()
        }
    }

    // ---- pages ----

    private fun newPage() {
        finishPage()
        pageIndex++
        page = document.startPage(PdfDocument.PageInfo.Builder(pageWidth, pageHeight, pageIndex + 1).create())
        y = margin
    }

    private fun finishPage() {
        val current = page ?: return
        val paint = textPaint(8f).apply { color = mutedColor; textAlign = Paint.Align.CENTER }
        current.canvas.drawText("${pageIndex + 1}", pageWidth / 2f, pageHeight - margin / 2f, paint)
        document.finishPage(current)
        page = null
    }

    private fun ensureRoom(height: Float) {
        if (y + height > bottom && y > margin) newPage()
    }

    // ---- text ----

    private fun textPaint(size: Float) = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
        textSize = size
        color = textColor
    }

    private fun layout(text: CharSequence, paint: TextPaint, width: Float): StaticLayout =
        StaticLayout.Builder.obtain(text, 0, text.length, paint, width.toInt().coerceAtLeast(1))
            .setAlignment(Layout.Alignment.ALIGN_NORMAL)
            .setLineSpacing(0f, 1.15f)
            .setIncludePad(false)
            .build()

    private fun spanned(runs: List<RichRun>): CharSequence {
        val sb = SpannableStringBuilder()
        for (run in runs) {
            val start = sb.length
            sb.append(run.text)
            val end = sb.length
            if (start == end) continue
            fun span(what: Any) = sb.setSpan(what, start, end, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
            when {
                run.bold && run.italic -> span(StyleSpan(Typeface.BOLD_ITALIC))
                run.bold -> span(StyleSpan(Typeface.BOLD))
                run.italic -> span(StyleSpan(Typeface.ITALIC))
            }
            if (run.underline) span(UnderlineSpan())
            if (run.strike) span(StrikethroughSpan())
            run.sizeSp?.let { span(AbsoluteSizeSpan((it * spToPt).toInt().coerceAtLeast(5))) }
            run.background?.let { span(BackgroundColorSpan(it)) }
            if (run.href != null) {
                span(URLSpan(run.href))
                span(ForegroundColorSpan(run.color ?: linkColor))
                if (!run.underline) span(UnderlineSpan())
            } else {
                run.color?.let { span(ForegroundColorSpan(it)) }
            }
        }
        // Bare addresses written as text are linked too, as the app does when showing the note.
        Regex("""https?://[^\s<>"]+[^\s<>".,;:!?)\]]""").findAll(sb).forEach { m ->
            if (sb.getSpans(m.range.first, m.range.last + 1, URLSpan::class.java).isEmpty()) {
                sb.setSpan(URLSpan(m.value), m.range.first, m.range.last + 1, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
                sb.setSpan(ForegroundColorSpan(linkColor), m.range.first, m.range.last + 1, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
            }
        }
        return sb
    }

    /**
     * Draws [layout] at [x], continuing on new pages when it doesn't fit; [marker] is drawn beside the
     * first line (bullet, number or checkbox).
     */
    private fun drawLayout(layout: StaticLayout, x: Float, marker: ((Canvas, Float) -> Unit)? = null) {
        var line = 0
        while (line < layout.lineCount) {
            val top = layout.getLineTop(line)
            var end = line
            while (end < layout.lineCount && y + (layout.getLineBottom(end) - top) <= bottom) end++
            if (end == line) {
                if (y > margin) { newPage(); continue }
                end = line + 1 // A line taller than a page: draw it anyway.
            }
            val height = (layout.getLineBottom(end - 1) - top).toFloat()
            canvas.save()
            canvas.clipRect(0f, y, pageWidth.toFloat(), y + height)
            canvas.translate(x, y - top)
            layout.draw(canvas)
            canvas.restore()
            if (line == 0) marker?.invoke(canvas, y + layout.getLineBaseline(0) - top)
            collectLinks(layout, line, end, x, y - top)
            y += height
            line = end
            if (line < layout.lineCount) newPage()
        }
    }

    private fun collectLinks(layout: StaticLayout, firstLine: Int, endLine: Int, x: Float, dy: Float) {
        val text = layout.text as? Spanned ?: return
        val lineStart = layout.getLineStart(firstLine)
        val lineEnd = layout.getLineEnd(endLine - 1)
        for (span in text.getSpans(lineStart, lineEnd, URLSpan::class.java)) {
            val start = maxOf(text.getSpanStart(span), lineStart)
            val end = minOf(text.getSpanEnd(span), lineEnd)
            if (start >= end) continue
            for (line in layout.getLineForOffset(start)..layout.getLineForOffset(end - 1)) {
                if (line < firstLine || line >= endLine) continue
                val from = maxOf(start, layout.getLineStart(line))
                val to = minOf(end, layout.getLineEnd(line))
                val left = layout.getPrimaryHorizontal(from)
                val right = if (to >= layout.getLineEnd(line)) layout.getLineRight(line) else layout.getPrimaryHorizontal(to)
                if (right - left < 1f) continue
                links += PdfLink(
                    page = pageIndex,
                    left = x + minOf(left, right), right = x + maxOf(left, right),
                    top = dy + layout.getLineTop(line), bottom = dy + layout.getLineBottom(line),
                    url = span.url,
                )
            }
        }
    }

    // ---- blocks ----

    private fun drawList(block: ListBlock) {
        val items = block.items.filter { it.text.isNotBlank() }
        val indent = if (block.ordered) 22f else 16f
        items.forEachIndexed { i, item ->
            if (i > 0) y += 3f
            val paint = textPaint(bodySize)
            val marker = if (block.ordered) "${i + 1}." else "•"
            drawLayout(layout(spanned(listOf(RichRun(item.text.trim()))), paint, contentWidth - indent), margin + indent) { c, baseline ->
                c.drawText(marker, margin + 2f, baseline, paint)
            }
        }
    }

    /** A pin, then the place's name as a link and its address under it. */
    private fun drawPlace(block: LocationBlock) {
        val indent = 16f
        val runs = mutableListOf(RichRun(block.name.trim().ifEmpty { labels.place }, href = block.url))
        if (block.address.isNotBlank()) {
            runs += RichRun("\n")
            runs += RichRun(block.address.trim(), color = mutedColor, sizeSp = 13f)
        }
        drawLayout(layout(spanned(runs), textPaint(bodySize), contentWidth - indent), margin + indent) { c, baseline ->
            val cx = margin + 5f
            val cy = baseline - 6f
            val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = linkColor }
            val pin = android.graphics.Path().apply {
                addCircle(cx, cy, 4.2f, android.graphics.Path.Direction.CW)
                moveTo(cx - 3.6f, cy + 2.2f); lineTo(cx, cy + 8f); lineTo(cx + 3.6f, cy + 2.2f); close()
            }
            c.drawPath(pin, paint)
            c.drawCircle(cx, cy, 1.6f, Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.WHITE })
        }
    }

    private fun drawChecklist(block: ChecklistBlock) {
        val items = block.items.filter { it.text.isNotBlank() }
        val indent = 20f
        items.forEachIndexed { i, item ->
            if (i > 0) y += 3f
            val paint = textPaint(bodySize)
            // A box that can be ticked in the PDF can't strike its text through, so the text stays plain.
            val done = item.checked && !tickableBoxes
            val run = RichRun(item.text.trim(), strike = done, color = if (done) mutedColor else null)
            drawLayout(layout(spanned(listOf(run)), paint, contentWidth - indent), margin + indent) { c, baseline ->
                if (tickableBoxes) checkboxes += PdfCheckbox(pageIndex, margin + 1f, baseline - 9f, 10f, item.checked)
                else drawCheckbox(c, margin + 1f, baseline - 9f, item.checked)
            }
        }
    }

    private fun drawCheckbox(c: Canvas, left: Float, top: Float, checked: Boolean) {
        val size = 10f
        val box = RectF(left, top, left + size, top + size)
        val stroke = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE; strokeWidth = 1f; color = mutedColor }
        if (checked) {
            val fill = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = mutedColor }
            c.drawRoundRect(box, 2f, 2f, fill)
            val tick = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                style = Paint.Style.STROKE; strokeWidth = 1.6f; color = Color.WHITE
                strokeCap = Paint.Cap.ROUND; strokeJoin = Paint.Join.ROUND
            }
            val path = android.graphics.Path().apply {
                moveTo(left + 2.2f, top + 5.2f); lineTo(left + 4.3f, top + 7.4f); lineTo(left + 7.9f, top + 2.8f)
            }
            c.drawPath(path, tick)
        } else {
            c.drawRoundRect(box, 2f, 2f, stroke)
        }
    }

    private fun drawTable(block: TableBlock) {
        val rows = block.rows.filter { row -> row.any { it.isNotBlank() } }.ifEmpty { return }
        val columns = rows.maxOf { it.size }.coerceAtLeast(1)
        val cellWidth = contentWidth / columns
        val pad = 4f
        val border = Paint().apply { style = Paint.Style.STROKE; strokeWidth = 0.6f; color = lineColor }
        rows.forEachIndexed { r, row ->
            val header = block.header && r == 0 && block.rows.firstOrNull() == row
            val paint = textPaint(bodySize - 1f).apply { if (header) typeface = Typeface.DEFAULT_BOLD }
            val cells = (0 until columns).map { c -> layout(spanned(listOf(RichRun(row.getOrElse(c) { "" }.trim()))), paint, cellWidth - 2 * pad) }
            val height = cells.maxOf { it.height }.toFloat().coerceAtLeast(paint.textSize * 1.2f) + 2 * pad
            ensureRoom(height)
            if (header) canvas.drawRect(margin, y, margin + contentWidth, y + height, Paint().apply { color = headerFill })
            cells.forEachIndexed { c, cell ->
                val left = margin + c * cellWidth
                canvas.save()
                canvas.clipRect(left, y, left + cellWidth, y + height)
                canvas.translate(left + pad, y + pad)
                cell.draw(canvas)
                canvas.restore()
                collectLinks(cell, 0, cell.lineCount, left + pad, y + pad)
                canvas.drawRect(left, y, left + cellWidth, y + height, border)
            }
            y += height
        }
    }

    private fun drawImage(block: ImageBlock, number: Int) {
        val bitmap = loadBitmap(imageFile(block.path))
        if (bitmap == null) {
            val paint = textPaint(bodySize).apply { color = mutedColor }
            val text = "[" + labels.image.format(number) + (if (block.caption.isNotBlank()) ": " + block.caption.trim() else "") + "]"
            drawLayout(layout(text, paint, contentWidth), margin)
            return
        }
        val captionPaint = textPaint(bodySize - 1.5f).apply {
            color = mutedColor
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.ITALIC)
        }
        val caption = block.caption.trim().takeIf { it.isNotEmpty() }?.let {
            StaticLayout.Builder.obtain(it, 0, it.length, captionPaint, contentWidth.toInt())
                .setAlignment(Layout.Alignment.ALIGN_NORMAL).setIncludePad(false).build()
        }
        val captionHeight = caption?.let { it.height + 4f } ?: 0f
        var width = contentWidth * block.width.coerceIn(0.25f, 1f)
        var height = width * bitmap.height / bitmap.width
        val maxHeight = bottom - margin - captionHeight
        if (height > maxHeight) {
            width *= maxHeight / height
            height = maxHeight
        }
        ensureRoom(height + captionHeight)
        val left = margin // aligned to the left, like the other blocks
        canvas.drawBitmap(bitmap, null, RectF(left, y, left + width, y + height), Paint(Paint.FILTER_BITMAP_FLAG))
        bitmap.recycle()
        y += height
        if (caption != null) {
            y += 4f
            canvas.save()
            canvas.translate(margin, y)
            caption.draw(canvas)
            canvas.restore()
            y += caption.height
        }
    }

    /** Scaled to at most ~1600 px (plenty for a page) and turned upright like in the app. */
    private fun loadBitmap(file: File): Bitmap? = runCatching {
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeFile(file.path, bounds)
        if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return null
        var sample = 1
        while (maxOf(bounds.outWidth, bounds.outHeight) / (sample * 2) >= 1600) sample *= 2
        val bitmap = BitmapFactory.decodeFile(file.path, BitmapFactory.Options().apply { inSampleSize = sample }) ?: return null
        val rotation = runCatching {
            when (ExifInterface(file.path).getAttributeInt(ExifInterface.TAG_ORIENTATION, ExifInterface.ORIENTATION_NORMAL)) {
                ExifInterface.ORIENTATION_ROTATE_90 -> 90f
                ExifInterface.ORIENTATION_ROTATE_180 -> 180f
                ExifInterface.ORIENTATION_ROTATE_270 -> 270f
                else -> 0f
            }
        }.getOrDefault(0f)
        if (rotation == 0f) bitmap
        else Bitmap.createBitmap(bitmap, 0, 0, bitmap.width, bitmap.height, Matrix().apply { postRotate(rotation) }, true)
            .also { if (it !== bitmap) bitmap.recycle() }
    }.getOrNull()
}
