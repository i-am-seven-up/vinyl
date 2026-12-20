package com.vinyl.playlist

import android.net.Uri
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGesturesAfterLongPress
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ListItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.compose.ui.zIndex
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import coil3.compose.AsyncImage
import com.vinyl.R
import com.vinyl.library.ArtworkRequest
import com.vinyl.library.normalizeSearchText
import com.vinyl.personalization.CropRect
import com.vinyl.personalization.ImageCropDialog
import com.vinyl.shared.database.Playlist
import com.vinyl.shared.database.PlaylistSong
import com.vinyl.shared.database.Song
import com.vinyl.shared.ui.VinylIcons
import com.vinyl.shared.ui.VinylTheme
import kotlin.math.roundToInt

@Composable
internal fun PlaylistsRoute(
    factory: ViewModelProvider.Factory,
    canPlay: Boolean,
    onPlay: (List<Song>, Int) -> Unit,
) {
    val model: PlaylistsViewModel = viewModel(factory = factory)
    val state by model.uiState.collectAsStateWithLifecycle()
    var pendingCoverTarget by remember { mutableStateOf<Pair<String, Uri>?>(null) }
    var pickingForId by remember { mutableStateOf<String?>(null) }
    val photoPicker = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri ->
        val id = pickingForId
        pickingForId = null
        if (uri != null && id != null) pendingCoverTarget = id to uri
    }

    BackHandler(state.selectedId != null) { model.selectPlaylist(null) }
    PlaylistsScreen(
        state = state,
        canPlay = canPlay,
        onSelect = model::selectPlaylist,
        onCreate = model::createPlaylist,
        onRename = model::renamePlaylist,
        onDelete = model::deletePlaylist,
        onAddSongs = model::addSongs,
        onPickCover = { id ->
            pickingForId = id
            photoPicker.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly))
        },
        onClearCover = model::clearCover,
        onRemove = model::removeItem,
        onMove = model::moveItem,
        onPlay = onPlay,
        onRetry = model::retry,
        onClearError = model::clearError,
    )

    val cropTarget = pendingCoverTarget
    if (cropTarget != null) {
        ImageCropDialog(
            sourceUri = cropTarget.second,
            onDismiss = { pendingCoverTarget = null },
            onConfirm = { rect: CropRect ->
                pendingCoverTarget = null
                model.setCover(cropTarget.first, cropTarget.second, rect)
            },
        )
    }
}

@Composable
internal fun PlaylistsScreen(
    state: PlaylistsUiState,
    canPlay: Boolean,
    onSelect: (String?) -> Unit,
    onCreate: (String) -> Unit,
    onRename: (String, String) -> Unit,
    onDelete: (String) -> Unit,
    onAddSongs: (String, List<String>) -> Unit,
    onPickCover: (String) -> Unit = {},
    onClearCover: (String) -> Unit = {},
    onRemove: (String, String) -> Unit,
    onMove: (String, String, Int) -> Unit,
    onPlay: (List<Song>, Int) -> Unit,
    onRetry: () -> Unit,
    onClearError: () -> Unit,
) {
    var nameDialog by rememberSaveable { mutableStateOf<String?>(null) }
    var showPicker by rememberSaveable(state.selectedId) { mutableStateOf(false) }
    var showDelete by rememberSaveable(state.selectedId) { mutableStateOf(false) }
    var showHeaderMenu by remember(state.selectedId) { mutableStateOf(false) }
    val selected = state.playlists.find { it.id == state.selectedId }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(horizontal = 16.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        if (state.selectedId == null) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Text(stringResource(R.string.playlists_title), style = MaterialTheme.typography.headlineLarge)
                Button(
                    onClick = { nameDialog = "create" },
                    enabled = !state.isSaving,
                    contentPadding = PaddingValues(horizontal = 14.dp, vertical = 8.dp),
                ) {
                    Icon(VinylIcons.Add, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(6.dp))
                    Text(stringResource(R.string.playlist_create))
                }
            }
        } else {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                IconButton(onClick = { onSelect(null) }) {
                    Icon(VinylIcons.Back, contentDescription = stringResource(R.string.playlist_back))
                }
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = selected?.name ?: stringResource(R.string.playlists_title),
                        style = MaterialTheme.typography.headlineSmall,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    if (selected != null) {
                        Text(
                            text = pluralStringResource(R.plurals.library_song_count, state.songs.size, state.songs.size),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
                if (selected != null) {
                    Box {
                        IconButton(onClick = { showHeaderMenu = true }, enabled = !state.isSaving) {
                            Icon(VinylIcons.MoreVert, contentDescription = stringResource(R.string.queue_actions))
                        }
                        DropdownMenu(expanded = showHeaderMenu, onDismissRequest = { showHeaderMenu = false }) {
                            DropdownMenuItem(
                                text = { Text(stringResource(R.string.playlist_change_cover)) },
                                onClick = { showHeaderMenu = false; onPickCover(selected.id) },
                            )
                            if (!selected.coverPath.isNullOrBlank()) {
                                DropdownMenuItem(
                                    text = { Text(stringResource(R.string.playlist_clear_cover)) },
                                    onClick = { showHeaderMenu = false; onClearCover(selected.id) },
                                )
                            }
                            DropdownMenuItem(
                                text = { Text(stringResource(R.string.playlist_rename)) },
                                onClick = { showHeaderMenu = false; nameDialog = "rename" },
                            )
                            DropdownMenuItem(
                                text = { Text(stringResource(R.string.playlist_delete), color = MaterialTheme.colorScheme.error) },
                                onClick = { showHeaderMenu = false; showDelete = true },
                            )
                        }
                    }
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
                Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text(state.errorMessage, style = MaterialTheme.typography.bodySmall)
                    Row {
                        TextButton(onClick = onRetry) { Text(stringResource(R.string.playlist_retry)) }
                        TextButton(onClick = onClearError) { Text(stringResource(R.string.playlist_close)) }
                    }
                }
            }
        }

        if (state.isLoading) {
            Box(Modifier.fillMaxWidth().padding(24.dp), contentAlignment = Alignment.Center) {
                CircularProgressIndicator()
            }
        } else if (state.selectedId == null) {
            if (state.playlists.isEmpty()) {
                PlaylistEmptyCard(stringResource(R.string.playlist_empty))
            } else {
                LazyColumn(
                    modifier = Modifier.weight(1f),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                    contentPadding = PaddingValues(bottom = 12.dp),
                ) {
                    items(state.playlists, key = { it.id }) { playlist ->
                        Surface(
                            shape = MaterialTheme.shapes.medium,
                            color = MaterialTheme.colorScheme.surfaceContainerLow,
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(MaterialTheme.shapes.medium)
                                .clickable { onSelect(playlist.id) },
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 12.dp, vertical = 12.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(12.dp),
                            ) {
                                Box(
                                    modifier = Modifier
                                        .size(48.dp)
                                        .clip(RoundedCornerShape(12.dp))
                                        .background(MaterialTheme.colorScheme.primaryContainer),
                                    contentAlignment = Alignment.Center,
                                ) {
                                    Icon(
                                        imageVector = VinylIcons.Playlist,
                                        contentDescription = null,
                                        tint = MaterialTheme.colorScheme.onPrimaryContainer,
                                        modifier = Modifier.size(22.dp),
                                    )
                                    if (!playlist.coverPath.isNullOrBlank()) {
                                        val coverReq = remember(playlist.coverPath) {
                                            ArtworkRequest("", 0L, null, "", customArtPath = playlist.coverPath)
                                        }
                                        AsyncImage(
                                            model = coverReq,
                                            contentDescription = null,
                                            contentScale = ContentScale.Crop,
                                            modifier = Modifier.fillMaxSize(),
                                        )
                                    }
                                }
                                Text(
                                    text = playlist.name,
                                    style = MaterialTheme.typography.titleMedium,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                    modifier = Modifier.weight(1f),
                                )
                                Icon(
                                    imageVector = VinylIcons.ChevronRight,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                        }
                    }
                }
            }
        } else if (selected == null) {
            PlaylistEmptyCard(stringResource(R.string.playlist_missing))
        } else {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Button(
                    onClick = { onPlay(state.songs.map { it.song }, 0) },
                    enabled = canPlay && state.songs.isNotEmpty(),
                    modifier = Modifier.weight(1f),
                ) {
                    Icon(VinylIcons.Play, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(6.dp))
                    Text(stringResource(R.string.playlist_play))
                }
                OutlinedButton(
                    onClick = { showPicker = true },
                    enabled = !state.isSaving,
                    modifier = Modifier.weight(1f),
                ) {
                    Icon(VinylIcons.Add, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(6.dp))
                    Text(stringResource(R.string.playlist_add))
                }
            }

            if (state.songs.isEmpty()) {
                PlaylistEmptyCard(stringResource(R.string.playlist_empty_songs))
            } else {
                if (state.songs.size > 1) {
                    Text(
                        text = stringResource(R.string.playlist_drag_hint),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                LazyColumn(
                    modifier = Modifier.weight(1f),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                    contentPadding = PaddingValues(bottom = 12.dp),
                ) {
                    // Keep item.id as stable key so duplicate songs stay distinct occurrences.
                    itemsIndexed(state.songs, key = { _, row -> row.item.id }) { index, row ->
                        PlaylistSongRow(
                            row = row,
                            index = index,
                            lastIndex = state.songs.lastIndex,
                            canPlay = canPlay,
                            isSaving = state.isSaving,
                            onPlay = { onPlay(state.songs.map { it.song }, index) },
                            onMove = { offset -> onMove(selected.id, row.item.id, offset) },
                            onRemove = { onRemove(selected.id, row.item.id) },
                        )
                    }
                }
            }
        }
    }

    if (nameDialog != null) {
        PlaylistNameDialog(
            initialName = if (nameDialog == "rename") selected?.name.orEmpty() else "",
            onDismiss = { nameDialog = null },
        ) { name ->
            if (nameDialog == "rename" && selected != null) onRename(selected.id, name) else onCreate(name)
            nameDialog = null
        }
    }
    if (showDelete && selected != null) {
        AlertDialog(
            onDismissRequest = { showDelete = false },
            title = { Text(stringResource(R.string.playlist_delete_title)) },
            text = { Text(stringResource(R.string.playlist_delete_message, selected.name)) },
            confirmButton = {
                TextButton(onClick = { onDelete(selected.id); showDelete = false }) {
                    Text(stringResource(R.string.playlist_confirm_delete), color = MaterialTheme.colorScheme.error)
                }
            },
            dismissButton = {
                TextButton(onClick = { showDelete = false }) { Text(stringResource(R.string.playlist_cancel)) }
            },
        )
    }
    if (showPicker && selected != null) {
        PlaylistSongPickerDialog(
            library = state.library,
            isSaving = state.isSaving,
            onDismiss = { showPicker = false },
            onConfirm = { uris ->
                onAddSongs(selected.id, uris)
                showPicker = false
            },
        )
    }
}

@Composable
private fun PlaylistSongPickerDialog(
    library: List<Song>,
    isSaving: Boolean,
    onDismiss: () -> Unit,
    onConfirm: (List<String>) -> Unit,
) {
    var query by rememberSaveable { mutableStateOf("") }
    val selectedUris = remember { mutableStateListOf<String>() }
    val filtered = remember(library, query) {
        val norm = normalizeSearchText(query.trim())
        if (norm.isBlank()) library
        else library.filter { it.titleNorm.contains(norm) || it.artistNorm.contains(norm) || it.albumNorm.contains(norm) }
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.playlist_picker)) },
        text = {
            if (library.isEmpty()) {
                Text(stringResource(R.string.playlist_library_empty))
            } else {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(
                        value = query,
                        onValueChange = { query = it },
                        placeholder = { Text(stringResource(R.string.playlist_picker_search)) },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth(),
                    )
                    LazyColumn(Modifier.heightIn(max = 320.dp)) {
                        items(filtered, key = { it.contentUri }) { song ->
                            val checked = song.contentUri in selectedUris
                            ListItem(
                                leadingContent = {
                                    Checkbox(
                                        checked = checked,
                                        onCheckedChange = null,
                                    )
                                },
                                headlineContent = { Text(song.title, maxLines = 1, overflow = TextOverflow.Ellipsis) },
                                supportingContent = { Text(song.artist, maxLines = 1, overflow = TextOverflow.Ellipsis) },
                                modifier = Modifier.clickable(enabled = !isSaving) {
                                    if (checked) selectedUris.remove(song.contentUri) else selectedUris.add(song.contentUri)
                                },
                            )
                        }
                    }
                }
            }
        },
        confirmButton = {
            TextButton(
                onClick = { onConfirm(selectedUris.toList()) },
                enabled = selectedUris.isNotEmpty() && !isSaving,
            ) {
                Text(stringResource(R.string.playlist_add_selected, selectedUris.size))
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text(stringResource(R.string.playlist_close)) }
        },
    )
}

@Composable
private fun PlaylistSongRow(
    row: PlaylistSong,
    index: Int,
    lastIndex: Int,
    canPlay: Boolean,
    isSaving: Boolean,
    onPlay: () -> Unit,
    onMove: (Int) -> Unit,
    onRemove: () -> Unit,
) {
    val artwork = remember(row.song) {
        ArtworkRequest(row.song.contentUri, row.song.dateModified, row.song.relativePath, row.song.volumeName)
    }
    var dragOffsetY by remember(row.item.id) { mutableFloatStateOf(0f) }
    var isDragging by remember(row.item.id) { mutableStateOf(false) }
    var rowHeightPx by remember { mutableIntStateOf(160) }

    Surface(
        shape = MaterialTheme.shapes.medium,
        color = if (isDragging) {
            MaterialTheme.colorScheme.surfaceContainerHighest
        } else {
            MaterialTheme.colorScheme.surfaceContainerLow
        },
        shadowElevation = if (isDragging) 8.dp else 0.dp,
        modifier = Modifier
            .fillMaxWidth()
            .zIndex(if (isDragging) 1f else 0f)
            .onSizeChanged { if (it.height > 0) rowHeightPx = it.height }
            .graphicsLayer { translationY = dragOffsetY },
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .clickable(enabled = canPlay && !isDragging, onClick = onPlay)
                .padding(start = 8.dp, top = 8.dp, bottom = 8.dp, end = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Box(
                modifier = Modifier
                    .size(32.dp)
                    .pointerInput(row.item.id, index, lastIndex, isSaving) {
                        if (isSaving || lastIndex <= 0) return@pointerInput
                        detectDragGesturesAfterLongPress(
                            onDragStart = {
                                isDragging = true
                                dragOffsetY = 0f
                            },
                            onDrag = { change, dragAmount ->
                                change.consume()
                                dragOffsetY += dragAmount.y
                            },
                            onDragCancel = {
                                isDragging = false
                                dragOffsetY = 0f
                            },
                            onDragEnd = {
                                val stepPx = rowHeightPx.coerceAtLeast(1).toFloat()
                                val offset = (dragOffsetY / stepPx).roundToInt().coerceIn(-index, lastIndex - index)
                                isDragging = false
                                dragOffsetY = 0f
                                if (offset != 0) onMove(offset)
                            },
                        )
                    },
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    imageVector = VinylIcons.DragHandle,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.size(20.dp),
                )
            }
            Box(
                modifier = Modifier
                    .size(44.dp)
                    .clip(RoundedCornerShape(10.dp))
                    .background(MaterialTheme.colorScheme.surfaceVariant),
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    imageVector = VinylIcons.Library,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.size(20.dp),
                )
                AsyncImage(
                    model = artwork,
                    contentDescription = null,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.fillMaxSize(),
                )
            }
            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(2.dp),
            ) {
                Text(
                    text = row.song.title,
                    style = MaterialTheme.typography.titleSmall,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    text = row.song.artist,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            IconButton(
                onClick = { onMove(-1) },
                enabled = index > 0 && !isSaving,
                modifier = Modifier.size(34.dp),
            ) {
                Icon(VinylIcons.KeyboardArrowUp, contentDescription = stringResource(R.string.playlist_up), modifier = Modifier.size(20.dp))
            }
            IconButton(
                onClick = { onMove(1) },
                enabled = index < lastIndex && !isSaving,
                modifier = Modifier.size(34.dp),
            ) {
                Icon(VinylIcons.KeyboardArrowDown, contentDescription = stringResource(R.string.playlist_down), modifier = Modifier.size(20.dp))
            }
            IconButton(
                onClick = onRemove,
                enabled = !isSaving,
                modifier = Modifier.size(34.dp),
            ) {
                Icon(VinylIcons.Delete, contentDescription = stringResource(R.string.playlist_remove), modifier = Modifier.size(18.dp))
            }
        }
    }
}

@Composable
private fun PlaylistEmptyCard(message: String) {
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
                imageVector = VinylIcons.Playlist,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.size(36.dp),
            )
            Text(
                text = message,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = TextAlign.Center,
            )
        }
    }
}

@Composable
private fun PlaylistNameDialog(initialName: String, onDismiss: () -> Unit, onSave: (String) -> Unit) {
    var name by rememberSaveable { mutableStateOf(initialName) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(if (initialName.isEmpty()) stringResource(R.string.playlist_create) else stringResource(R.string.playlist_rename_title)) },
        text = {
            OutlinedTextField(
                value = name,
                onValueChange = { name = it },
                label = { Text(stringResource(R.string.playlist_name)) },
                singleLine = true,
            )
        },
        confirmButton = {
            TextButton(onClick = { onSave(name.trim()) }, enabled = name.isNotBlank()) {
                Text(stringResource(R.string.playlist_save))
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text(stringResource(R.string.playlist_cancel)) }
        },
    )
}

@Preview(name = "Playlists - Light", showBackground = true)
@Composable
private fun PlaylistsPreview() {
    VinylTheme {
        Surface {
            PlaylistsScreen(
                state = PlaylistsUiState(isLoading = false, playlists = listOf(Playlist("sample", "Nhạc yêu thích"))),
                canPlay = false,
                onSelect = {},
                onCreate = {},
                onRename = { _, _ -> },
                onDelete = {},
                onAddSongs = { _, _ -> },
                onRemove = { _, _ -> },
                onMove = { _, _, _ -> },
                onPlay = { _, _ -> },
                onRetry = {},
                onClearError = {},
            )
        }
    }
}

@Preview(name = "Playlists - Empty Dark", showBackground = true)
@Composable
private fun PlaylistsEmptyDarkPreview() {
    VinylTheme(isDarkTheme = true) {
        Surface {
            PlaylistsScreen(
                state = PlaylistsUiState(isLoading = false),
                canPlay = false,
                onSelect = {},
                onCreate = {},
                onRename = { _, _ -> },
                onDelete = {},
                onAddSongs = { _, _ -> },
                onRemove = { _, _ -> },
                onMove = { _, _, _ -> },
                onPlay = { _, _ -> },
                onRetry = {},
                onClearError = {},
            )
        }
    }
}
