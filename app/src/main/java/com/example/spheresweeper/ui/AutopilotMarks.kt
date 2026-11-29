package com.example.spheresweeper.ui

import com.example.spheresweeper.logic.AutopilotRun

/**
 * The cells one run of the autopilot ("Esencja" mode) revealed or flagged, for a short glow on the ball
 * ([SphereRenderer.draw]). The board shows the moves at once; the glow only tells them apart from the
 * player's own and shows their order. Each wave of the run lights up [waveStepNanos] after the one before
 * it, so the glow spreads the way the moves followed from each other, and every cell fades out over
 * [FADE_NANOS]. All waves start within [MAX_SPREAD_NANOS], however many there are. Immutable.
 *
 * [anchor], when it is a cell, glows with the first wave too: the cell the player moved the autopilot
 * to, so a move of the autopilot that changes nothing still shows where it went.
 */
class AutopilotMarks(run: AutopilotRun, cellCount: Int, val startNanos: Long, anchor: Int = -1) {

    /** Per cell: 1 + the wave that changed it, 0 for a cell the run did not change. */
    private val wave = IntArray(cellCount)

    /** Time between the starts of two waves. */
    val waveStepNanos: Long =
        if (run.waveCount <= 1) 0L else minOf(WAVE_STEP_NANOS, MAX_SPREAD_NANOS / (run.waveCount - 1))

    /** When the last glow has faded; the screen needs frames until then. */
    val endNanos: Long = startNanos + waveStepNanos * maxOf(0, run.waveCount - 1) + FADE_NANOS

    init {
        for (i in run.cells.indices) {
            val cell = run.cells[i]
            if (cell in 0 until cellCount) wave[cell] = run.waves[i] + 1
        }
        if (anchor in 0 until cellCount) wave[anchor] = 1
    }

    /** Strength of the glow on [cell] at [nowNanos] (System.nanoTime()), in 0..[MAX_ALPHA]. */
    fun alpha(cell: Int, nowNanos: Long): Float {
        if (cell !in wave.indices) return 0f
        val w = wave[cell]
        if (w == 0) return 0f
        val t = nowNanos - startNanos - waveStepNanos * (w - 1)
        if (t < 0L || t >= FADE_NANOS) return 0f
        val rise = minOf(1f, t.toFloat() / RISE_NANOS)
        val fade = 1f - t.toFloat() / FADE_NANOS
        return MAX_ALPHA * rise * fade * fade
    }

    companion object {
        const val WAVE_STEP_NANOS = 45_000_000L
        const val MAX_SPREAD_NANOS = 900_000_000L
        const val RISE_NANOS = 80_000_000L
        const val FADE_NANOS = 750_000_000L
        const val MAX_ALPHA = 0.45f
    }
}
