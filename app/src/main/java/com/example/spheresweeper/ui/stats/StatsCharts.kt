package com.example.spheresweeper.ui.stats

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.RoundRect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.TextMeasurer
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.example.spheresweeper.logic.DateStep
import com.example.spheresweeper.logic.DateUnit
import com.example.spheresweeper.logic.PlacedLabels
import com.example.spheresweeper.logic.SharePoint
import com.example.spheresweeper.logic.SpreadPair
import com.example.spheresweeper.logic.SpreadStrip
import com.example.spheresweeper.logic.StatsAnalysis
import com.example.spheresweeper.logic.StatsMath
import com.example.spheresweeper.logic.WinTimeChart
import com.example.spheresweeper.logic.ZombieProgress
import com.example.spheresweeper.ui.formatDuration
import com.example.spheresweeper.ui.theme.themeColors
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Locale
import kotlin.math.ln
import kotlin.math.max
import kotlin.math.min
import android.text.format.DateFormat as AndroidDateFormat

// Every chart is drawn on a Canvas: lines, paths, circles and rounded rectangles. Widths scale with
// the card, heights are fixed. Each chart carries a content description with its key numbers, which
// are also shown as text elsewhere on the screen (tables, end labels).

// ---------------------------------------------------------------- date axis

/** A tick of the date axis at chart position [x] (epoch milliseconds). */
internal class AxisTick(val x: Long, val label: String)

/** Most ticks a candidate tick set may have; no chart is wide enough for more labels. */
private const val MAX_DATE_TICKS = 40

/** Date formats of the axis labels in one locale. */
private class AxisFormats(locale: Locale) {
    val day = SimpleDateFormat(AndroidDateFormat.getBestDateTimePattern(locale, "dMMM"), locale)
    val dayYear = SimpleDateFormat(AndroidDateFormat.getBestDateTimePattern(locale, "dMMMy"), locale)

    // "LLL": the stand-alone short month name, as a label on its own.
    val month = SimpleDateFormat("LLL", locale)
    val monthYear = SimpleDateFormat(AndroidDateFormat.getBestDateTimePattern(locale, "MMMy"), locale)
    val year = SimpleDateFormat("y", locale)
}

/** Ticks of [step] over [x0]..[x1] in the local time zone; the year shows on the first tick and wherever it changes. */
private fun stepTicks(x0: Long, x1: Long, step: DateStep, locale: Locale, formats: AxisFormats): List<AxisTick> {
    val cal = Calendar.getInstance(locale)
    cal.timeInMillis = x0
    cal.set(Calendar.HOUR_OF_DAY, 0)
    cal.set(Calendar.MINUTE, 0)
    cal.set(Calendar.SECOND, 0)
    cal.set(Calendar.MILLISECOND, 0)
    val field = when (step.unit) {
        DateUnit.DAY -> Calendar.DAY_OF_MONTH
        DateUnit.MONTH -> Calendar.MONTH
        DateUnit.YEAR -> Calendar.YEAR
    }
    when (step.unit) {
        DateUnit.DAY -> if (cal.timeInMillis < x0) cal.add(Calendar.DAY_OF_MONTH, 1)
        DateUnit.MONTH -> {
            cal.set(Calendar.DAY_OF_MONTH, 1)
            while (cal.timeInMillis < x0 || cal.get(Calendar.MONTH) % step.count != 0) cal.add(Calendar.MONTH, 1)
        }
        DateUnit.YEAR -> {
            cal.set(Calendar.DAY_OF_YEAR, 1)
            while (cal.timeInMillis < x0 || cal.get(Calendar.YEAR) % step.count != 0) cal.add(Calendar.YEAR, 1)
        }
    }
    val out = ArrayList<AxisTick>()
    var lastYear: Int? = null
    while (cal.timeInMillis <= x1 && out.size <= MAX_DATE_TICKS) {
        val year = cal.get(Calendar.YEAR)
        val withYear = year != lastYear
        val format = when (step.unit) {
            DateUnit.DAY -> if (withYear) formats.dayYear else formats.day
            DateUnit.MONTH -> if (withYear) formats.monthYear else formats.month
            DateUnit.YEAR -> formats.year
        }
        out.add(AxisTick(cal.timeInMillis, format.format(cal.time)))
        lastYear = year
        cal.add(field, step.count)
    }
    return out
}

/** Ticks at [x0] and [x1] with day, month and year (the year on the end only when it differs); one tick within a day. */
private fun edgeTicks(x0: Long, x1: Long, locale: Locale, formats: AxisFormats): List<AxisTick> {
    val first = Calendar.getInstance(locale).apply { timeInMillis = x0 }
    val last = Calendar.getInstance(locale).apply { timeInMillis = x1 }
    val start = AxisTick(x0, formats.dayYear.format(first.time))
    val sameYear = first.get(Calendar.YEAR) == last.get(Calendar.YEAR)
    if (sameYear && first.get(Calendar.DAY_OF_YEAR) == last.get(Calendar.DAY_OF_YEAR)) return listOf(start)
    return listOf(start, AxisTick(x1, (if (sameYear) formats.day else formats.dayYear).format(last.time)))
}

/**
 * The date axis over [x0]..[x1]: tick sets for the steps of [StatsMath.dateSteps], finest first, then
 * the start and end ticks as the last resort. [layout] picks the finest set whose labels fit without
 * overlapping and keeps the result for the last plot geometry, since a chart is redrawn at one size.
 */
internal class DateAxis(private val x0: Long, private val x1: Long, private val locale: Locale) {
    // Built on the first layout, so charts without an axis never format dates.
    private val candidates: List<List<AxisTick>> by lazy {
        val formats = AxisFormats(locale)
        val steps = StatsMath.dateSteps(x1 - x0, MAX_DATE_TICKS)
        steps.map { stepTicks(x0, x1, it, locale, formats) }.filter { it.size >= 2 } +
            listOf(edgeTicks(x0, x1, locale, formats))
    }
    private val widths = HashMap<String, Float>()
    private var lastKey: List<Float>? = null
    private var lastResult: PlacedLabels<AxisTick>? = null

    /**
     * Ticks to draw and the left edge of each label, for labels within [minX]..[maxX] at least [gap]
     * apart; [sx] maps a time to x and [measure] gives the width of a label. At least two ticks when
     * they fit, else the start tick alone.
     */
    fun layout(minX: Float, maxX: Float, gap: Float, sx: (Long) -> Float, measure: (String) -> Float): PlacedLabels<AxisTick>? {
        val key = listOf(minX, maxX, gap, sx(x0), sx(x1))
        if (key == lastKey) return lastResult
        val width: (AxisTick) -> Float = { tick -> widths.getOrPut(tick.label) { measure(tick.label) } }
        val anchor: (AxisTick) -> Float = { tick -> sx(tick.x) }
        val result = StatsMath.chooseLabels(candidates, 2, minX, maxX, gap, anchor, width)
            ?: StatsMath.chooseLabels(listOf(candidates.last().take(1)), 1, minX, maxX, gap, anchor, width)
        lastKey = key
        lastResult = result
        return result
    }
}

@Composable
private fun rememberDateAxis(x0: Long, x1: Long, ink: ChartInk): DateAxis {
    val locale = currentLocale()
    // The label widths the axis keeps depend on the text style, so a new ink starts a new axis.
    return remember(x0, x1, locale, ink) { DateAxis(x0, x1, locale) }
}

/** Colours and text styles every chart draws with, read once per composition. */
private class ChartInk(
    val palette: ChartPalette,
    val surface: Color,
    val text1: Color,
    val text2: Color,
    val text3: Color,
    val label: TextStyle,
    val name: TextStyle,
    val measurer: TextMeasurer,
)

@Composable
private fun rememberChartInk(): ChartInk {
    val colors = themeColors
    val palette = chartPalette
    val surface = chartSurface
    val label = StatsType.chartLabel
    val name = StatsType.body13
    val measurer = rememberTextMeasurer()
    return remember(colors, palette, surface, label, name, measurer) {
        ChartInk(palette, surface, colors.textPrimary, colors.textSecondary, colors.textMuted, label, name, measurer)
    }
}

/**
 * Draws [text] in [color]: horizontally at [x] with [align] (0 left edge, 0.5 centre, 1 right edge),
 * vertically centred on [centerY]. [maxWidth] (px) cuts a long text with an ellipsis.
 */
private fun DrawScope.label(
    ink: ChartInk,
    text: String,
    color: Color,
    x: Float,
    centerY: Float,
    align: Float = 0f,
    style: TextStyle = ink.label,
    maxWidth: Int? = null,
) {
    val layout = ink.measurer.measure(
        text = AnnotatedString(text),
        style = style.copy(color = color),
        overflow = TextOverflow.Ellipsis,
        softWrap = false,
        maxLines = 1,
        constraints = if (maxWidth != null) Constraints(maxWidth = maxWidth.coerceAtLeast(0)) else Constraints(),
    )
    drawText(layout, topLeft = Offset(x - layout.size.width * align, centerY - layout.size.height / 2f))
}

/**
 * Hairline baseline at [y] from [left] to [right], 4 dp ticks and their labels under it. Labels stay
 * between [left] and the right edge of the canvas, at least 10 dp apart.
 */
private fun DrawScope.dateAxis(ink: ChartInk, axis: DateAxis, sx: (Long) -> Float, y: Float, left: Float, right: Float) {
    val hair = 1.dp.toPx()
    drawLine(ink.palette.axis, Offset(left, y), Offset(right, y), strokeWidth = hair)
    val placed = axis.layout(left, size.width, 10.dp.toPx(), sx) { text ->
        ink.measurer.measure(AnnotatedString(text), style = ink.label, softWrap = false, maxLines = 1).size.width.toFloat()
    } ?: return
    placed.items.forEachIndexed { i, tick ->
        val x = sx(tick.x)
        drawLine(ink.palette.axis, Offset(x, y), Offset(x, y + 4.dp.toPx()), strokeWidth = hair)
        label(ink, tick.label, ink.text3, placed.lefts[i], y + 11.dp.toPx())
    }
}

/** A dot of radius [r] in [color] with a 2 dp ring of the card's panel colour around it. */
private fun DrawScope.endDot(ink: ChartInk, center: Offset, color: Color, r: Dp = 4.dp) {
    drawCircle(ink.surface, radius = r.toPx() + 1.dp.toPx(), center = center)
    drawCircle(color, radius = r.toPx() - 1.dp.toPx(), center = center)
}

/** Moves two end labels (upper and lower) at least 13 dp apart and inside [top]..[bottom]. */
private fun DrawScope.spreadLabels(upper: Float?, lower: Float?, top: Float, bottom: Float): Pair<Float?, Float?> {
    if (upper == null || lower == null) return upper to lower
    val gap = 13.dp.toPx()
    var u = upper
    var l = lower
    if (l - u < gap) {
        val mid = (u + l) / 2f
        u = mid - gap / 2f
        l = mid + gap / 2f
    }
    val margin = 4.dp.toPx()
    if (u < top + margin) {
        l += top + margin - u
        u = top + margin
    }
    if (l > bottom) {
        u -= l - bottom
        l = bottom
    }
    return u to l
}

private fun linePath(points: List<Offset>): Path = Path().apply {
    points.forEachIndexed { i, p -> if (i == 0) moveTo(p.x, p.y) else lineTo(p.x, p.y) }
}

// ---------------------------------------------------------------- win time

/**
 * Win times of [chart]: every timed win as a dot, the rolling median as a line with an end dot, and the
 * step line of successive records, which starts at the left edge when the record predates the history
 * and runs to the right edge. End labels on the right: the latest median (upper) and the record
 * (lower). The y scale runs from 0 to the slowest win × 1.04. [big] adds y gridlines with m:ss ticks
 * and larger dots; [axis] adds the date axis. x runs over [x0]..[x1], shared by the charts of a screen.
 */
@Composable
internal fun WinTimeChartView(
    chart: WinTimeChart,
    x0: Long,
    x1: Long,
    height: Dp,
    big: Boolean,
    axis: Boolean,
    description: String,
) {
    val ink = rememberChartInk()
    val dates = rememberDateAxis(x0, x1, ink)
    Canvas(
        Modifier
            .fillMaxWidth()
            .height(height)
            .semantics { contentDescription = description },
    ) {
        val palette = ink.palette
        val left = (if (big) 34 else 2).dp.toPx()
        val right = size.width - 42.dp.toPx()
        val top = 6.dp.toPx()
        val bottom = size.height - (if (axis) 20 else 4).dp.toPx()
        val span = max(1L, x1 - x0).toDouble()
        val sx: (Long) -> Float = { t -> left + (right - left) * ((t - x0) / span).toFloat() }
        val vmax = max(1.0, chart.maxMillis * 1.04)
        val sy: (Double) -> Float = { v -> bottom - (bottom - top) * (v / vmax).toFloat() }
        val hair = 1.dp.toPx()

        if (big) {
            val step = StatsMath.niceTimeStep(vmax)
            var v = 0L
            while (v <= vmax) {
                val y = sy(v.toDouble())
                drawLine(palette.grid, Offset(left, y), Offset(right, y), strokeWidth = hair)
                label(ink, axisDuration(v), ink.text3, left - 5.dp.toPx(), y, align = 1f)
                v += step
            }
        } else {
            drawLine(palette.grid, Offset(left, bottom), Offset(right, bottom), strokeWidth = hair)
        }

        val dot = (if (big) 3f else 2.25f).dp.toPx()
        for (p in chart.wins) drawCircle(palette.context, radius = dot, center = Offset(sx(p.x), sy(p.millis.toDouble())))

        // Successive records: hold each value until the next record, then to the right edge.
        val records = ArrayList<Offset>()
        val start = chart.records.startMillis
        if (chart.records.predatesHistory && start != null) records.add(Offset(left, sy(start.toDouble())))
        for (p in chart.records.steps) records.add(Offset(sx(p.x), sy(p.millis.toDouble())))
        if (records.isNotEmpty()) {
            val path = Path().apply {
                moveTo(records[0].x, records[0].y)
                for (i in 1 until records.size) {
                    lineTo(records[i].x, records[i - 1].y)
                    lineTo(records[i].x, records[i].y)
                }
                lineTo(right, records.last().y)
            }
            drawPath(path, palette.record, style = Stroke(width = 2.dp.toPx(), join = StrokeJoin.Round))
        }

        val median = chart.median.map { Offset(sx(it.x), sy(it.millis.toDouble())) }
        if (median.size > 1) {
            drawPath(
                linePath(median),
                palette.accent,
                style = Stroke(width = 2.dp.toPx(), join = StrokeJoin.Round, cap = StrokeCap.Round),
            )
        }
        if (median.isNotEmpty()) endDot(ink, median.last(), palette.accent)

        val latest = chart.latestMedianMillis
        val record = chart.records.currentMillis
        val (yMedian, yRecord) = spreadLabels(latest?.let { sy(it.toDouble()) }, record?.let { sy(it.toDouble()) }, top, bottom)
        val labelX = right + 6.dp.toPx()
        if (latest != null && yMedian != null) label(ink, formatDuration(latest), ink.text1, labelX, yMedian)
        if (record != null && yRecord != null) label(ink, formatDuration(record), ink.text2, labelX, yRecord)

        if (axis) dateAxis(ink, dates, sx, bottom, left, right)
    }
}

// ---------------------------------------------------------------- shares

/**
 * A rolling share line on a fixed 0..100 % scale with gridlines at 0, 50 and 100 %, an end dot and the
 * latest value on the right. x runs over [x0]..[x1]; [axis] adds the date axis.
 */
@Composable
internal fun ShareChartView(
    points: List<SharePoint>,
    x0: Long,
    x1: Long,
    height: Dp,
    axis: Boolean,
    description: String,
) {
    val ink = rememberChartInk()
    val dates = rememberDateAxis(x0, x1, ink)
    Canvas(
        Modifier
            .fillMaxWidth()
            .height(height)
            .semantics { contentDescription = description },
    ) {
        val palette = ink.palette
        val left = 34.dp.toPx()
        val right = size.width - 40.dp.toPx()
        val top = 6.dp.toPx()
        val bottom = size.height - (if (axis) 20 else 4).dp.toPx()
        val span = max(1L, x1 - x0).toDouble()
        val sx: (Long) -> Float = { t -> left + (right - left) * ((t - x0) / span).toFloat() }
        val sy: (Double) -> Float = { v -> bottom - (bottom - top) * v.toFloat() }
        val hair = 1.dp.toPx()
        for (v in listOf(0, 50, 100)) {
            val y = sy(v / 100.0)
            drawLine(palette.grid, Offset(left, y), Offset(right, y), strokeWidth = hair)
            label(ink, "$v%", ink.text3, left - 5.dp.toPx(), y, align = 1f)
        }
        if (points.isNotEmpty()) {
            val line = points.map { Offset(sx(it.x), sy(it.share)) }
            if (line.size > 1) {
                drawPath(
                    linePath(line),
                    palette.accent,
                    style = Stroke(width = 2.dp.toPx(), join = StrokeJoin.Round, cap = StrokeCap.Round),
                )
            }
            endDot(ink, line.last(), palette.accent)
            label(ink, percentText(points.last().share), ink.text1, right + 6.dp.toPx(), line.last().y)
        }
        if (axis) dateAxis(ink, dates, sx, bottom, left, right)
    }
}

/** A 64×24 dp sparkline of a rolling share, y fixed to 0..100 % so the rows compare; decorative. */
@Composable
internal fun Sparkline(points: List<SharePoint>, modifier: Modifier = Modifier) {
    val accent = chartPalette.accent
    Canvas(modifier.size(width = 64.dp, height = 24.dp)) {
        if (points.isEmpty()) return@Canvas
        val x0 = points.first().x
        val span = max(1L, points.last().x - x0).toDouble()
        val w = size.width
        val h = size.height
        val pad = 2.dp.toPx()
        val line = points.map { p ->
            Offset(
                pad + (w - 3 * pad) * ((p.x - x0) / span).toFloat(),
                h - pad - (h - 2 * pad) * p.share.toFloat(),
            )
        }
        if (line.size > 1) {
            drawPath(linePath(line), accent, style = Stroke(width = 1.5.dp.toPx(), join = StrokeJoin.Round))
        }
        drawCircle(accent, radius = 2.5.dp.toPx(), center = line.last())
    }
}

// ---------------------------------------------------------------- spread

/**
 * One row per size of [strip] (names in [names], same order): the last wins as translucent dots on a
 * shared log scale, with a median tick. Tick labels come from [StatsAnalysis.SPREAD_TICKS_MILLIS], at
 * least 36 dp apart.
 */
@Composable
internal fun SpreadStripView(strip: SpreadStrip, names: List<String>, description: String) {
    val ink = rememberChartInk()
    val rowH = 24.dp
    val topPad = 4.dp
    Canvas(
        Modifier
            .fillMaxWidth()
            .height(topPad + rowH * strip.rows.size + 22.dp)
            .semantics { contentDescription = description },
    ) {
        val palette = ink.palette
        val left = 96.dp.toPx()
        val right = size.width - 6.dp.toPx()
        val top = topPad.toPx()
        val row = rowH.toPx()
        val lo = max(1.0, strip.domainMin)
        val hi = max(lo * 1.01, strip.domainMax)
        val lnLo = ln(lo)
        val lnSpan = ln(hi) - lnLo
        val sx: (Double) -> Float = { v -> left + (right - left) * ((ln(max(v, lo)) - lnLo) / lnSpan).toFloat() }
        val hair = 1.dp.toPx()
        var lastX = Float.NEGATIVE_INFINITY
        for (tick in StatsAnalysis.SPREAD_TICKS_MILLIS) {
            if (tick < lo || tick > hi) continue
            val x = sx(tick.toDouble())
            if (x - lastX < 36.dp.toPx()) continue
            lastX = x
            drawLine(palette.grid, Offset(x, top), Offset(x, size.height - 20.dp.toPx()), strokeWidth = hair)
            label(ink, axisDuration(tick), ink.text3, x, size.height - 10.dp.toPx(), align = 0.5f)
        }
        val dot = 3.5.dp.toPx()
        strip.rows.forEachIndexed { i, r ->
            val cy = top + i * row + row / 2f
            label(ink, names.getOrElse(i) { "" }, ink.text1, 0f, cy, style = ink.name, maxWidth = (left - 4.dp.toPx()).toInt())
            for (m in r.millis) drawCircle(palette.accent, radius = dot, center = Offset(sx(m.toDouble()), cy), alpha = 0.35f)
            val mx = sx(r.medianMillis.toDouble())
            drawLine(ink.text1, Offset(mx, cy - 8.dp.toPx()), Offset(mx, cy + 8.dp.toPx()), strokeWidth = 2.dp.toPx())
        }
    }
}

/**
 * Older vs recent wins of one size on a linear scale from 0: the middle half as a band, every time as
 * a dot (older in the context colour, recent in the accent) and the median as a tick. [olderLabel] and
 * [recentLabel] name the two rows.
 */
@Composable
internal fun SpreadPairView(pair: SpreadPair, olderLabel: String, recentLabel: String, description: String) {
    val ink = rememberChartInk()
    Canvas(
        Modifier
            .fillMaxWidth()
            .height(86.dp)
            .semantics { contentDescription = description },
    ) {
        val palette = ink.palette
        val left = 88.dp.toPx()
        val right = size.width - 8.dp.toPx()
        val top = 4.dp.toPx()
        val row = 30.dp.toPx()
        val hi = max(1.0, pair.maxMillis * 1.05)
        val sx: (Double) -> Float = { v -> left + (right - left) * (v / hi).toFloat() }
        val hair = 1.dp.toPx()
        val step = StatsMath.niceTimeStep(hi)
        var v = 0L
        while (v <= hi) {
            val x = sx(v.toDouble())
            drawLine(palette.grid, Offset(x, top), Offset(x, size.height - 20.dp.toPx()), strokeWidth = hair)
            label(ink, axisDuration(v), ink.text3, x, size.height - 10.dp.toPx(), align = 0.5f)
            v += step
        }
        val bands = listOf(pair.older to olderLabel, pair.recent to recentLabel)
        bands.forEachIndexed { i, (band, name) ->
            val cy = top + i * row + row / 2f
            label(ink, name, ink.text1, 0f, cy, style = ink.name, maxWidth = (left - 4.dp.toPx()).toInt())
            val q1 = sx(band.lowerQuartile)
            val q3 = sx(band.upperQuartile)
            drawRoundRect(
                color = palette.accent,
                topLeft = Offset(q1, cy - 9.dp.toPx()),
                size = Size(max(2.dp.toPx(), q3 - q1), 18.dp.toPx()),
                cornerRadius = CornerRadius(4.dp.toPx(), 4.dp.toPx()),
                alpha = 0.12f,
            )
            val color = if (i == 0) palette.context else palette.accent
            // Older dots stay opaque so the context colour keeps its contrast with the panel.
            val alpha = if (i == 0) 1f else 0.55f
            for (m in band.millis) drawCircle(color, radius = 3.5.dp.toPx(), center = Offset(sx(m.toDouble()), cy), alpha = alpha)
            val mx = sx(band.medianMillis.toDouble())
            drawLine(ink.text1, Offset(mx, cy - 10.dp.toPx()), Offset(mx, cy + 10.dp.toPx()), strokeWidth = 2.dp.toPx())
        }
    }
}

// ---------------------------------------------------------------- losses

/**
 * Loss timing columns, one group per bin ([binLabels] under them): the [older] share (context colour,
 * left) next to the [recent] one (accent), or [recent] alone when [older] is null. The percent of the
 * recent column stands above it. 18 dp bars with a 4 dp rounded top on a square base.
 */
@Composable
internal fun LossChartView(older: List<Double>?, recent: List<Double>, binLabels: List<String>, description: String) {
    val ink = rememberChartInk()
    Canvas(
        Modifier
            .fillMaxWidth()
            .height(112.dp)
            .semantics { contentDescription = description },
    ) {
        val palette = ink.palette
        val top = 18.dp.toPx()
        val bottom = 96.dp.toPx()
        val n = recent.size
        if (n == 0) return@Canvas
        val gw = size.width / n
        val bw = 18.dp.toPx()
        val gap = 1.dp.toPx()
        val vmax = max(0.01, max(recent.max(), older?.maxOrNull() ?: 0.0))
        val sy: (Double) -> Float = { v -> bottom - (bottom - top) * (v / vmax).toFloat() }
        drawLine(palette.axis, Offset(0f, bottom), Offset(size.width, bottom), strokeWidth = 1.dp.toPx())
        for (i in 0 until n) {
            val cx = gw * i + gw / 2f
            val recentX = if (older != null) cx + gap else cx - bw / 2f
            if (older != null) column(cx - bw - gap, bw, sy(older[i]), bottom, palette.context)
            column(recentX, bw, sy(recent[i]), bottom, palette.accent)
            label(ink, percentText(recent[i]), ink.text1, recentX + bw / 2f, sy(recent[i]) - 9.dp.toPx(), align = 0.5f)
            label(ink, binLabels.getOrElse(i) { "" }, ink.text2, cx, bottom + 12.dp.toPx(), align = 0.5f)
        }
    }
}

/** A column from [bottom] up to [y], [width] wide at [x], with 4 dp rounded top corners. */
private fun DrawScope.column(x: Float, width: Float, y: Float, bottom: Float, color: Color) {
    val h = bottom - y
    if (h <= 0f) return
    val r = min(4.dp.toPx(), h)
    val corner = CornerRadius(r, r)
    val path = Path().apply {
        addRoundRect(
            RoundRect(
                rect = Rect(x, y, x + width, bottom),
                topLeft = corner,
                topRight = corner,
                bottomRight = CornerRadius.Zero,
                bottomLeft = CornerRadius.Zero,
            ),
        )
    }
    drawPath(path, color)
}

// ---------------------------------------------------------------- zombie

/**
 * The zombie level meter: [ZombieProgress.MAX_LEVEL] cells, filled up to [level] (the next game's
 * level); the cell of [best], the best survived level, has a record-colour outline. Drawn to the width
 * of [modifier] with the cell proportions 6.6 × 8 and a gap of 2 (of 86 units across).
 */
@Composable
internal fun ZombieMeter(level: Int, best: Int, modifier: Modifier = Modifier) {
    val palette = chartPalette
    Canvas(modifier) {
        val unit = size.width / 86f
        val cy = size.height / 2f
        for (i in 0 until ZombieProgress.MAX_LEVEL) {
            val x = i * 8.6f * unit
            drawRoundRect(
                color = if (i < level) palette.accent else palette.track,
                topLeft = Offset(x, cy - 4f * unit),
                size = Size(6.6f * unit, 8f * unit),
                cornerRadius = CornerRadius(2f * unit, 2f * unit),
            )
            if (i == best - 1) {
                drawRoundRect(
                    color = palette.record,
                    topLeft = Offset(x - 0.5f * unit, cy - 4.5f * unit),
                    size = Size(7.6f * unit, 9f * unit),
                    cornerRadius = CornerRadius(2.5f * unit, 2.5f * unit),
                    style = Stroke(width = 1.5f * unit),
                )
            }
        }
    }
}
