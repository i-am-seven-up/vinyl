package com.vinyl

import android.content.Context
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.createSavedStateHandle
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import androidx.room.Room
import coil3.ImageLoader
import com.vinyl.debug.DebugViewModel
import com.vinyl.history.HistoryViewModel
import com.vinyl.library.AlbumsViewModel
import com.vinyl.library.ArtworkFetcherFactory
import com.vinyl.library.ArtworkKeyer
import com.vinyl.library.ArtworkPalette
import com.vinyl.library.ArtworkStore
import com.vinyl.library.LibraryRepository
import com.vinyl.library.MediaStoreScanner
import com.vinyl.personalization.AlbumEditViewModel
import com.vinyl.personalization.PersonalizationRepository
import com.vinyl.player.NowPlayingViewModel
import com.vinyl.player.PlaybackStateStore
import com.vinyl.player.PlayerController
import com.vinyl.playlist.PlaylistRepository
import com.vinyl.playlist.PlaylistsViewModel
import com.vinyl.search.SearchViewModel
import com.vinyl.settings.SettingsStore
import com.vinyl.settings.SettingsViewModel
import com.vinyl.settings.settingsDataStore
import com.vinyl.shared.database.MIGRATION_1_2
import com.vinyl.shared.database.MIGRATION_2_3
import com.vinyl.shared.database.MIGRATION_3_4
import com.vinyl.shared.database.MIGRATION_4_5
import com.vinyl.shared.database.MIGRATION_5_6
import com.vinyl.shared.database.VinylDatabase
import com.vinyl.wrapped.ShareCardRenderer
import com.vinyl.wrapped.WrappedViewModel
import java.io.File

internal class AppContainer(context: Context) {
    private val appContext = context.applicationContext
    private val database = Room.databaseBuilder(appContext, VinylDatabase::class.java, "vinyl.db")
        .addMigrations(MIGRATION_1_2, MIGRATION_2_3, MIGRATION_3_4, MIGRATION_4_5, MIGRATION_5_6)
        .build()

    internal val playbackDao = database.playbackDao()
    internal val playbackStateStore = PlaybackStateStore(playbackDao, appContext.contentResolver)
    internal val settingsStore = SettingsStore(appContext.settingsDataStore)

    private val libraryRepository = LibraryRepository(MediaStoreScanner(appContext)::getSongs, database.songDao())
    private val artworkStore = ArtworkStore(appContext.contentResolver)
    val artworkPalette = ArtworkPalette(artworkStore::findArtwork)

    val personalizationRepository = PersonalizationRepository(
        dao = database.albumOverrideDao(),
        artworkStore = artworkStore,
        artDirectory = File(appContext.filesDir, "album_art"),
    )

    private val shareCardRenderer = ShareCardRenderer(appContext, artworkStore)

    val settingsViewModelFactory = viewModelFactory {
        initializer { SettingsViewModel(settingsStore, libraryRepository) }
    }
    val historyViewModelFactory = viewModelFactory {
        initializer { HistoryViewModel(playbackDao) }
    }
    val searchViewModelFactory = viewModelFactory {
        initializer { SearchViewModel(libraryRepository, createSavedStateHandle()) }
    }
    val wrappedViewModelFactory = viewModelFactory {
        initializer {
            WrappedViewModel(
                playbackDao = playbackDao,
                songDao = database.songDao(),
                albumOverrideDao = database.albumOverrideDao(),
                shareCardRenderer = shareCardRenderer,
            )
        }
    }
    val debugViewModelFactory = viewModelFactory {
        initializer { DebugViewModel(database.songDao(), playbackDao) }
    }

    fun albumEditViewModelFactory(albumId: String): ViewModelProvider.Factory = viewModelFactory {
        initializer { AlbumEditViewModel(albumId, libraryRepository, personalizationRepository) }
    }

    val imageLoader = ImageLoader.Builder(appContext)
        .components {
            add(ArtworkKeyer())
            add(ArtworkFetcherFactory(artworkStore))
        }
        .build()

    private val playerController = PlayerController(appContext)
    val nowPlayingViewModelFactory = viewModelFactory {
        initializer { NowPlayingViewModel(playerController) }
    }
    private val playlistRepository = PlaylistRepository(
        dao = database.playlistDao(),
        songs = database.songDao(),
        artworkStore = artworkStore,
        coverDirectory = File(appContext.filesDir, "playlist_art"),
    )
    val playlistsViewModelFactory = viewModelFactory {
        initializer { PlaylistsViewModel(playlistRepository, createSavedStateHandle()) }
    }
    val albumsViewModelFactory = viewModelFactory {
        initializer { AlbumsViewModel(libraryRepository, playbackDao, createSavedStateHandle()) }
    }
}
