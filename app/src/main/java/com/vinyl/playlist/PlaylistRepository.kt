package com.vinyl.playlist

import android.net.Uri
import com.vinyl.library.ArtworkStore
import com.vinyl.personalization.CropRect
import com.vinyl.shared.database.PlaylistDao
import com.vinyl.shared.database.SongDao
import java.io.File
import java.util.UUID
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

internal class PlaylistRepository(
    private val dao: PlaylistDao,
    private val songs: SongDao,
    private val artworkStore: ArtworkStore? = null,
    private val coverDirectory: File? = null,
) {
    fun observePlaylists() = dao.observePlaylists()
    fun observeSongs(id: String) = dao.observeSongs(id)
    fun observeLibrary() = songs.observeSongs()
    suspend fun createPlaylist(id: String, name: String) { dao.createPlaylist(id, name) }
    suspend fun renamePlaylist(id: String, name: String) { dao.renamePlaylist(id, name) }
    suspend fun deletePlaylist(id: String) {
        val oldCover = dao.findPlaylist(id)?.coverPath
        dao.deletePlaylist(id)
        if (!oldCover.isNullOrBlank()) {
            withContext(Dispatchers.IO) { File(oldCover).delete() }
        }
    }

    suspend fun addSong(id: String, uri: String) {
        try {
            dao.addSong(id, UUID.randomUUID().toString(), uri)
        } catch (error: android.database.sqlite.SQLiteConstraintException) {
            throw IllegalStateException("Bài hát hoặc playlist đã bị xóa; hãy quét lại thư viện", error)
        }
    }

    suspend fun addSongs(id: String, uris: List<String>) {
        if (uris.isEmpty()) return
        try {
            dao.addSongs(id, uris.map { UUID.randomUUID().toString() to it })
        } catch (error: android.database.sqlite.SQLiteConstraintException) {
            throw IllegalStateException("Bài hát hoặc playlist đã bị xóa; hãy quét lại thư viện", error)
        }
    }

    suspend fun setCover(id: String, sourceUri: Uri, cropRect: CropRect) {
        val store = checkNotNull(artworkStore) { "Artwork store unavailable" }
        val dir = checkNotNull(coverDirectory) { "Cover directory unavailable" }
        val oldCover = dao.findPlaylist(id)?.coverPath
        val newPath = store.saveCroppedImage(dir, "playlist_$id", sourceUri, cropRect)
        dao.setCoverPath(id, newPath)
        if (!oldCover.isNullOrBlank() && oldCover != newPath) {
            withContext(Dispatchers.IO) { File(oldCover).delete() }
        }
    }

    suspend fun clearCover(id: String) {
        val oldCover = dao.findPlaylist(id)?.coverPath
        dao.setCoverPath(id, null)
        if (!oldCover.isNullOrBlank()) {
            withContext(Dispatchers.IO) { File(oldCover).delete() }
        }
    }

    suspend fun removeItem(id: String, itemId: String) { dao.removeItem(id, itemId) }
    suspend fun moveItem(id: String, itemId: String, offset: Int) { dao.moveItem(id, itemId, offset) }
}
