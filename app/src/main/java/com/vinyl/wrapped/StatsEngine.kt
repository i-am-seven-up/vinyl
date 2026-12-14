package com.vinyl.wrapped

import com.vinyl.library.ArtworkRequest
import com.vinyl.shared.database.AlbumOverride
import com.vinyl.shared.database.PlayEvent
import com.vinyl.shared.database.Song
import java.time.Instant
import java.time.YearMonth
import java.time.ZoneId

internal data class TopSongStat(
    val mediaId: String,
    val title: String,
    val artist: String,
    val albumTitle: String,
    val listenedMs: Long,
    val playCount: Int,
    val artworkRequest: ArtworkRequest?,
)

internal data class TopArtistStat(
    val artistName: String,
    val listenedMs: Long,
    val playCount: Int,
)

internal data class TopAlbumStat(
    val albumId: String,
    val title: String,
    val artist: String,
    val listenedMs: Long,
    val playCount: Int,
    val artworkRequest: ArtworkRequest?,
    val useGeneratedArt: Boolean,
)

internal data class MonthlyWrappedData(
    val yearMonth: YearMonth,
    val totalListenedMs: Long,
    val playCount: Int,
    val topSongs: List<TopSongStat>,
    val topArtists: List<TopArtistStat>,
    val topAlbum: TopAlbumStat?,
    val hourlyListenedMs: List<Long>,
    val goldenHour: Int,
) {
    val totalMinutes: Long get() = totalListenedMs / 60_000L
    val hasData: Boolean get() = playCount > 0 && totalListenedMs > 0L
}

internal fun listAvailableWrappedMonths(
    events: List<PlayEvent>,
    currentMonth: YearMonth = YearMonth.now(),
    zone: ZoneId = ZoneId.systemDefault(),
): List<YearMonth> {
    val months = linkedSetOf(currentMonth)
    for (event in events) {
        if (event.listenedMs <= 0L) continue
        val ym = YearMonth.from(Instant.ofEpochMilli(event.startedAtMs).atZone(zone))
        months.add(ym)
    }
    return months.sortedDescending()
}

internal fun calculateMonthlyWrapped(
    yearMonth: YearMonth,
    events: List<PlayEvent>,
    songs: List<Song>,
    overrides: List<AlbumOverride>,
    zone: ZoneId = ZoneId.systemDefault(),
): MonthlyWrappedData {
    val monthStart = yearMonth.atDay(1).atStartOfDay(zone).toInstant().toEpochMilli()
    val monthEnd = yearMonth.plusMonths(1).atDay(1).atStartOfDay(zone).toInstant().toEpochMilli()
    val monthEvents = events.filter { it.listenedMs > 0L && it.startedAtMs in monthStart until monthEnd }
    if (monthEvents.isEmpty()) {
        return MonthlyWrappedData(
            yearMonth = yearMonth,
            totalListenedMs = 0L,
            playCount = 0,
            topSongs = emptyList(),
            topArtists = emptyList(),
            topAlbum = null,
            hourlyListenedMs = List(24) { 0L },
            goldenHour = 0,
        )
    }

    val songsByUri = songs.associateBy { it.contentUri }
    val overridesByAlbum = overrides.associateBy { it.albumId }

    var totalListenedMs = 0L
    val hourly = LongArray(24)
    val songTotals = HashMap<String, Pair<Long, Int>>()
    val artistTotals = HashMap<String, Pair<Long, Int>>()
    val albumTotals = HashMap<String, Triple<Long, Int, Song>>()

    for (event in monthEvents) {
        totalListenedMs += event.listenedMs
        val hour = Instant.ofEpochMilli(event.startedAtMs).atZone(zone).hour.coerceIn(0, 23)
        hourly[hour] += event.listenedMs

        val prevSong = songTotals[event.mediaId]
        songTotals[event.mediaId] = (prevSong?.first ?: 0L) + event.listenedMs to (prevSong?.second ?: 0) + 1

        val song = songsByUri[event.mediaId] ?: continue
        val override = overridesByAlbum[song.albumId]
        val artistName = (override?.artist ?: song.artist).ifBlank { "Nghệ sĩ không rõ" }
        val prevArtist = artistTotals[artistName]
        artistTotals[artistName] = (prevArtist?.first ?: 0L) + event.listenedMs to (prevArtist?.second ?: 0) + 1

        val prevAlbum = albumTotals[song.albumId]
        albumTotals[song.albumId] = Triple(
            (prevAlbum?.first ?: 0L) + event.listenedMs,
            (prevAlbum?.second ?: 0) + 1,
            prevAlbum?.third ?: song,
        )
    }

    val topSongs = songTotals.entries
        .sortedWith(compareByDescending<Map.Entry<String, Pair<Long, Int>>> { it.value.first }.thenBy { it.key })
        .take(5)
        .map { (mediaId, stats) ->
            val song = songsByUri[mediaId]
            val override = song?.let { overridesByAlbum[it.albumId] }
            val resolvedAlbum = override?.title ?: song?.album.orEmpty()
            val resolvedArtist = override?.artist ?: song?.artist.orEmpty()
            val artReq = song?.let {
                ArtworkRequest(
                    songUri = it.contentUri,
                    version = it.dateModified + (override?.updatedAtMs ?: 0L),
                    relativePath = it.relativePath,
                    volumeName = it.volumeName,
                    customArtPath = override?.customArtPath,
                    useGeneratedArt = override?.useGeneratedArt ?: false,
                    fallbackTitle = resolvedAlbum,
                )
            }
            TopSongStat(
                mediaId = mediaId,
                title = song?.title ?: mediaId.substringAfterLast('/'),
                artist = resolvedArtist.ifBlank { "Không còn trong thư viện" },
                albumTitle = resolvedAlbum,
                listenedMs = stats.first,
                playCount = stats.second,
                artworkRequest = artReq,
            )
        }

    val topArtists = artistTotals.entries
        .sortedWith(compareByDescending<Map.Entry<String, Pair<Long, Int>>> { it.value.first }.thenBy { it.key })
        .take(5)
        .map { (name, stats) ->
            TopArtistStat(artistName = name, listenedMs = stats.first, playCount = stats.second)
        }

    val topAlbum = albumTotals.entries
        .sortedWith(compareByDescending<Map.Entry<String, Triple<Long, Int, Song>>> { it.value.first }.thenBy { it.key })
        .firstOrNull()
        ?.let { (albumId, stats) ->
            val sampleSong = stats.third
            val override = overridesByAlbum[albumId]
            val resolvedTitle = (override?.title ?: sampleSong.album).ifBlank { "Album không tên" }
            val resolvedArtist = (override?.artist ?: sampleSong.artist).ifBlank { "Nghệ sĩ không rõ" }
            val useGen = override?.useGeneratedArt ?: false
            TopAlbumStat(
                albumId = albumId,
                title = resolvedTitle,
                artist = resolvedArtist,
                listenedMs = stats.first,
                playCount = stats.second,
                artworkRequest = ArtworkRequest(
                    songUri = sampleSong.contentUri,
                    version = sampleSong.dateModified + (override?.updatedAtMs ?: 0L),
                    relativePath = sampleSong.relativePath,
                    volumeName = sampleSong.volumeName,
                    customArtPath = override?.customArtPath,
                    useGeneratedArt = useGen,
                    fallbackTitle = resolvedTitle,
                ),
                useGeneratedArt = useGen,
            )
        }

    var goldenHour = 0
    var maxHourMs = -1L
    for (h in 0 until 24) {
        if (hourly[h] > maxHourMs) {
            maxHourMs = hourly[h]
            goldenHour = h
        }
    }

    return MonthlyWrappedData(
        yearMonth = yearMonth,
        totalListenedMs = totalListenedMs,
        playCount = monthEvents.size,
        topSongs = topSongs,
        topArtists = topArtists,
        topAlbum = topAlbum,
        hourlyListenedMs = hourly.toList(),
        goldenHour = goldenHour,
    )
}
