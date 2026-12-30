package com.vinyl.player

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGesturesAfterLongPress
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.compose.ui.zIndex
import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata
import com.vinyl.R
import com.vinyl.shared.ui.VinylIcons
import com.vinyl.shared.ui.VinylTheme
import kotlin.math.abs

@Composable
internal fun QueueScreen(
    state: PlaybackUiState,
    onPlayItem: (Int) -> Unit,
    onRemoveItem: (Int) -> Unit,
    onBack: () -> Unit,
    onMoveItem: (Int, Int) -> Unit = { _, _ -> },
) {
    val listState = rememberLazyListState()
    val moveItem by rememberUpdatedState(onMoveItem)
    val canMove = state.isConnected && !state.isShuffling && state.queue.size > 1
    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(horizontal = 16.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            IconButton(onClick = onBack) {
                Icon(VinylIcons.Back, contentDescription = stringResource(R.string.queue_back))
            }
            Column(modifier = Modifier.weight(1f)) {
                Text(stringResource(R.string.queue_title), style = MaterialTheme.typography.headlineSmall)
                if (state.queue.isNotEmpty()) {
                    Text(
                        text = pluralStringResource(R.plurals.library_song_count, state.queue.size, state.queue.size),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
        }

        if (state.errorMessage != null) {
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

        if (state.isShuffling) {
            Surface(
                shape = MaterialTheme.shapes.medium,
                color = MaterialTheme.colorScheme.secondaryContainer,
                contentColor = MaterialTheme.colorScheme.onSecondaryContainer,
                modifier = Modifier.fillMaxWidth(),
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Icon(VinylIcons.Shuffle, contentDescription = null, modifier = Modifier.size(18.dp))
                    Text(stringResource(R.string.queue_order), style = MaterialTheme.typography.bodySmall)
                }
            }
        }

        if (state.queue.isEmpty()) {
            Surface(
                shape = MaterialTheme.shapes.large,
                color = MaterialTheme.colorScheme.surfaceContainerLow,
                modifier = Modifier.fillMaxWidth(),
            ) {
                Column(
                    modifier = Modifier.padding(24.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Icon(
                        imageVector = VinylIcons.QueueMusic,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(36.dp),
                    )
                    Text(
                        text = stringResource(R.string.queue_empty),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        textAlign = TextAlign.Center,
                    )
                }
            }
        } else {
            LazyColumn(
                state = listState,
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(6.dp),
                contentPadding = PaddingValues(bottom = 12.dp),
            ) {
                // Indices identify occurrences: the same media ID can occur more than once.
                itemsIndexed(state.queue, key = { index, _ -> index }) { index, item ->
                    var dragOffset by remember(state.queue, canMove) { mutableFloatStateOf(0f) }
                    var isDragging by remember(state.queue, canMove) { mutableStateOf(false) }
                    val title = item.mediaMetadata.title?.toString().orEmpty()
                    val artist = item.mediaMetadata.artist?.toString().orEmpty()
                    val isCurrent = index == state.currentIndex
                    val containerColor = if (isCurrent) {
                        MaterialTheme.colorScheme.primaryContainer
                    } else {
                        MaterialTheme.colorScheme.surfaceContainerLow
                    }
                    val contentColor = if (isCurrent) {
                        MaterialTheme.colorScheme.onPrimaryContainer
                    } else {
                        MaterialTheme.colorScheme.onSurface
                    }
                    Surface(
                        shape = MaterialTheme.shapes.medium,
                        color = containerColor,
                        contentColor = contentColor,
                        modifier = Modifier
                            .fillMaxWidth()
                            .zIndex(if (isDragging) 1f else 0f)
                            .graphicsLayer { translationY = dragOffset }
                            .clip(MaterialTheme.shapes.medium)
                            .clickable(enabled = state.isConnected && !isDragging) { onPlayItem(index) },
                    ) {
                        Row(
                            modifier = Modifier.padding(start = 12.dp, top = 8.dp, bottom = 8.dp, end = 4.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(12.dp),
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(32.dp)
                                    .clip(CircleShape)
                                    .background(
                                        if (isCurrent) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.surfaceVariant,
                                    ),
                                contentAlignment = Alignment.Center,
                            ) {
                                if (isCurrent) {
                                    Icon(
                                        imageVector = VinylIcons.Play,
                                        contentDescription = stringResource(R.string.queue_current),
                                        tint = MaterialTheme.colorScheme.onPrimary,
                                        modifier = Modifier.size(16.dp),
                                    )
                                } else {
                                    Text(
                                        text = "${index + 1}",
                                        style = MaterialTheme.typography.labelMedium,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    )
                                }
                            }
                            Column(
                                modifier = Modifier.weight(1f),
                                verticalArrangement = Arrangement.spacedBy(2.dp),
                            ) {
                                if (isCurrent) {
                                    Text(
                                        text = stringResource(R.string.queue_current),
                                        style = MaterialTheme.typography.labelMedium,
                                        color = MaterialTheme.colorScheme.primary,
                                    )
                                }
                                Text(
                                    text = title,
                                    style = MaterialTheme.typography.titleSmall,
                                    maxLines = 2,
                                    overflow = TextOverflow.Ellipsis,
                                )
                                if (artist.isNotBlank()) {
                                    Text(
                                        text = artist,
                                        style = MaterialTheme.typography.bodySmall,
                                        color = contentColor.copy(alpha = 0.78f),
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                }
                            }
                            val removeDescription = stringResource(R.string.queue_remove_song, title)
                            if (canMove) {
                                val dragLabel = stringResource(R.string.queue_drag_song)
                                val moveUpLabel = stringResource(R.string.queue_move_up)
                                val moveDownLabel = stringResource(R.string.queue_move_down)
                                Box(
                                    modifier = Modifier.size(48.dp)
                                        .semantics {
                                            contentDescription = dragLabel
                                            customActions = buildList {
                                                if (index > 0) add(CustomAccessibilityAction(moveUpLabel) {
                                                    moveItem(index, index - 1)
                                                    true
                                                })
                                                if (index < state.queue.lastIndex) add(CustomAccessibilityAction(moveDownLabel) {
                                                    moveItem(index, index + 1)
                                                    true
                                                })
                                            }
                                        }
                                        .pointerInput(state.queue, index) {
                                            detectDragGesturesAfterLongPress(
                                                onDragStart = { isDragging = true },
                                                onDrag = { change, amount ->
                                                    change.consume()
                                                    dragOffset += amount.y
                                                },
                                                onDragCancel = {
                                                    isDragging = false
                                                    dragOffset = 0f
                                                },
                                                onDragEnd = {
                                                    val visible = listState.layoutInfo.visibleItemsInfo
                                                    val origin = visible.find { it.index == index }
                                                    // shortcut: drop within the visible rows, add edge scrolling for single-gesture moves across screens.
                                                    val target = origin?.let {
                                                        val center = it.offset + it.size / 2f + dragOffset
                                                        visible.minByOrNull { row -> abs(row.offset + row.size / 2f - center) }?.index
                                                    }
                                                    isDragging = false
                                                    dragOffset = 0f
                                                    if (target != null && target != index) moveItem(index, target)
                                                },
                                            )
                                        },
                                    contentAlignment = Alignment.Center,
                                ) {
                                    Icon(VinylIcons.DragHandle, contentDescription = null)
                                }
                            }
                            IconButton(
                                onClick = { onRemoveItem(index) },
                                enabled = state.isConnected,
                                modifier = Modifier.semantics { contentDescription = removeDescription },
                            ) {
                                Icon(
                                    imageVector = VinylIcons.Delete,
                                    contentDescription = null,
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

@Preview(name = "Queue - Empty", showBackground = true)
@Composable
private fun QueueEmptyPreview() {
    VinylTheme { Surface { QueueScreen(PlaybackUiState(isConnected = true), {}, {}, {}) } }
}

@Preview(name = "Queue - Light", showBackground = true)
@Composable
private fun QueuePreview() {
    val song = MediaItem.Builder().setMediaId("preview")
        .setMediaMetadata(MediaMetadata.Builder().setTitle("Đường về").setArtist("Vinyl").build()).build()
    VinylTheme { Surface { QueueScreen(PlaybackUiState(isConnected = true, queue = listOf(song, song), currentIndex = 1, isShuffling = true), {}, {}, {}) } }
}

@Preview(name = "Queue - Dark", showBackground = true)
@Composable
private fun QueueDarkPreview() {
    val song = MediaItem.Builder().setMediaId("preview")
        .setMediaMetadata(MediaMetadata.Builder().setTitle("Đường về").setArtist("Vinyl").build()).build()
    VinylTheme(isDarkTheme = true) { Surface { QueueScreen(PlaybackUiState(isConnected = true, queue = listOf(song, song), currentIndex = 0), {}, {}, {}) } }
}
