package com.vinyl.player

import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import coil3.compose.AsyncImage
import com.vinyl.library.ArtworkRequest
import com.vinyl.personalization.GeneratedArtworkBox
import com.vinyl.shared.ui.VinylTheme

// 33 1/3 RPM = 200 degrees per second.
private const val VINYL_DEGREES_PER_SECOND = 200f

@Composable
internal fun VinylTurntable(
    isPlaying: Boolean,
    artwork: ArtworkRequest?,
    accentColor: Color,
    modifier: Modifier = Modifier,
) {
    var rotationDegrees by remember { mutableFloatStateOf(0f) }
    var angularSpeed by remember { mutableFloatStateOf(0f) }

    LaunchedEffect(isPlaying) {
        var lastFrameNanos = 0L
        while (true) {
            withFrameNanos { now ->
                if (lastFrameNanos != 0L) {
                    val dt = ((now - lastFrameNanos) / 1_000_000_000f).coerceIn(0f, 0.1f)
                    val target = if (isPlaying) VINYL_DEGREES_PER_SECOND else 0f
                    // Smooth spin-up and coast-down inertia.
                    val accel = if (isPlaying) 3.5f else 4.2f
                    angularSpeed += (target - angularSpeed) * (dt * accel).coerceAtMost(1f)
                    if (!isPlaying && angularSpeed < 0.5f) angularSpeed = 0f
                    rotationDegrees = (rotationDegrees + angularSpeed * dt) % 360f
                }
                lastFrameNanos = now
            }
            if (!isPlaying && angularSpeed == 0f) break
        }
    }

    val tonearmAngle by animateFloatAsState(
        targetValue = if (isPlaying) 24f else -4f,
        animationSpec = spring(
            dampingRatio = Spring.DampingRatioMediumBouncy,
            stiffness = Spring.StiffnessLow,
        ),
        label = "tonearm",
    )

    Box(
        modifier = modifier.aspectRatio(1f),
        contentAlignment = Alignment.Center,
    ) {
        // Rotating vinyl record + center artwork label.
        Box(
            modifier = Modifier
                .fillMaxSize(0.92f)
                .graphicsLayer { rotationZ = rotationDegrees },
            contentAlignment = Alignment.Center,
        ) {
            Canvas(Modifier.fillMaxSize()) {
                val radius = size.minDimension / 2f
                val center = Offset(size.width / 2f, size.height / 2f)

                // Outer rim shadow & vinyl body.
                drawCircle(
                    brush = Brush.radialGradient(
                        colors = listOf(Color(0xFF1D1D22), Color(0xFF0E0E11), Color(0xFF1A1A20)),
                        center = center,
                        radius = radius,
                    ),
                    radius = radius,
                    center = center,
                )

                // Concentric micro-grooves.
                val grooveCount = 24
                for (i in 1..grooveCount) {
                    val frac = 0.44f + (i.toFloat() / grooveCount) * 0.52f
                    drawCircle(
                        color = Color.White.copy(alpha = if (i % 4 == 0) 0.08f else 0.035f),
                        radius = radius * frac,
                        center = center,
                        style = Stroke(width = 1.2f),
                    )
                }

                // Subtle sheen arcs to make rotation visibly crisp.
                drawArc(
                    color = Color.White.copy(alpha = 0.08f),
                    startAngle = -35f,
                    sweepAngle = 45f,
                    useCenter = true,
                    topLeft = Offset(center.x - radius, center.y - radius),
                    size = androidx.compose.ui.geometry.Size(radius * 2f, radius * 2f),
                )
                drawArc(
                    color = Color.White.copy(alpha = 0.06f),
                    startAngle = 145f,
                    sweepAngle = 45f,
                    useCenter = true,
                    topLeft = Offset(center.x - radius, center.y - radius),
                    size = androidx.compose.ui.geometry.Size(radius * 2f, radius * 2f),
                )

                // Label border ring.
                drawCircle(
                    color = accentColor.copy(alpha = 0.7f),
                    radius = radius * 0.41f,
                    center = center,
                    style = Stroke(width = 3f),
                )
            }

            // Center label artwork.
            Box(
                modifier = Modifier
                    .fillMaxSize(0.42f)
                    .clip(CircleShape)
                    .background(accentColor),
                contentAlignment = Alignment.Center,
            ) {
                if (artwork?.useGeneratedArt == true && artwork.fallbackTitle.isNotBlank()) {
                    GeneratedArtworkBox(title = artwork.fallbackTitle, modifier = Modifier.fillMaxSize())
                } else if (artwork != null) {
                    AsyncImage(
                        model = artwork,
                        contentDescription = null,
                        contentScale = ContentScale.Crop,
                        modifier = Modifier.fillMaxSize(),
                    )
                }
                // Center spindle hole.
                Box(
                    modifier = Modifier
                        .size(16.dp)
                        .clip(CircleShape)
                        .background(MaterialTheme.colorScheme.surface),
                )
            }
        }

        // Tonearm overlay pivoting from top-right corner.
        Canvas(Modifier.fillMaxSize()) {
            val pivot = Offset(size.width * 0.88f, size.height * 0.14f)
            drawCircle(color = Color(0xFF44444C), radius = size.minDimension * 0.055f, center = pivot)
            drawCircle(color = Color(0xFF9E9EA8), radius = size.minDimension * 0.028f, center = pivot)

            rotate(degrees = tonearmAngle, pivot = pivot) {
                val elbow = Offset(pivot.x - size.width * 0.03f, pivot.y + size.height * 0.36f)
                val head = Offset(elbow.x - size.width * 0.09f, elbow.y + size.height * 0.11f)
                drawLine(
                    color = Color(0xFFD0D0D8),
                    start = pivot,
                    end = elbow,
                    strokeWidth = size.minDimension * 0.02f,
                    cap = StrokeCap.Round,
                )
                drawLine(
                    color = Color(0xFFB5B5BE),
                    start = elbow,
                    end = head,
                    strokeWidth = size.minDimension * 0.022f,
                    cap = StrokeCap.Round,
                )
                drawCircle(
                    color = accentColor,
                    radius = size.minDimension * 0.024f,
                    center = head,
                )
            }
        }
    }
}

@Preview(name = "Vinyl Turntable - Playing", showBackground = true)
@Composable
private fun VinylTurntablePreview() {
    VinylTheme(isDarkTheme = true) {
        VinylTurntable(
            isPlaying = true,
            artwork = ArtworkRequest("", 0, null, "", useGeneratedArt = true, fallbackTitle = "Đường về"),
            accentColor = MaterialTheme.colorScheme.primary,
            modifier = Modifier.size(280.dp),
        )
    }
}
