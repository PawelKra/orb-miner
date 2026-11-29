package com.example.spheresweeper.ui

import org.junit.Assert.assertEquals
import org.junit.Test

/** A tap on a revealed cell: the highlight of a far cell, a chord, or a move of the autopilot. */
class RevealedTapRulesTest {

    private fun tap(atOnce: Boolean, far: Boolean, canChord: Boolean, steers: Boolean): RevealedTapAction =
        RevealedTapRules.onTap(atOnce, far, canChord, steers)

    @Test
    fun withoutTheAutopilotTheTapsStayAsTheyWere() {
        // Double-tap mode: a far cell highlights its scope, any other revealed cell does nothing.
        assertEquals(RevealedTapAction.HIGHLIGHT, tap(atOnce = false, far = true, canChord = false, steers = false))
        assertEquals(RevealedTapAction.HIGHLIGHT, tap(atOnce = false, far = true, canChord = true, steers = false))
        assertEquals(RevealedTapAction.NONE, tap(atOnce = false, far = false, canChord = true, steers = false))
        assertEquals(RevealedTapAction.NONE, tap(atOnce = false, far = false, canChord = false, steers = false))
        // Long-press mode: a chord first, then the highlight of a far cell.
        assertEquals(RevealedTapAction.CHORD, tap(atOnce = true, far = true, canChord = true, steers = false))
        assertEquals(RevealedTapAction.CHORD, tap(atOnce = true, far = false, canChord = true, steers = false))
        assertEquals(RevealedTapAction.HIGHLIGHT, tap(atOnce = true, far = true, canChord = false, steers = false))
        assertEquals(RevealedTapAction.NONE, tap(atOnce = true, far = false, canChord = false, steers = false))
    }

    @Test
    fun theAutopilotTakesOnlyTapsWithoutAnotherAction() {
        assertEquals(RevealedTapAction.STEER, tap(atOnce = false, far = false, canChord = false, steers = true))
        // A single tap never chords in double-tap mode, so a number that could chord steers too.
        assertEquals(RevealedTapAction.STEER, tap(atOnce = false, far = false, canChord = true, steers = true))
        assertEquals(RevealedTapAction.STEER, tap(atOnce = true, far = false, canChord = false, steers = true))
        // The chord and the highlight keep their taps.
        assertEquals(RevealedTapAction.CHORD, tap(atOnce = true, far = false, canChord = true, steers = true))
        assertEquals(RevealedTapAction.CHORD, tap(atOnce = true, far = true, canChord = true, steers = true))
        assertEquals(RevealedTapAction.HIGHLIGHT, tap(atOnce = true, far = true, canChord = false, steers = true))
        assertEquals(RevealedTapAction.HIGHLIGHT, tap(atOnce = false, far = true, canChord = false, steers = true))
        assertEquals(RevealedTapAction.HIGHLIGHT, tap(atOnce = false, far = true, canChord = true, steers = true))
    }
}
