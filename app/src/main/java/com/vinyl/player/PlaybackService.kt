package com.vinyl.player

import android.app.PendingIntent
import android.content.Intent
import android.os.Bundle
import android.os.SystemClock
import androidx.media3.common.AudioAttributes
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.Player
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.session.MediaSession
import androidx.media3.session.MediaSessionService
import androidx.media3.session.SessionCommand
import androidx.media3.session.SessionResult
import com.google.common.util.concurrent.Futures
import com.google.common.util.concurrent.ListenableFuture
import com.google.common.util.concurrent.SettableFuture
import com.vinyl.MainActivity
import com.vinyl.VinylApplication
import com.vinyl.shared.database.AlbumProgress
import com.vinyl.shared.database.PlayEvent
import com.vinyl.shared.database.PlaybackDao
import com.vinyl.shared.database.PlaybackQueueItem
import com.vinyl.shared.database.PlaybackSnapshot
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch

// A short listen, such as tapping "play all" by mistake, must not overwrite the saved place in an album.
private const val MIN_LISTENED_FOR_PROGRESS_MS = 30_000L

// Android instantiates this manifest service; it owns the playback players.
@androidx.annotation.OptIn(androidx.media3.common.util.UnstableApi::class)
class PlaybackService : MediaSessionService() {
    private var session: MediaSession? = null
    private val serviceJob = SupervisorJob()
    private val scope = CoroutineScope(serviceJob + Dispatchers.Main.immediate)
    private val writes = Channel<PlaybackCheckpoint>(Channel.UNLIMITED)
    private val restored = kotlinx.coroutines.CompletableDeferred<Unit>()
    private val logger = PlayEventLogger(SystemClock::elapsedRealtime, System::currentTimeMillis)
    private val queueTimer = QueueListeningTimer(SystemClock::elapsedRealtime)
    private var periodicSave: Job? = null
    private var writerJob: Job? = null
    private var sleepTimerJob: Job? = null
    private var sleepTimerEndAtMs: Long? = null
    private var sleepEndOfTrack = false
    private var storageError: String? = null
    private var crossfadeTelemetry = CrossfadeTelemetry()
    private var fadingPlayer: FadingPlayer? = null
    private var crossfade: CrossfadeCoordinator? = null
    private var isRestored = false

    override fun onCreate() {
        super.onCreate()
        val container = (application as VinylApplication).appContainer
        val audioAttributes = AudioAttributes.Builder()
            .setUsage(C.USAGE_MEDIA)
            .setContentType(C.AUDIO_CONTENT_TYPE_MUSIC)
            .build()

        val mainPlayer = ExoPlayer.Builder(this).build().apply {
            setAudioAttributes(audioAttributes, true)
            setHandleAudioBecomingNoisy(true)
        }
        // Outgoing player handles only fade-out tail; audio focus stays owned by mainPlayer.
        val outgoingPlayer = ExoPlayer.Builder(this).build().apply {
            setAudioAttributes(audioAttributes, false)
        }

        val coordinator = CrossfadeCoordinator(mainPlayer, outgoingPlayer, scope, { sleepEndOfTrack }) { telemetry ->
            crossfadeTelemetry = telemetry
            publishSessionExtras()
        }
        crossfade = coordinator

        val fading = FadingPlayer(
            player = mainPlayer,
            scope = scope,
            isCrossfading = { coordinator.isActive },
            onBeforeSeek = { seekCommand ->
                if (!coordinator.isActive) return@FadingPlayer false
                val isNextCommand = seekCommand == Player.COMMAND_SEEK_TO_NEXT ||
                    seekCommand == Player.COMMAND_SEEK_TO_NEXT_MEDIA_ITEM
                if (isNextCommand && coordinator.handleManualNextDuringFade()) {
                    true
                } else {
                    coordinator.cancel()
                    false
                }
            },
            onInterruptCrossfade = { coordinator.cancel() },
        )
        fadingPlayer = fading

        val activity = PendingIntent.getActivity(
            this,
            0,
            Intent(this, MainActivity::class.java),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )
        session = MediaSession.Builder(this, fading).setSessionActivity(activity).setCallback(object : MediaSession.Callback {
            override fun onConnect(
                session: MediaSession,
                controller: MediaSession.ControllerInfo,
            ): MediaSession.ConnectionResult {
                val commands = MediaSession.ConnectionResult.DEFAULT_SESSION_COMMANDS.buildUpon()
                    .add(SessionCommand(CMD_SET_SLEEP_TIMER, Bundle.EMPTY))
                    .add(SessionCommand(CMD_SET_SLEEP_END_OF_TRACK, Bundle.EMPTY))
                    .add(SessionCommand(CMD_CANCEL_SLEEP_TIMER, Bundle.EMPTY))
                    .add(SessionCommand(CMD_JUMP_NEAR_END, Bundle.EMPTY))
                    .build()
                return MediaSession.ConnectionResult.AcceptedResultBuilder(session)
                    .setAvailableSessionCommands(commands)
                    .build()
            }

            override fun onCustomCommand(
                session: MediaSession,
                controller: MediaSession.ControllerInfo,
                customCommand: SessionCommand,
                args: Bundle,
            ): ListenableFuture<SessionResult> {
                when (customCommand.customAction) {
                    CMD_SET_SLEEP_TIMER -> {
                        val durationMs = args.getLong(EXTRA_DURATION_MS, 0L)
                        if (durationMs > 0L) startSleepTimer(durationMs)
                    }
                    CMD_SET_SLEEP_END_OF_TRACK -> {
                        cancelSleepTimer()
                        sleepEndOfTrack = true
                        publishSessionExtras()
                    }
                    CMD_CANCEL_SLEEP_TIMER -> cancelSleepTimer()
                    CMD_JUMP_NEAR_END -> {
                        val duration = mainPlayer.duration
                        if (duration > 12_000L) {
                            coordinator.cancel()
                            mainPlayer.seekTo((duration - 10_000L).coerceAtLeast(0L))
                        }
                    }
                }
                return Futures.immediateFuture(SessionResult(SessionResult.RESULT_SUCCESS))
            }

            override fun onAddMediaItems(
                session: MediaSession,
                controller: MediaSession.ControllerInfo,
                mediaItems: List<MediaItem>,
            ): ListenableFuture<List<MediaItem>> {
                return afterRestore { mediaItems }
            }

            override fun onPlaybackResumption(
                session: MediaSession,
                controller: MediaSession.ControllerInfo,
            ): ListenableFuture<MediaSession.MediaItemsWithStartPosition> {
                return afterRestore {
                    val saved = container.playbackStateStore.findPlayback()
                        ?: error("No saved playback")
                    check(saved.queue.isNotEmpty()) { "No accessible songs to resume" }
                    fading.repeatMode = saved.snapshot.repeatMode
                    fading.shuffleModeEnabled = saved.snapshot.shuffleEnabled
                    MediaSession.MediaItemsWithStartPosition(
                        saved.queue.map { it.toMediaItem() },
                        saved.snapshot.currentIndex,
                        saved.snapshot.positionMs,
                    )
                }
            }
        }).build()

        // Observe crossfade preferences continuously from DataStore.
        scope.launch {
            container.settingsStore.observePreferences().collect { prefs ->
                coordinator.setConfig(
                    CrossfadeConfig(
                        durationSec = prefs.crossfadeDurationSec,
                        skipSameAlbum = prefs.crossfadeSkipSameAlbum,
                    ),
                )
            }
        }

        // A single writer preserves event/queue ordering; Room suspends off the main thread.
        writerJob = scope.launch {
            for (checkpoint in writes) {
                try {
                    container.playbackDao.savePlayback(checkpoint.snapshot, checkpoint.queue, checkpoint.events)
                    updateAlbumProgress(container.playbackDao, checkpoint)
                } catch (cancelled: CancellationException) {
                    throw cancelled
                } catch (error: Exception) {
                    reportStorageError(error)
                }
            }
        }

        mainPlayer.addListener(object : Player.Listener {
            override fun onMediaItemTransition(mediaItem: MediaItem?, reason: Int) {
                if (sleepEndOfTrack && reason == Player.MEDIA_ITEM_TRANSITION_REASON_AUTO) {
                    sleepEndOfTrack = false
                    publishSessionExtras()
                    fading.pause()
                }
                if (reason == Player.MEDIA_ITEM_TRANSITION_REASON_PLAYLIST_CHANGED) queueTimer.reset()
                coordinator.onTrackChanged()
                logger.updatePlayback(mediaItem?.mediaId, mainPlayer.isPlaying, isNewItem = true)
                saveCheckpoint(mainPlayer)
            }

            override fun onEvents(changed: Player, events: Player.Events) {
                if (!isRestored) return
                if (events.containsAny(
                        Player.EVENT_IS_PLAYING_CHANGED,
                        Player.EVENT_MEDIA_ITEM_TRANSITION,
                        Player.EVENT_PLAYBACK_STATE_CHANGED,
                        Player.EVENT_POSITION_DISCONTINUITY,
                        Player.EVENT_TIMELINE_CHANGED,
                        Player.EVENT_REPEAT_MODE_CHANGED,
                        Player.EVENT_SHUFFLE_MODE_ENABLED_CHANGED,
                        Player.EVENT_PLAY_WHEN_READY_CHANGED,
                    )
                ) {
                    logger.updatePlayback(mainPlayer.currentMediaItem?.mediaId, mainPlayer.isPlaying)
                    queueTimer.setPlaying(mainPlayer.isPlaying)
                    saveCheckpoint(mainPlayer)
                    // Replaying after the end counts as a new listen.
                    if (mainPlayer.playbackState == Player.STATE_ENDED) queueTimer.reset()
                    coordinator.onPlaybackStateChanged()
                }
                if (events.contains(Player.EVENT_IS_PLAYING_CHANGED)) {
                    periodicSave?.cancel()
                    if (mainPlayer.isPlaying) {
                        periodicSave = scope.launch {
                            while (isActive) {
                                delay(5_000)
                                saveCheckpoint(mainPlayer)
                            }
                        }
                    }
                    // Focus loss/noisy pauses bypass session commands; never leave a fade running.
                    if (!mainPlayer.playWhenReady) fading.cancelFade()
                }
            }
        })

        scope.launch {
            try {
                val saved = container.playbackStateStore.findPlayback()
                if (saved != null && saved.queue.isNotEmpty()) {
                    mainPlayer.setMediaItems(
                        saved.queue.map { it.toMediaItem() },
                        saved.snapshot.currentIndex,
                        saved.snapshot.positionMs,
                    )
                    mainPlayer.repeatMode = saved.snapshot.repeatMode
                    mainPlayer.shuffleModeEnabled = saved.snapshot.shuffleEnabled
                    mainPlayer.prepare() // Opening the app restores paused; only an explicit play resumes sound.
                }
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (error: Exception) {
                reportStorageError(error)
            } finally {
                isRestored = true
                restored.complete(Unit)
            }
        }
    }

    private fun startSleepTimer(durationMs: Long) {
        sleepTimerJob?.cancel()
        sleepEndOfTrack = false
        sleepTimerEndAtMs = SystemClock.elapsedRealtime() + durationMs
        publishSessionExtras()
        sleepTimerJob = scope.launch {
            delay(durationMs)
            sleepTimerEndAtMs = null
            publishSessionExtras()
            crossfade?.cancel()
            fadingPlayer?.pause()
        }
    }

    private fun cancelSleepTimer() {
        sleepTimerJob?.cancel()
        sleepTimerJob = null
        sleepTimerEndAtMs = null
        sleepEndOfTrack = false
        publishSessionExtras()
    }

    private suspend fun updateAlbumProgress(dao: PlaybackDao, checkpoint: PlaybackCheckpoint) {
        if (!checkpoint.isEnded && checkpoint.listenedMs < MIN_LISTENED_FOR_PROGRESS_MS) return
        val song = checkpoint.queue.getOrNull(checkpoint.snapshot.currentIndex) ?: return
        val albumId = dao.findQueueAlbumId() ?: return
        if (checkpoint.isEnded) dao.deleteAlbumProgress(albumId) else {
            dao.saveAlbumProgress(
                AlbumProgress(albumId, song.mediaId, checkpoint.snapshot.positionMs, System.currentTimeMillis()),
            )
        }
    }

    private fun saveCheckpoint(player: Player) {
        if (!isRestored) return
        logger.checkpoint()
        val queue = List(player.mediaItemCount) { index ->
            val item = player.getMediaItemAt(index)
            PlaybackQueueItem(
                index,
                item.mediaId,
                item.localConfiguration?.uri?.toString() ?: item.mediaId,
                item.mediaMetadata.title?.toString().orEmpty(),
                item.mediaMetadata.artist?.toString().orEmpty(),
                item.mediaMetadata.albumTitle?.toString().orEmpty(),
            )
        }
        check(
            writes.trySend(
                PlaybackCheckpoint(
                    PlaybackSnapshot(
                        currentIndex = player.currentMediaItemIndex.coerceAtLeast(0),
                        positionMs = player.currentPosition.coerceAtLeast(0),
                        repeatMode = player.repeatMode,
                        shuffleEnabled = player.shuffleModeEnabled,
                    ),
                    queue,
                    logger.getEvents(),
                    queueTimer.getListenedMs(),
                    player.playbackState == Player.STATE_ENDED,
                ),
            ).isSuccess,
        ) { "Playback writer is closed" }
    }

    private fun <T> afterRestore(action: suspend () -> T): ListenableFuture<T> {
        val future = SettableFuture.create<T>()
        scope.launch {
            try {
                restored.await()
                future.set(action())
            } catch (cancelled: CancellationException) {
                future.cancel(false)
                throw cancelled
            } catch (error: Exception) {
                future.setException(error)
                reportStorageError(error)
            }
        }
        return future
    }

    private fun reportStorageError(error: Exception) {
        storageError = "Playback storage: ${error.localizedMessage ?: "operation failed"}"
        publishSessionExtras()
    }

    private fun publishSessionExtras() {
        session?.setSessionExtras(
            Bundle().apply {
                storageError?.let { putString(EXTRA_STORAGE_ERROR, it) }
                putLong(EXTRA_SLEEP_END_AT_MS, sleepTimerEndAtMs ?: 0L)
                putBoolean(EXTRA_SLEEP_END_OF_TRACK, sleepEndOfTrack)
                putBoolean(EXTRA_CROSSFADE_ACTIVE, crossfadeTelemetry.isActive)
                putFloat(EXTRA_CROSSFADE_OUT_VOL, crossfadeTelemetry.outVolume)
                putFloat(EXTRA_CROSSFADE_IN_VOL, crossfadeTelemetry.inVolume)
            },
        )
    }

    override fun onGetSession(controllerInfo: MediaSession.ControllerInfo): MediaSession? = session

    override fun onDestroy() {
        periodicSave?.cancel()
        sleepTimerJob?.cancel()
        crossfade?.release()
        crossfade = null
        session?.let {
            fadingPlayer?.cancelFade()
            logger.updatePlayback(it.player.currentMediaItem?.mediaId, false)
            saveCheckpoint(it.player)
            it.player.release()
            it.release()
        }
        session = null
        writes.close()
        // Finish already queued transactions without blocking the main thread. Process kill uses the last checkpoint.
        serviceJob.children.filter { it != writerJob }.forEach { it.cancel() }
        writerJob?.invokeOnCompletion { serviceJob.cancel() }
        super.onDestroy()
    }
}

private data class PlaybackCheckpoint(
    val snapshot: PlaybackSnapshot,
    val queue: List<PlaybackQueueItem>,
    val events: List<PlayEvent>,
    val listenedMs: Long,
    val isEnded: Boolean,
)
