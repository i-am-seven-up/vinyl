package com.vinyl.personalization

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import androidx.test.platform.app.InstrumentationRegistry
import com.vinyl.library.ArtworkStore
import com.vinyl.library.LibraryRepository
import com.vinyl.player.toMediaItem
import com.vinyl.shared.database.PLAYER_STYLE_VINYL
import com.vinyl.shared.database.Song
import com.vinyl.shared.database.VinylDatabase
import java.io.File
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.Assert.assertEquals
import org.junit.Test

internal class AlbumArtistDeviceTest {
    private val context = ApplicationProvider.getApplicationContext<Context>()
    private fun onMain(action: () -> Unit) { InstrumentationRegistry.getInstrumentation().runOnMainSync(action) }

    @Test fun songArtistChangesOnlyWhenAlbumArtistIsEdited() = runBlocking {
        val database = Room.inMemoryDatabaseBuilder(context, VinylDatabase::class.java).build()
        try {
            val songDao = database.songDao()
            val songs = listOf(createSong("one", "Artist A"), createSong("two", "Artist B"))
            songDao.replaceSongs(songs)
            suspend fun getPlayedArtist(): String {
                val album = songDao.observeAlbums().first().single()
                return songs[1].toMediaItem(album).mediaMetadata.artist.toString()
            }
            suspend fun saveAlbum(edit: (AlbumEditViewModel) -> Unit) {
                lateinit var model: AlbumEditViewModel
                onMain {
                    model = AlbumEditViewModel(
                        "album",
                        LibraryRepository({ songs }, songDao),
                        PersonalizationRepository(
                            database.albumOverrideDao(),
                            ArtworkStore(context.contentResolver),
                            File(context.cacheDir, "album-artist-test"),
                        ),
                    )
                }
                withTimeout(10_000) { model.uiState.first { it.album != null } }
                onMain { edit(model); model.saveDetails() }
                withTimeout(10_000) { model.uiState.first { it.savedSuccessfully } }
            }

            assertEquals("Artist B", getPlayedArtist())
            saveAlbum { it.setPlayerStyle(PLAYER_STYLE_VINYL) }
            assertEquals("Artist B", getPlayedArtist())
            saveAlbum { it.setArtistInput("Various") }
            assertEquals("Various", getPlayedArtist())
        } finally {
            database.close()
        }
    }

    private fun createSong(uri: String, artist: String) = Song(
        uri, "album", artist, uri, artist, "Album", uri, artist.lowercase(), "album", 31000, 1, 0, null, "external",
    )
}
