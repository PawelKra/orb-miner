package com.example.spheresweeper.logic

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** Step choice and label placement of the date axis ([StatsMath.dateSteps], [StatsMath.placeLabels], [StatsMath.chooseLabels]). */
class DateAxisTest {

    private val day = StatsAnalysis.DAY_MILLIS

    @Test
    fun dateStepsDropStepsWithTooManyTicks() {
        // A year with at most 12 ticks: no day steps, months on.
        val steps = StatsMath.dateSteps(365L * day, maxTicks = 12)
        assertEquals(DateStep(DateUnit.MONTH, 1), steps.first())
        assertTrue(steps.none { it.unit == DateUnit.DAY })
        assertEquals(DateStep(DateUnit.YEAR, 10), steps.last())
    }

    @Test
    fun dateStepsKeepDaysForShortSpans() {
        val steps = StatsMath.dateSteps(25L * day, maxTicks = 40)
        assertEquals(StatsMath.DATE_STEPS, steps)
        assertEquals(DateStep(DateUnit.DAY, 1), steps.first())
    }

    @Test
    fun dateStepsAreOrderedFinestFirst() {
        val lengths = StatsMath.DATE_STEPS.map { it.approxMillis }
        assertEquals(lengths.sorted(), lengths)
    }

    @Test
    fun placeLabelsCentresLabelsOnTheirAnchors() {
        val lefts = StatsMath.placeLabels(listOf(AxisLabel(50f, 20f), AxisLabel(100f, 20f)), 0f, 200f, 8f)
        assertEquals(listOf(40f, 90f), lefts)
    }

    @Test
    fun placeLabelsMovesEdgeLabelsInside() {
        val lefts = StatsMath.placeLabels(listOf(AxisLabel(2f, 30f), AxisLabel(199f, 30f)), 0f, 200f, 8f)
        assertEquals(listOf(0f, 170f), lefts)
    }

    @Test
    fun placeLabelsRejectsOverlapAndTooSmallGaps() {
        // 20 wide, 25 apart: a gap of 5.
        val labels = listOf(AxisLabel(50f, 20f), AxisLabel(75f, 20f))
        assertNull(StatsMath.placeLabels(labels, 0f, 200f, 8f))
        assertNotNull(StatsMath.placeLabels(labels, 0f, 200f, 5f))
    }

    @Test
    fun placeLabelsRejectsALabelWiderThanTheRoom() {
        assertNull(StatsMath.placeLabels(listOf(AxisLabel(50f, 120f)), 0f, 100f, 8f))
    }

    @Test
    fun placeLabelsRejectsEdgeLabelsPushedOntoEachOther() {
        // Both anchors near the right edge: clamping puts the second onto the first.
        assertNull(StatsMath.placeLabels(listOf(AxisLabel(190f, 30f), AxisLabel(199f, 30f)), 0f, 200f, 8f))
    }

    @Test
    fun chooseLabelsTakesTheFinestCandidateThatFits() {
        // Ticks every 20 px with 30 px labels overlap; every 50 px they fit with a 20 px gap.
        val dense = (1..9).map { it * 20f }
        val sparse = listOf(20f, 70f, 120f, 170f)
        val chosen = StatsMath.chooseLabels(listOf(dense, sparse), 2, 0f, 200f, 8f, { it }, { 30f })
        assertNotNull(chosen)
        assertEquals(sparse, chosen!!.items)
        assertEquals(listOf(5f, 55f, 105f, 155f), chosen.lefts)
    }

    @Test
    fun chooseLabelsSkipsCandidatesWithTooFewItems() {
        val single = listOf(100f)
        val pair = listOf(20f, 180f)
        val chosen = StatsMath.chooseLabels(listOf(emptyList(), single, pair), 2, 0f, 200f, 8f, { it }, { 30f })
        assertEquals(pair, chosen!!.items)
    }

    @Test
    fun chooseLabelsMeasuresOnlyCandidatesThatCouldFit() {
        val measured = ArrayList<Float>()
        // 101 items 8 px apart cannot fit in 200 px whatever their width.
        val crowded = (0..100).map { it * 2f }
        val pair = listOf(20f, 180f)
        StatsMath.chooseLabels(listOf(crowded, pair), 2, 0f, 200f, 8f, { it }, { measured.add(it); 30f })
        assertEquals(pair, measured)
    }

    @Test
    fun chooseLabelsReturnsNullWhenNothingFits() {
        val pair = listOf(100f, 101f)
        assertNull(StatsMath.chooseLabels(listOf(pair), 2, 0f, 200f, 8f, { it }, { 30f }))
        val one = StatsMath.chooseLabels(listOf(pair.take(1)), 1, 0f, 200f, 8f, { it }, { 30f })
        assertEquals(listOf(85f), one!!.lefts)
    }
}
