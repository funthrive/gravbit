package cn.funthrive.gravbit.ui

import cn.funthrive.gravbit.chat.PhotoPixels

import android.content.Context
import cn.funthrive.gravbit.R
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Color as AndroidColor
import android.graphics.Paint
import android.graphics.PorterDuff
import android.graphics.PorterDuffColorFilter
import android.graphics.Rect
import android.graphics.RectF
import android.graphics.Typeface
import android.net.Uri
import android.os.Build
import android.provider.MediaStore
import android.text.Layout
import android.text.SpannableString
import android.text.SpannableStringBuilder
import android.text.StaticLayout
import android.text.style.AbsoluteSizeSpan
import android.text.style.BackgroundColorSpan
import android.text.style.ForegroundColorSpan
import android.text.style.RelativeSizeSpan
import android.text.style.ReplacementSpan
import android.text.style.StrikethroughSpan
import android.text.style.StyleSpan
import android.text.style.SubscriptSpan
import android.text.style.SuperscriptSpan
import android.text.style.TypefaceSpan
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.BaselineShift
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.unit.sp
import com.google.zxing.BarcodeFormat
import com.google.zxing.EncodeHintType
import com.google.zxing.qrcode.QRCodeWriter
import com.google.zxing.qrcode.decoder.ErrorCorrectionLevel
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import java.io.File
import java.io.FileOutputStream
import kotlin.math.ceil

internal data class ShareCitationSpan(val start: Int, val end: Int, val label: String)
internal data class ShareCitationText(val text: String, val citations: List<ShareCitationSpan>)

// Code, links and inline formulae are literal content, not citation markers.
private val shareCitationTokens = Regex("""`[^`\n]*`|\$[^$\n]+\$|\\\(.+?\\\)|\[[^]\n]+]\([^)]+\)|\[(citation:)?(\d{1,4})]""")

internal fun shareCitationText(text: String, citationCount: Int): ShareCitationText {
    val out = StringBuilder()
    val citations = ArrayList<ShareCitationSpan>()
    var cursor = 0
    shareCitationTokens.findAll(text).forEach { match ->
        out.append(text, cursor, match.range.first)
        val number = match.groups[2]?.value?.toIntOrNull()
        if (number != null && number in 1..citationCount) {
            val start = out.length
            val label = number.toString()
            out.append(label)
            citations += ShareCitationSpan(start, out.length, label)
        } else if (number == null || match.groups[1] == null) {
            out.append(match.value)
        }
        cursor = match.range.last + 1
    }
    out.append(text, cursor, text.length)
    return ShareCitationText(out.toString(), citations)
}

internal object ShareImageExporter {
    private const val WIDTH = 1080
    private const val PAGE_HEIGHT = 4096
    private const val MARGIN = 72
    private const val HEADER = 168
    private const val FOOTER = 116
    private const val CONTENT_WIDTH = WIDTH - MARGIN * 2
    private val exportMutex = Mutex()

    suspend fun export(
        context: Context,
        content: ShareContent,
        theme: ShareThemeSnapshot,
        conversationShareUrl: String? = null,
    ): List<File> = exportMutex.withLock { exportLocked(context, content, theme, conversationShareUrl) }

    private suspend fun exportLocked(
        context: Context,
        content: ShareContent,
        theme: ShareThemeSnapshot,
        conversationShareUrl: String?,
    ): List<File> {
        val outDir = File(context.cacheDir, "exports").apply { mkdirs() }
        val stamp = System.currentTimeMillis()
        val composer = SharePageComposer(context, theme)
        val outputs = ArrayList<File>()
        try {
            when (content) {
                is ShareContent.Reply -> {
                    composer.beginPage()
                    composer.emitReply(content.reply)
                    conversationShareUrl?.let(composer::emitConversationShare)
                }
                is ShareContent.Excerpt -> {
                    composer.beginPage()
                    composer.emitText(interfaceStrings(context).text(R.string.export_ui_excerpt_date, content.date), secondary = true, size = 28f, gapAfter = 36)
                    composer.emitRichMarkdown(content.text)
                }
                is ShareContent.Sessions -> content.cards.forEach { card ->
                    composer.activeSession = card.title
                    composer.beginPage(continuation = false)
                    composer.emitText(card.title, bold = true, size = 36f, gapAfter = 32)
                    card.qas.forEach { reply ->
                        composer.emitReply(reply)
                        composer.space(48)
                    }
                    composer.activeSession = null
                }
            }
            val pages = composer.finish()
            pages.forEachIndexed { index, page ->
                kotlin.coroutines.coroutineContext.ensureActive()
                val target = File(outDir, "share-$stamp-${index + 1}.png")
                val part = File(outDir, target.name + ".part")
                val bitmap = Bitmap.createBitmap(WIDTH, page.height, Bitmap.Config.ARGB_8888)
                try {
                    val canvas = Canvas(bitmap)
                    page.commands.forEach { it(canvas) }
                    FileOutputStream(part).use { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }
                    if (!part.renameTo(target)) error(interfaceStrings(context).text(R.string.export_ui_image_finalize_failed))
                    outputs += target
                } finally {
                    bitmap.recycle()
                    part.delete()
                }
            }
        } catch (t: Throwable) {
            outputs.forEach { it.delete() }
            throw t
        } finally {
            composer.release()
        }
        return outputs
    }

    fun share(context: Context, files: List<File>) {
        if (files.isEmpty()) return
        val uris = files.map { androidx.core.content.FileProvider.getUriForFile(context, context.packageName + ".camerafile", it) }
        val intent = if (uris.size == 1) {
            android.content.Intent(android.content.Intent.ACTION_SEND).putExtra(android.content.Intent.EXTRA_STREAM, uris[0])
        } else {
            android.content.Intent(android.content.Intent.ACTION_SEND_MULTIPLE)
                .putParcelableArrayListExtra(android.content.Intent.EXTRA_STREAM, ArrayList(uris))
        }.apply {
            type = "image/png"
            addFlags(android.content.Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        context.startActivity(android.content.Intent.createChooser(intent, interfaceStrings(context).text(R.string.export_ui_image_share)))
    }

    fun saveToMediaStore(context: Context, file: File, displayName: String) {
        if (Build.VERSION.SDK_INT < 29) error(interfaceStrings(context).text(R.string.export_ui_image_use_picker))
        val values = android.content.ContentValues().apply {
            put(MediaStore.Images.Media.DISPLAY_NAME, displayName)
            put(MediaStore.Images.Media.MIME_TYPE, "image/png")
            put(MediaStore.Images.Media.RELATIVE_PATH, "Pictures/Gravbit")
            put(MediaStore.Images.Media.IS_PENDING, 1)
        }
        val resolver = context.contentResolver
        val uri = resolver.insert(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, values) ?: error(interfaceStrings(context).text(R.string.export_ui_image_create_failed))
        try {
            resolver.openOutputStream(uri)?.use { out -> file.inputStream().use { it.copyTo(out) } } ?: error(interfaceStrings(context).text(R.string.export_ui_image_write_failed))
            values.clear()
            values.put(MediaStore.Images.Media.IS_PENDING, 0)
            resolver.update(uri, values, null, null)
        } catch (e: Exception) {
            resolver.delete(uri, null, null)
            throw e
        }
    }

    fun copyToDocument(context: Context, uri: Uri, file: File) {
        context.contentResolver.openOutputStream(uri, "wt")?.use { out ->
            file.inputStream().use { it.copyTo(out) }
        } ?: error(interfaceStrings(context).text(R.string.export_ui_image_target_failed))
    }

    private class Page {
        val commands = ArrayList<(Canvas) -> Unit>()
        var contentBottom = HEADER
        val height: Int get() = (contentBottom + FOOTER).coerceAtMost(PAGE_HEIGHT)
    }

    private class SharePageComposer(val context: Context, val theme: ShareThemeSnapshot) {
        private val strings = interfaceStrings(context)
        var activeSession: String? = null
        private val pages = ArrayList<Page>()
        private val retainedBitmaps = ArrayList<Bitmap>()
        private var page = Page()
        private var y = HEADER
        private val textPaint = android.text.TextPaint(Paint.ANTI_ALIAS_FLAG).apply { typeface = Typeface.DEFAULT }

        fun beginPage(continuation: Boolean = activeSession != null) {
            page = Page()
            pages += page
            y = HEADER
            if (continuation) activeSession?.let {
                emitText(strings.text(R.string.export_ui_continued, it), bold = true, size = 36f, gapAfter = 32)
            }
        }

        fun ensure(height: Int) {
            if (y > HEADER && y + height > PAGE_HEIGHT - FOOTER) beginPage()
        }

        fun space(height: Int) { y += height }

        private fun command(height: Int, draw: (Canvas) -> Unit) {
            page.commands += draw
            y += height
            page.contentBottom = y
        }

        suspend fun emitReply(reply: ShareReply) {
            if (reply.question.isNotBlank()) emitQuestion(reply.question)
            reply.images.forEach { emitImage(it) }
            reply.thinkingSummary?.let { emitText(it, secondary = true, size = 30f, gapAfter = 28) }
            emitRichMarkdown(reply.answer, reply.sourceCount)
            if (reply.sourceCount > 0) emitText(strings.text(R.string.export_ui_citation_count, reply.sourceCount), secondary = true, size = 28f)
        }

        fun emitConversationShare(url: String) {
            val qrSize = 224
            val padding = 26
            val cardHeight = qrSize + padding * 2
            val matrix = QRCodeWriter().encode(
                url, BarcodeFormat.QR_CODE, qrSize, qrSize,
                mapOf(EncodeHintType.ERROR_CORRECTION to ErrorCorrectionLevel.M),
            )
            ensure(cardHeight)
            val top = y
            val qrLeft = WIDTH - MARGIN - padding - matrix.width
            val qrTop = top + padding
            val pixels = IntArray(matrix.width * matrix.height) { index ->
                if (matrix[index % matrix.width, index / matrix.width]) AndroidColor.BLACK else AndroidColor.WHITE
            }
            val qr = Bitmap.createBitmap(pixels, matrix.width, matrix.height, Bitmap.Config.ARGB_8888)
            retainedBitmaps += qr
            val qrBounds = Rect(qrLeft, qrTop, qrLeft + matrix.width, qrTop + matrix.height)
            command(cardHeight) { canvas ->
                val card = RectF(MARGIN.toFloat(), top.toFloat(), (WIDTH - MARGIN).toFloat(), (top + cardHeight).toFloat())
                canvas.drawRoundRect(card, 26f, 26f, Paint(Paint.ANTI_ALIAS_FLAG).apply { color = theme.row })
                val labelX = (MARGIN + 42).toFloat()
                val label = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = theme.text; textSize = 42f; typeface = Typeface.DEFAULT_BOLD }
                drawQrLabel(canvas, strings.text(R.string.export_ui_qr_continue), labelX, (top + 124).toFloat(), qrLeft, label)
                label.color = theme.secondary
                label.textSize = 28f
                label.typeface = Typeface.DEFAULT
                drawQrLabel(canvas, strings.text(R.string.export_ui_qr_open), labelX, (top + 174).toFloat(), qrLeft, label)
                canvas.drawBitmap(qr, null, qrBounds, null)
            }
        }

        private fun drawQrLabel(canvas: Canvas, text: String, x: Float, baseline: Float, qrLeft: Int, paint: Paint) {
            val available = (qrLeft - x - 24f).coerceAtLeast(1f)
            val width = paint.measureText(text)
            val original = paint.textSize
            if (width > available) paint.textSize = original * available / width
            canvas.drawText(text, x, baseline, paint)
            paint.textSize = original
        }

        fun emitText(
            text: CharSequence,
            secondary: Boolean = false,
            bold: Boolean = false,
            size: Float = 38f,
            monospace: Boolean = false,
            bubble: Boolean = false,
            gapAfter: Int = 28,
        ) {
            if (text.isEmpty()) return
            textPaint.textSize = size
            textPaint.typeface = if (monospace) Typeface.MONOSPACE else if (bold) Typeface.DEFAULT_BOLD else Typeface.DEFAULT
            textPaint.color = if (secondary) theme.secondary else theme.text
            val layout = layoutOf(text, textPaint)
            emitLayout(layout, bubble)
            space(gapAfter)
        }

        fun emitQuestion(text: String) {
            emitText(strings.text(R.string.export_ui_label_question), bold = true, size = 28f, gapAfter = 12)
            emitText(text, size = 36f, bubble = true, gapAfter = 44)
        }

        private fun emitLayout(layout: StaticLayout, bubble: Boolean) {
            var line = 0
            while (line < layout.lineCount) {
                val remaining = PAGE_HEIGHT - FOOTER - y - if (bubble) 40 else 0
                var end = line
                while (end < layout.lineCount && layout.getLineTop(end + 1) - layout.getLineTop(line) <= remaining) end++
                if (end == line) {
                    beginPage()
                    continue
                }
                val top = layout.getLineTop(line)
                val height = layout.getLineTop(end) - top
                val capturedEnd = end
                val drawY = y
                val textOffset = if (bubble) 20 else 0
                val textY = drawY + textOffset
                command(height + if (bubble) 40 else 0) { canvas ->
                    if (bubble) {
                        val color = withAlpha(theme.primary, if (theme.dark) 40 else 22)
                        canvas.drawRoundRect(RectF(MARGIN.toFloat(), drawY.toFloat(), WIDTH - MARGIN.toFloat(), (drawY + height + 40).toFloat()), 28f, 28f, Paint().apply { this.color = color })
                    }
                    canvas.save()
                    // 只画当前页分到的行，隐藏被平移到续页标题上方的上一页正文。
                    canvas.clipRect(MARGIN, textY, WIDTH - MARGIN, textY + height)
                    canvas.translate(MARGIN.toFloat(), (textY - top).toFloat())
                    layout.draw(canvas)
                    canvas.restore()
                }
                line = capturedEnd
                if (line < layout.lineCount) beginPage()
            }
        }

        suspend fun emitRichMarkdown(raw: String, citationCount: Int = 0) {
            val citeResolver: (Int) -> String? = { number ->
                number.takeIf { it in 1..citationCount }?.toString()
            }
            val style = TextStyle(fontSize = 37.sp, color = Color(theme.text))
            for (block in responseMarkdownBlocks(raw)) {
                val prepared = prepareBlock(block.text, style, emptyList(), citeResolver = citeResolver)
                if (prepared.selectionText == null) {
                    ensure(26)
                    val top = y + 12f
                    command(26) { canvas ->
                        val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = theme.row; strokeWidth = 2f }
                        canvas.drawLine(MARGIN.toFloat(), top, (WIDTH - MARGIN).toFloat(), top, paint)
                    }
                    space(28)
                    continue
                }
                for (part in prepared.parts) {
                    when (val chunk = part.chunk) {
                        is MdChunk.P -> emitParagraph(requireNotNull(part.paragraph))
                        is MdChunk.Q -> emitParagraph(requireNotNull(part.paragraph), size = 35f, secondary = true)
                        is MdChunk.L -> chunk.items.forEachIndexed { index, item ->
                            val marker = "  ".repeat(item.depth) + item.marker + "  "
                            emitParagraph(part.listParagraphs[index], gapAfter = 12, prefix = marker)
                        }
                        is MdChunk.T -> {
                            requireNotNull(part.table).rows.forEachIndexed { index, row ->
                                emitTableRow(row, header = index == 0)
                            }
                            space(18)
                        }
                        is MdChunk.C -> {
                            emitText(chunk.lang.orEmpty().ifBlank { strings.text(R.string.advanced_code) }, secondary = true, size = 25f, gapAfter = 10)
                            emitText(chunk.code, size = 29f, monospace = true, gapAfter = 36)
                        }
                    }
                }
            }
        }

        private suspend fun emitParagraph(
            paragraph: ConversationParagraph,
            size: Float = 37f,
            secondary: Boolean = false,
            gapAfter: Int = 28,
            prefix: String = "",
        ) {
            val annotated = paragraph.annotated
            if (annotated != null) {
                val text = SpannableStringBuilder(prefix).append(annotatedMarkup(annotated, theme))
                emitText(text, secondary = secondary, size = size, gapAfter = gapAfter)
                return
            }
            val formulas = MathRender.render(context, paragraph.mathRows.formulaRequests())
            var rowPrefix = prefix
            for (row in paragraph.mathRows) {
                when (row) {
                    is MathRow.Line -> {
                        val text = SpannableStringBuilder(rowPrefix)
                            .append(annotatedMarkup(row.annotated, theme, row, formulas))
                        if (text.isEmpty()) space(20)
                        else emitText(text, secondary = secondary, size = size, gapAfter = 10)
                    }
                    is MathRow.Block -> {
                        if (rowPrefix.isNotEmpty()) emitText(rowPrefix, secondary = secondary, size = size, gapAfter = 0)
                        val rendered = formulas[row.request]
                        if (rendered == null) emitText(row.text, secondary = secondary, size = size, gapAfter = 10)
                        else emitFormula(rendered, size, if (secondary) theme.secondary else theme.text)
                    }
                    is MathRow.Pending -> emitText(rowPrefix + row.text, secondary = secondary, size = size, gapAfter = 10)
                }
                rowPrefix = ""
            }
            space(gapAfter)
        }

        private suspend fun emitTableRow(paragraphs: List<ConversationParagraph>, header: Boolean) {
            val size = if (header) 31f else 30f
            val formulas = MathRender.render(context, paragraphs.flatMap { it.mathRows.formulaRequests() })
            val text = SpannableStringBuilder()
            paragraphs.forEachIndexed { index, paragraph ->
                if (index > 0) text.append("  |  ")
                val annotated = paragraph.annotated
                if (annotated != null) {
                    text.append(annotatedMarkup(annotated, theme))
                } else {
                    paragraph.mathRows.forEachIndexed { rowIndex, row ->
                        if (rowIndex > 0) text.append('\n')
                        when (row) {
                            is MathRow.Line -> text.append(annotatedMarkup(row.annotated, theme, row, formulas))
                            is MathRow.Pending -> text.append(row.text)
                            is MathRow.Block -> {
                                val start = text.length
                                text.append(row.text)
                                formulas[row.request]?.let {
                                    text.setSpan(MathSpan(it, display = true), start, text.length, SpannableString.SPAN_EXCLUSIVE_EXCLUSIVE)
                                }
                            }
                        }
                    }
                }
            }
            emitText(text, bold = header, size = size, gapAfter = 14)
        }

        fun emitImage(ref: ShareImageRef) {
            val file = ref.localFile(context)
            if (file == null) {
                emitText(strings.text(R.string.export_ui_image_unavailable_name, ref.name), secondary = true, size = 30f, bubble = true, gapAfter = 36)
                return
            }
            if (ref.isThumbnail(file)) emitText(strings.text(R.string.export_ui_thumbnail_name, ref.name), secondary = true, size = 26f, gapAfter = 12)
            else if (ref.gif) emitText(strings.text(R.string.advanced_share_gif), secondary = true, size = 26f, gapAfter = 12)
            val options = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            BitmapFactory.decodeFile(file.path, options)
            if (options.outWidth <= 0 || options.outHeight <= 0) {
                emitText(strings.text(R.string.export_ui_image_error_name, ref.name), secondary = true, size = 30f, bubble = true, gapAfter = 36)
                return
            }
            var sample = 1
            val orientation = PhotoPixels.orientation(file.path)
            val displayWidth = orientation.width(options.outWidth, options.outHeight)
            val displayHeight = orientation.height(options.outWidth, options.outHeight)
            while (displayWidth / (sample * 2) >= CONTENT_WIDTH) sample *= 2
            val sliceHeight = (PAGE_HEIGHT - FOOTER - HEADER - 48) * sample
            val decoder = if (Build.VERSION.SDK_INT >= 29) {
                runCatching { android.graphics.BitmapRegionDecoder.newInstance(file.path, false) }.getOrNull()
            } else null
            try {
                if (decoder != null) {
                    var top = 0
                    while (top < displayHeight) {
                        val bottom = minOf(displayHeight, top + sliceHeight)
                        val crop = PhotoPixels.rect(orientation, options.outWidth, options.outHeight, top, bottom)
                        val bitmap = decoder.decodeRegion(crop, BitmapFactory.Options().apply { inSampleSize = sample })
                        emitBitmap(PhotoPixels.upright(bitmap, orientation))
                        top = bottom
                    }
                } else {
                    val bitmap = BitmapFactory.decodeFile(file.path, BitmapFactory.Options().apply { inSampleSize = sample })
                    if (bitmap != null) emitBitmap(PhotoPixels.upright(bitmap, orientation))
                    else emitText(strings.text(R.string.export_ui_image_error_name, ref.name), secondary = true, size = 30f, bubble = true, gapAfter = 36)
                }
            } finally {
                decoder?.recycle()
            }
            space(36)
        }

        private fun emitBitmap(bitmap: Bitmap, owned: Boolean = true) {
            if (owned) retainedBitmaps += bitmap
            val width = minOf(CONTENT_WIDTH, bitmap.width)
            val height = (bitmap.height.toFloat() * width / bitmap.width).toInt()
            var sourceTop = 0
            while (sourceTop < bitmap.height) {
                val available = PAGE_HEIGHT - FOOTER - y - if (y == HEADER) 0 else 16
                if (available <= 0) {
                    beginPage()
                    continue
                }
                val drawHeight = minOf(height - (sourceTop.toFloat() * width / bitmap.width).toInt(), available)
                if (drawHeight <= 0) break
                val sourceBottom = minOf(bitmap.height, sourceTop + (drawHeight.toFloat() * bitmap.height / height).toInt().coerceAtLeast(1))
                val drawY = y
                val from = sourceTop
                val to = sourceBottom
                command(drawHeight) { canvas ->
                    canvas.drawBitmap(
                        bitmap,
                        Rect(0, from, bitmap.width, to),
                        Rect(MARGIN, drawY, MARGIN + width, drawY + drawHeight),
                        null,
                    )
                }
                sourceTop = sourceBottom
                if (sourceTop < bitmap.height) beginPage()
            }
            space(16)
        }

        private fun emitFormula(rendered: MathRender.Rendered, textSize: Float, color: Int) {
            val size = rendered.sizeFor(textSize, display = true, widthLimit = CONTENT_WIDTH.toFloat())
            val height = ceil(size.height).toInt() + 24
            ensure(height)
            val left = (WIDTH - size.width) / 2f
            val top = y + 12f
            val bounds = RectF(left, top, left + size.width, top + size.height)
            command(height) { canvas ->
                canvas.drawBitmap(rendered.bitmap, null, bounds, formulaPaint(color))
            }
        }

        fun release() {
            retainedBitmaps.forEach { if (!it.isRecycled) it.recycle() }
            retainedBitmaps.clear()
        }

        fun finish(): List<Page> {
            pages.forEachIndexed { index, p ->
                val footerPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                    color = theme.secondary
                    textSize = 24f
                    typeface = Typeface.DEFAULT
                }
                p.commands.add(0) { canvas -> canvas.drawPaint(Paint().apply { color = theme.page }) }
                p.commands += { canvas ->
                    drawBrand(canvas)
                    val footerBaseline = (p.height - 54).toFloat()
                    canvas.drawText(strings.text(R.string.chat_ai_note), MARGIN.toFloat(), footerBaseline, footerPaint)
                    val pageLabel = "${index + 1} / ${pages.size}"
                    canvas.drawText(pageLabel, (WIDTH - MARGIN - footerPaint.measureText(pageLabel)).toFloat(), footerBaseline, footerPaint)
                }
            }
            return pages
        }

        private fun drawBrand(canvas: Canvas) {
            val drawable = context.getDrawable(cn.funthrive.gravbit.R.drawable.brand_lockup)?.mutate()
                ?: error(strings.text(R.string.export_ui_image_export_missing_brand))
            val height = 60
            val width = height * drawable.intrinsicWidth / drawable.intrinsicHeight
            if (theme.dark) drawable.setTint(theme.text)
            drawable.setBounds(MARGIN, 54, MARGIN + width, 54 + height)
            drawable.draw(canvas)
        }
    }

    private fun layoutOf(text: CharSequence, paint: android.text.TextPaint): StaticLayout = StaticLayout.Builder
        .obtain(text, 0, text.length, android.text.TextPaint(paint), CONTENT_WIDTH)
        .setAlignment(Layout.Alignment.ALIGN_NORMAL)
        .setIncludePad(false)
        .setLineSpacing(10f, 1f)
        .build()

    private fun annotatedMarkup(
        annotated: AnnotatedString,
        theme: ShareThemeSnapshot,
        row: MathRow.Line? = null,
        formulas: Map<MathRender.Formula, MathRender.Rendered?> = emptyMap(),
    ): SpannableString {
        val result = SpannableString(row?.text ?: annotated.text)
        fun setSpan(span: Any, from: Int, to: Int) {
            val start = row?.textOffset(from) ?: from
            val end = row?.textOffset(to) ?: to
            if (end > start) result.setSpan(span, start, end, SpannableString.SPAN_EXCLUSIVE_EXCLUSIVE)
        }
        for ((style, start, end) in annotated.spanStyles) {
            var typeface = Typeface.NORMAL
            if ((style.fontWeight ?: FontWeight.Normal) >= FontWeight.Medium) typeface = typeface or Typeface.BOLD
            if (style.fontStyle == FontStyle.Italic) typeface = typeface or Typeface.ITALIC
            if (typeface != Typeface.NORMAL) setSpan(StyleSpan(typeface), start, end)
            if (style.fontSize.isSp) setSpan(AbsoluteSizeSpan(style.fontSize.value.toInt().coerceAtLeast(1)), start, end)
            if (style.fontSize.isEm) setSpan(RelativeSizeSpan(style.fontSize.value), start, end)
            when (style.baselineShift) {
                BaselineShift.Superscript -> setSpan(SuperscriptSpan(), start, end)
                BaselineShift.Subscript -> setSpan(SubscriptSpan(), start, end)
            }
            if (style.fontFamily == FontFamily.Monospace) setSpan(TypefaceSpan("monospace"), start, end)
            if (style.color != Color.Unspecified) setSpan(ForegroundColorSpan(style.color.toArgb()), start, end)
            if (style.background != Color.Unspecified) setSpan(BackgroundColorSpan(style.background.toArgb()), start, end)
            if (style.textDecoration == TextDecoration.LineThrough) setSpan(StrikethroughSpan(), start, end)
        }
        for (citation in annotated.getStringAnnotations("cite", 0, annotated.length)) {
            val label = annotated.text.substring(citation.start, citation.end)
            setSpan(CitationChip(label, theme.row, theme.secondary), citation.start, citation.end)
        }
        row?.formulas?.forEach { placement ->
            formulas[placement.request].takeIf { placement.formula.complete }?.let {
                setSpan(MathSpan(it, display = false), placement.marker.first, placement.marker.last + 1)
            }
        }
        return result
    }

    private class CitationChip(
        private val label: String,
        private val background: Int,
        private val foreground: Int,
    ) : ReplacementSpan() {
        override fun getSize(paint: Paint, text: CharSequence?, start: Int, end: Int, fm: Paint.FontMetricsInt?): Int {
            val size = paint.textSize * 1.08f
            if (fm != null) {
                val metrics = paint.fontMetrics
                fm.ascent = metrics.ascent.toInt()
                fm.descent = metrics.descent.toInt()
                fm.top = metrics.top.toInt()
                fm.bottom = metrics.bottom.toInt()
            }
            return maxOf(size, paint.measureText(label) + size * 0.55f).toInt()
        }

        override fun draw(canvas: Canvas, text: CharSequence?, start: Int, end: Int, x: Float, top: Int, baseline: Int, bottom: Int, paint: Paint) {
            val width = getSize(paint, text, start, end, null).toFloat()
            val metrics = paint.fontMetrics
            val height = paint.textSize * 1.08f
            val centerY = baseline + (metrics.ascent + metrics.descent) / 2f
            val left = x
            val chipTop = centerY - height / 2f
            val saved = paint.color
            val bg = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = background }
            val fg = Paint(paint).apply {
                color = foreground
                textAlign = Paint.Align.CENTER
            }
            canvas.drawRoundRect(left, chipTop, left + width, chipTop + height, height * 0.42f, height * 0.42f, bg)
            canvas.drawText(label, left + width / 2f, centerY - (fg.ascent() + fg.descent()) / 2f, fg)
            paint.color = saved
        }
    }

    private fun formulaPaint(color: Int) = Paint(Paint.FILTER_BITMAP_FLAG).apply {
        colorFilter = PorterDuffColorFilter(color, PorterDuff.Mode.SRC_IN)
    }

    private class MathSpan(private val rendered: MathRender.Rendered, private val display: Boolean) : ReplacementSpan() {
        override fun getSize(paint: Paint, text: CharSequence?, start: Int, end: Int, fm: Paint.FontMetricsInt?): Int {
            val size = rendered.sizeFor(paint.textSize, display, CONTENT_WIDTH.toFloat())
            if (fm != null) {
                val font = paint.fontMetricsInt
                fm.ascent = minOf(font.ascent, -ceil(size.height).toInt())
                fm.descent = font.descent
                fm.top = minOf(font.top, fm.ascent)
                fm.bottom = font.bottom
            }
            return ceil(size.width).toInt()
        }

        override fun draw(canvas: Canvas, text: CharSequence?, start: Int, end: Int, x: Float, top: Int, baseline: Int, bottom: Int, paint: Paint) {
            val size = rendered.sizeFor(paint.textSize, display, CONTENT_WIDTH.toFloat())
            val bounds = RectF(x, baseline - size.height, x + size.width, baseline.toFloat())
            canvas.drawBitmap(rendered.bitmap, null, bounds, formulaPaint(paint.color))
        }
    }

    private fun withAlpha(color: Int, alpha: Int): Int = AndroidColor.argb(alpha, AndroidColor.red(color), AndroidColor.green(color), AndroidColor.blue(color))
}
