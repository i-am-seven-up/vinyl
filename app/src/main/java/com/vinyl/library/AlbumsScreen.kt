package com.vinyl.library

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.provider.Settings
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ListItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import coil3.compose.AsyncImage
import com.vinyl.R
import com.vinyl.personalization.GeneratedArtworkBox
import com.vinyl.shared.database.AlbumSummary
import com.vinyl.shared.database.Playlist
import com.vinyl.shared.database.Song
import com.vinyl.shared.ui.VinylIcons
import com.vinyl.shared.ui.VinylTheme

@Composable
internal fun AlbumsRoute(
    viewModel: AlbumsViewModel,
    onPlaySongs: (List<Song>, Int) -> Unit,
    onResumeAlbum: (songs: List<Song>, index: Int, positionMs: Long) -> Unit,
    playingSongUri: String?,
    playingPositionMs: Long,
    canPlay: Boolean,
    onPlayNext: (Song) -> Unit,
    onAddToQueue: (Song) -> Unit,
    findArtworkColors: suspend (ArtworkRequest) -> ArtworkColors?,
    sortDescending: Boolean = false,
    onSortDescendingChange: (Boolean) -> Unit = {},
    onEditAlbum: (String) -> Unit = {},
    playlists: List<Playlist> = emptyList(),
    onAddSongToPlaylist: (playlistId: String, songUri: String) -> Unit = { _, _ -> },
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val context = LocalContext.current
    val permission = if (Build.VERSION.SDK_INT >= 33) {
        Manifest.permission.READ_MEDIA_AUDIO
    } else {
        Manifest.permission.READ_EXTERNAL_STORAGE
    }
    val launcher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) {
        viewModel.onAudioPermissionChanged(it)
    }
    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) {
        viewModel.onAudioPermissionChanged(context.checkSelfPermission(permission) == PackageManager.PERMISSION_GRANTED)
    }
    BackHandler(enabled = state.selectedAlbumId != null) { viewModel.onAlbumsClick() }
    AlbumsScreen(
        uiState = state,
        onRequestPermission = { launcher.launch(permission) },
        onOpenSettings = {
            context.startActivity(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:${context.packageName}")))
        },
        onScan = viewModel::scanLibrary,
        onAlbumClick = viewModel::onAlbumClick,
        onAlbumsClick = viewModel::onAlbumsClick,
        onPlaySongs = onPlaySongs,
        onResumeAlbum = onResumeAlbum,
        playingSongUri = playingSongUri,
        playingPositionMs = playingPositionMs,
        canPlay = canPlay,
        onPlayNext = onPlayNext,
        onAddToQueue = onAddToQueue,
        findArtworkColors = findArtworkColors,
        sortDescending = sortDescending,
        onSortDescendingChange = onSortDescendingChange,
        onEditAlbum = onEditAlbum,
        playlists = playlists,
        onAddSongToPlaylist = onAddSongToPlaylist,
    )
}

@Composable
internal fun AlbumsScreen(
    uiState: AlbumsUiState,
    onRequestPermission: () -> Unit = {},
    onOpenSettings: () -> Unit = {},
    onScan: () -> Unit = {},
    onAlbumClick: (String) -> Unit = {},
    onAlbumsClick: () -> Unit = {},
    onPlaySongs: (List<Song>, Int) -> Unit = { _, _ -> },
    onResumeAlbum: (songs: List<Song>, index: Int, positionMs: Long) -> Unit = { _, _, _ -> },
    playingSongUri: String? = null,
    playingPositionMs: Long = 0L,
    canPlay: Boolean = false,
    onPlayNext: (Song) -> Unit = {},
    onAddToQueue: (Song) -> Unit = {},
    findArtworkColors: suspend (ArtworkRequest) -> ArtworkColors? = { null },
    sortDescending: Boolean = false,
    onSortDescendingChange: (Boolean) -> Unit = {},
    onEditAlbum: (String) -> Unit = {},
    playlists: List<Playlist> = emptyList(),
    onAddSongToPlaylist: (playlistId: String, songUri: String) -> Unit = { _, _ -> },
) {
    var mode by rememberSaveable { mutableStateOf("albums") }
    var artistId by rememberSaveable { mutableStateOf<String?>(null) }
    var playlistPickerSong by remember { mutableStateOf<Song?>(null) }
    val albumsById = remember(uiState.albums) { uiState.albums.associateBy { it.albumId } }
    val sortedAlbums = remember(uiState.albums, sortDescending) { if (sortDescending) uiState.albums.reversed() else uiState.albums }
    val sortedSongs = remember(uiState.allSongs, sortDescending) { if (sortDescending) uiState.allSongs.reversed() else uiState.allSongs }
    val artists = remember(uiState.allSongs, sortDescending) {
        val grouped = uiState.allSongs.groupBy { it.artistId }.values.sortedBy { it.first().artistNorm }
        if (sortDescending) grouped.reversed() else grouped
    }
    BackHandler(artistId != null) { artistId = null }
    val selectedAlbum = uiState.albums.find { it.albumId == uiState.selectedAlbumId }
    val selectedArtistName = remember(artists, artistId) {
        if (artistId == null) null else artists.find { it.first().artistId == artistId }?.first()?.artist
    }

    if (!uiState.hasPermission) {
        PermissionOnboarding(
            onRequestPermission = onRequestPermission,
            onOpenSettings = onOpenSettings,
        )
        return
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(horizontal = 16.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Row(
                modifier = Modifier.weight(1f),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                if (uiState.selectedAlbumId != null) {
                    IconButton(onClick = onAlbumsClick) {
                        Icon(VinylIcons.Back, contentDescription = stringResource(R.string.library_back))
                    }
                } else if (artistId != null) {
                    IconButton(onClick = { artistId = null }) {
                        Icon(VinylIcons.Back, contentDescription = stringResource(R.string.queue_back))
                    }
                }
                Text(
                    text = selectedAlbum?.title ?: selectedArtistName ?: stringResource(R.string.library_title),
                    style = MaterialTheme.typography.headlineLarge,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            IconButton(onClick = onScan, enabled = !uiState.isScanning) {
                Icon(VinylIcons.Refresh, contentDescription = stringResource(R.string.library_rescan))
            }
        }

        if (uiState.isLoading || uiState.isScanning) {
            Surface(
                shape = MaterialTheme.shapes.medium,
                color = MaterialTheme.colorScheme.surfaceContainerLow,
                modifier = Modifier.fillMaxWidth(),
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    CircularProgressIndicator(Modifier.size(20.dp), strokeWidth = 2.5.dp)
                    Text(stringResource(R.string.library_loading), style = MaterialTheme.typography.bodyMedium)
                }
            }
        }

        if (uiState.error != null) {
            Surface(
                shape = MaterialTheme.shapes.medium,
                color = MaterialTheme.colorScheme.errorContainer,
                contentColor = MaterialTheme.colorScheme.onErrorContainer,
                modifier = Modifier.fillMaxWidth(),
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    Text(
                        text = stringResource(
                            when (uiState.error) {
                                LibraryError.PERMISSION -> R.string.library_permission
                                LibraryError.SCAN -> R.string.library_scan_error
                                LibraryError.LOAD -> R.string.library_load_error
                            },
                        ),
                        style = MaterialTheme.typography.bodySmall,
                        modifier = Modifier.weight(1f),
                    )
                    TextButton(onClick = onScan, enabled = !uiState.isScanning) {
                        Text(stringResource(R.string.library_retry))
                    }
                }
            }
        }

        if (uiState.selectedAlbumId == null) {
            if (artistId == null) {
                Row(
                    modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    FilterChip(
                        selected = mode == "albums",
                        onClick = { mode = "albums"; artistId = null },
                        label = { Text(stringResource(R.string.library_albums)) },
                    )
                    FilterChip(
                        selected = mode == "songs",
                        onClick = { mode = "songs"; artistId = null },
                        label = { Text(stringResource(R.string.library_songs)) },
                    )
                    FilterChip(
                        selected = mode == "artists",
                        onClick = { mode = "artists"; artistId = null },
                        label = { Text(stringResource(R.string.library_artists)) },
                    )
                    FilterChip(
                        selected = mode == "favorites",
                        onClick = { mode = "favorites" },
                        label = { Text(stringResource(R.string.library_favorites)) },
                    )
                }
                if (mode != "favorites") Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.End,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    TextButton(onClick = { onSortDescendingChange(!sortDescending) }) {
                        Icon(VinylIcons.Sort, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(6.dp))
                        Text(stringResource(if (sortDescending) R.string.library_sort_desc else R.string.library_sort_asc))
                    }
                }
            }

            if (mode == "favorites" && uiState.favoriteSongs.isEmpty()) {
                if (!uiState.isLoading && !uiState.isScanning) {
                    LibraryEmptyState(stringResource(R.string.library_favorites_empty))
                }
            } else if (!uiState.isLoading && !uiState.isScanning && uiState.albums.isEmpty() && mode != "favorites") {
                LibraryEmptyState(stringResource(R.string.library_empty))
            } else {
                when (mode) {
                    "albums" -> LazyVerticalGrid(
                        columns = GridCells.Adaptive(minSize = 156.dp),
                        verticalArrangement = Arrangement.spacedBy(12.dp),
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                        contentPadding = PaddingValues(bottom = 12.dp),
                        modifier = Modifier.weight(1f),
                    ) {
                        items(sortedAlbums, key = { it.albumId }) { album ->
                            AlbumCard(album, onAlbumClick, findArtworkColors)
                        }
                    }

                    "songs", "favorites" -> LibrarySongs(
                        songs = if (mode == "favorites") uiState.favoriteSongs else sortedSongs,
                        albumsById = albumsById,
                        canPlay = canPlay,
                        onPlaySongs = onPlaySongs,
                        onPlayNext = onPlayNext,
                        onAddToQueue = onAddToQueue,
                        onAddToPlaylist = if (playlists.isNotEmpty()) { song -> playlistPickerSong = song } else null,
                        modifier = Modifier.weight(1f),
                    )

                    else -> {
                        val artistSongs = remember(sortedSongs, artistId) { sortedSongs.filter { it.artistId == artistId } }
                        if (artistId == null) {
                            LazyColumn(
                                verticalArrangement = Arrangement.spacedBy(8.dp),
                                contentPadding = PaddingValues(bottom = 12.dp),
                                modifier = Modifier.weight(1f),
                            ) {
                                items(artists, key = { it.first().artistId }) { songs ->
                                    ArtistRow(
                                        artistName = songs.first().artist,
                                        songCount = songs.size,
                                        onClick = { artistId = songs.first().artistId },
                                    )
                                }
                            }
                        } else {
                            LibrarySongs(
                                songs = artistSongs,
                                albumsById = albumsById,
                                canPlay = canPlay,
                                onPlaySongs = onPlaySongs,
                                onPlayNext = onPlayNext,
                                onAddToQueue = onAddToQueue,
                                onAddToPlaylist = if (playlists.isNotEmpty()) { song -> playlistPickerSong = song } else null,
                                modifier = Modifier.weight(1f),
                            )
                        }
                    }
                }
            }
        } else {
            if (selectedAlbum != null) {
                val progress = uiState.albumProgress
                // -1 also covers a saved song that is no longer on the device.
                val resumeIndex = uiState.songs.indexOfFirst { it.contentUri == progress?.songUri }
                val isAlreadyThere = playingSongUri == progress?.songUri && playingPositionMs >= (progress?.positionMs ?: 0L)
                AlbumDetailHeader(
                    album = selectedAlbum,
                    canPlay = canPlay && uiState.songs.isNotEmpty(),
                    onPlayAll = { onPlaySongs(uiState.songs, 0) },
                    onEdit = { onEditAlbum(selectedAlbum.albumId) },
                    resumeLabel = if (progress != null && resumeIndex >= 0 && !isAlreadyThere) {
                        stringResource(R.string.album_resume, resumeIndex + 1, formatDuration(progress.positionMs))
                    } else {
                        null
                    },
                    onResume = { if (progress != null) onResumeAlbum(uiState.songs, resumeIndex, progress.positionMs) },
                )
            }
            if (uiState.songs.isEmpty()) {
                LibraryEmptyState(stringResource(R.string.library_album_empty))
            } else {
                LibrarySongs(
                    songs = uiState.songs,
                    albumsById = albumsById,
                    canPlay = canPlay,
                    onPlaySongs = onPlaySongs,
                    onPlayNext = onPlayNext,
                    onAddToQueue = onAddToQueue,
                    onAddToPlaylist = if (playlists.isNotEmpty()) { song -> playlistPickerSong = song } else null,
                    modifier = Modifier.weight(1f),
                )
            }
        }
    }

    val songForPlaylist = playlistPickerSong
    if (songForPlaylist != null) {
        AlertDialog(
            onDismissRequest = { playlistPickerSong = null },
            title = { Text(stringResource(R.string.song_add_to_playlist)) },
            text = {
                LazyColumn {
                    items(playlists, key = { it.id }) { playlist ->
                        ListItem(
                            headlineContent = { Text(playlist.name, maxLines = 1, overflow = TextOverflow.Ellipsis) },
                            modifier = Modifier.clickable {
                                onAddSongToPlaylist(playlist.id, songForPlaylist.contentUri)
                                playlistPickerSong = null
                            },
                        )
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = { playlistPickerSong = null }) {
                    Text(stringResource(R.string.playlist_cancel))
                }
            },
        )
    }
}

@Composable
private fun PermissionOnboarding(
    onRequestPermission: () -> Unit,
    onOpenSettings: () -> Unit,
) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(24.dp),
        verticalArrangement = Arrangement.Center,
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Surface(
            shape = RoundedCornerShape(24.dp),
            color = MaterialTheme.colorScheme.surfaceContainerLow,
            tonalElevation = 2.dp,
            modifier = Modifier.fillMaxWidth(),
        ) {
            Column(
                modifier = Modifier.padding(24.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(14.dp),
            ) {
                Box(
                    modifier = Modifier
                        .size(72.dp)
                        .clip(CircleShape)
                        .background(MaterialTheme.colorScheme.primaryContainer),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(
                        imageVector = VinylIcons.Album,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.onPrimaryContainer,
                        modifier = Modifier.size(38.dp),
                    )
                }
                Text(
                    text = stringResource(R.string.app_name),
                    style = MaterialTheme.typography.headlineLarge,
                )
                Text(
                    text = stringResource(R.string.library_welcome),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    textAlign = TextAlign.Center,
                )
                Text(
                    text = stringResource(R.string.library_permission),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    textAlign = TextAlign.Center,
                )
                Spacer(Modifier.height(4.dp))
                Button(
                    onClick = onRequestPermission,
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Text(stringResource(R.string.library_grant_permission))
                }
                OutlinedButton(
                    onClick = onOpenSettings,
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Text(stringResource(R.string.library_open_settings))
                }
            }
        }
    }
}

@Composable
private fun LibraryEmptyState(message: String) {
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
                imageVector = VinylIcons.Library,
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

internal fun AlbumSummary.toArtworkRequest(): ArtworkRequest = ArtworkRequest(
    songUri = artworkUri,
    version = artworkVersion + overrideVersion,
    relativePath = relativePath,
    volumeName = volumeName,
    customArtPath = customArtPath,
    useGeneratedArt = useGeneratedArt,
    fallbackTitle = title,
)

@Composable
private fun AlbumCard(
    album: AlbumSummary,
    onAlbumClick: (String) -> Unit,
    findArtworkColors: suspend (ArtworkRequest) -> ArtworkColors?,
) {
    val request = remember(album) { album.toArtworkRequest() }
    val colors by produceState<ArtworkColors?>(null, request) { value = findArtworkColors(request) }
    val cardBg = colors?.let { Color(it.background) } ?: MaterialTheme.colorScheme.surfaceContainerLow
    val cardFg = colors?.let { Color(it.foreground) } ?: MaterialTheme.colorScheme.onSurface

    Surface(
        shape = RoundedCornerShape(16.dp),
        color = cardBg,
        contentColor = cardFg,
        tonalElevation = 2.dp,
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(16.dp))
            .clickable { onAlbumClick(album.albumId) },
    ) {
        Column {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .aspectRatio(1f)
                    .background(MaterialTheme.colorScheme.surfaceVariant),
                contentAlignment = Alignment.Center,
            ) {
                if (album.useGeneratedArt) {
                    GeneratedArtworkBox(title = album.title, modifier = Modifier.fillMaxSize())
                } else {
                    Icon(
                        imageVector = VinylIcons.Album,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(44.dp),
                    )
                    AsyncImage(
                        model = request,
                        contentDescription = null,
                        contentScale = ContentScale.Crop,
                        modifier = Modifier.fillMaxSize(),
                    )
                }
            }
            Column(
                modifier = Modifier.padding(12.dp),
                verticalArrangement = Arrangement.spacedBy(2.dp),
            ) {
                Text(
                    text = album.title,
                    style = MaterialTheme.typography.titleSmall,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    text = if (album.year != null) "${album.artist} · ${album.year}" else album.artist,
                    style = MaterialTheme.typography.bodySmall,
                    color = cardFg.copy(alpha = 0.8f),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    text = pluralStringResource(R.plurals.library_song_count, album.songCount, album.songCount),
                    style = MaterialTheme.typography.labelMedium,
                    color = cardFg.copy(alpha = 0.7f),
                )
            }
        }
    }
}

@Composable
private fun AlbumDetailHeader(
    album: AlbumSummary,
    canPlay: Boolean,
    onPlayAll: () -> Unit,
    onEdit: () -> Unit,
    resumeLabel: String?,
    onResume: () -> Unit,
) {
    val request = remember(album) { album.toArtworkRequest() }
    Surface(
        shape = RoundedCornerShape(18.dp),
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        modifier = Modifier.fillMaxWidth(),
    ) {
        Row(
            modifier = Modifier.padding(12.dp),
            horizontalArrangement = Arrangement.spacedBy(14.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Box(
                modifier = Modifier
                    .size(80.dp)
                    .clip(RoundedCornerShape(12.dp))
                    .background(MaterialTheme.colorScheme.surfaceVariant),
                contentAlignment = Alignment.Center,
            ) {
                if (album.useGeneratedArt) {
                    GeneratedArtworkBox(title = album.title, modifier = Modifier.fillMaxSize())
                } else {
                    Icon(
                        imageVector = VinylIcons.Album,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(34.dp),
                    )
                    AsyncImage(
                        model = request,
                        contentDescription = null,
                        contentScale = ContentScale.Crop,
                        modifier = Modifier.fillMaxSize(),
                    )
                }
            }
            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                Text(
                    text = if (album.year != null) "${album.artist} · ${album.year}" else album.artist,
                    style = MaterialTheme.typography.titleSmall,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    text = pluralStringResource(R.plurals.library_song_count, album.songCount, album.songCount),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Row(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Button(
                        onClick = onPlayAll,
                        enabled = canPlay,
                        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 6.dp),
                    ) {
                        Icon(VinylIcons.Play, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(6.dp))
                        Text(stringResource(R.string.playlist_play))
                    }
                    IconButton(onClick = onEdit) {
                        Icon(VinylIcons.Edit, contentDescription = stringResource(R.string.album_edit_action))
                    }
                }
                if (resumeLabel != null) {
                    OutlinedButton(
                        onClick = onResume,
                        enabled = canPlay,
                        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 6.dp),
                    ) {
                        Text(resumeLabel, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                }
            }
        }
    }
}

@Composable
private fun ArtistRow(
    artistName: String,
    songCount: Int,
    onClick: () -> Unit,
) {
    Surface(
        shape = MaterialTheme.shapes.medium,
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        modifier = Modifier
            .fillMaxWidth()
            .clip(MaterialTheme.shapes.medium)
            .clickable(onClick = onClick),
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Box(
                modifier = Modifier
                    .size(44.dp)
                    .clip(CircleShape)
                    .background(MaterialTheme.colorScheme.secondaryContainer),
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    imageVector = VinylIcons.Person,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.onSecondaryContainer,
                    modifier = Modifier.size(22.dp),
                )
            }
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = artistName,
                    style = MaterialTheme.typography.titleMedium,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    text = pluralStringResource(R.plurals.library_song_count, songCount, songCount),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            Icon(
                imageVector = VinylIcons.ChevronRight,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

@Composable
private fun LibrarySongs(
    songs: List<Song>,
    albumsById: Map<String, AlbumSummary>,
    canPlay: Boolean,
    onPlaySongs: (List<Song>, Int) -> Unit,
    onPlayNext: (Song) -> Unit,
    onAddToQueue: (Song) -> Unit,
    onAddToPlaylist: ((Song) -> Unit)? = null,
    modifier: Modifier = Modifier,
) {
    LazyColumn(
        modifier = modifier,
        verticalArrangement = Arrangement.spacedBy(6.dp),
        contentPadding = PaddingValues(bottom = 12.dp),
    ) {
        itemsIndexed(songs, key = { _, song -> song.contentUri }) { index, song ->
            val album = albumsById[song.albumId]
            val artwork = remember(song, album) {
                ArtworkRequest(
                    songUri = song.contentUri,
                    version = song.dateModified + (album?.overrideVersion ?: 0L),
                    relativePath = song.relativePath,
                    volumeName = song.volumeName,
                    customArtPath = album?.customArtPath,
                    useGeneratedArt = album?.useGeneratedArt ?: false,
                    fallbackTitle = album?.title ?: song.album,
                )
            }
            Surface(
                shape = MaterialTheme.shapes.medium,
                color = MaterialTheme.colorScheme.surfaceContainerLow,
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(MaterialTheme.shapes.medium)
                    .clickable(enabled = canPlay) { onPlaySongs(songs, index) },
            ) {
                Row(
                    modifier = Modifier.padding(start = 10.dp, top = 8.dp, bottom = 8.dp, end = 4.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    Box(
                        modifier = Modifier
                            .size(46.dp)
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
                            text = song.title,
                            style = MaterialTheme.typography.titleSmall,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                        Text(
                            text = "${song.artist} · ${formatDuration(song.durationMs)}",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                    var expanded by remember { mutableStateOf(false) }
                    Box {
                        IconButton(onClick = { expanded = true }, enabled = canPlay) {
                            Icon(
                                imageVector = VinylIcons.MoreVert,
                                contentDescription = stringResource(R.string.queue_actions),
                            )
                        }
                        DropdownMenu(expanded = expanded, onDismissRequest = { expanded = false }) {
                            DropdownMenuItem(
                                text = { Text(stringResource(R.string.queue_play_next)) },
                                onClick = { expanded = false; onPlayNext(song) },
                            )
                            DropdownMenuItem(
                                text = { Text(stringResource(R.string.queue_add)) },
                                onClick = { expanded = false; onAddToQueue(song) },
                            )
                            if (onAddToPlaylist != null) {
                                DropdownMenuItem(
                                    text = { Text(stringResource(R.string.song_add_to_playlist)) },
                                    onClick = { expanded = false; onAddToPlaylist(song) },
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

private fun formatDuration(durationMs: Long): String {
    val seconds = durationMs / 1000
    return "${seconds / 60}:${(seconds % 60).toString().padStart(2, '0')}"
}

@Preview(name = "Albums - Light", showBackground = true)
@Composable
private fun AlbumsLightPreview() {
    VinylTheme(isDarkTheme = false) {
        Surface { AlbumsScreen(AlbumsUiState(isLoading = false, hasPermission = true, albums = sampleAlbums)) }
    }
}

@Preview(name = "Albums - Dark", showBackground = true)
@Composable
private fun AlbumsDarkPreview() {
    VinylTheme(isDarkTheme = true) {
        Surface { AlbumsScreen(AlbumsUiState(isLoading = false, hasPermission = true, albums = sampleAlbums)) }
    }
}

@Preview(name = "Empty", showBackground = true)
@Composable
private fun AlbumsEmptyPreview() {
    VinylTheme { Surface { AlbumsScreen(AlbumsUiState(isLoading = false, hasPermission = true)) } }
}

@Preview(name = "Loading", showBackground = true)
@Composable
private fun AlbumsLoadingPreview() {
    VinylTheme { Surface { AlbumsScreen(AlbumsUiState(hasPermission = true, isScanning = true)) } }
}

@Preview(name = "Error", showBackground = true)
@Composable
private fun AlbumsErrorPreview() {
    VinylTheme { Surface { AlbumsScreen(AlbumsUiState(hasPermission = true, isLoading = false, error = LibraryError.SCAN)) } }
}

@Preview(name = "Permission denied", showBackground = true)
@Composable
private fun AlbumsPermissionPreview() {
    VinylTheme { Surface { AlbumsScreen(AlbumsUiState()) } }
}

private val sampleAlbums = listOf(
    AlbumSummary("external:1", "Một album có tên rất dài để kiểm tra bố cục khi hiển thị nhiều dòng", "Nghệ sĩ", 12, "", 0, null, "external"),
    AlbumSummary("external:2", "Album không có bìa", "Nghệ sĩ khác", 3, "", 0, null, "external"),
)
