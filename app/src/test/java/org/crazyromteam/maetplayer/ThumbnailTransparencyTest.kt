package org.crazyromteam.maetplayer

import org.junit.Assert.assertArrayEquals
import org.junit.Test

class ThumbnailTransparencyTest {
    private val black = 0xff000000.toInt()
    private val noise = 0xff070509.toInt()
    private val ink = 0xff010101.toInt()
    private val yellow = 0xffffcc00.toInt()
    private val edge = 0x80050505.toInt()

    @Test fun removesConnectedMatteButKeepsEnclosedInkAndPartialAlpha() {
        val pixels = intArrayOf(
            black, noise, noise, noise, noise,
            noise, yellow, yellow, yellow, noise,
            noise, yellow, ink, yellow, noise,
            noise, yellow, yellow, yellow, edge
        )
        ThumbnailTransparency.apply(pixels, 5)
        assertArrayEquals(intArrayOf(
            0, 0, 0, 0, 0,
            0, yellow, yellow, yellow, 0,
            0, yellow, ink, yellow, 0,
            0, yellow, yellow, yellow, edge
        ), pixels)
    }

    @Test fun transparentEdgesDoNotSeedDarkColorRemoval() {
        val pixels = intArrayOf(0, 0, 0, 0, black, ink, 0, 0, 0)
        ThumbnailTransparency.apply(pixels, 3)
        assertArrayEquals(intArrayOf(0, 0, 0, 0, 0, ink, 0, 0, 0), pixels)
    }

    @Test fun blackGlyphInsideWarningSignStaysOpaque() {
        val pixels = intArrayOf(
            black, yellow, black,
            yellow, black, yellow,
            black, yellow, black
        )
        ThumbnailTransparency.apply(pixels, 3)
        assertArrayEquals(intArrayOf(0, yellow, 0, yellow, black, yellow, 0, yellow, 0), pixels)
    }

    @Test fun floodDoesNotWrapIntoTheNextRow() {
        val pixels = intArrayOf(yellow, black, ink, yellow)
        ThumbnailTransparency.apply(pixels, 2)
        assertArrayEquals(intArrayOf(yellow, 0, ink, yellow), pixels)
    }
}
