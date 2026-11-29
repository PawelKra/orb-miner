package com.example.spheresweeper.ui

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** A tap frozen while the next finger is down: a second tap or a hold on its spot, or a touch elsewhere. */
class HeldTapRulesTest {

    private val slop = 48f

    @Test
    fun noFrozenTapIsNeverTheSameSpot() {
        assertFalse(HeldTapRules.sameSpot(-1, 100f, 100f, -1, 100f, 100f, slop))
        assertFalse(HeldTapRules.sameSpot(-1, 100f, 100f, 7, 100f, 100f, slop))
    }

    @Test
    fun sameCellOrNearbyIsTheSameSpot() {
        // Same cell, even far away on screen (a large cell).
        assertTrue(HeldTapRules.sameSpot(7, 100f, 100f, 7, 400f, 400f, slop))
        // Another cell, or off the ball, within the slop of the first tap.
        assertTrue(HeldTapRules.sameSpot(7, 100f, 100f, 8, 130f, 130f, slop))
        assertTrue(HeldTapRules.sameSpot(7, 100f, 100f, -1, 100f, 148f, slop))
    }

    @Test
    fun otherCellBeyondTheSlopIsElsewhere() {
        assertFalse(HeldTapRules.sameSpot(7, 100f, 100f, 8, 100f, 149f, slop))
        assertFalse(HeldTapRules.sameSpot(7, 100f, 100f, -1, 200f, 200f, slop))
    }

    @Test
    fun longPressWithoutFrozenTapLeavesNothingToSettle() {
        assertEquals(HeldTapAction.NONE, HeldTapRules.onLongPress(-1, 0f, 0f, true, 7, 100f, 100f, slop))
        assertEquals(HeldTapAction.NONE, HeldTapRules.onLongPress(-1, 0f, 0f, false, 7, 100f, 100f, slop))
    }

    @Test
    fun holdOnACoveredTapSpotFlagsLikeADoubleTap() {
        assertEquals(HeldTapAction.FLAG, HeldTapRules.onLongPress(7, 100f, 100f, true, 7, 102f, 99f, slop))
        assertEquals(HeldTapAction.FLAG, HeldTapRules.onLongPress(7, 100f, 100f, true, 8, 120f, 100f, slop))
        assertEquals(HeldTapAction.FLAG, HeldTapRules.onLongPress(7, 100f, 100f, true, -1, 100f, 120f, slop))
    }

    @Test
    fun holdOnARevealedTapSpotDropsTheTapForTheLongPress() {
        assertEquals(HeldTapAction.DROP, HeldTapRules.onLongPress(7, 100f, 100f, false, 7, 102f, 99f, slop))
        assertEquals(HeldTapAction.DROP, HeldTapRules.onLongPress(7, 100f, 100f, false, 8, 120f, 100f, slop))
    }

    @Test
    fun holdElsewhereKeepsTheTapAsASingleTap() {
        assertEquals(HeldTapAction.RELEASE, HeldTapRules.onLongPress(7, 100f, 100f, true, 9, 300f, 100f, slop))
        assertEquals(HeldTapAction.RELEASE, HeldTapRules.onLongPress(7, 100f, 100f, false, 9, 300f, 100f, slop))
        assertEquals(HeldTapAction.RELEASE, HeldTapRules.onLongPress(7, 100f, 100f, true, -1, 300f, 300f, slop))
    }
}
