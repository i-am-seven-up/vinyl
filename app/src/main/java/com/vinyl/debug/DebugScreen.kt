package com.vinyl.debug

import android.os.Process
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.vinyl.R
import com.vinyl.player.PlaybackUiState
import com.vinyl.shared.ui.VinylIcons
import com.vinyl.shared.ui.VinylTheme

@Composable
internal fun DebugRoute(
    factory: ViewModelProvider.Factory,
    playback: PlaybackUiState,
    onJumpNearEnd: () -> Unit,
    onBack: () -> Unit,
) {
    val model: DebugViewModel = viewModel(factory = factory)
    val state by model.uiState.collectAsStateWithLifecycle()
    DebugScreen(
        state = state,
        playback = playback,
        onSeedWrapped = model::seedWrappedData,
        onClearSeeded = model::clearSeededData,
        onJumpNearEnd = onJumpNearEnd,
        onKillProcess = { Process.killProcess(Process.myPid()) },
        onBack = onBack,
    )
}

@Composable
internal fun DebugScreen(
    state: DebugUiState,
    playback: PlaybackUiState,
    onSeedWrapped: () -> Unit,
    onClearSeeded: () -> Unit,
    onJumpNearEnd: () -> Unit,
    onKillProcess: () -> Unit,
    onBack: () -> Unit,
) {
    val samples = remember { mutableStateListOf<Pair<Float, Float>>() }
    LaunchedEffect(playback.positionMs, playback.crossfadeOutVolume, playback.crossfadeInVolume, playback.isCrossfading) {
        samples.add(playback.crossfadeOutVolume to playback.crossfadeInVolume)
        if (samples.size > 60) samples.removeAt(0)
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 16.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            IconButton(onClick = onBack) {
                Icon(VinylIcons.Back, contentDescription = stringResource(R.string.queue_back))
            }
            Text(stringResource(R.string.debug_title), style = MaterialTheme.typography.headlineSmall)
        }

        if (state.statusMessage != null) {
            Surface(
                shape = MaterialTheme.shapes.medium,
                color = MaterialTheme.colorScheme.secondaryContainer,
                contentColor = MaterialTheme.colorScheme.onSecondaryContainer,
                modifier = Modifier.fillMaxWidth(),
            ) {
                Text(state.statusMessage, style = MaterialTheme.typography.bodySmall, modifier = Modifier.padding(12.dp))
            }
        }

        Surface(
            shape = MaterialTheme.shapes.large,
            color = MaterialTheme.colorScheme.surfaceContainerLow,
            modifier = Modifier.fillMaxWidth(),
        ) {
            Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("Trạng thái Player & Crossfade", style = MaterialTheme.typography.titleMedium)
                Text("Bài hiện tại: ${playback.title.ifBlank { "—" }} (${playback.currentIndex + 1}/${playback.queue.size})", style = MaterialTheme.typography.bodySmall)
                Text("Vị trí: ${playback.positionMs} ms / ${playback.durationMs} ms · Playing: ${playback.isPlaying}", style = MaterialTheme.typography.bodySmall)
                Text(
                    "Crossfade: ${if (playback.isCrossfading) "ACTIVE" else "IDLE"} · Out=${"%.2f".format(playback.crossfadeOutVolume)} · In=${"%.2f".format(playback.crossfadeInVolume)}",
                    style = MaterialTheme.typography.bodySmall,
                )
                VolumeCurveChart(
                    samples = samples,
                    outColor = MaterialTheme.colorScheme.primary,
                    inColor = MaterialTheme.colorScheme.tertiary,
                    modifier = Modifier.fillMaxWidth().height(90.dp),
                )
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Button(
                        onClick = onJumpNearEnd,
                        enabled = playback.isConnected && playback.hasMedia && playback.durationMs > 12_000L,
                        modifier = Modifier.weight(1f),
                    ) {
                        Text("Nhảy -10s cuối bài")
                    }
                    OutlinedButton(onClick = onKillProcess, modifier = Modifier.weight(1f)) {
                        Text("Kill process")
                    }
                }
            }
        }

        Surface(
            shape = MaterialTheme.shapes.large,
            color = MaterialTheme.colorScheme.surfaceContainerLow,
            modifier = Modifier.fillMaxWidth(),
        ) {
            Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("Dữ liệu Wrapped & play_events", style = MaterialTheme.typography.titleMedium)
                Text("Bài hát trong Room: ${state.songCount}", style = MaterialTheme.typography.bodySmall)
                Text("Tổng lượt nghe: ${state.totalEvents} (dữ liệu mẫu: ${state.seededEvents})", style = MaterialTheme.typography.bodySmall)
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Button(onClick = onSeedWrapped, enabled = !state.isBusy, modifier = Modifier.weight(1f)) {
                        Text("Seed 3 tháng")
                    }
                    OutlinedButton(onClick = onClearSeeded, enabled = !state.isBusy && state.seededEvents > 0, modifier = Modifier.weight(1f)) {
                        Text("Xóa seed")
                    }
                }
                for (event in state.recentEvents) {
                    Text(
                        text = "• ${event.id.take(18)} | ${event.listenedMs / 1000}s | ${event.mediaId.takeLast(24)}",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
        }
    }
}

@Composable
private fun VolumeCurveChart(
    samples: List<Pair<Float, Float>>,
    outColor: Color,
    inColor: Color,
    modifier: Modifier = Modifier,
) {
    Canvas(modifier = modifier) {
        drawLine(Color.Gray.copy(alpha = 0.3f), Offset(0f, size.height), Offset(size.width, size.height), 1f)
        drawLine(Color.Gray.copy(alpha = 0.3f), Offset(0f, 0f), Offset(size.width, 0f), 1f)
        if (samples.size < 2) return@Canvas
        val stepX = size.width / (samples.size - 1).coerceAtLeast(1)
        val outPath = Path()
        val inPath = Path()
        samples.forEachIndexed { idx, (outV, inV) ->
            val x = idx * stepX
            val outY = size.height * (1f - outV.coerceIn(0f, 1f))
            val inY = size.height * (1f - inV.coerceIn(0f, 1f))
            if (idx == 0) {
                outPath.moveTo(x, outY)
                inPath.moveTo(x, inY)
            } else {
                outPath.lineTo(x, outY)
                inPath.lineTo(x, inY)
            }
        }
        drawPath(outPath, outColor, style = Stroke(width = 3f))
        drawPath(inPath, inColor, style = Stroke(width = 3f))
    }
}

@Preview(name = "Debug - Dark", showBackground = true)
@Composable
private fun DebugPreview() {
    VinylTheme(isDarkTheme = true) {
        Surface {
            DebugScreen(
                state = DebugUiState(songCount = 12, totalEvents = 42, seededEvents = 36),
                playback = PlaybackUiState(isConnected = true, hasMedia = true, title = "Đường về", durationMs = 200_000, positionMs = 95_000),
                onSeedWrapped = {},
                onClearSeeded = {},
                onJumpNearEnd = {},
                onKillProcess = {},
                onBack = {},
            )
        }
    }
}
