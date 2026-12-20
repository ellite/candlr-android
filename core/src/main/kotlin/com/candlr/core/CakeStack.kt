package com.candlr.core

import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min

/**
 * The easter egg behind the version number: a tier slides over the cake, tap to drop it.
 * Whatever overhangs the tier below is sliced off, so the cake narrows until a drop misses.
 * The field is [WIDTH] units wide; heights are in the same units.
 */
class CakeStack(private val random: kotlin.random.Random = kotlin.random.Random.Default) {
    enum class Phase { READY, PLAYING, OVER }
    data class Tier(val left: Float, val width: Float)

    var phase = Phase.READY; private set
    val tiers = mutableListOf<Tier>()
    /** Left edge of the sliding tier. */
    var x = 0f; private set
    /** The slice cut off by the last drop, falling away, with how long it has been falling. */
    var cut: Tier? = null; private set
    var cutTime = 0f; private set
    var perfect = false; private set
    var streak = 0; private set
    var best = 0; private set
    private var direction = 1f

    val score get() = tiers.size - 1
    val sliding get() = tiers.last().width
    private val speed get() = min(MAX_SPEED, START_SPEED + SPEED_STEP * score)

    init { reset() }

    fun reset() {
        tiers.clear(); tiers.add(Tier((WIDTH - START_WIDTH) / 2, START_WIDTH))
        x = 0f; direction = 1f; cut = null; cutTime = 0f; perfect = false; streak = 0; phase = Phase.READY
    }

    fun advance(seconds: Float) {
        cut?.let { cutTime += seconds }
        if (phase != Phase.PLAYING) return
        x += direction * speed * seconds
        val limit = WIDTH - sliding
        if (x <= 0f) { x = 0f; direction = 1f } else if (x >= limit) { x = limit; direction = -1f }
    }

    /** Starts, drops the sliding tier, or bakes again after a miss. */
    fun tap() {
        when (phase) {
            Phase.READY -> { phase = Phase.PLAYING; x = if (random.nextBoolean()) 0f else WIDTH - sliding; direction = if (x == 0f) 1f else -1f }
            Phase.OVER -> reset()
            Phase.PLAYING -> drop()
        }
    }

    private fun drop() {
        val below = tiers.last()
        val width = below.width
        val left = max(x, below.left)
        val right = min(x + width, below.left + below.width)
        val overlap = right - left
        if (overlap <= 0f) {
            cut = Tier(x, width); cutTime = 0f; perfect = false; streak = 0
            best = max(best, score); phase = Phase.OVER
            return
        }
        if (abs(x - below.left) <= PERFECT) {
            // A clean drop keeps the width, and a run of them earns a little back.
            streak++
            val grown = min(START_WIDTH, width + if (streak >= 3) GROW else 0f)
            tiers.add(Tier(max(0f, min(WIDTH - grown, below.left - (grown - width) / 2)), grown))
            perfect = true; cut = null
        } else {
            streak = 0; perfect = false
            tiers.add(Tier(left, overlap))
            cut = if (x < below.left) Tier(x, below.left - x) else Tier(right, x + width - right); cutTime = 0f
        }
        best = max(best, score)
        x = if (x + sliding > WIDTH) WIDTH - sliding else x
    }

    companion object {
        const val WIDTH = 100f
        const val START_WIDTH = 56f
        const val TIER_HEIGHT = 7f
        const val PERFECT = 1.5f
        const val GROW = 3f
        const val START_SPEED = 40f
        const val SPEED_STEP = 3f
        const val MAX_SPEED = 130f
    }
}
