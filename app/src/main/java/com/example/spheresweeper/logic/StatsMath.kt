package com.example.spheresweeper.logic

/**
 * A point of a time chart: [x] is the chart position of a game (its [GameRecord.finishedAt], clamped to
 * the running maximum of the history, see [StatsAnalysis.chartX]) and [millis] a time in milliseconds.
 */
data class TimePoint(val x: Long, val millis: Long)

/** A point of a share chart: [x] as in [TimePoint], [share] in 0..1. */
data class SharePoint(val x: Long, val share: Double)

/**
 * The statistics behind the charts of the statistics screen, free of any UI: medians, quantiles,
 * rolling windows and the step line of successive records. Every function takes its items in the
 * order of [GameStats.history] (insertion order) and never sorts them by time.
 */
object StatsMath {

    /**
     * Middle value of [values] once sorted; for an even count the mean of the two middle values,
     * rounded down. Null for an empty list.
     */
    fun median(values: List<Long>): Long? {
        if (values.isEmpty()) return null
        val sorted = values.sorted()
        val mid = sorted.size / 2
        return if (sorted.size % 2 == 1) sorted[mid] else Math.floorDiv(sorted[mid - 1] + sorted[mid], 2L)
    }

    /**
     * Quantile [q] (0..1) of [values] with linear interpolation between the closest ranks (R type 7):
     * position (n − 1)·q, between the values at its floor and its ceiling. Null for an empty list.
     */
    fun quantile(values: List<Long>, q: Double): Double? {
        if (values.isEmpty()) return null
        val sorted = values.sorted()
        val pos = (sorted.size - 1) * q.coerceIn(0.0, 1.0)
        val lo = kotlin.math.floor(pos).toInt()
        val hi = kotlin.math.ceil(pos).toInt()
        return sorted[lo] + (sorted[hi] - sorted[lo]) * (pos - lo)
    }

    /**
     * Rolling median of [millis] over windows of [window] items: one point per item from the
     * [window]-th on, at that item's [x], with the median of it and the [window] − 1 items before it.
     */
    fun <T> rollingMedian(items: List<T>, window: Int, x: (T) -> Long, millis: (T) -> Long): List<TimePoint> {
        require(window > 0) { "window $window must be positive" }
        if (items.size < window) return emptyList()
        val times = items.map(millis)
        return (window - 1 until items.size).map { i ->
            TimePoint(x(items[i]), median(times.subList(i - window + 1, i + 1))!!)
        }
    }

    /**
     * Rolling share of the items that pass [test] among the last [window] items: one point per item
     * from the [window]-th on, at that item's [x].
     */
    fun <T> rollingShare(items: List<T>, window: Int, x: (T) -> Long, test: (T) -> Boolean): List<SharePoint> {
        require(window > 0) { "window $window must be positive" }
        val out = ArrayList<SharePoint>(maxOf(0, items.size - window + 1))
        val passed = items.map(test)
        var count = 0
        for (i in items.indices) {
            if (passed[i]) count++
            if (i >= window && passed[i - window]) count--
            if (i >= window - 1) out.add(SharePoint(x(items[i]), count.toDouble() / window))
        }
        return out
    }

    /**
     * Successive records among timed wins ([items] with [millis]): a step at every item faster than all
     * before it. When [allTimeBest] (the totals' best time) is lower than every item, the record was set
     * before the items start: the line then starts from it ([RecordLine.predatesHistory]) and only items
     * faster than it add steps.
     */
    fun <T> recordLine(items: List<T>, allTimeBest: Long?, x: (T) -> Long, millis: (T) -> Long): RecordLine {
        val fastest = items.minOfOrNull(millis)
        val before = allTimeBest != null && fastest != null && allTimeBest < fastest
        var best = if (before) allTimeBest!! else Long.MAX_VALUE
        val steps = ArrayList<TimePoint>()
        for (item in items) {
            val t = millis(item)
            if (t < best) {
                best = t
                steps.add(TimePoint(x(item), t))
            }
        }
        return RecordLine(steps, before, if (before) allTimeBest else null)
    }

    /**
     * Median of the last [n] of [millis] (oldest first), or null with fewer than [min] values in all.
     * The table cells use [StatsAnalysis.MIN_TABLE_MEDIAN] as [min], the mode headline
     * [StatsAnalysis.MIN_TYPICAL].
     */
    fun recentMedian(millis: List<Long>, n: Int = StatsAnalysis.MEDIAN_WINDOW, min: Int = StatsAnalysis.MIN_TABLE_MEDIAN): Long? =
        if (millis.size < min) null else median(millis.takeLast(n))

    /**
     * Shares of [ratios] per bin of [StatsAnalysis.LOSS_BIN_EDGES]: bin i holds edges[i] <= r < edges[i + 1],
     * the last bin everything from the last edge on. All zero for an empty list.
     */
    fun lossBinShares(ratios: List<Double>): List<Double> {
        val edges = StatsAnalysis.LOSS_BIN_EDGES
        val counts = IntArray(edges.size)
        for (r in ratios) {
            if (r.isNaN() || r < edges[0]) continue
            val bin = edges.indexOfLast { r >= it }
            counts[bin]++
        }
        return counts.map { if (ratios.isEmpty()) 0.0 else it.toDouble() / ratios.size }
    }

    /**
     * Step between the y ticks of a time axis up to [maxMillis]: the first of 5 s, 10 s, 15 s, 30 s,
     * 1, 2, 5, 10, 15, 30 min and 1 h that gives at most 3.2 steps, else 2 h.
     */
    fun niceTimeStep(maxMillis: Double): Long {
        for (s in NICE_STEPS_SECONDS) {
            val step = s * 1000L
            if (maxMillis / step <= 3.2) return step
        }
        return 7_200_000L
    }

    private val NICE_STEPS_SECONDS = longArrayOf(5, 10, 15, 30, 60, 120, 300, 600, 900, 1800, 3600)

    /**
     * Steps of a date axis from the finest to the coarsest: days, weeks, months, quarters, half
     * years and years. Month and year steps fall on calendar boundaries that are multiples of
     * [DateStep.count] (quarters start in January, April, July and October).
     */
    val DATE_STEPS: List<DateStep> = listOf(
        DateStep(DateUnit.DAY, 1),
        DateStep(DateUnit.DAY, 2),
        DateStep(DateUnit.DAY, 7),
        DateStep(DateUnit.DAY, 14),
        DateStep(DateUnit.MONTH, 1),
        DateStep(DateUnit.MONTH, 2),
        DateStep(DateUnit.MONTH, 3),
        DateStep(DateUnit.MONTH, 6),
        DateStep(DateUnit.YEAR, 1),
        DateStep(DateUnit.YEAR, 2),
        DateStep(DateUnit.YEAR, 5),
        DateStep(DateUnit.YEAR, 10),
    )

    /**
     * The [DATE_STEPS] worth laying out over [spanMillis]: those that give at most [maxTicks] ticks by
     * their approximate length ([DateStep.approxMillis]), finest first. Steps too coarse for two ticks
     * stay in the list; the caller drops tick sets that come out too short.
     */
    fun dateSteps(spanMillis: Long, maxTicks: Int): List<DateStep> {
        val span = spanMillis.coerceAtLeast(0L).toDouble()
        return DATE_STEPS.filter { span / it.approxMillis <= maxTicks }
    }

    /**
     * Left edges of [labels], each centred on its anchor and then moved inward to lie within
     * [minX]..[maxX]. Null when a label is wider than that room or two neighbours (in the given order,
     * anchors ascending) end up closer than [gap].
     */
    fun placeLabels(labels: List<AxisLabel>, minX: Float, maxX: Float, gap: Float): List<Float>? {
        val lefts = ArrayList<Float>(labels.size)
        var previousRight = Float.NEGATIVE_INFINITY
        for (label in labels) {
            if (label.width > maxX - minX) return null
            val left = (label.center - label.width / 2f).coerceIn(minX, maxX - label.width)
            if (left - previousRight < gap) return null
            lefts.add(left)
            previousRight = left + label.width
        }
        return lefts
    }

    /**
     * The first of [candidates] (finest first) with at least [minCount] items whose labels
     * [placeLabels] can lay out, with their left edges; null when none fits. [anchor] gives the
     * position of an item and [width] the width of its label; [width] is only called for candidates
     * whose count could fit at all, so a caller can measure text lazily.
     */
    fun <T> chooseLabels(
        candidates: List<List<T>>,
        minCount: Int,
        minX: Float,
        maxX: Float,
        gap: Float,
        anchor: (T) -> Float,
        width: (T) -> Float,
    ): PlacedLabels<T>? {
        val room = maxX - minX
        for (items in candidates) {
            if (items.size < minCount || items.isEmpty()) continue
            if ((items.size - 1) * gap > room) continue
            val lefts = placeLabels(items.map { AxisLabel(anchor(it), width(it)) }, minX, maxX, gap) ?: continue
            return PlacedLabels(items, lefts)
        }
        return null
    }
}

/** Calendar unit of a [DateStep]. */
enum class DateUnit { DAY, MONTH, YEAR }

/** A step of a date axis: [count] calendar [unit]s. */
data class DateStep(val unit: DateUnit, val count: Int) {
    /** Approximate length in milliseconds, for estimating tick counts (a month of 30.44 days). */
    val approxMillis: Double
        get() = count * when (unit) {
            DateUnit.DAY -> StatsAnalysis.DAY_MILLIS.toDouble()
            DateUnit.MONTH -> StatsAnalysis.DAY_MILLIS * 30.4375
            DateUnit.YEAR -> StatsAnalysis.DAY_MILLIS * 365.25
        }
}

/** An axis label to place: its anchor [center] and its [width], in the same units. */
data class AxisLabel(val center: Float, val width: Float)

/** The labels [StatsMath.chooseLabels] picked: [items] and the left edge of each label. */
class PlacedLabels<T>(val items: List<T>, val lefts: List<Float>)

/**
 * The step line of successive records ([StatsMath.recordLine]). [steps] are the new records among the
 * history's wins, oldest first. When [predatesHistory], the all-time record [startMillis] was set before
 * the history starts: the line starts at the left edge of the chart at [startMillis]. The line holds
 * each value until the next step and ends at the right edge of the chart.
 */
data class RecordLine(val steps: List<TimePoint>, val predatesHistory: Boolean, val startMillis: Long?) {
    /** The record the line ends at (the end label), or null for a line without any value. */
    val currentMillis: Long? get() = steps.lastOrNull()?.millis ?: startMillis
}
