package com.vinyl.wrapped

import com.vinyl.debug.generateWrappedSeedEvents
import com.vinyl.shared.database.AlbumOverride
import com.vinyl.shared.database.PlayEvent
import com.vinyl.shared.database.Song
import java.time.YearMonth
import java.time.ZoneOffset
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

internal class StatsEngineTest {
    private val zone = ZoneOffset.UTC
    private val month = YearMonth.of(2026, 12)

    private fun song(uri: String, albumId: String, title: String, artist: String, album: String) = Song(
        contentUri = uri,
        albumId = albumId,
        artistId = "art:$artist",
        title = title,
        artist = artist,
        album = album,
        titleNorm = title.lowercase(),
        artistNorm = artist.lowercase(),
        albumNorm = album.lowercase(),
        durationMs = 180_000L,
        trackNumber = 1,
        dateModified = 1L,
        relativePath = null,
        volumeName = "external",
    )

    private fun epochAt(ym: YearMonth, day: Int, hour: Int): Long {
        return ym.atDay(day).atTime(hour, 15).atZone(zone).toInstant().toEpochMilli()
    }

    @Test
    fun monthlyWrappedComputesTopStatsGoldenHourAndAppliesAlbumOverride() {
        val songs = listOf(
            song("s1", "a1", "Đường về", "Đặng", "Album Gốc"),
            song("s2", "a1", "Chiều thu", "Đặng", "Album Gốc"),
            song("s3", "a2", "Mưa đêm", "Khánh", "Mưa"),
        )
        val overrides = listOf(
            AlbumOverride(albumId = "a1", title = "Mùa Hè Tuyệt Đẹp", artist = "Đặng Band", useGeneratedArt = true),
        )
        val events = listOf(
            PlayEvent("e1", "s1", epochAt(month, 2, 21), 120_000L),
            PlayEvent("e2", "s1", epochAt(month, 3, 21), 180_000L),
            PlayEvent("e3", "s2", epochAt(month, 4, 21), 90_000L),
            PlayEvent("e4", "s3", epochAt(month, 5, 9), 240_000L),
            // Different month event must be excluded from Dec 2026.
            PlayEvent("e5", "s3", epochAt(month.minusMonths(1), 10, 9), 600_000L),
            // Zero duration event must be ignored.
            PlayEvent("e6", "s1", epochAt(month, 6, 10), 0L),
        )

        val wrapped = calculateMonthlyWrapped(month, events, songs, overrides, zone)

        assertTrue(wrapped.hasData)
        assertEquals(630_000L, wrapped.totalListenedMs)
        assertEquals(10L, wrapped.totalMinutes)
        assertEquals(4, wrapped.playCount)
        assertEquals(listOf("s1", "s3", "s2"), wrapped.topSongs.map { it.mediaId })
        assertEquals(listOf("Đặng Band", "Khánh"), wrapped.topArtists.map { it.artistName })

        val topAlbum = wrapped.topAlbum
        assertNotNull(topAlbum)
        assertEquals("a1", topAlbum!!.albumId)
        assertEquals("Mùa Hè Tuyệt Đẹp", topAlbum.title)
        assertEquals("Đặng Band", topAlbum.artist)
        assertTrue(topAlbum.useGeneratedArt)

        assertEquals(21, wrapped.goldenHour)
        assertEquals(24, wrapped.hourlyListenedMs.size)
        assertEquals(390_000L, wrapped.hourlyListenedMs[21])
        assertEquals(240_000L, wrapped.hourlyListenedMs[9])

        val months = listAvailableWrappedMonths(events, currentMonth = month, zone = zone)
        assertEquals(listOf(month, month.minusMonths(1)), months)
    }

    @Test
    fun emptyMonthReturnsNoData() {
        val wrapped = calculateMonthlyWrapped(month, emptyList(), emptyList(), emptyList(), zone)
        assertFalse(wrapped.hasData)
        assertEquals(0L, wrapped.totalListenedMs)
        assertNull(wrapped.topAlbum)
        assertTrue(wrapped.topSongs.isEmpty())
    }

    @Test
    fun seederGeneratesEventsAcrossThreeMonths() {
        val songs = listOf(song("s1", "a1", "Track 1", "Artist", "Album"))
        val events = generateWrappedSeedEvents(songs, nowMonth = month, zone = zone)
        assertTrue(events.size >= 80)
        val months = listAvailableWrappedMonths(events, currentMonth = month, zone = zone)
        assertEquals(3, months.size)
    }
}
