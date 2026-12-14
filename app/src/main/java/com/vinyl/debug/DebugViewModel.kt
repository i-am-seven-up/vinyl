package com.vinyl.debug

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.vinyl.shared.database.PlayEvent
import com.vinyl.shared.database.PlaybackDao
import com.vinyl.shared.database.Song
import com.vinyl.shared.database.SongDao
import java.time.YearMonth
import java.time.ZoneId
import kotlin.random.Random
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

internal const val SEED_EVENT_PREFIX = "seed-wrapped-"

internal data class DebugUiState(
    val songCount: Int = 0,
    val totalEvents: Int = 0,
    val seededEvents: Int = 0,
    val recentEvents: List<PlayEvent> = emptyList(),
    val isBusy: Boolean = false,
    val statusMessage: String? = null,
)

internal class DebugViewModel(
    private val songDao: SongDao,
    private val playbackDao: PlaybackDao,
) : ViewModel() {
    private val mutableUiState = MutableStateFlow(DebugUiState())
    val uiState = mutableUiState.asStateFlow()

    init {
        viewModelScope.launch {
            combine(songDao.observeSongs(), playbackDao.observePlayEvents()) { songs, events ->
                songs.size to events
            }.collect { (songCount, events) ->
                mutableUiState.update {
                    it.copy(
                        songCount = songCount,
                        totalEvents = events.size,
                        seededEvents = events.count { event -> event.id.startsWith(SEED_EVENT_PREFIX) },
                        recentEvents = events.take(10),
                    )
                }
            }
        }
    }

    fun seedWrappedData() {
        runAction("Đã tạo dữ liệu mẫu Wrapped 3 tháng") {
            val songs = songDao.getSongs()
            check(songs.isNotEmpty()) { "Cần ít nhất 1 bài hát trong thư viện trước khi tạo dữ liệu mẫu" }
            val generated = generateWrappedSeedEvents(songs)
            playbackDao.deletePlayEventsByPrefix("$SEED_EVENT_PREFIX%")
            playbackDao.insertPlayEvents(generated)
        }
    }

    fun clearSeededData() {
        runAction("Đã xóa dữ liệu mẫu Wrapped") {
            playbackDao.deletePlayEventsByPrefix("$SEED_EVENT_PREFIX%")
        }
    }

    private fun runAction(successMessage: String, block: suspend () -> Unit) {
        if (uiState.value.isBusy) return
        mutableUiState.update { it.copy(isBusy = true, statusMessage = null) }
        viewModelScope.launch {
            try {
                block()
                mutableUiState.update { it.copy(statusMessage = successMessage) }
            } catch (error: Exception) {
                if (error is CancellationException) throw error
                mutableUiState.update { it.copy(statusMessage = error.message ?: "Thao tác thất bại") }
            } finally {
                mutableUiState.update { it.copy(isBusy = false) }
            }
        }
    }
}

internal fun generateWrappedSeedEvents(
    songs: List<Song>,
    nowMonth: YearMonth = YearMonth.now(),
    zone: ZoneId = ZoneId.systemDefault(),
    seed: Int = 2026,
): List<PlayEvent> {
    if (songs.isEmpty()) return emptyList()
    val random = Random(seed)
    val result = mutableListOf<PlayEvent>()
    val peakHours = listOf(20, 21, 22, 21, 22, 9, 14, 18, 23)
    for (monthOffset in 0..2) {
        val month = nowMonth.minusMonths(monthOffset.toLong())
        val daysInMonth = month.lengthOfMonth()
        val count = 36 - monthOffset * 4
        for (i in 0 until count) {
            // Bias toward the first few songs so top songs/albums stand out clearly.
            val songIndex = if (random.nextFloat() < 0.65f) {
                random.nextInt(minOf(songs.size, 3))
            } else {
                random.nextInt(songs.size)
            }
            val song = songs[songIndex]
            val day = 1 + (i * 7 + random.nextInt(daysInMonth)) % daysInMonth
            val hour = peakHours[random.nextInt(peakHours.size)]
            val minute = random.nextInt(60)
            val startedAtMs = month.atDay(day)
                .atTime(hour, minute)
                .atZone(zone)
                .toInstant()
                .toEpochMilli()
            val minListen = 45_000L
            val maxListen = song.durationMs.coerceAtLeast(minListen + 10_000L)
            val listenedMs = random.nextLong(minListen, maxListen + 1L)
            result.add(
                PlayEvent(
                    id = "${SEED_EVENT_PREFIX}${month}-${i}",
                    mediaId = song.contentUri,
                    startedAtMs = startedAtMs,
                    listenedMs = listenedMs,
                ),
            )
        }
    }
    return result
}
