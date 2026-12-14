package com.vinyl.shared.database

import androidx.room.Dao
import androidx.room.Entity
import androidx.room.PrimaryKey
import androidx.room.Query
import androidx.room.Upsert
import kotlinx.coroutines.flow.Flow

internal const val PLAYER_STYLE_DEFAULT = "default"
internal const val PLAYER_STYLE_VINYL = "vinyl"

@Entity(tableName = "album_overrides")
internal data class AlbumOverride(
    @PrimaryKey val albumId: String,
    val title: String? = null,
    val artist: String? = null,
    val year: Int? = null,
    val customArtPath: String? = null,
    val useGeneratedArt: Boolean = false,
    val playerStyle: String = PLAYER_STYLE_DEFAULT,
    val updatedAtMs: Long = 0L,
)

@Dao
internal abstract class AlbumOverrideDao {
    @Query("SELECT * FROM album_overrides")
    abstract fun observeAll(): Flow<List<AlbumOverride>>

    @Query("SELECT * FROM album_overrides WHERE albumId = :albumId")
    abstract fun observeOverride(albumId: String): Flow<AlbumOverride?>

    @Query("SELECT * FROM album_overrides WHERE albumId = :albumId")
    abstract suspend fun findOverride(albumId: String): AlbumOverride?

    @Upsert
    abstract suspend fun upsert(override: AlbumOverride)

    @Query("DELETE FROM album_overrides WHERE albumId = :albumId")
    abstract suspend fun deleteOverride(albumId: String)
}
