package com.vinyl.player

import org.junit.Assert.assertEquals
import org.junit.Test

internal class QueueListeningTimerTest {
    private var now = 0L
    private val timer = QueueListeningTimer { now }

    @Test fun countsOnlyTimeSpentPlaying() {
        now = 5_000
        assertEquals(0L, timer.getListenedMs())
        timer.setPlaying(true)
        now = 15_000
        timer.setPlaying(true) // repeated player events must not lose or double time
        now = 20_000
        timer.setPlaying(false)
        now = 90_000
        assertEquals(15_000L, timer.getListenedMs())
        timer.setPlaying(true)
        now = 100_000
        assertEquals(25_000L, timer.getListenedMs())
    }

    @Test fun resetWhilePlayingStartsAgainFromNow() {
        timer.setPlaying(true)
        now = 40_000
        timer.reset()
        assertEquals(0L, timer.getListenedMs())
        now = 45_000
        assertEquals(5_000L, timer.getListenedMs())
    }
}
