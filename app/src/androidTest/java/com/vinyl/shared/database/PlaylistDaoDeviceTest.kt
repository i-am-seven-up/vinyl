package com.vinyl.shared.database

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.vinyl.library.LibraryRepository
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Test

internal class PlaylistDaoDeviceTest {
    private val context = ApplicationProvider.getApplicationContext<Context>()
    private fun song(uri: String) = Song(uri, "album", "artist", uri, "Artist", "Album", uri, "artist", "album", 31000, 1, 0, null, "external")

    @Test fun duplicateOccurrencesReorderRemoveAndRescanPersist() = runBlocking {
        val name = "b4-playlist-${System.nanoTime()}.db"
        fun open() = Room.databaseBuilder(context, VinylDatabase::class.java, name).build()
        var db = open()
        try {
            val songs = db.songDao()
            val dao = db.playlistDao()
            songs.replaceSongs(listOf(song("one"), song("two")))
            dao.createPlaylist("p", "  Favorites  ")
            assertEquals("Favorites", dao.findPlaylist("p")?.name)
            try { dao.renamePlaylist("p", "  "); fail("Blank name accepted") } catch (_: IllegalArgumentException) { }
            dao.addSong("p", "a", "one")
            dao.addSong("p", "b", "two")
            dao.addSong("p", "c", "one")
            dao.moveItem("p", "c", -1)
            assertEquals(listOf("a", "c", "b"), dao.getItems("p").map { it.id })
            dao.removeItem("p", "a")
            assertEquals(listOf("c", "b"), dao.getItems("p").map { it.id })
            assertEquals(listOf(0, 1), dao.getItems("p").map { it.position })
            songs.replaceSongs(listOf(song("one").copy(title = "Updated"), song("two")))
            assertEquals(2, dao.getItems("p").size)
            assertEquals("Updated", dao.observeSongs("p").first().first().song.title)
            dao.renamePlaylist("p", "Renamed")
            db.close()
            db = open()
            assertEquals("Renamed", db.playlistDao().findPlaylist("p")?.name)
            assertEquals(listOf("c", "b"), db.playlistDao().getItems("p").map { it.id })
            db.songDao().replaceSongs(listOf(song("two")))
            assertEquals(listOf("b"), db.playlistDao().getItems("p").map { it.id })
            try { db.playlistDao().addSong("p", "missing", "one"); fail("Missing song accepted") }
            catch (_: android.database.sqlite.SQLiteConstraintException) { }
            db.playlistDao().deletePlaylist("p")
            assertTrue(db.playlistDao().getItems("p").isEmpty())
            assertEquals(1, db.songDao().getSongs().size)
        } finally { db.close(); context.deleteDatabase(name) }
    }

    @Test fun migrationFromV2PreservesPlaybackAndSongs() = runBlocking {
        val name = "b4-migration-${System.nanoTime()}.db"
        val legacy = context.openOrCreateDatabase(name, 0, null)
        try {
            legacy.execSQL("CREATE TABLE songs (contentUri TEXT NOT NULL PRIMARY KEY, albumId TEXT NOT NULL, artistId TEXT NOT NULL, title TEXT NOT NULL, artist TEXT NOT NULL, album TEXT NOT NULL, titleNorm TEXT NOT NULL, artistNorm TEXT NOT NULL, albumNorm TEXT NOT NULL, durationMs INTEGER NOT NULL, trackNumber INTEGER NOT NULL, dateModified INTEGER NOT NULL, relativePath TEXT, volumeName TEXT NOT NULL)")
            legacy.execSQL("INSERT INTO songs VALUES ('one','album','artist','Title','Artist','Album','title','artist','album',31000,1,0,NULL,'external')")
            legacy.execSQL("CREATE TABLE playback_snapshot (id INTEGER NOT NULL PRIMARY KEY, currentIndex INTEGER NOT NULL, positionMs INTEGER NOT NULL, repeatMode INTEGER NOT NULL, shuffleEnabled INTEGER NOT NULL)")
            legacy.execSQL("CREATE TABLE playback_queue (position INTEGER NOT NULL PRIMARY KEY, mediaId TEXT NOT NULL, uri TEXT NOT NULL, title TEXT NOT NULL, artist TEXT NOT NULL, album TEXT NOT NULL)")
            legacy.execSQL("CREATE TABLE play_events (id TEXT NOT NULL PRIMARY KEY, mediaId TEXT NOT NULL, startedAtMs INTEGER NOT NULL, listenedMs INTEGER NOT NULL)")
            legacy.execSQL("INSERT INTO playback_snapshot VALUES (0,0,1700,2,1)")
            legacy.execSQL("INSERT INTO playback_queue VALUES (0,'one','one','Title','Artist','Album')")
            legacy.execSQL("INSERT INTO play_events VALUES ('event','one',1000,500)")
            legacy.version = 2
        } finally { legacy.close() }
        val db = Room.databaseBuilder(context, VinylDatabase::class.java, name).addMigrations(MIGRATION_2_3, MIGRATION_3_4, MIGRATION_4_5, MIGRATION_5_6).build()
        try {
            assertEquals("Title", db.songDao().getSongs().single().title)
            assertEquals(1700L, db.playbackDao().findPlayback()?.snapshot?.positionMs)
            assertEquals(1, db.playbackDao().findPlayback()?.queue?.size)
            assertEquals(500L, db.playbackDao().getPlayEvents().single().listenedMs)
            db.playlistDao().createPlaylist("p", "Playlist")
            db.playlistDao().addSong("p", "item", "one")
            assertEquals(1, db.playlistDao().getItems("p").size)
        } finally { db.close(); context.deleteDatabase(name) }
    }

    @Test fun migrationFromV5PreservesPlaylistOccurrencesAndHistory() = runBlocking {
        val name = "favorites-migration-${System.nanoTime()}.db"
        try {
            val db = Room.databaseBuilder(context, VinylDatabase::class.java, name).build()
            try {
                db.songDao().replaceSongs(listOf(song("one")))
                db.playlistDao().createPlaylist("p", "Road trip")
                db.playlistDao().addSong("p", "first", "one")
                db.playlistDao().addSong("p", "second", "one")
                db.playbackDao().savePlayback(
                    PlaybackSnapshot(currentIndex = 0, positionMs = 500, repeatMode = 0, shuffleEnabled = false),
                    emptyList(),
                    listOf(PlayEvent("event", "one", 1000, 500)),
                )
            } finally { db.close() }
            // Version 5 has the same tables, except favorites.
            context.openOrCreateDatabase(name, 0, null).use { legacy ->
                legacy.execSQL("DROP TABLE favorites")
                legacy.execSQL("UPDATE room_master_table SET identity_hash = '3b0c40d25d7b49132a05c0babd4c9b45' WHERE id = 42")
                legacy.version = 5
            }
            val migrated = Room.databaseBuilder(context, VinylDatabase::class.java, name)
                .addMigrations(MIGRATION_5_6).build()
            try {
                assertEquals("Road trip", migrated.playlistDao().findPlaylist("p")?.name)
                assertEquals(listOf("first", "second"), migrated.playlistDao().getItems("p").map { it.id })
                assertEquals(listOf(PlayEvent("event", "one", 1000, 500)), migrated.playbackDao().getPlayEvents())
                assertTrue(migrated.songDao().observeFavoriteSongs().first().isEmpty())
            } finally { migrated.close() }
        } finally {
            context.deleteDatabase(name)
        }
    }

    @Test fun favoritesCanBeAddedRemovedAndSurviveRescan() = runBlocking {
        val db = Room.inMemoryDatabaseBuilder(context, VinylDatabase::class.java).build()
        try {
            val songs = db.songDao()
            val library = LibraryRepository({ emptyList() }, songs)
            val one = song("one")
            val two = song("two")
            songs.replaceSongs(listOf(one, two))
            songs.addFavorite(Favorite("one", 1L))
            library.setFavorite("two", true)
            library.setFavorite("one", true)
            assertEquals(listOf(two, one), library.observeFavoriteSongs().first())
            songs.replaceSongs(listOf(one))
            assertEquals(listOf(one), library.observeFavoriteSongs().first())
            songs.replaceSongs(listOf(one, two))
            assertEquals(listOf(two, one), library.observeFavoriteSongs().first())
            library.setFavorite("two", false)
            assertEquals(listOf(one), library.observeFavoriteSongs().first())
        } finally { db.close() }
    }
}
