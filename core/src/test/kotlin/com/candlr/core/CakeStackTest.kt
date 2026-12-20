package com.candlr.core

import org.junit.Test
import org.junit.Assert.*

class CakeStackTest {
    private fun playing() = CakeStack().also { it.tap() }
    /** Moves the sliding tier until it sits [offset] units right of the tier below. */
    private fun CakeStack.dropAt(offset: Float) {
        val target = (tiers.last().left + offset).coerceIn(0f, CakeStack.WIDTH - sliding)
        var guard = 0
        while (kotlin.math.abs(x - target) > 0.5f && guard++ < 100_000) advance(0.002f)
        tap()
    }

    @Test fun startsReadyWithOneTier() { val g = CakeStack(); assertEquals(CakeStack.Phase.READY, g.phase); assertEquals(0, g.score) }

    @Test fun cleanDropKeepsWidth() {
        val g = playing(); val width = g.sliding
        g.dropAt(0f)
        assertEquals(1, g.score); assertTrue(g.perfect); assertEquals(width, g.sliding, 0.001f)
    }

    @Test fun overhangIsSlicedOff() {
        val g = playing(); val width = g.sliding
        g.dropAt(10f)
        assertEquals(1, g.score); assertFalse(g.perfect)
        assertTrue(g.sliding < width && g.sliding > width - 12f)
        assertNotNull(g.cut)
    }

    @Test fun missEndsTheGameAndKeepsBest() {
        val g = playing()
        var drops = 0
        // Always dropping at the far edge slices the cake thinner until a drop misses.
        while (g.phase == CakeStack.Phase.PLAYING && drops++ < 200) g.dropAt(if (drops % 2 == 0) -1000f else 1000f)
        assertEquals(CakeStack.Phase.OVER, g.phase)
        val reached = g.score
        assertEquals(reached, g.best)
        g.tap(); assertEquals(CakeStack.Phase.READY, g.phase); assertEquals(0, g.score); assertEquals(reached, g.best)
    }
}
