package com.vinyl.player

import androidx.media3.common.Player
import kotlin.math.abs
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

internal class CrossfadeEngineTest {
    @Test
    fun equalPowerCurveMaintainsConstantPowerAcrossFade() {
        val (outStart, inStart) = calculateEqualPowerVolumes(0f)
        assertEquals(1f, outStart, 0.001f)
        assertEquals(0f, inStart, 0.001f)

        val (outMid, inMid) = calculateEqualPowerVolumes(0.5f)
        assertEquals(0.707f, outMid, 0.01f)
        assertEquals(0.707f, inMid, 0.01f)
        assertTrue(abs((outMid * outMid + inMid * inMid) - 1f) < 0.01f)

        val (outEnd, inEnd) = calculateEqualPowerVolumes(1f)
        assertEquals(0f, outEnd, 0.001f)
        assertEquals(1f, inEnd, 0.001f)
    }

    @Test
    fun crossfadeEdgeCasesFollowPlanRules() {
        val config6s = CrossfadeConfig(durationSec = 6, skipSameAlbum = true)

        // Normal crossfade between different albums.
        assertEquals(
            6_000L,
            calculateEffectiveCrossfadeMs(config6s, 180_000L, "alb1", "alb2", Player.REPEAT_MODE_OFF, hasNext = true),
        )
        // Edge case 6: 8s track with 6s fade clamps to <= 1/3 track duration.
        assertEquals(
            2_666L,
            calculateEffectiveCrossfadeMs(config6s, 8_000L, "alb1", "alb2", Player.REPEAT_MODE_OFF, hasNext = true),
        )
        // Edge case 7: Repeat One disables crossfade.
        assertEquals(
            0L,
            calculateEffectiveCrossfadeMs(config6s, 180_000L, "alb1", "alb2", Player.REPEAT_MODE_ONE, hasNext = true),
        )
        // Edge case 8: End of queue (no next) disables crossfade.
        assertEquals(
            0L,
            calculateEffectiveCrossfadeMs(config6s, 180_000L, "alb1", "alb2", Player.REPEAT_MODE_OFF, hasNext = false),
        )
        // Edge case 9: Same album with skipSameAlbum = true keeps gapless playback.
        assertEquals(
            0L,
            calculateEffectiveCrossfadeMs(config6s, 180_000L, "alb1", "alb1", Player.REPEAT_MODE_OFF, hasNext = true),
        )
        // Same album with skipSameAlbum = false allows crossfade.
        assertEquals(
            6_000L,
            calculateEffectiveCrossfadeMs(
                CrossfadeConfig(durationSec = 6, skipSameAlbum = false),
                180_000L, "alb1", "alb1", Player.REPEAT_MODE_OFF, hasNext = true,
            ),
        )
        // Duration 0 disables crossfade.
        assertEquals(
            0L,
            calculateEffectiveCrossfadeMs(CrossfadeConfig(durationSec = 0), 180_000L, "alb1", "alb2", Player.REPEAT_MODE_ALL, hasNext = true),
        )
    }
}
