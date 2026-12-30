package com.vinyl

import android.net.Uri
import android.util.Log
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Icon
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.SnackbarResult
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.stringResource
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.navigation.NavGraph.Companion.findStartDestination
import androidx.navigation.NavType
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import androidx.navigation.navArgument
import com.vinyl.debug.DebugRoute
import com.vinyl.history.HistoryRoute
import com.vinyl.library.AlbumsRoute
import com.vinyl.library.AlbumsViewModel
import com.vinyl.library.ArtworkRequest
import com.vinyl.personalization.AlbumEditRoute
import com.vinyl.player.MiniPlayer
import com.vinyl.player.NowPlayingScreen
import com.vinyl.player.NowPlayingViewModel
import com.vinyl.player.PlayerPositionEffect
import com.vinyl.player.QueueScreen
import com.vinyl.playlist.PlaylistsRoute
import com.vinyl.playlist.PlaylistsViewModel
import com.vinyl.search.SearchRoute
import com.vinyl.settings.SettingsRoute
import com.vinyl.settings.SettingsViewModel
import com.vinyl.shared.database.PLAYER_STYLE_DEFAULT
import com.vinyl.shared.database.PLAYER_STYLE_VINYL
import com.vinyl.shared.ui.VinylIcons
import com.vinyl.wrapped.WrappedRoute
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch

private enum class AppDestination(val route: String, val titleRes: Int, val icon: ImageVector) {
    LIBRARY("library", R.string.library_title, VinylIcons.Library),
    SEARCH("search", R.string.search_title, VinylIcons.Search),
    PLAYLISTS("playlists", R.string.playlists_title, VinylIcons.Playlist),
    WRAPPED("wrapped", R.string.wrapped_title, VinylIcons.Sparkles),
    SETTINGS("settings", R.string.settings_title, VinylIcons.Settings),
}

@Composable
internal fun AppNavHost(
    appContainer: AppContainer,
    settings: SettingsViewModel,
) {
    val library: AlbumsViewModel = viewModel(factory = appContainer.albumsViewModelFactory)
    val player: NowPlayingViewModel = viewModel(factory = appContainer.nowPlayingViewModelFactory)
    val playlistsModel: PlaylistsViewModel = viewModel(factory = appContainer.playlistsViewModelFactory)
    val libraryState by library.uiState.collectAsStateWithLifecycle()
    val playlistsState by playlistsModel.uiState.collectAsStateWithLifecycle()
    val preferences by settings.uiState.collectAsStateWithLifecycle()
    val playback by player.uiState.collectAsStateWithLifecycle()
    val undoId by player.undoId.collectAsStateWithLifecycle()
    val snackbarHostState = remember { SnackbarHostState() }
    val queueReplacedMessage = stringResource(R.string.queue_replaced)
    val queueReplacedUndo = stringResource(R.string.queue_replaced_undo)
    val favoriteError = stringResource(R.string.player_favorite_error)
    val coroutineScope = rememberCoroutineScope()
    PlayerPositionEffect(player)
    LaunchedEffect(undoId) {
        val id = undoId ?: return@LaunchedEffect
        val result = snackbarHostState.showSnackbar(
            message = queueReplacedMessage,
            actionLabel = queueReplacedUndo,
            duration = SnackbarDuration.Long,
        )
        if (result == SnackbarResult.ActionPerformed) {
            player.undoReplaceQueue()
        } else {
            player.clearReplacedQueue(id)
        }
    }

    val albumsById = remember(libraryState.albums) { libraryState.albums.associateBy { it.albumId } }

    val navController = rememberNavController()
    val backStackEntry by navController.currentBackStackEntryAsState()
    val currentRoute = backStackEntry?.destination?.route ?: AppDestination.LIBRARY.route
    val isTopLevelTab = AppDestination.entries.any { it.route == currentRoute }

    val currentSong = remember(playback.currentIndex, playback.queue, libraryState.allSongs) {
        val mediaId = playback.queue.getOrNull(playback.currentIndex)?.mediaId ?: return@remember null
        libraryState.allSongs.find { it.contentUri == mediaId }
    }
    val currentAlbum = remember(currentSong, albumsById) {
        currentSong?.let { albumsById[it.albumId] }
    }

    val currentArtwork = remember(playback.currentIndex, playback.queue, currentSong, currentAlbum) {
        val mediaId = playback.queue.getOrNull(playback.currentIndex)?.mediaId ?: return@remember null
        if (currentSong != null) {
            ArtworkRequest(
                songUri = currentSong.contentUri,
                version = currentSong.dateModified + (currentAlbum?.overrideVersion ?: 0L),
                relativePath = currentSong.relativePath,
                volumeName = currentSong.volumeName,
                customArtPath = currentAlbum?.customArtPath,
                useGeneratedArt = currentAlbum?.useGeneratedArt ?: false,
                fallbackTitle = currentAlbum?.title ?: currentSong.album,
            )
        } else {
            ArtworkRequest(mediaId, 0L, null, "")
        }
    }

    val resolvedPlayback = remember(playback, currentSong, currentAlbum) {
        val artist = currentAlbum?.artistOverride ?: currentSong?.artist
        if (artist.isNullOrBlank()) playback else playback.copy(artist = artist)
    }

    Scaffold(
        snackbarHost = { SnackbarHost(snackbarHostState) },
        bottomBar = {
            Column {
                if (currentRoute != "nowPlaying") {
                    MiniPlayer(
                        state = resolvedPlayback,
                        onOpen = { navController.navigate("nowPlaying") { launchSingleTop = true } },
                        onPlayPause = player::playPause,
                        onRetry = player::retryConnection,
                        artwork = currentArtwork,
                    )
                }
                if (isTopLevelTab) {
                    NavigationBar {
                        for (destination in AppDestination.entries) {
                            NavigationBarItem(
                                selected = currentRoute == destination.route,
                                onClick = {
                                    navController.navigate(destination.route) {
                                        popUpTo(navController.graph.findStartDestination().id) {
                                            saveState = true
                                        }
                                        launchSingleTop = true
                                        restoreState = true
                                    }
                                },
                                icon = { Icon(destination.icon, contentDescription = null) },
                                label = { Text(stringResource(destination.titleRes)) },
                            )
                        }
                    }
                }
            }
        },
    ) { contentPadding ->
        NavHost(
            navController = navController,
            startDestination = AppDestination.LIBRARY.route,
            modifier = Modifier.padding(contentPadding),
        ) {
            composable(AppDestination.LIBRARY.route) {
                AlbumsRoute(
                    viewModel = library,
                    onPlaySongs = { songs, index -> player.playSongs(songs, index, albumsById) },
                    onResumeAlbum = { songs, index, positionMs -> player.playSongs(songs, index, albumsById, positionMs) },
                    playingSongUri = playback.queue.getOrNull(playback.currentIndex)?.mediaId,
                    playingPositionMs = playback.positionMs,
                    canPlay = playback.isConnected,
                    onPlayNext = { song -> player.playNext(song, albumsById[song.albumId]) },
                    onAddToQueue = { song -> player.addToQueue(song, albumsById[song.albumId]) },
                    findArtworkColors = appContainer.artworkPalette::findColors,
                    sortDescending = preferences.sortDescending,
                    onSortDescendingChange = settings::setSortDescending,
                    onEditAlbum = { albumId ->
                        navController.navigate("albumEdit/${Uri.encode(albumId)}") { launchSingleTop = true }
                    },
                    playlists = playlistsState.playlists,
                    onAddSongToPlaylist = { playlistId, songUri -> playlistsModel.addSong(playlistId, songUri) },
                )
            }
            composable(
                route = "albumEdit/{albumId}",
                arguments = listOf(navArgument("albumId") { type = NavType.StringType }),
            ) { entry ->
                val encoded = entry.arguments?.getString("albumId").orEmpty()
                val albumId = remember(encoded) { Uri.decode(encoded) }
                val factory = remember(albumId) { appContainer.albumEditViewModelFactory(albumId) }
                AlbumEditRoute(factory = factory, onBack = { navController.popBackStack() })
            }
            composable("history") {
                HistoryRoute(appContainer.historyViewModelFactory, onBack = { navController.popBackStack() })
            }
            composable("debug") {
                DebugRoute(
                    factory = appContainer.debugViewModelFactory,
                    playback = playback,
                    onJumpNearEnd = player::jumpNearEndForDebug,
                    onBack = { navController.popBackStack() },
                )
            }
            composable("queue") {
                QueueScreen(
                    state = playback,
                    onPlayItem = player::playQueueItem,
                    onRemoveItem = player::removeFromQueue,
                    onMoveItem = player::moveQueueItem,
                    onBack = { navController.popBackStack() },
                )
            }
            composable("nowPlaying") {
                val isVinyl = currentAlbum?.playerStyle == PLAYER_STYLE_VINYL
                val isFavorite = currentSong?.let { song ->
                    libraryState.favoriteSongs.any { it.contentUri == song.contentUri }
                }
                NowPlayingScreen(
                    state = resolvedPlayback,
                    onPlayPause = player::playPause,
                    onNext = player::next,
                    onPrevious = player::previous,
                    onSeek = player::seekTo,
                    isFavorite = isFavorite,
                    onToggleFavorite = {
                        val song = currentSong ?: return@NowPlayingScreen
                        coroutineScope.launch {
                            try {
                                library.setFavorite(song.contentUri, isFavorite != true)
                            } catch (cancelled: CancellationException) {
                                throw cancelled
                            } catch (error: Exception) {
                                Log.e("AppNavHost", "Could not update favorite", error)
                                snackbarHostState.showSnackbar(favoriteError)
                            }
                        }
                    },
                    onRepeat = player::setRepeatMode,
                    onShuffle = player::setShuffle,
                    onBack = { navController.popBackStack() },
                    onQueue = { navController.navigate("queue") { launchSingleTop = true } },
                    artwork = currentArtwork,
                    findArtworkColors = appContainer.artworkPalette::findColors,
                    isVinylStyle = isVinyl,
                    onToggleVinylStyle = {
                        val albumId = currentSong?.albumId ?: return@NowPlayingScreen
                        val nextStyle = if (isVinyl) PLAYER_STYLE_DEFAULT else PLAYER_STYLE_VINYL
                        coroutineScope.launch {
                            appContainer.personalizationRepository.setPlayerStyle(albumId, nextStyle)
                        }
                    },
                    onSetSleepTimer = player::setSleepTimer,
                    onSetSleepTimerEndOfTrack = player::setSleepTimerEndOfTrack,
                    onCancelSleepTimer = player::cancelSleepTimer,
                )
            }
            composable(AppDestination.PLAYLISTS.route) {
                PlaylistsRoute(
                    factory = appContainer.playlistsViewModelFactory,
                    canPlay = playback.isConnected,
                    onPlay = { songs, index -> player.playSongs(songs, index, albumsById) },
                )
            }
            composable(AppDestination.WRAPPED.route) {
                WrappedRoute(
                    factory = appContainer.wrappedViewModelFactory,
                    findArtworkColors = appContainer.artworkPalette::findColors,
                )
            }
            composable(AppDestination.SEARCH.route) {
                SearchRoute(
                    factory = appContainer.searchViewModelFactory,
                    canPlay = playback.isConnected,
                    onPlay = { songs, index -> player.playSongs(songs, index, albumsById) },
                    onOpenAlbum = { albumId ->
                        library.onAlbumClick(albumId)
                        navController.navigate(AppDestination.LIBRARY.route) {
                            popUpTo(navController.graph.findStartDestination().id) { saveState = true }
                            launchSingleTop = true
                            restoreState = true
                        }
                    },
                )
            }
            composable(AppDestination.SETTINGS.route) {
                SettingsRoute(
                    state = preferences,
                    onTheme = settings::setTheme,
                    onCrossfadeDuration = settings::setCrossfadeDurationSec,
                    onCrossfadeSkipSameAlbum = settings::setCrossfadeSkipSameAlbum,
                    onScan = settings::scanLibrary,
                    onRetry = settings::retry,
                    onHistory = { navController.navigate("history") { launchSingleTop = true } },
                    onDebug = { navController.navigate("debug") { launchSingleTop = true } },
                )
            }
        }
    }
}
