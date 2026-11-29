package com.example.spheresweeper.ui

import com.example.spheresweeper.logic.AutopilotRun
import com.example.spheresweeper.logic.MoveResult
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** The glow after an autopilot run: waves light up one after another and every glow fades in time. */
class AutopilotMarksTest {

    private fun run(cells: IntArray, waves: IntArray): AutopilotRun =
        AutopilotRun(cells, waves, (waves.maxOrNull() ?: -1) + 1, cells.size, 0, MoveResult.REVEALED)

    @Test
    fun wavesLightUpInOrderAndFade() {
        val marks = AutopilotMarks(run(intArrayOf(2, 5), intArrayOf(0, 1)), cellCount = 8, startNanos = 1_000L)
        val step = marks.waveStepNanos
        assertEquals(AutopilotMarks.WAVE_STEP_NANOS, step)
        val peak = 1_000L + AutopilotMarks.RISE_NANOS
        assertTrue(marks.alpha(2, peak) > 0.3f)
        // Before its wave starts, the second cell does not glow yet.
        assertTrue(marks.alpha(2, 1_000L + step / 2) > 0f)
        assertEquals(0f, marks.alpha(5, 1_000L + step / 2), 0f)
        assertTrue(marks.alpha(5, peak + step) > 0.3f)
        assertEquals(0f, marks.alpha(0, peak), 0f)
        assertEquals(0f, marks.alpha(2, 1_000L + AutopilotMarks.FADE_NANOS), 0f)
        assertEquals(0f, marks.alpha(5, marks.endNanos), 0f)
        assertEquals(0f, marks.alpha(99, peak), 0f)
        assertEquals(1_000L + step + AutopilotMarks.FADE_NANOS, marks.endNanos)
    }

    @Test
    fun manyWavesStayWithinTheSpread() {
        val count = 200
        val marks = AutopilotMarks(run(IntArray(count) { it }, IntArray(count) { it }), cellCount = count, startNanos = 0L)
        assertTrue(marks.waveStepNanos * (count - 1) <= AutopilotMarks.MAX_SPREAD_NANOS)
        assertTrue(marks.endNanos <= AutopilotMarks.MAX_SPREAD_NANOS + AutopilotMarks.FADE_NANOS)
        for (cell in 0 until count) {
            val start = marks.waveStepNanos * cell + AutopilotMarks.RISE_NANOS
            assertTrue("cell $cell", marks.alpha(cell, start) > 0f)
        }
    }

    @Test
    fun theAnchorGlowsWithTheFirstWaveEvenWhenNothingChanged() {
        val peak = 1_000L + AutopilotMarks.RISE_NANOS
        val idle = AutopilotMarks(AutopilotRun.NOTHING, cellCount = 8, startNanos = 1_000L, anchor = 3)
        assertTrue(idle.alpha(3, peak) > 0.3f)
        assertEquals(0f, idle.alpha(2, peak), 0f)
        assertEquals(1_000L + AutopilotMarks.FADE_NANOS, idle.endNanos)
        assertEquals(0f, idle.alpha(3, idle.endNanos), 0f)

        val moved = AutopilotMarks(run(intArrayOf(2, 5), intArrayOf(0, 1)), cellCount = 8, startNanos = 1_000L, anchor = 3)
        assertTrue(moved.alpha(3, peak) > 0.3f)
        assertTrue(moved.alpha(2, peak) > 0.3f)
        // The anchor does not delay the waves of the run.
        assertEquals(1_000L + moved.waveStepNanos + AutopilotMarks.FADE_NANOS, moved.endNanos)
        assertEquals(0f, moved.alpha(5, 1_000L + moved.waveStepNanos / 2), 0f)
        // An anchor off the board glows nowhere.
        val off = AutopilotMarks(AutopilotRun.NOTHING, cellCount = 8, startNanos = 1_000L, anchor = 99)
        for (cell in 0 until 8) assertEquals(0f, off.alpha(cell, peak), 0f)
    }
}
