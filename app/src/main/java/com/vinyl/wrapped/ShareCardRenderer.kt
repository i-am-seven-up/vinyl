package com.vinyl.wrapped

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Rect
import android.graphics.RectF
import android.graphics.Shader
import android.graphics.Typeface
import com.vinyl.library.ArtworkStore
import com.vinyl.personalization.calculateGeneratedArtPalette
import com.vinyl.personalization.renderGeneratedArtworkBitmap
import java.io.File
import java.io.FileOutputStream
import java.io.IOException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

internal enum class ShareFormat(val widthPx: Int, val heightPx: Int) {
    STORY_9_16(1080, 1920),
    FEED_4_5(1080, 1350),
}

internal data class RenderedShareCard(
    val file: File,
    val topColorArgb: Int,
    val bottomColorArgb: Int,
)

internal class ShareCardRenderer(
    private val context: Context,
    private val artworkStore: ArtworkStore,
) {
    suspend fun renderCard(data: MonthlyWrappedData, format: ShareFormat): RenderedShareCard = withContext(Dispatchers.IO) {
        val width = format.widthPx
        val height = format.heightPx
        val seedTitle = data.topAlbum?.title ?: data.topSongs.firstOrNull()?.title ?: "Vinyl ${data.yearMonth}"
        val palette = calculateGeneratedArtPalette(seedTitle)

        // Load up to 4 covers for a collage or featured cover.
        val coverBitmaps = mutableListOf<Bitmap>()
        val requests = buildList {
            data.topAlbum?.artworkRequest?.let { add(it) }
            data.topSongs.mapNotNull { it.artworkRequest }.forEach { req ->
                if (none { it.songUri == req.songUri }) add(req)
            }
        }.take(4)

        for (req in requests) {
            val bytes = artworkStore.findArtwork(req)
            val bmp = if (bytes != null) {
                BitmapFactory.decodeByteArray(bytes, 0, bytes.size)
            } else null
            if (bmp != null) {
                coverBitmaps.add(bmp)
            }
        }
        if (coverBitmaps.isEmpty()) {
            coverBitmaps.add(renderGeneratedArtworkBitmap(seedTitle, 512))
        }

        val bitmap = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
        try {
            val canvas = Canvas(bitmap)
            // Background gradient.
            val bgPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                shader = LinearGradient(
                    0f, 0f, width.toFloat(), height.toFloat(),
                    palette.startArgb, palette.endArgb, Shader.TileMode.CLAMP,
                )
            }
            canvas.drawRect(0f, 0f, width.toFloat(), height.toFloat(), bgPaint)

            // Dark scrim for legible typography.
            val scrimPaint = Paint().apply { color = 0x55000000 }
            canvas.drawRect(0f, 0f, width.toFloat(), height.toFloat(), scrimPaint)

            // Respect 250px top/bottom safe zones on 9:16 Story format.
            val topMargin = if (format == ShareFormat.STORY_9_16) 260f else 90f
            val sideMargin = 84f
            val contentWidth = width - sideMargin * 2f

            val labelPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = 0xCCFFFFFF.toInt()
                textSize = 36f
                typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
            }
            val titlePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = 0xFFFFFFFF.toInt()
                textSize = 68f
                typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
            }
            val heroNumberPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = palette.accentArgb
                textSize = 112f
                typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
            }
            val bodyPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = 0xFFFFFFFF.toInt()
                textSize = 38f
                typeface = Typeface.create(Typeface.DEFAULT, Typeface.NORMAL)
            }
            val subPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = 0xBBFFFFFF.toInt()
                textSize = 30f
                typeface = Typeface.create(Typeface.DEFAULT, Typeface.NORMAL)
            }

            var cursorY = topMargin
            canvas.drawText("VINYL WRAPPED · THÁNG ${data.yearMonth.monthValue}/${data.yearMonth.year}", sideMargin, cursorY, labelPaint)
            cursorY += 72f

            // Featured artwork / collage box.
            val artSize = if (format == ShareFormat.STORY_9_16) 440f else 340f
            val artLeft = (width - artSize) / 2f
            val artRect = RectF(artLeft, cursorY, artLeft + artSize, cursorY + artSize)
            drawArtworkCollage(canvas, coverBitmaps, artRect)
            cursorY += artSize + 68f

            // Total minutes hero stat.
            val minutesLabel = "${data.totalMinutes.coerceAtLeast(1)} phút nghe nhạc"
            canvas.drawText(minutesLabel, sideMargin, cursorY + 24f, titlePaint)
            cursorY += 64f
            canvas.drawText("${data.playCount} lượt nghe · Giờ vàng ${data.goldenHour}:00", sideMargin, cursorY + 12f, subPaint)
            cursorY += 68f

            // Top songs card panel.
            val cardTop = cursorY
            val cardHeight = if (format == ShareFormat.STORY_9_16) 460f else 390f
            val cardPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = 0x44000000 }
            canvas.drawRoundRect(
                RectF(sideMargin - 20f, cardTop, width - sideMargin + 20f, cardTop + cardHeight),
                32f, 32f, cardPaint,
            )

            var rowY = cardTop + 58f
            canvas.drawText("TOP BÀI HÁT", sideMargin + 12f, rowY, labelPaint)
            rowY += 56f
            data.topSongs.take(3).forEachIndexed { index, song ->
                val text = "${index + 1}. ${ellipsize(song.title, 26)}"
                canvas.drawText(text, sideMargin + 12f, rowY, bodyPaint)
                rowY += 40f
                canvas.drawText("    ${ellipsize(song.artist, 30)} · ${(song.listenedMs / 60_000L).coerceAtLeast(1)}p", sideMargin + 12f, rowY, subPaint)
                rowY += 54f
            }

            if (data.topArtists.isNotEmpty() && rowY + 40f < cardTop + cardHeight) {
                canvas.drawText(
                    "Nghệ sĩ #1: ${ellipsize(data.topArtists.first().artistName, 24)}",
                    sideMargin + 12f,
                    cardTop + cardHeight - 36f,
                    labelPaint,
                )
            }

            // Footer watermark inside safe zone.
            val footerY = if (format == ShareFormat.STORY_9_16) height - 255f else height - 56f
            val footerPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = 0xAAFFFFFF.toInt()
                textSize = 30f
                textAlign = Paint.Align.CENTER
                typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
            }
            canvas.drawText("Vinyl · Máy nghe nhạc offline", width / 2f, footerY, footerPaint)

            val shareDir = File(context.cacheDir, "share").apply { mkdirs() }
            val outFile = File(shareDir, "wrapped_${data.yearMonth}_${format.name.lowercase()}.png")
            FileOutputStream(outFile).use { out ->
                if (!bitmap.compress(Bitmap.CompressFormat.PNG, 100, out)) {
                    throw IOException("Không xuất được ảnh thẻ Wrapped")
                }
            }
            RenderedShareCard(
                file = outFile,
                topColorArgb = palette.startArgb,
                bottomColorArgb = palette.endArgb,
            )
        } finally {
            bitmap.recycle()
            coverBitmaps.forEach { it.recycle() }
        }
    }

    private fun drawArtworkCollage(canvas: Canvas, bitmaps: List<Bitmap>, bounds: RectF) {
        val paint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
        if (bitmaps.size < 4) {
            val bmp = bitmaps.first()
            canvas.drawBitmap(bmp, centerCropRect(bmp), bounds, paint)
            return
        }
        val halfW = bounds.width() / 2f
        val halfH = bounds.height() / 2f
        val tiles = listOf(
            RectF(bounds.left, bounds.top, bounds.left + halfW, bounds.top + halfH),
            RectF(bounds.left + halfW, bounds.top, bounds.right, bounds.top + halfH),
            RectF(bounds.left, bounds.top + halfH, bounds.left + halfW, bounds.bottom),
            RectF(bounds.left + halfW, bounds.top + halfH, bounds.right, bounds.bottom),
        )
        tiles.forEachIndexed { idx, rect ->
            val bmp = bitmaps[idx]
            canvas.drawBitmap(bmp, centerCropRect(bmp), rect, paint)
        }
    }

    private fun centerCropRect(bitmap: Bitmap): Rect {
        val side = minOf(bitmap.width, bitmap.height)
        val x = (bitmap.width - side) / 2
        val y = (bitmap.height - side) / 2
        return Rect(x, y, x + side, y + side)
    }

    private fun ellipsize(text: String, maxChars: Int): String {
        return if (text.length <= maxChars) text else text.take(maxChars - 1) + "…"
    }
}
