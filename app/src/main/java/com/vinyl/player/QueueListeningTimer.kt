package com.vinyl.player

// Real listening time since the queue was last replaced; pauses and seeks do not count.
internal class QueueListeningTimer(private val elapsedRealtimeMs: () -> Long) {
    private var accumulatedMs = 0L
    private var playingSinceMs: Long? = null

    fun setPlaying(playing: Boolean) {
        accumulatedMs = getListenedMs()
        playingSinceMs = if (playing) elapsedRealtimeMs() else null
    }

    fun reset() {
        accumulatedMs = 0L
        if (playingSinceMs != null) playingSinceMs = elapsedRealtimeMs()
    }

    fun getListenedMs(): Long = accumulatedMs + (playingSinceMs?.let { elapsedRealtimeMs() - it } ?: 0L)
}
