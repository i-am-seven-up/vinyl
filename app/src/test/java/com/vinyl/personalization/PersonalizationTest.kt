package com.vinyl.personalization

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test

internal class PersonalizationTest {
    @Test
    fun generatedArtworkPaletteIsDeterministicAndProducesMonogram() {
        val first = calculateGeneratedArtPalette("Đường về")
        val second = calculateGeneratedArtPalette("  đường về ")
        assertEquals(first, second)
        assertEquals("ĐV", first.monogram)

        val singleWord = calculateGeneratedArtPalette("Vinyl")
        assertEquals("VI", singleWord.monogram)
        assertNotEquals(first.monogram, singleWord.monogram)
    }

    @Test
    fun squareCropRectCentersLandscapeAndClampsPanning() {
        // Landscape 2000x1000 image in a 500px square viewport at 1x zoom crops the middle 50% width.
        val center = calculateSquareCropRect(2000, 1000, 500f, zoom = 1f, offsetX = 0f, offsetY = 0f)
        assertEquals(0.25f, center.left, 0.001f)
        assertEquals(0.75f, center.right, 0.001f)
        assertEquals(0f, center.top, 0.001f)
        assertEquals(1f, center.bottom, 0.001f)

        // Excessive pan clamps cleanly within [0, 1].
        val panned = calculateSquareCropRect(2000, 1000, 500f, zoom = 2f, offsetX = 9999f, offsetY = -9999f)
        assertTrue(panned.left >= 0f && panned.right <= 1f && panned.left < panned.right)
        assertTrue(panned.top >= 0f && panned.bottom <= 1f && panned.top < panned.bottom)
    }
}
