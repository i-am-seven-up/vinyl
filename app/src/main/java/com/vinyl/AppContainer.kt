package com.vinyl

import android.content.Context
import androidx.lifecycle.createSavedStateHandle
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import androidx.room.Room
import coil3.ImageLoader
import com.vinyl.history.HistoryViewModel
import com.vinyl.library.AlbumsViewModel
import com.vinyl.library.ArtworkFetcherFactory
import com.vinyl.library.ArtworkKeyer
import com.vinyl.library.ArtworkPalette
import com.vinyl.library.ArtworkStore
import com.vinyl.library.LibraryRepository
import com.vinyl.library.MediaStoreScanner
import com.vinyl.player.NowPlayingViewModel
import com.vinyl.player.PlaybackStateStore
import com.vinyl.player.PlayerController
import com.vinyl.playlist.PlaylistRepository
import com.vinyl.playlist.PlaylistsViewModel
import com.vinyl.search.SearchViewModel
import com.vinyl.settings.SettingsViewModel
import com.vinyl.settings.settingsDataStore
import com.vinyl.shared.database.MIGRATION_1_2
import com.vinyl.shared.database.MIGRATION_2_3
import com.vinyl.shared.database.MIGRATION_3_4
import com.vinyl.shared.database.VinylDatabase

internal class AppContainer(context: Context) {
    private val appContext = context.applicationContext
    private val database = Room.databaseBuilder(appContext, VinylDatabase::class.java, "vinyl.db")
        .addMigrations(MIGRATION_1_2, MIGRATION_2_3, MIGRATION_3_4)
        .build()

    internal val playbackDao = database.playbackDao()
    private val settingsStore = com.vinyl.settings.SettingsStore(context.settingsDataStore)
    internal val playbackStateStore = PlaybackStateStore(playbackDao, appContext.contentResolver)

    private val libraryRepository = LibraryRepository(MediaStoreScanner(appContext)::getSongs, database.songDao())
    private val artworkStore = ArtworkStore(appContext.contentResolver)
    val artworkPalette = ArtworkPalette(artworkStore::findArtwork)

    val settingsViewModelFactory = viewModelFactory {
        initializer { SettingsViewModel(settingsStore, libraryRepository) }
    }
    val historyViewModelFactory = viewModelFactory {
        initializer { HistoryViewModel(playbackDao) }
    }
    val searchViewModelFactory = viewModelFactory {
        initializer { SearchViewModel(libraryRepository, createSavedStateHandle()) }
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
    private val playlistRepository = com.vinyl.playlist.PlaylistRepository(database.playlistDao(), database.songDao())
    val playlistsViewModelFactory = viewModelFactory {
        initializer { PlaylistsViewModel(playlistRepository, createSavedStateHandle()) }
    }
    val albumsViewModelFactory = viewModelFactory {
        initializer { AlbumsViewModel(libraryRepository, createSavedStateHandle()) }
    }
}
