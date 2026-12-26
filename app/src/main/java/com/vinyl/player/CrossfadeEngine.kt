package com.vinyl.player

import androidx.media3.common.MediaItem
import androidx.media3.common.Player
import androidx.media3.exoplayer.ExoPlayer
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch

internal data class CrossfadeConfig(
    val durationSec: Int = 0,
    val skipSameAlbum: Boolean = true,
) {
    val durationMs: Long get() = durationSec.coerceIn(0, 12) * 1000L
}

internal data class CrossfadeTelemetry(
    val isActive: Boolean = false,
    val outVolume: Float = 1f,
    val inVolume: Float = 0f,
)

internal fun calculateEqualPowerVolumes(progress: Float): Pair<Float, Float> {
    val t = progress.coerceIn(0f, 1f).toDouble()
    val outVol = cos(t * PI / 2.0).toFloat().coerceIn(0f, 1f)
    val inVol = sin(t * PI / 2.0).toFloat().coerceIn(0f, 1f)
    return outVol to inVol
}

internal fun calculateEffectiveCrossfadeMs(
    config: CrossfadeConfig,
    currentDurationMs: Long,
    currentAlbumId: String?,
    nextAlbumId: String?,
    repeatMode: Int,
    hasNext: Boolean,
): Long {
    if (config.durationMs <= 0L) return 0L
    if (!hasNext) return 0L
    if (repeatMode == Player.REPEAT_MODE_ONE) return 0L
    if (currentDurationMs <= 0L) return 0L
    if (config.skipSameAlbum && !currentAlbumId.isNullOrBlank() && currentAlbumId == nextAlbumId) {
        return 0L
    }
    val maxForTrack = currentDurationMs / 3L
    return minOf(config.durationMs, maxForTrack).coerceAtLeast(0L)
}

internal class CrossfadeCoordinator(
    private val mainPlayer: ExoPlayer,
    private val outgoingPlayer: ExoPlayer,
    private val scope: CoroutineScope,
    private val shouldStopAtTrackEnd: () -> Boolean,
    private val onTelemetryChanged: (CrossfadeTelemetry) -> Unit,
) {
    private var config = CrossfadeConfig()
    private var monitorJob: Job? = null
    private var fadeJob: Job? = null
    private var isFading = false
    private var isPausedDuringFade = false
    private var fadeProgress = 0f
    private var activeFadeDurationMs = 0L
    private var triggeredForMediaKey: String? = null

    val isActive: Boolean get() = isFading

    fun setConfig(newConfig: CrossfadeConfig) {
        config = newConfig
        if (config.durationMs <= 0L && isFading) {
            cancel()
        }
        restartMonitorIfNeeded()
    }

    fun onPlaybackStateChanged() {
        if (isFading) {
            if (!mainPlayer.playWhenReady) {
                pauseFade()
            } else if (isPausedDuringFade) {
                resumeFade()
            }
        }
        restartMonitorIfNeeded()
    }

    fun onTrackChanged() {
        triggeredForMediaKey = null
        restartMonitorIfNeeded()
    }

    /**
     * Edge case 2: Pressing Next during an active crossfade cancels the current fade
     * and performs a quick 1-second crossfade to the next track.
     */
    fun handleManualNextDuringFade(): Boolean {
        if (!isFading || !mainPlayer.hasNextMediaItem()) return false
        val currentItem = mainPlayer.currentMediaItem ?: return false
        val currentPos = mainPlayer.currentPosition.coerceAtLeast(0L)
        cancel()
        startCrossfade(currentItem, currentPos, durationMs = 1_000L)
        return true
    }

    /**
     * Edge case 3 & 5: Seek or Previous during an active crossfade cancels standby and restores volume.
     */
    fun cancel() {
        fadeJob?.cancel()
        fadeJob = null
        isFading = false
        isPausedDuringFade = false
        fadeProgress = 0f
        activeFadeDurationMs = 0L
        outgoingPlayer.pause()
        outgoingPlayer.stop()
        outgoingPlayer.clearMediaItems()
        outgoingPlayer.volume = 1f
        mainPlayer.volume = 1f
        onTelemetryChanged(CrossfadeTelemetry(isActive = false, outVolume = 1f, inVolume = 0f))
    }

    fun release() {
        monitorJob?.cancel()
        monitorJob = null
        cancel()
        outgoingPlayer.release()
    }

    private fun pauseFade() {
        if (!isFading || isPausedDuringFade) return
        isPausedDuringFade = true
        fadeJob?.cancel()
        fadeJob = null
        outgoingPlayer.pause()
    }

    private fun resumeFade() {
        if (!isFading || !isPausedDuringFade) return
        isPausedDuringFade = false
        outgoingPlayer.play()
        runFadeLoop()
    }

    private fun restartMonitorIfNeeded() {
        monitorJob?.cancel()
        monitorJob = null
        if (config.durationMs <= 0L || !mainPlayer.isPlaying || isFading) return
        monitorJob = scope.launch {
            while (isActive && config.durationMs > 0L && mainPlayer.isPlaying && !isFading) {
                val duration = mainPlayer.duration
                val position = mainPlayer.currentPosition
                val currentItem = mainPlayer.currentMediaItem
                val nextIndex = mainPlayer.nextMediaItemIndex
                val hasNext = nextIndex != androidx.media3.common.C.INDEX_UNSET && nextIndex in 0 until mainPlayer.mediaItemCount
                if (duration > 0L && currentItem != null && hasNext) {
                    val nextItem = mainPlayer.getMediaItemAt(nextIndex)
                    val effectiveMs = calculateEffectiveCrossfadeMs(
                        config = config,
                        currentDurationMs = duration,
                        currentAlbumId = currentItem.albumIdExtra(),
                        nextAlbumId = nextItem.albumIdExtra(),
                        repeatMode = mainPlayer.repeatMode,
                        hasNext = true,
                    )
                    val remaining = duration - position
                    val key = "${mainPlayer.currentMediaItemIndex}:${currentItem.mediaId}"
                    if (!shouldStopAtTrackEnd() && effectiveMs >= 500L && remaining in 1L..effectiveMs && triggeredForMediaKey != key) {
                        triggeredForMediaKey = key
                        startCrossfade(currentItem, position, durationMs = minOf(effectiveMs, remaining).coerceAtLeast(300L))
                        break
                    }
                }
                delay(200)
            }
        }
    }

    private fun startCrossfade(outgoingItem: MediaItem, outgoingPositionMs: Long, durationMs: Long) {
        fadeJob?.cancel()
        isFading = true
        isPausedDuringFade = false
        fadeProgress = 0f
        activeFadeDurationMs = durationMs.coerceAtLeast(300L)

        outgoingPlayer.setMediaItem(outgoingItem, outgoingPositionMs)
        outgoingPlayer.volume = 1f
        outgoingPlayer.prepare()
        outgoingPlayer.play()

        mainPlayer.volume = 0f
        mainPlayer.seekToNextMediaItem()
        mainPlayer.play()

        onTelemetryChanged(CrossfadeTelemetry(isActive = true, outVolume = 1f, inVolume = 0f))
        runFadeLoop()
    }

    private fun runFadeLoop() {
        fadeJob?.cancel()
        val stepMs = 50L
        val totalSteps = (activeFadeDurationMs / stepMs).toInt().coerceAtLeast(1)
        fadeJob = scope.launch {
            while (isActive && isFading && !isPausedDuringFade && fadeProgress < 1f) {
                val (outVol, inVol) = calculateEqualPowerVolumes(fadeProgress)
                outgoingPlayer.volume = outVol
                mainPlayer.volume = inVol
                onTelemetryChanged(CrossfadeTelemetry(isActive = true, outVolume = outVol, inVolume = inVol))
                delay(stepMs)
                fadeProgress = (fadeProgress + 1f / totalSteps).coerceAtMost(1f)
            }
            if (isFading && !isPausedDuringFade && fadeProgress >= 1f) {
                outgoingPlayer.pause()
                outgoingPlayer.stop()
                outgoingPlayer.clearMediaItems()
                outgoingPlayer.volume = 1f
                mainPlayer.volume = 1f
                isFading = false
                fadeProgress = 0f
                onTelemetryChanged(CrossfadeTelemetry(isActive = false, outVolume = 1f, inVolume = 0f))
                restartMonitorIfNeeded()
            }
        }
    }

    private fun MediaItem.albumIdExtra(): String? = mediaMetadata.extras?.getString(EXTRA_ALBUM_ID)
}
