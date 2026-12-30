package com.vinyl.player

import android.net.Uri
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import androidx.media3.common.MediaItem
import androidx.media3.common.Player
import com.vinyl.shared.database.AlbumSummary
import com.vinyl.shared.database.Song
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

internal data class PlaybackUiState(
    val queue: List<MediaItem> = emptyList(),
    val currentIndex: Int = -1,
    val isConnected: Boolean = false,
    val title: String = "",
    val artist: String = "",
    val hasMedia: Boolean = false,
    val isPlaying: Boolean = false,
    val positionMs: Long = 0,
    val durationMs: Long = 0,
    val canNext: Boolean = false,
    val canPrevious: Boolean = false,
    val repeatMode: Int = Player.REPEAT_MODE_OFF,
    val isShuffling: Boolean = false,
    val errorMessage: String? = null,
    val sleepTimerEndAtMs: Long? = null,
    val sleepTimerRemainingMs: Long? = null,
    val sleepTimerEndOfTrack: Boolean = false,
    val isCrossfading: Boolean = false,
    val crossfadeOutVolume: Float = 1f,
    val crossfadeInVolume: Float = 0f,
)

internal class NowPlayingViewModel(private val controller: PlayerController) : ViewModel() {
    val uiState = controller.uiState
    val undoId = controller.undoId
    init { controller.connect() }
    fun retryConnection() { controller.disconnect(); controller.connect() }
    fun playSongs(songs: List<Song>, index: Int, albumsById: Map<String, AlbumSummary> = emptyMap(), positionMs: Long = 0L) {
        runCommand { controller.playSongs(songs, index, albumsById, positionMs) }
    }
    fun undoReplaceQueue() { runCommand(controller::undoReplaceQueue) }
    fun clearReplacedQueue(id: Long) { runCommand { controller.clearReplacedQueue(id) } }
    fun playNext(song: Song, album: AlbumSummary? = null) { runCommand { controller.playNext(song, album) } }
    fun addToQueue(song: Song, album: AlbumSummary? = null) { runCommand { controller.addToQueue(song, album) } }
    fun removeFromQueue(index: Int) { runCommand { controller.removeFromQueue(index) } }
    fun moveQueueItem(from: Int, to: Int) { runCommand { controller.moveQueueItem(from, to) } }
    fun playExternalAudio(uri: Uri) { runCommand { controller.playExternalAudio(uri) } }
    fun playQueueItem(index: Int) { runCommand { controller.playQueueItem(index) } }
    fun playPause() { runCommand(controller::playPause) }
    fun next() { runCommand(controller::next) }
    fun previous() { runCommand(controller::previous) }
    fun seekTo(positionMs: Long, expectedIndex: Int? = null, expectedMediaId: String? = null) {
        runCommand { controller.seekTo(positionMs, expectedIndex, expectedMediaId) }
    }
    fun setRepeatMode(mode: Int) { runCommand { controller.setRepeatMode(mode) } }
    fun setShuffle(enabled: Boolean) { runCommand { controller.setShuffle(enabled) } }
    fun setSleepTimer(durationMs: Long) { runCommand { controller.setSleepTimer(durationMs) } }
    fun setSleepTimerEndOfTrack() { runCommand { controller.setSleepTimerEndOfTrack() } }
    fun cancelSleepTimer() { runCommand { controller.cancelSleepTimer() } }
    fun jumpNearEndForDebug() { runCommand { controller.jumpNearEndForDebug() } }
    suspend fun pollPosition() {
        while (true) { controller.updatePosition(); delay(250) }
    }
    private fun runCommand(command: suspend () -> Unit) {
        viewModelScope.launch {
            try { command() } catch (cancelled: CancellationException) { throw cancelled } catch (error: Exception) { controller.reportError(error) }
        }
    }
    override fun onCleared() { controller.disconnect() }
}
