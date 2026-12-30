package com.vinyl.player

import android.content.ComponentName
import android.content.Context
import android.net.Uri
import android.os.Bundle
import android.os.SystemClock
import android.provider.OpenableColumns
import androidx.core.content.ContextCompat
import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.session.MediaController
import androidx.media3.session.SessionCommand
import androidx.media3.session.SessionToken
import com.vinyl.shared.database.AlbumSummary
import com.vinyl.shared.database.Song
import com.vinyl.R
import java.io.File
import java.io.IOException
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

internal const val CMD_SET_SLEEP_TIMER = "com.vinyl.player.SET_SLEEP_TIMER"
internal const val CMD_SET_SLEEP_END_OF_TRACK = "com.vinyl.player.SET_SLEEP_END_OF_TRACK"
internal const val CMD_CANCEL_SLEEP_TIMER = "com.vinyl.player.CANCEL_SLEEP_TIMER"
internal const val CMD_JUMP_NEAR_END = "com.vinyl.player.JUMP_NEAR_END"

internal const val EXTRA_DURATION_MS = "duration_ms"
internal const val EXTRA_ALBUM_ID = "album_id"
internal const val EXTRA_STORAGE_ERROR = "playback_storage_error"
internal const val EXTRA_SLEEP_END_AT_MS = "sleep_timer_end_at_ms"
internal const val EXTRA_SLEEP_END_OF_TRACK = "sleep_timer_end_of_track"
internal const val EXTRA_CROSSFADE_ACTIVE = "crossfade_active"
internal const val EXTRA_CROSSFADE_OUT_VOL = "crossfade_out_vol"
internal const val EXTRA_CROSSFADE_IN_VOL = "crossfade_in_vol"

// Used on the main thread, like MediaController itself. The service outlives this connection.
internal class PlayerController(context: Context) {
    private val appContext = context.applicationContext
    private var controller: MediaController? = null
    private var connection: com.google.common.util.concurrent.ListenableFuture<MediaController>? = null
    private var replacedQueue: ReplacedQueue? = null
    private var nextUndoId: Long = 0L
    private val externalAudioMutex = Mutex()
    private val mutableUndoId = MutableStateFlow<Long?>(null)
    val undoId = mutableUndoId.asStateFlow()
    private val mutableState = MutableStateFlow(PlaybackUiState())
    val uiState = mutableState.asStateFlow()
    private val listener = object : Player.Listener {
        override fun onEvents(player: Player, events: Player.Events) { updateState() }
        override fun onPlayerError(error: PlaybackException) { reportError(error) }
    }

    fun connect() {
        if (connection != null) return
        val future = MediaController.Builder(appContext, SessionToken(appContext, ComponentName(appContext, PlaybackService::class.java)))
            .setListener(object : MediaController.Listener {
                override fun onExtrasChanged(controller: MediaController, extras: Bundle) {
                    updateState()
                }
                override fun onDisconnected(controller: MediaController) {
                    disconnect()
                    mutableState.value = PlaybackUiState(errorMessage = "Playback disconnected. Retry connection.")
                }
            }).buildAsync()
        connection = future
        future.addListener({
            if (connection === future) {
                try {
                    controller = future.get()
                    controller?.addListener(listener)
                    updateState()
                } catch (error: Exception) {
                    connection = null
                    reportError(error)
                }
            }
        }, ContextCompat.getMainExecutor(appContext))
    }

    fun disconnect() {
        controller?.removeListener(listener)
        controller = null
        connection?.let { MediaController.releaseFuture(it) }
        connection = null
        replacedQueue = null
        mutableUndoId.value = null
        mutableState.value = PlaybackUiState()
    }

    fun playSongs(
        songs: List<Song>,
        startIndex: Int,
        albumsById: Map<String, AlbumSummary> = emptyMap(),
        startPositionMs: Long = 0L,
    ) {
        require(songs.isNotEmpty() && startIndex in songs.indices) { "Invalid playback selection" }
        playMediaItems(songs.map { it.toMediaItem(albumsById[it.albumId]) }, startIndex, startPositionMs)
    }

    suspend fun playExternalAudio(uri: Uri) {
        externalAudioMutex.withLock {
            val connected = uiState.first { it.isConnected || it.errorMessage != null }
            check(connected.isConnected) { connected.errorMessage.orEmpty() }
            val item = try {
                withContext(Dispatchers.IO) { getExternalAudioItem(uri) }
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (error: Exception) {
                throw IOException(appContext.getString(R.string.player_external_audio_error), error)
            }
            playMediaItems(listOf(item), 0, 0L)
        }
    }

    private fun getExternalAudioItem(uri: Uri): MediaItem {
        val resolver = appContext.contentResolver
        val stream = resolver.openInputStream(uri) ?: throw IOException("Provider returned no stream")
        stream.use { if (it.read() == -1) throw IOException("Empty audio file") }
        val displayName = resolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)
            ?.use { cursor ->
                val column = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                if (column >= 0 && cursor.moveToFirst()) cursor.getString(column) else null
            }
        val title = displayName?.takeIf { it.isNotBlank() }?.let { it.substringBeforeLast('.').ifBlank { it } }
            ?: appContext.getString(R.string.player_external_audio_title)
        return MediaItem.Builder()
            .setMediaId(uri.toString())
            .setUri(uri)
            .setMediaMetadata(MediaMetadata.Builder().setTitle(title).build())
            .build()
    }

    private fun playMediaItems(items: List<MediaItem>, startIndex: Int, startPositionMs: Long) {
        val player = requireController()
        val oldCount = player.mediaItemCount
        if (oldCount == 0) {
            // Nothing is replaced, so an older undo must not bring back a list the user already cleared.
            replacedQueue = null
            mutableUndoId.value = null
        } else {
            val oldIds = List(oldCount) { player.getMediaItemAt(it).mediaId }
            val newIds = items.map { it.mediaId }
            if (oldIds != newIds) {
                // MediaItems read back from MediaController can omit localConfiguration/URI; restore URI from mediaId.
                val savedItems = List(oldCount) { index ->
                    val item = player.getMediaItemAt(index)
                    item.buildUpon().setUri(item.mediaId).build()
                }
                val currentIndex = player.currentMediaItemIndex.coerceIn(0, items.lastIndex)
                val positionMs = player.currentPosition.coerceAtLeast(0L)
                val wasPlaying = player.playWhenReady && player.playbackState != Player.STATE_ENDED
                replacedQueue = ReplacedQueue(savedItems, currentIndex, positionMs, wasPlaying)
                mutableUndoId.value = ++nextUndoId
            }
        }
        player.setMediaItems(items, startIndex, startPositionMs)
        player.prepare()
        player.play()
    }

    fun undoReplaceQueue() {
        val saved = replacedQueue ?: return
        val player = requireController()
        if (!saved.wasPlaying) player.pause()
        player.setMediaItems(saved.items, saved.index, saved.positionMs)
        player.prepare()
        if (saved.wasPlaying) player.play()
        replacedQueue = null
        mutableUndoId.value = null
    }

    fun clearReplacedQueue(id: Long) {
        if (mutableUndoId.value == id) {
            replacedQueue = null
            mutableUndoId.value = null
        }
    }

    fun playPause() {
        val player = requireController()
        if (player.playWhenReady) player.pause() else {
            if (player.playbackState == Player.STATE_IDLE) player.prepare()
            if (player.playbackState == Player.STATE_ENDED) player.seekToDefaultPosition()
            player.play()
        }
    }

    fun next() { requireController().seekToNextMediaItem() }
    fun previous() { requireController().seekToPrevious() }

    fun seekTo(positionMs: Long, expectedIndex: Int? = null, expectedMediaId: String? = null) {
        val player = requireController()
        if (expectedIndex != null && player.currentMediaItemIndex != expectedIndex) return
        if (expectedMediaId != null && player.currentMediaItem?.mediaId != expectedMediaId) return
        player.seekTo(positionMs.coerceAtLeast(0))
    }

    fun playNext(song: Song, album: AlbumSummary? = null) {
        val player = requireController()
        player.addMediaItem(if (player.mediaItemCount == 0) 0 else player.currentMediaItemIndex + 1, song.toMediaItem(album))
    }

    fun addToQueue(song: Song, album: AlbumSummary? = null) {
        requireController().addMediaItem(song.toMediaItem(album))
    }

    fun playQueueItem(index: Int) {
        val player = requireController()
        require(index in 0 until player.mediaItemCount) { "Invalid queue index" }
        player.seekToDefaultPosition(index)
        player.prepare()
        player.play()
    }

    fun removeFromQueue(index: Int) {
        val player = requireController()
        require(index in 0 until player.mediaItemCount) { "Invalid queue index" }
        player.removeMediaItem(index)
    }

    fun moveQueueItem(from: Int, to: Int) {
        val player = requireController()
        val indices = 0 until player.mediaItemCount
        require(from in indices && to in indices) { appContext.getString(R.string.queue_invalid_move) }
        check(!player.shuffleModeEnabled && player.isCommandAvailable(Player.COMMAND_CHANGE_MEDIA_ITEMS)) {
            appContext.getString(R.string.queue_invalid_move)
        }
        if (from != to) player.moveMediaItem(from, to)
    }

    fun setRepeatMode(mode: Int) {
        require(mode in Player.REPEAT_MODE_OFF..Player.REPEAT_MODE_ALL)
        requireController().repeatMode = mode
    }

    fun setShuffle(enabled: Boolean) { requireController().shuffleModeEnabled = enabled }

    fun setSleepTimer(durationMs: Long) {
        require(durationMs > 0L) { "Sleep timer duration must be positive" }
        val args = Bundle().apply { putLong(EXTRA_DURATION_MS, durationMs) }
        requireController().sendCustomCommand(SessionCommand(CMD_SET_SLEEP_TIMER, Bundle.EMPTY), args)
    }

    fun setSleepTimerEndOfTrack() {
        requireController().sendCustomCommand(SessionCommand(CMD_SET_SLEEP_END_OF_TRACK, Bundle.EMPTY), Bundle.EMPTY)
    }

    fun cancelSleepTimer() {
        requireController().sendCustomCommand(SessionCommand(CMD_CANCEL_SLEEP_TIMER, Bundle.EMPTY), Bundle.EMPTY)
    }

    fun jumpNearEndForDebug() {
        requireController().sendCustomCommand(SessionCommand(CMD_JUMP_NEAR_END, Bundle.EMPTY), Bundle.EMPTY)
    }

    fun reportError(error: Exception) {
        mutableState.value = mutableState.value.copy(errorMessage = error.message ?: "Playback failed")
    }

    fun updatePosition() {
        val player = controller ?: return
        val current = mutableState.value
        val remaining = current.sleepTimerEndAtMs?.let { (it - SystemClock.elapsedRealtime()).coerceAtLeast(0L) }
        mutableState.value = current.copy(
            positionMs = player.currentPosition.coerceAtLeast(0),
            sleepTimerRemainingMs = remaining,
        )
    }

    private fun requireController(): MediaController = checkNotNull(controller) { "Player is not connected" }

    private fun updateState() {
        val player = controller ?: return
        val extras = player.sessionExtras
        val endAtRaw = extras.getLong(EXTRA_SLEEP_END_AT_MS, 0L)
        val endAt = endAtRaw.takeIf { it > 0L }
        val remaining = endAt?.let { (it - SystemClock.elapsedRealtime()).coerceAtLeast(0L) }
        mutableState.value = PlaybackUiState(
            queue = List(player.mediaItemCount) { player.getMediaItemAt(it) },
            currentIndex = player.currentMediaItemIndex,
            isConnected = true,
            title = player.mediaMetadata.title?.toString().orEmpty(),
            artist = player.mediaMetadata.artist?.toString().orEmpty(),
            hasMedia = player.mediaItemCount > 0,
            isPlaying = player.playWhenReady && player.playbackState != Player.STATE_ENDED,
            positionMs = player.currentPosition.coerceAtLeast(0),
            durationMs = player.duration.coerceAtLeast(0),
            canNext = player.hasNextMediaItem(),
            canPrevious = player.mediaItemCount > 0,
            repeatMode = player.repeatMode,
            isShuffling = player.shuffleModeEnabled,
            errorMessage = player.playerError?.localizedMessage ?: extras.getString(EXTRA_STORAGE_ERROR),
            sleepTimerEndAtMs = endAt,
            sleepTimerRemainingMs = remaining,
            sleepTimerEndOfTrack = extras.getBoolean(EXTRA_SLEEP_END_OF_TRACK, false),
            isCrossfading = extras.getBoolean(EXTRA_CROSSFADE_ACTIVE, false),
            crossfadeOutVolume = extras.getFloat(EXTRA_CROSSFADE_OUT_VOL, 1f),
            crossfadeInVolume = extras.getFloat(EXTRA_CROSSFADE_IN_VOL, 0f),
        )
    }

    private data class ReplacedQueue(
        val items: List<MediaItem>,
        val index: Int,
        val positionMs: Long,
        val wasPlaying: Boolean,
    )
}

internal fun Song.toMediaItem(albumOverride: AlbumSummary? = null): MediaItem {
    val resolvedAlbum = albumOverride?.title?.ifBlank { null } ?: album
    val resolvedArtist = albumOverride?.artistOverride?.ifBlank { null } ?: artist
    val metaBuilder = MediaMetadata.Builder()
        .setTitle(title)
        .setArtist(resolvedArtist)
        .setAlbumTitle(resolvedAlbum)
        .setExtras(Bundle().apply { putString(EXTRA_ALBUM_ID, albumId) })
    val customArt = albumOverride?.customArtPath
    if (!customArt.isNullOrBlank()) {
        val file = File(customArt)
        if (file.isFile) {
            metaBuilder.setArtworkUri(Uri.fromFile(file))
        }
    }
    return MediaItem.Builder()
        .setMediaId(contentUri)
        .setUri(contentUri)
        .setMediaMetadata(metaBuilder.build())
        .build()
}
