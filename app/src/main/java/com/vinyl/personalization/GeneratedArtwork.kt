package com.vinyl.personalization

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Shader
import android.graphics.Typeface
import androidx.compose.foundation.Canvas as ComposeCanvas
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.sp
import java.io.ByteArrayOutputStream
import java.util.Locale
import kotlin.math.abs

internal data class CropRect(
    val left: Float = 0f,
    val top: Float = 0f,
    val right: Float = 1f,
    val bottom: Float = 1f,
) {
    fun normalized(): CropRect {
        val l = left.coerceIn(0f, 0.99f)
        val t = top.coerceIn(0f, 0.99f)
        val r = right.coerceIn((l + 0.01f).coerceAtMost(1f), 1f)
        val b = bottom.coerceIn((t + 0.01f).coerceAtMost(1f), 1f)
        return CropRect(l, t, r, b)
    }
}

internal data class GeneratedArtPalette(
    val startArgb: Int,
    val endArgb: Int,
    val accentArgb: Int,
    val monogram: String,
    val patternSeed: Int,
)

private val ART_GRADIENTS: List<Triple<Int, Int, Int>> = listOf(
    Triple(0xFF1F2A44.toInt(), 0xFF4A6FA5.toInt(), 0xFFE8C547.toInt()),
    Triple(0xFF3A1C71.toInt(), 0xFFD76D77.toInt(), 0xFFFFAF7B.toInt()),
    Triple(0xFF134E5E.toInt(), 0xFF71B280.toInt(), 0xFFF2E9E4.toInt()),
    Triple(0xFF42275A.toInt(), 0xFF734B6D.toInt(), 0xFFF7D6E0.toInt()),
    Triple(0xFF1D2B64.toInt(), 0xFFF8CDDA.toInt(), 0xFFFFFFFF.toInt()),
    Triple(0xFF5A3F37.toInt(), 0xFF2C7744.toInt(), 0xFFE6CCB2.toInt()),
    Triple(0xFF232526.toInt(), 0xFF414345.toInt(), 0xFFD4A373.toInt()),
    Triple(0xFF833AB4.toInt(), 0xFFFD1D1D.toInt(), 0xFFFCB045.toInt()),
    Triple(0xFF0F2027.toInt(), 0xFF2C5364.toInt(), 0xFF8ECAE6.toInt()),
    Triple(0xFF614385.toInt(), 0xFF516395.toInt(), 0xFFE0FBFC.toInt()),
    Triple(0xFF7B4397.toInt(), 0xFFDC2430.toInt(), 0xFFFFE5D9.toInt()),
    Triple(0xFF283C86.toInt(), 0xFF45A247.toInt(), 0xFFEDE574.toInt()),
)

internal fun calculateGeneratedArtPalette(title: String): GeneratedArtPalette {
    val trimmed = title.trim()
    val hash = stableHash(trimmed.lowercase(Locale.ROOT))
    val pair = ART_GRADIENTS[abs(hash) % ART_GRADIENTS.size]
    val words = trimmed.split(Regex("\\s+")).filter { it.isNotBlank() }
    val monogram = when {
        words.isEmpty() -> "V"
        words.size == 1 -> words[0].take(2).uppercase(Locale.ROOT)
        else -> "${words[0].first()}${words[1].first()}".uppercase(Locale.ROOT)
    }
    return GeneratedArtPalette(
        startArgb = pair.first,
        endArgb = pair.second,
        accentArgb = pair.third,
        monogram = monogram,
        patternSeed = abs(hash / 17) % 4,
    )
}

private fun stableHash(text: String): Int {
    var h = 1125899907
    for (ch in text) {
        h = 31 * h + ch.code
    }
    return h
}

internal fun renderGeneratedArtworkBitmap(title: String, sizePx: Int = 512): Bitmap {
    val palette = calculateGeneratedArtPalette(title)
    val safeSize = sizePx.coerceIn(64, 1024)
    val bitmap = Bitmap.createBitmap(safeSize, safeSize, Bitmap.Config.ARGB_8888)
    val canvas = Canvas(bitmap)

    val bgPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        shader = LinearGradient(
            0f, 0f, safeSize.toFloat(), safeSize.toFloat(),
            palette.startArgb, palette.endArgb, Shader.TileMode.CLAMP,
        )
    }
    canvas.drawRect(0f, 0f, safeSize.toFloat(), safeSize.toFloat(), bgPaint)

    // Subtle vinyl groove arcs / geometric pattern seeded by album name.
    val ringPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        color = (palette.accentArgb and 0x00FFFFFF) or 0x33000000
        strokeWidth = safeSize * 0.008f
    }
    val cx = safeSize * (0.25f + 0.15f * palette.patternSeed)
    val cy = safeSize * (0.75f - 0.12f * palette.patternSeed)
    for (step in 1..5) {
        canvas.drawCircle(cx, cy, safeSize * 0.14f * step, ringPaint)
    }

    val textPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = 0xFFFFFFFF.toInt()
        textAlign = Paint.Align.CENTER
        textSize = safeSize * 0.34f
        typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
    }
    val baseline = safeSize / 2f - (textPaint.descent() + textPaint.ascent()) / 2f
    canvas.drawText(palette.monogram, safeSize / 2f, baseline, textPaint)
    return bitmap
}

internal fun renderGeneratedArtworkJpeg(title: String, sizePx: Int = 512): ByteArray {
    val bitmap = renderGeneratedArtworkBitmap(title, sizePx)
    return try {
        ByteArrayOutputStream().use { out ->
            bitmap.compress(Bitmap.CompressFormat.JPEG, 90, out)
            out.toByteArray()
        }
    } finally {
        bitmap.recycle()
    }
}

@Composable
internal fun GeneratedArtworkBox(
    title: String,
    modifier: Modifier = Modifier,
    fontSize: TextUnit = 42.sp,
) {
    val palette = remember(title) { calculateGeneratedArtPalette(title) }
    Box(modifier = modifier, contentAlignment = Alignment.Center) {
        ComposeCanvas(Modifier.fillMaxSize()) {
            drawRect(
                brush = Brush.linearGradient(
                    colors = listOf(Color(palette.startArgb), Color(palette.endArgb)),
                    start = Offset.Zero,
                    end = Offset(size.width, size.height),
                ),
            )
            val cx = size.width * (0.25f + 0.15f * palette.patternSeed)
            val cy = size.height * (0.75f - 0.12f * palette.patternSeed)
            val accent = Color(palette.accentArgb).copy(alpha = 0.22f)
            val stroke = Stroke(width = (size.minDimension * 0.009f).coerceAtLeast(1f))
            for (step in 1..5) {
                drawCircle(
                    color = accent,
                    radius = size.minDimension * 0.14f * step,
                    center = Offset(cx, cy),
                    style = stroke,
                )
            }
        }
        Text(
            text = palette.monogram,
            color = Color.White,
            fontSize = fontSize,
            fontWeight = FontWeight.Bold,
        )
    }
}
