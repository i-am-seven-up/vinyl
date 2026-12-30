package com.vinyl.player

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.sizeIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.width
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.FilledIconButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.ListItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.repeatOnLifecycle
import androidx.media3.common.Player
import coil3.compose.AsyncImage
import com.vinyl.R
import com.vinyl.library.ArtworkColors
import com.vinyl.library.ArtworkRequest
import com.vinyl.personalization.GeneratedArtworkBox
import com.vinyl.shared.ui.VinylIcons
import com.vinyl.shared.ui.VinylTheme

@Composable
internal fun PlayerPositionEffect(viewModel: NowPlayingViewModel) {
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    LaunchedEffect(viewModel, lifecycle) {
        lifecycle.repeatOnLifecycle(Lifecycle.State.STARTED) { viewModel.pollPosition() }
    }
}

@Composable
internal fun NowPlayingScreen(
    state: PlaybackUiState,
    onPlayPause: () -> Unit,
    onNext: () -> Unit,
    onPrevious: () -> Unit,
    onSeek: (Long, Int?, String?) -> Unit,
    onRepeat: (Int) -> Unit,
    onShuffle: (Boolean) -> Unit,
    onBack: () -> Unit,
    onQueue: () -> Unit = {},
    artwork: ArtworkRequest? = null,
    findArtworkColors: suspend (ArtworkRequest) -> ArtworkColors? = { null },
    isVinylStyle: Boolean = false,
    onToggleVinylStyle: () -> Unit = {},
    onSetSleepTimer: (Long) -> Unit = {},
    onSetSleepTimerEndOfTrack: () -> Unit = {},
    onCancelSleepTimer: () -> Unit = {},
    isFavorite: Boolean? = null,
    onToggleFavorite: () -> Unit = {},
) {
    var showSleepDialog by remember { mutableStateOf(false) }
    val currentItem = state.queue.getOrNull(state.currentIndex)
    val albumTitle = currentItem?.mediaMetadata?.albumTitle?.toString().orEmpty()
    val paletteColors by produceState<ArtworkColors?>(null, artwork) {
        value = if (artwork == null) null else findArtworkColors(artwork)
    }

    // Bind drag draft to the active queue occurrence so track changes mid-drag never seek the next track (SB-002).
    val currentTrackKey = state.currentIndex to currentItem?.mediaId
    var dragState by remember { mutableStateOf<Pair<Pair<Int, String?>, Float>?>(null) }
    val activeDragPosition = dragState?.takeIf { it.first == currentTrackKey }?.second
    val safeDuration = state.durationMs.coerceAtLeast(1L).toFloat()
    val displayPositionMs = activeDragPosition?.toLong() ?: state.positionMs

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 24.dp, vertical = 12.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            IconButton(onClick = onBack) {
                Icon(
                    imageVector = VinylIcons.KeyboardArrowDown,
                    contentDescription = stringResource(R.string.player_minimize),
                )
            }
            Column(
                modifier = Modifier
                    .weight(1f)
                    .padding(horizontal = 8.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                Text(
                    text = stringResource(R.string.player_now_playing),
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                if (albumTitle.isNotBlank()) {
                    Text(
                        text = albumTitle,
                        style = MaterialTheme.typography.titleSmall,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
            IconButton(onClick = onQueue) {
                Icon(
                    imageVector = VinylIcons.QueueMusic,
                    contentDescription = stringResource(R.string.queue_title),
                )
            }
            if (isFavorite != null) {
                val description = stringResource(
                    if (isFavorite) R.string.player_favorite_remove else R.string.player_favorite_add,
                )
                IconButton(onClick = onToggleFavorite) {
                    Icon(
                        painterResource(if (isFavorite) R.drawable.ic_favorite else R.drawable.ic_favorite_border),
                        contentDescription = description,
                    )
                }
            }
        }

        Spacer(Modifier.height(20.dp))

        // Sleeve card or spinning Vinyl turntable.
        val sleeveBg = paletteColors?.let { Color(it.background) } ?: MaterialTheme.colorScheme.surfaceContainerHigh
        val sleeveFg = paletteColors?.let { Color(it.foreground) } ?: MaterialTheme.colorScheme.onSurfaceVariant
        if (isVinylStyle) {
            VinylTurntable(
                isPlaying = state.isPlaying,
                artwork = artwork,
                accentColor = MaterialTheme.colorScheme.primary,
                modifier = Modifier
                    .fillMaxWidth()
                    .sizeIn(maxWidth = 320.dp),
            )
        } else {
            Surface(
                shape = RoundedCornerShape(24.dp),
                color = sleeveBg,
                contentColor = sleeveFg,
                shadowElevation = 10.dp,
                modifier = Modifier
                    .fillMaxWidth()
                    .sizeIn(maxWidth = 320.dp)
                    .aspectRatio(1f),
            ) {
                Box(
                    modifier = Modifier.fillMaxSize(),
                    contentAlignment = Alignment.Center,
                ) {
                    if (artwork?.useGeneratedArt == true && artwork.fallbackTitle.isNotBlank()) {
                        GeneratedArtworkBox(title = artwork.fallbackTitle, modifier = Modifier.fillMaxSize())
                    } else {
                        VinylPlaceholderDisc(
                            ringColor = sleeveFg.copy(alpha = 0.2f),
                            labelColor = MaterialTheme.colorScheme.primary,
                            spindleColor = sleeveBg,
                        )
                        if (artwork != null) {
                            AsyncImage(
                                model = artwork,
                                contentDescription = null,
                                contentScale = ContentScale.Crop,
                                modifier = Modifier
                                    .fillMaxSize()
                                    .clip(RoundedCornerShape(24.dp)),
                            )
                        }
                    }
                }
            }
        }

        Spacer(Modifier.height(16.dp))

        Column(
            modifier = Modifier.fillMaxWidth(),
            verticalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            Text(
                text = state.title.ifBlank { stringResource(R.string.player_empty_title) },
                style = MaterialTheme.typography.headlineSmall,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                text = state.artist.ifBlank {
                    if (state.hasMedia) "" else stringResource(R.string.player_empty_subtitle)
                },
                style = MaterialTheme.typography.bodyLarge,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }

        if (state.errorMessage != null) {
            Spacer(Modifier.height(12.dp))
            Surface(
                shape = MaterialTheme.shapes.medium,
                color = MaterialTheme.colorScheme.errorContainer,
                contentColor = MaterialTheme.colorScheme.onErrorContainer,
                modifier = Modifier.fillMaxWidth(),
            ) {
                Text(
                    text = state.errorMessage,
                    style = MaterialTheme.typography.bodySmall,
                    modifier = Modifier.padding(12.dp),
                )
            }
        }

        Spacer(Modifier.height(20.dp))

        Slider(
            value = activeDragPosition ?: state.positionMs.toFloat().coerceIn(0f, safeDuration),
            onValueChange = { value -> dragState = currentTrackKey to value },
            onValueChangeFinished = {
                val pending = dragState
                dragState = null
                if (pending != null && pending.first == currentTrackKey) {
                    onSeek(pending.second.toLong(), pending.first.first, pending.first.second)
                }
            },
            valueRange = 0f..safeDuration,
            enabled = state.durationMs > 0 && state.isConnected,
            colors = SliderDefaults.colors(
                thumbColor = MaterialTheme.colorScheme.primary,
                activeTrackColor = MaterialTheme.colorScheme.primary,
                inactiveTrackColor = MaterialTheme.colorScheme.surfaceVariant,
            ),
            modifier = Modifier.fillMaxWidth(),
        )
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = formatPlaybackTime(displayPositionMs),
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            for (offsetMs in listOf(-10_000L, 10_000L)) {
                val label = if (offsetMs < 0) R.string.player_seek_back else R.string.player_seek_forward
                TextButton(
                    onClick = {
                        val target = (state.positionMs + offsetMs).coerceIn(0L, state.durationMs)
                        onSeek(target, currentTrackKey.first, currentTrackKey.second)
                    },
                    enabled = state.isConnected && state.durationMs > 0,
                ) {
                    Text(stringResource(label))
                }
            }
            Text(
                text = formatPlaybackTime(state.durationMs),
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }

        Spacer(Modifier.height(4.dp))

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceEvenly,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            IconButton(
                onClick = { onShuffle(!state.isShuffling) },
                enabled = state.isConnected,
            ) {
                Icon(
                    imageVector = VinylIcons.Shuffle,
                    contentDescription = stringResource(R.string.player_shuffle),
                    tint = if (state.isShuffling) {
                        MaterialTheme.colorScheme.primary
                    } else {
                        MaterialTheme.colorScheme.onSurfaceVariant
                    },
                )
            }

            IconButton(
                onClick = onPrevious,
                enabled = state.isConnected && state.hasMedia,
                modifier = Modifier.size(52.dp),
            ) {
                Icon(
                    imageVector = VinylIcons.SkipPrevious,
                    contentDescription = stringResource(R.string.player_previous),
                    modifier = Modifier.size(34.dp),
                )
            }

            FilledIconButton(
                onClick = onPlayPause,
                enabled = state.isConnected && state.hasMedia,
                shape = CircleShape,
                colors = IconButtonDefaults.filledIconButtonColors(
                    containerColor = MaterialTheme.colorScheme.primary,
                    contentColor = MaterialTheme.colorScheme.onPrimary,
                ),
                modifier = Modifier.size(68.dp),
            ) {
                Icon(
                    imageVector = if (state.isPlaying) VinylIcons.Pause else VinylIcons.Play,
                    contentDescription = stringResource(
                        if (state.isPlaying) R.string.player_pause else R.string.player_play,
                    ),
                    modifier = Modifier.size(36.dp),
                )
            }

            IconButton(
                onClick = onNext,
                enabled = state.canNext,
                modifier = Modifier.size(52.dp),
            ) {
                Icon(
                    imageVector = VinylIcons.SkipNext,
                    contentDescription = stringResource(R.string.player_next),
                    modifier = Modifier.size(34.dp),
                )
            }

            val repeatDescription = stringResource(
                when (state.repeatMode) {
                    Player.REPEAT_MODE_ONE -> R.string.player_repeat_one
                    Player.REPEAT_MODE_ALL -> R.string.player_repeat_all
                    else -> R.string.player_repeat_off
                },
            )
            IconButton(
                onClick = { onRepeat((state.repeatMode + 1) % 3) },
                enabled = state.isConnected,
            ) {
                Icon(
                    imageVector = if (state.repeatMode == Player.REPEAT_MODE_ONE) {
                        VinylIcons.RepeatOne
                    } else {
                        VinylIcons.Repeat
                    },
                    contentDescription = repeatDescription,
                    tint = if (state.repeatMode != Player.REPEAT_MODE_OFF) {
                        MaterialTheme.colorScheme.primary
                    } else {
                        MaterialTheme.colorScheme.onSurfaceVariant
                    },
                )
            }
        }

        Spacer(Modifier.height(14.dp))

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(10.dp, Alignment.CenterHorizontally),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            FilterChip(
                selected = isVinylStyle,
                onClick = onToggleVinylStyle,
                label = {
                    Text(
                        stringResource(
                            if (isVinylStyle) R.string.player_style_vinyl else R.string.player_style_default,
                        ),
                    )
                },
                leadingIcon = {
                    Icon(VinylIcons.Album, contentDescription = null, modifier = Modifier.size(16.dp))
                },
            )
            val sleepActive = state.sleepTimerEndOfTrack || state.sleepTimerRemainingMs != null
            FilterChip(
                selected = sleepActive,
                onClick = { showSleepDialog = true },
                enabled = state.isConnected,
                label = {
                    val remaining = state.sleepTimerRemainingMs
                    Text(
                        when {
                            state.sleepTimerEndOfTrack -> stringResource(R.string.sleep_timer_end_of_track)
                            remaining != null -> stringResource(R.string.sleep_timer_remaining, formatPlaybackTime(remaining))
                            else -> stringResource(R.string.sleep_timer_title)
                        },
                    )
                },
                leadingIcon = {
                    Icon(VinylIcons.Timer, contentDescription = null, modifier = Modifier.size(16.dp))
                },
            )
        }

        if (state.isShuffling || state.repeatMode != Player.REPEAT_MODE_OFF) {
            Spacer(Modifier.height(8.dp))
            val statusLabels = buildList {
                if (state.isShuffling) add(stringResource(R.string.player_shuffle))
                if (state.repeatMode == Player.REPEAT_MODE_ONE) add(stringResource(R.string.player_repeat_one))
                if (state.repeatMode == Player.REPEAT_MODE_ALL) add(stringResource(R.string.player_repeat_all))
            }
            Text(
                text = statusLabels.joinToString(" · "),
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.primary,
                textAlign = TextAlign.Center,
            )
        }
    }

    if (showSleepDialog) {
        AlertDialog(
            onDismissRequest = { showSleepDialog = false },
            title = { Text(stringResource(R.string.sleep_timer_title)) },
            text = {
                Column {
                    val presets = listOf(15, 30, 45, 60)
                    for (minutes in presets) {
                        ListItem(
                            headlineContent = { Text(stringResource(R.string.sleep_timer_minutes, minutes)) },
                            modifier = Modifier.clickable {
                                onSetSleepTimer(minutes * 60_000L)
                                showSleepDialog = false
                            },
                        )
                    }
                    ListItem(
                        headlineContent = { Text(stringResource(R.string.sleep_timer_end_of_track)) },
                        modifier = Modifier.clickable {
                            onSetSleepTimerEndOfTrack()
                            showSleepDialog = false
                        },
                    )
                    if (state.sleepTimerEndOfTrack || state.sleepTimerRemainingMs != null) {
                        ListItem(
                            headlineContent = {
                                Text(stringResource(R.string.sleep_timer_off), color = MaterialTheme.colorScheme.error)
                            },
                            modifier = Modifier.clickable {
                                onCancelSleepTimer()
                                showSleepDialog = false
                            },
                        )
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = { showSleepDialog = false }) {
                    Text(stringResource(R.string.playlist_close))
                }
            },
        )
    }
}

@Composable
private fun VinylPlaceholderDisc(
    ringColor: Color,
    labelColor: Color,
    spindleColor: Color,
) {
    Canvas(modifier = Modifier.fillMaxSize().padding(32.dp)) {
        val radius = size.minDimension / 2f
        val center = Offset(size.width / 2f, size.height / 2f)
        drawCircle(color = Color(0xFF1A1715), radius = radius, center = center)
        for (factor in listOf(0.88f, 0.74f, 0.6f, 0.46f)) {
            drawCircle(
                color = ringColor,
                radius = radius * factor,
                center = center,
                style = Stroke(width = 1.5.dp.toPx()),
            )
        }
        drawCircle(color = labelColor, radius = radius * 0.30f, center = center)
        drawCircle(color = spindleColor, radius = radius * 0.07f, center = center)
    }
}

private fun formatPlaybackTime(durationMs: Long): String {
    val totalSeconds = (durationMs.coerceAtLeast(0L)) / 1000L
    val hours = totalSeconds / 3600L
    val minutes = (totalSeconds % 3600L) / 60L
    val seconds = totalSeconds % 60L
    return if (hours > 0) {
        "$hours:${minutes.toString().padStart(2, '0')}:${seconds.toString().padStart(2, '0')}"
    } else {
        "$minutes:${seconds.toString().padStart(2, '0')}"
    }
}

@Preview(name = "NowPlaying - Light", showBackground = true)
@Composable
private fun NowPlayingLightPreview() {
    VinylTheme(isDarkTheme = false) {
        Surface {
            NowPlayingScreen(
                state = PlaybackUiState(
                    isConnected = true,
                    hasMedia = true,
                    isPlaying = true,
                    title = "Đường về",
                    artist = "Vinyl",
                    positionMs = 82_000,
                    durationMs = 235_000,
                    canNext = true,
                    canPrevious = true,
                    repeatMode = Player.REPEAT_MODE_ALL,
                    isShuffling = true,
                ),
                onPlayPause = {},
                onNext = {},
                onPrevious = {},
                onSeek = { _, _, _ -> },
                onRepeat = {},
                onShuffle = {},
                onBack = {},
            )
        }
    }
}

@Preview(name = "NowPlaying - Dark", showBackground = true)
@Composable
private fun NowPlayingDarkPreview() {
    VinylTheme(isDarkTheme = true) {
        Surface {
            NowPlayingScreen(
                state = PlaybackUiState(
                    isConnected = true,
                    hasMedia = true,
                    isPlaying = false,
                    title = "Một bản nhạc dài có nhiều ký tự để kiểm tra bố cục",
                    artist = "Nghệ sĩ Vinyl",
                    positionMs = 15_000,
                    durationMs = 198_000,
                    canNext = true,
                    canPrevious = true,
                ),
                onPlayPause = {},
                onNext = {},
                onPrevious = {},
                onSeek = { _, _, _ -> },
                onRepeat = {},
                onShuffle = {},
                onBack = {},
            )
        }
    }
}
