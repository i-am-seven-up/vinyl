package com.vinyl.shared.database

import androidx.room.Dao
import androidx.room.Entity
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.PrimaryKey
import androidx.room.Query
import androidx.room.Transaction
import androidx.room.Upsert
import kotlinx.coroutines.flow.Flow

@Entity(tableName = "songs")
internal data class Song(
    @PrimaryKey val contentUri: String,
    val albumId: String,
    val artistId: String,
    val title: String,
    val artist: String,
    val album: String,
    val titleNorm: String,
    val artistNorm: String,
    val albumNorm: String,
    val durationMs: Long,
    val trackNumber: Int,
    val dateModified: Long,
    val relativePath: String?,
    val volumeName: String,
)

@Entity(tableName = "favorites")
internal data class Favorite(
    @PrimaryKey val songUri: String,
    val addedAtMs: Long,
)

internal data class AlbumSummary(
    val albumId: String,
    val title: String,
    val artist: String,
    val songCount: Int,
    val artworkUri: String,
    val artworkVersion: Long,
    val relativePath: String?,
    val volumeName: String,
    val year: Int? = null,
    val customArtPath: String? = null,
    val useGeneratedArt: Boolean = false,
    val playerStyle: String = PLAYER_STYLE_DEFAULT,
    val overrideVersion: Long = 0L,
    // Only set when the user edited it; artist above is just one of the album's song artists.
    val artistOverride: String? = null,
)

@Dao
internal abstract class SongDao {
    @Query("""
        SELECT s.albumId,
            COALESCE(o.title, MIN(s.album)) AS title,
            COALESCE(o.artist, MIN(s.artist)) AS artist,
            COUNT(*) AS songCount,
            MIN(s.contentUri) AS artworkUri,
            MAX(s.dateModified) AS artworkVersion,
            MIN(s.relativePath) AS relativePath,
            MIN(s.volumeName) AS volumeName,
            o.year AS year,
            o.customArtPath AS customArtPath,
            COALESCE(o.useGeneratedArt, 0) AS useGeneratedArt,
            COALESCE(o.playerStyle, 'default') AS playerStyle,
            COALESCE(o.updatedAtMs, 0) AS overrideVersion,
            o.artist AS artistOverride
        FROM songs s
        LEFT JOIN album_overrides o ON o.albumId = s.albumId
        GROUP BY s.albumId
        ORDER BY LOWER(COALESCE(o.title, MIN(s.albumNorm))), s.albumId
    """)
    abstract fun observeAlbums(): Flow<List<AlbumSummary>>

    @Query("SELECT * FROM songs WHERE albumId = :albumId ORDER BY trackNumber, titleNorm, contentUri")
    abstract fun observeAlbumSongs(albumId: String): Flow<List<Song>>

    @Query("SELECT * FROM songs ORDER BY titleNorm, contentUri")
    abstract suspend fun getSongs(): List<Song>

    @Query("SELECT * FROM songs ORDER BY titleNorm, contentUri")
    abstract fun observeSongs(): Flow<List<Song>>

    @Query("SELECT songs.* FROM favorites JOIN songs ON songs.contentUri = favorites.songUri ORDER BY favorites.addedAtMs DESC, favorites.songUri")
    abstract fun observeFavoriteSongs(): Flow<List<Song>>

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    abstract suspend fun addFavorite(favorite: Favorite)

    @Query("DELETE FROM favorites WHERE songUri = :songUri")
    abstract suspend fun removeFavorite(songUri: String)

    @Query("""SELECT * FROM songs WHERE titleNorm LIKE :pattern ESCAPE '!' OR artistNorm LIKE :pattern ESCAPE '!'
        OR albumNorm LIKE :pattern ESCAPE '!' ORDER BY titleNorm, contentUri""")
    abstract fun observeSearchSongs(pattern: String): Flow<List<Song>>

    // Update retained rows in place so rescanning preserves playlist references.
    @Transaction
    open suspend fun replaceSongs(songs: List<Song>) {
        val retained = songs.map { it.contentUri }.toHashSet()
        require(retained.size == songs.size) { "Scan contains duplicate song URIs" }
        upsertSongs(songs)
        getSongs().filter { it.contentUri !in retained }.forEach { deleteSong(it.contentUri) }
    }

    @Query("DELETE FROM songs WHERE contentUri = :uri")
    protected abstract suspend fun deleteSong(uri: String)

    @Upsert
    protected abstract suspend fun upsertSongs(songs: List<Song>)
}
