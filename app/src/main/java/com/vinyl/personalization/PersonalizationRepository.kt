package com.vinyl.personalization

import android.net.Uri
import com.vinyl.library.ArtworkStore
import com.vinyl.shared.database.AlbumOverride
import com.vinyl.shared.database.AlbumOverrideDao
import com.vinyl.shared.database.PLAYER_STYLE_DEFAULT
import com.vinyl.shared.database.PLAYER_STYLE_VINYL
import java.io.File
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.withContext

internal class PersonalizationRepository(
    private val dao: AlbumOverrideDao,
    private val artworkStore: ArtworkStore,
    private val artDirectory: File,
    private val nowMs: () -> Long = System::currentTimeMillis,
) {
    fun observeOverrides(): Flow<List<AlbumOverride>> = dao.observeAll()

    fun observeOverride(albumId: String): Flow<AlbumOverride?> = dao.observeOverride(albumId)

    suspend fun setAlbumDetails(
        albumId: String,
        title: String?,
        artist: String?,
        year: Int?,
        useGeneratedArt: Boolean,
        playerStyle: String,
    ) {
        val cleanStyle = if (playerStyle == PLAYER_STYLE_VINYL) PLAYER_STYLE_VINYL else PLAYER_STYLE_DEFAULT
        val current = dao.findOverride(albumId) ?: AlbumOverride(albumId = albumId)
        val updated = current.copy(
            title = title?.trim()?.ifBlank { null },
            artist = artist?.trim()?.ifBlank { null },
            year = year,
            useGeneratedArt = useGeneratedArt,
            playerStyle = cleanStyle,
            updatedAtMs = nowMs(),
        )
        dao.upsert(updated)
    }

    suspend fun setCustomArtwork(albumId: String, sourceUri: Uri, cropRect: CropRect) {
        val current = dao.findOverride(albumId) ?: AlbumOverride(albumId = albumId)
        val oldPath = current.customArtPath
        val newPath = artworkStore.saveCroppedImage(artDirectory, "album_$albumId", sourceUri, cropRect)
        dao.upsert(
            current.copy(
                customArtPath = newPath,
                useGeneratedArt = false,
                updatedAtMs = nowMs(),
            ),
        )
        if (!oldPath.isNullOrBlank() && oldPath != newPath) {
            withContext(Dispatchers.IO) { File(oldPath).delete() }
        }
    }

    suspend fun setPlayerStyle(albumId: String, style: String) {
        val cleanStyle = if (style == PLAYER_STYLE_VINYL) PLAYER_STYLE_VINYL else PLAYER_STYLE_DEFAULT
        val current = dao.findOverride(albumId) ?: AlbumOverride(albumId = albumId)
        dao.upsert(current.copy(playerStyle = cleanStyle, updatedAtMs = nowMs()))
    }

    suspend fun resetAlbum(albumId: String) {
        val oldPath = dao.findOverride(albumId)?.customArtPath
        dao.deleteOverride(albumId)
        if (!oldPath.isNullOrBlank()) {
            withContext(Dispatchers.IO) { File(oldPath).delete() }
        }
    }
}
