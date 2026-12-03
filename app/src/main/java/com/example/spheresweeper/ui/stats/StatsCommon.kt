package com.example.spheresweeper.ui.stats

import androidx.annotation.PluralsRes
import androidx.annotation.StringRes
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.ReadOnlyComposable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.example.spheresweeper.R
import com.example.spheresweeper.logic.BoardGroup
import com.example.spheresweeper.logic.Campaign
import com.example.spheresweeper.logic.GameMode
import com.example.spheresweeper.logic.GameRecord
import com.example.spheresweeper.logic.StatsAnalysis
import com.example.spheresweeper.logic.StatsGroup
import com.example.spheresweeper.ui.CARD_PANEL_ALPHA
import com.example.spheresweeper.ui.boardNameRes
import com.example.spheresweeper.ui.branchNameRes
import com.example.spheresweeper.ui.formatDuration
import com.example.spheresweeper.ui.hardnessNameRes
import com.example.spheresweeper.ui.theme.LocalGameTheme
import com.example.spheresweeper.ui.theme.themeColors
import java.text.DateFormat
import java.text.NumberFormat
import java.util.Date
import java.util.Locale
import kotlin.math.abs
import kotlin.math.roundToInt
import kotlin.math.roundToLong

// ---------------------------------------------------------------- type

/**
 * Text styles of the statistics screens, sized from the theme's type scale so that a theme's font and
 * its size factor apply. Styles of numbers use the theme's tabular figures, so columns line up.
 */
internal object StatsType {
    val screenTitle: TextStyle
        @Composable @ReadOnlyComposable get() = MaterialTheme.typography.headlineSmall.resized(22f, 24f)
    val cardTitle: TextStyle
        @Composable @ReadOnlyComposable get() = MaterialTheme.typography.titleMedium.resized(16f, 17f)
    val subHeading: TextStyle
        @Composable @ReadOnlyComposable get() = MaterialTheme.typography.titleMedium.resized(13f, 17f)
    val modeName: TextStyle
        @Composable @ReadOnlyComposable get() = MaterialTheme.typography.titleMedium.resized(15f, 17f)
    val modeRate: TextStyle
        @Composable @ReadOnlyComposable get() = MaterialTheme.typography.titleMedium.tabular()
    val kpiValue: TextStyle
        @Composable @ReadOnlyComposable get() = MaterialTheme.typography.titleMedium.resized(26f, 17f).tabular()
    val lossValue: TextStyle
        @Composable @ReadOnlyComposable get() = MaterialTheme.typography.titleMedium.resized(22f, 17f).tabular()
    val gridValue: TextStyle
        @Composable @ReadOnlyComposable get() = MaterialTheme.typography.titleMedium.resized(18f, 17f).tabular()
    val paceHead: TextStyle
        @Composable @ReadOnlyComposable get() = MaterialTheme.typography.titleMedium.resized(15f, 17f)
    val body13: TextStyle
        @Composable @ReadOnlyComposable get() = MaterialTheme.typography.bodyMedium.resized(13f, 14f)
    val table: TextStyle
        @Composable @ReadOnlyComposable get() = MaterialTheme.typography.bodyMedium.resized(13f, 14f).tabular()
    val tableBold: TextStyle
        @Composable @ReadOnlyComposable get() = MaterialTheme.typography.titleMedium.resized(13f, 17f).tabular()
    val tableHeader: TextStyle
        @Composable @ReadOnlyComposable get() = MaterialTheme.typography.bodySmall.resized(11f, 12f)
    val caption: TextStyle
        @Composable @ReadOnlyComposable get() = MaterialTheme.typography.bodySmall
    val chartLabel: TextStyle
        @Composable @ReadOnlyComposable get() = MaterialTheme.typography.bodySmall.tabular()
}

private fun TextStyle.resized(target: Float, base: Float): TextStyle = copy(fontSize = fontSize * (target / base))

@Composable
@ReadOnlyComposable
private fun TextStyle.tabular(): TextStyle = copy(fontFeatureSettings = LocalGameTheme.current.font.numberFeatures)

// ---------------------------------------------------------------- formatting

/** Shown where a value is missing; the same as the string stats_no_value. */
internal const val NO_VALUE = "–"

/** A share 0..1 as a whole percent, rounded half up. */
internal fun percentOf(share: Double): Int = (share * 100).roundToInt()

/** A share as "73%", or [NO_VALUE] for null. */
internal fun percentText(share: Double?): String = if (share == null) NO_VALUE else "${percentOf(share)}%"

/** A relative change as "+35%", "−27%" (minus sign U+2212) or "±0%". */
internal fun deltaText(change: Double): String {
    val v = (change * 100).roundToInt()
    val sign = when {
        v > 0 -> "+"
        v < 0 -> "−"
        else -> "±"
    }
    return "$sign${abs(v)}%"
}

/** A time for chart axes: whole minutes and seconds, "m:ss", rounded to the second. */
internal fun axisDuration(millis: Long): String {
    val total = (millis / 1000.0).roundToLong().coerceAtLeast(0L)
    val seconds = total % 60L
    return "${total / 60L}:${if (seconds < 10L) "0" else ""}$seconds"
}

/** A time as [formatDuration], or [NO_VALUE] for null. */
internal fun durationText(millis: Long?): String = if (millis == null) NO_VALUE else formatDuration(millis)

/** The locale of the shown resources: the app language when one is chosen, else the system's. */
@Composable
@ReadOnlyComposable
internal fun currentLocale(): Locale = LocalConfiguration.current.locales.get(0)

/** [count] with the locale's digit grouping, as in "1 234". */
@Composable
internal fun countText(count: Long): String {
    val locale = currentLocale()
    val format = remember(locale) { NumberFormat.getIntegerInstance(locale) }
    return format.format(count)
}

/** A plural string of [id] for [count], formatted with [args]. */
@Composable
internal fun quantityString(@PluralsRes id: Int, count: Int, vararg args: Any): String {
    // Read so that a change of the configuration recomposes the text.
    LocalConfiguration.current
    return LocalContext.current.resources.getQuantityString(id, count, *args)
}

// ---------------------------------------------------------------- names

@StringRes
internal fun statsGroupNameRes(group: StatsGroup): Int = when (group) {
    StatsGroup.FREE -> R.string.menu_free_play
    StatsGroup.ESSENCE -> R.string.stats_essence_section
    StatsGroup.CAMPAIGN -> R.string.campaign_title
    StatsGroup.FROZEN -> R.string.stats_frozen_section
    StatsGroup.ZOMBIE -> R.string.zombie_section
}

@StringRes
internal fun boardGroupNameRes(group: BoardGroup): Int = when (group) {
    BoardGroup.FREE -> R.string.menu_free_play
    BoardGroup.ESSENCE -> R.string.stats_essence_section
    BoardGroup.FROZEN -> R.string.stats_frozen_section
}

@StringRes
internal fun tierNameRes(hard: Boolean): Int = if (hard) R.string.frozen_tier_hard else R.string.frozen_tier_normal

/**
 * What a game was played on: a free game by its board size, walls, hardness (above 0) and the
 * "Esencja" mode; a campaign level by its branch and place in it, as in "Walls · 7/20"; a frozen puzzle
 * by its board size and the hard tier.
 */
@Composable
internal fun gameModeLabel(mode: GameMode): String = when (mode) {
    is GameMode.Free -> {
        val sizeName = stringResource(boardNameRes(mode.size))
        val parts = mutableListOf(
            stringResource(if (mode.walls) R.string.stats_with_walls else R.string.stats_without_walls, sizeName),
        )
        if (mode.hardness > 0) parts.add(stringResource(hardnessNameRes(mode.hardness)))
        if (mode.essence) parts.add(stringResource(R.string.stats_essence_section))
        parts.joinToString(" · ")
    }
    is GameMode.Level -> stringResource(
        R.string.campaign_level_label,
        stringResource(branchNameRes(mode.level.branch)),
        mode.level.number,
        Campaign.levels(mode.level.branch).size,
    )
    is GameMode.Frozen -> {
        val parts = mutableListOf(stringResource(R.string.frozen_title), stringResource(boardNameRes(mode.size)))
        if (mode.hard) parts.add(stringResource(R.string.frozen_tier_hard))
        parts.joinToString(" · ")
    }
}

// ---------------------------------------------------------------- cards

/** Where the numbers of a card come from: the all-time totals, or the history of the last [History.games] games. */
internal sealed class StatsSource {
    object AllTime : StatsSource()
    class History(val games: Int) : StatsSource()
}

/** Gap between the cards of a screen. */
internal val CardGap = 12.dp

/** A card of the statistics: [title] (a heading for screen readers) with its [source] on the right, then [content]. */
@Composable
internal fun StatsCard(
    title: String?,
    source: StatsSource? = null,
    content: @Composable ColumnScope.() -> Unit,
) {
    val shape = RoundedCornerShape(18.dp)
    val colors = themeColors
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(shape)
            .background(colors.panel.copy(alpha = CARD_PANEL_ALPHA))
            .border(1.dp, colors.primary.copy(alpha = 0.45f), shape)
            .padding(14.dp),
    ) {
        if (title != null || source != null) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    text = title ?: "",
                    style = StatsType.cardTitle,
                    color = colors.textPrimary,
                    modifier = Modifier
                        .weight(1f)
                        .semantics { heading() },
                )
                if (source != null) {
                    Spacer(Modifier.width(8.dp))
                    SourceTag(source)
                }
            }
            Spacer(Modifier.height(8.dp))
        }
        content()
    }
}

/** A filled dot with "od początku", or a hollow dot with "ostatnie N gier". */
@Composable
internal fun SourceTag(source: StatsSource) {
    val colors = themeColors
    val text = when (source) {
        StatsSource.AllTime -> stringResource(R.string.stats_src_all)
        is StatsSource.History -> if (source.games == 0) {
            stringResource(R.string.stats_src_history_empty)
        } else {
            quantityString(R.plurals.stats_src_history, source.games, countText(source.games.toLong()))
        }
    }
    Row(verticalAlignment = Alignment.CenterVertically) {
        SourceDot(filled = source is StatsSource.AllTime)
        Spacer(Modifier.width(4.dp))
        Text(text = text, style = StatsType.caption, color = colors.textMuted, maxLines = 1)
    }
}

/** The 7 dp source dot: filled for all-time numbers, hollow for numbers from the history. */
@Composable
internal fun SourceDot(filled: Boolean) {
    val muted = themeColors.textMuted
    Box(
        Modifier
            .size(7.dp)
            .then(if (filled) Modifier.background(muted, CircleShape) else Modifier)
            .border(1.5.dp, muted, CircleShape),
    )
}

/** A muted explanation under a card's content. */
@Composable
internal fun Caption(text: String, modifier: Modifier = Modifier) {
    Text(
        text = text,
        style = StatsType.caption,
        color = themeColors.textMuted,
        modifier = modifier
            .fillMaxWidth()
            .padding(top = 6.dp),
    )
}

/** A boxed note in place of a chart that lacks data. */
@Composable
internal fun Note(text: String, modifier: Modifier = Modifier) {
    Text(
        text = text,
        style = StatsType.body13,
        color = themeColors.textSecondary,
        modifier = modifier
            .padding(vertical = 6.dp)
            .fillMaxWidth()
            .clip(RoundedCornerShape(10.dp))
            .background(NoteBackground)
            .padding(horizontal = 10.dp, vertical = 8.dp),
    )
}

private val NoteBackground = Color(0x14808080)

/** A small heading inside a card. */
@Composable
internal fun SubHeading(text: String, top: Dp = 12.dp) {
    Text(
        text = text,
        style = StatsType.subHeading,
        color = themeColors.textSecondary,
        modifier = Modifier
            .fillMaxWidth()
            .padding(top = top, bottom = 4.dp)
            .semantics { heading() },
    )
}

/** A 1 dp hairline across the card. */
@Composable
internal fun Hairline() {
    Box(
        Modifier
            .fillMaxWidth()
            .height(1.dp)
            .background(chartPalette.grid),
    )
}

/** Lays its children out left to right and wraps to a new line when the width runs out. */
@Composable
internal fun WrapRow(
    modifier: Modifier = Modifier,
    horizontalGap: Dp = 6.dp,
    verticalGap: Dp = 6.dp,
    content: @Composable () -> Unit,
) {
    Layout(content = content, modifier = modifier) { measurables, constraints ->
        val hGap = horizontalGap.roundToPx()
        val vGap = verticalGap.roundToPx()
        val loose = constraints.copy(minWidth = 0, minHeight = 0)
        val placeables = measurables.map { it.measure(loose) }
        val maxWidth = if (constraints.hasBoundedWidth) constraints.maxWidth else Int.MAX_VALUE
        val xs = IntArray(placeables.size)
        val ys = IntArray(placeables.size)
        var x = 0
        var y = 0
        var lineHeight = 0
        var widest = 0
        placeables.forEachIndexed { i, p ->
            if (x > 0 && x + p.width > maxWidth) {
                x = 0
                y += lineHeight + vGap
                lineHeight = 0
            }
            xs[i] = x
            ys[i] = y
            widest = maxOf(widest, x + p.width)
            x += p.width + hGap
            lineHeight = maxOf(lineHeight, p.height)
        }
        val width = if (constraints.hasBoundedWidth) constraints.maxWidth else widest
        val height = (y + lineHeight).coerceIn(constraints.minHeight, constraints.maxHeight)
        layout(width, height) {
            placeables.forEachIndexed { i, p -> p.place(xs[i], ys[i]) }
        }
    }
}

/** A filter chip; a disabled chip is dimmed and cannot be picked. */
@Composable
internal fun StatsChip(text: String, selected: Boolean, enabled: Boolean, onClick: () -> Unit) {
    val colors = themeColors
    val shape = RoundedCornerShape(16.dp)
    Box(
        Modifier
            .alpha(if (enabled) 1f else 0.4f)
            .clip(shape)
            .background(if (selected) colors.primary else colors.panel.copy(alpha = CARD_PANEL_ALPHA))
            .border(1.dp, if (selected) colors.primary else colors.panelBorder, shape)
            .selectable(selected = selected, enabled = enabled, role = Role.RadioButton, onClick = onClick)
            .padding(horizontal = 11.dp, vertical = 6.dp),
    ) {
        Text(text = text, style = StatsType.body13, color = if (selected) colors.onAccent else colors.textPrimary)
    }
}

// ---------------------------------------------------------------- tables

/** Gap between the columns of a table. */
internal val ColumnGap = 6.dp

/** Width of the chevron column of tappable rows. */
internal val ChevronColumn = 10.dp

/** Width of the source dot and its gap before a header text ([HeaderCell] with a history dot). */
internal val HeaderDotWidth = 9.dp

/**
 * Width of a number column that fits both its [header] in the header style (plus [headerExtra], such
 * as [HeaderDotWidth]) and the widest of [values] in [valueStyle], measured in the current font and
 * font scale. Number columns size to their content, so the name column gets all the rest of the line.
 */
@Composable
internal fun columnWidth(
    header: String,
    values: List<String>,
    valueStyle: TextStyle = StatsType.table,
    headerExtra: Dp = 0.dp,
): Dp {
    val headerStyle = StatsType.tableHeader
    val measurer = rememberTextMeasurer()
    val density = LocalDensity.current
    return remember(header, values, valueStyle, headerStyle, headerExtra, measurer, density) {
        fun widthOf(text: String, style: TextStyle): Int =
            measurer.measure(AnnotatedString(text), style = style, softWrap = false, maxLines = 1).size.width
        val headerWidth = with(density) { widthOf(header, headerStyle).toDp() } + headerExtra
        val valueWidth = with(density) { (values.maxOfOrNull { widthOf(it, valueStyle) } ?: 0).toDp() }
        // 1 dp spare, so rounding never clips the last glyph.
        maxOf(headerWidth, valueWidth) + 1.dp
    }
}

/** The header line of a table; the cells are [HeaderCell]s. */
@Composable
internal fun TableHeader(content: @Composable RowScope.() -> Unit) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(bottom = 3.dp),
        horizontalArrangement = Arrangement.spacedBy(ColumnGap),
        verticalAlignment = Alignment.Bottom,
        content = content,
    )
}

/** A header cell: [width] null takes the rest of the line (left-aligned), otherwise right-aligned. */
@Composable
internal fun RowScope.HeaderCell(text: String, width: Dp?, historyDot: Boolean = false) {
    val colors = themeColors
    val modifier = if (width == null) Modifier.weight(1f) else Modifier.width(width)
    Row(modifier, horizontalArrangement = if (width == null) Arrangement.Start else Arrangement.End, verticalAlignment = Alignment.CenterVertically) {
        if (historyDot) {
            SourceDot(filled = false)
            Spacer(Modifier.width(HeaderDotWidth - 7.dp))
        }
        Text(
            text = text,
            style = StatsType.tableHeader,
            color = colors.textMuted,
            maxLines = 1,
            softWrap = false,
            overflow = TextOverflow.Clip,
            textAlign = if (width == null) TextAlign.Start else TextAlign.End,
        )
    }
}

/**
 * A table line under a hairline. With [onClick] the line is a button at least 44 dp high and is read
 * out as one item.
 */
@Composable
internal fun TableRow(onClick: (() -> Unit)? = null, content: @Composable RowScope.() -> Unit) {
    Column(Modifier.fillMaxWidth()) {
        Hairline()
        val tap = if (onClick != null) {
            Modifier
                .clickable(role = Role.Button, onClick = onClick)
                .heightIn(min = 44.dp)
        } else {
            Modifier.semantics(mergeDescendants = true) {}
        }
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .then(tap)
                .padding(vertical = 7.dp),
            horizontalArrangement = Arrangement.spacedBy(ColumnGap),
            verticalAlignment = Alignment.CenterVertically,
            content = content,
        )
    }
}

/**
 * The first cell of a line, taking the rest of the width; a long name wraps to a second line. [swatch]
 * adds a 10 dp colour square before it. With [barColor] the win-rate bar of [rate] runs under the name
 * (an empty line of the same height when [rate] is null), so the narrow number columns keep only the
 * percent and the name keeps the room.
 */
@Composable
internal fun RowScope.NameCell(
    text: String,
    swatch: Color? = null,
    bold: Boolean = false,
    rate: Double? = null,
    barColor: Color? = null,
) {
    val colors = themeColors
    Column(Modifier.weight(1f)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            if (swatch != null) {
                Box(
                    Modifier
                        .size(10.dp)
                        .clip(RoundedCornerShape(3.dp))
                        .background(swatch),
                )
                Spacer(Modifier.width(SwatchWidth - 10.dp))
            }
            Text(
                text = text,
                style = if (bold) StatsType.tableBold else StatsType.body13,
                color = colors.textPrimary,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
        }
        if (barColor != null) {
            val barModifier = Modifier.padding(start = if (swatch != null) SwatchWidth else 0.dp, top = 4.dp)
            if (rate != null) RateBar(rate, barColor, barModifier) else Spacer(barModifier.height(RateBarHeight))
        }
    }
}

/** Width of a [NameCell] swatch with its gap. */
private val SwatchWidth = 16.dp

/** Height of a [RateBar]. */
private val RateBarHeight = 6.dp

/**
 * A win-rate bar filled to [rate] in [color] over the track colour, as wide as the cell up to 160 dp,
 * so that the bars of a table share one length and compare.
 */
@Composable
internal fun RateBar(rate: Double, color: Color, modifier: Modifier = Modifier) {
    val palette = chartPalette
    Canvas(
        modifier
            .widthIn(max = 160.dp)
            .fillMaxWidth()
            .height(RateBarHeight),
    ) {
        val r = CornerRadius(size.height / 2f, size.height / 2f)
        drawRoundRect(color = palette.track, cornerRadius = r)
        val w = size.width * rate.toFloat().coerceIn(0f, 1f)
        if (w > 0f) drawRoundRect(color = color, size = Size(w, size.height), cornerRadius = r)
    }
}

/** A right-aligned number cell of [width]. */
@Composable
internal fun ValueCell(text: String, width: Dp, bold: Boolean = false) {
    Text(
        text = text,
        style = if (bold) StatsType.tableBold else StatsType.table,
        color = themeColors.textPrimary,
        textAlign = TextAlign.End,
        maxLines = 1,
        softWrap = false,
        overflow = TextOverflow.Clip,
        modifier = Modifier.width(width),
    )
}

/** The "wygrane" cell: the percent of [rate], or "–" without a rate; its bar sits under the name ([NameCell]). */
@Composable
internal fun RateCell(rate: Double?, width: Dp) {
    ValueCell(percentText(rate), width)
}

/** The "›" of a tappable line. */
@Composable
internal fun ChevronCell() {
    Text(
        text = "›",
        style = StatsType.cardTitle,
        color = themeColors.textMuted,
        textAlign = TextAlign.End,
        modifier = Modifier.width(ChevronColumn),
    )
}

// ---------------------------------------------------------------- small grids

/** A labelled value of a grid (label 12 sp, value 18 sp); read out as one item. */
@Composable
internal fun GridCell(label: String, value: String, modifier: Modifier = Modifier) {
    val colors = themeColors
    Column(modifier.semantics(mergeDescendants = true) {}) {
        Text(text = label, style = StatsType.caption, color = colors.textMuted)
        Text(text = value, style = StatsType.gridValue, color = colors.textPrimary)
    }
}

/** [cells] (label to value) in rows of three. */
@Composable
internal fun StatGrid(cells: List<Pair<String, String>>) {
    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        for (line in cells.chunked(3)) {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                for ((label, value) in line) GridCell(label, value, Modifier.weight(1f))
                repeat(3 - line.size) { Spacer(Modifier.weight(1f)) }
            }
        }
    }
}

// ---------------------------------------------------------------- legends

/** A legend entry: a small mark drawn by [mark] in a [markWidth]×[markHeight] box, then [text]. */
@Composable
internal fun LegendItem(text: String, markWidth: Dp, markHeight: Dp, mark: androidx.compose.ui.graphics.drawscope.DrawScope.() -> Unit) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Canvas(Modifier.size(width = markWidth, height = markHeight), onDraw = mark)
        Spacer(Modifier.width(5.dp))
        Text(text = text, style = StatsType.caption, color = themeColors.textSecondary)
    }
}

/** A 10 dp rounded square of [color]; outlined only when [outline]. */
@Composable
internal fun LegendSquare(text: String, color: Color, outline: Boolean = false) {
    LegendItem(text, 10.dp, 10.dp) {
        val r = CornerRadius(3.dp.toPx(), 3.dp.toPx())
        if (outline) {
            val w = 2.dp.toPx()
            drawRoundRect(
                color = color,
                topLeft = Offset(w / 2f, w / 2f),
                size = Size(size.width - w, size.height - w),
                cornerRadius = r,
                style = Stroke(width = w),
            )
        } else {
            drawRoundRect(color = color, cornerRadius = r)
        }
    }
}

/** Legend of the win-time charts: a win (dot), the rolling median (line) and the record steps. */
@Composable
internal fun WinTimeLegend() {
    val palette = chartPalette
    WrapRow(Modifier.padding(top = 2.dp, bottom = 6.dp), horizontalGap = 14.dp, verticalGap = 4.dp) {
        LegendItem(stringResource(R.string.stats_legend_win), 7.dp, 7.dp) {
            drawCircle(palette.context)
        }
        LegendItem(stringResource(R.string.stats_legend_median, StatsAnalysis.MEDIAN_WINDOW), 16.dp, 8.dp) {
            drawRect(palette.accent, topLeft = Offset(0f, size.height / 2f - 1.dp.toPx()), size = Size(size.width, 2.dp.toPx()))
        }
        LegendItem(stringResource(R.string.stats_legend_records), 14.dp, 8.dp) {
            val w = 2.dp.toPx()
            val path = Path().apply {
                moveTo(0f, w / 2f)
                lineTo(size.width - w / 2f, w / 2f)
                lineTo(size.width - w / 2f, size.height)
            }
            drawPath(path, palette.record, style = Stroke(width = w))
        }
    }
}

// ---------------------------------------------------------------- recent games

/**
 * Finished [games], newest first, one row each: a dot (filled: won, hollow: lost), what was played and
 * the date, then the result, the time and the hints and lives the game took (each only above 0). Each
 * row is read out as one item.
 */
@Composable
internal fun RecentGamesList(games: List<GameRecord>) {
    val locale = currentLocale()
    // Date and time in the locale of the shown language, short style.
    val dateFormat = remember(locale) { DateFormat.getDateTimeInstance(DateFormat.SHORT, DateFormat.SHORT, locale) }
    Column(Modifier.fillMaxWidth()) {
        games.forEachIndexed { i, game ->
            if (i > 0) Hairline()
            RecentGameRow(game, dateFormat.format(Date(game.finishedAt)))
        }
    }
}

@Composable
private fun RecentGameRow(game: GameRecord, date: String) {
    val colors = themeColors
    val palette = chartPalette
    val details = mutableListOf(
        stringResource(if (game.won) R.string.stats_result_won else R.string.stats_result_lost),
        game.timeMillis?.let { formatDuration(it) } ?: stringResource(R.string.stats_untimed),
    )
    if (game.hintsUsed > 0) details.add(stringResource(R.string.stats_recent_hints, game.hintsUsed))
    if (game.livesLost > 0) details.add(stringResource(R.string.stats_recent_lives, game.livesLost))
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 7.dp)
            .semantics(mergeDescendants = true) {},
    ) {
        Box(Modifier.width(14.dp).padding(top = 4.dp)) {
            Canvas(Modifier.size(9.dp)) {
                val stroke = 2.dp.toPx()
                if (game.won) {
                    drawCircle(palette.accent)
                } else {
                    drawCircle(colors.textMuted, radius = (size.minDimension - stroke) / 2f, style = Stroke(width = stroke))
                }
            }
        }
        Spacer(Modifier.width(8.dp))
        Column(Modifier.weight(1f)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    text = gameModeLabel(game.mode),
                    style = StatsType.body13,
                    color = colors.textPrimary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f),
                )
                Spacer(Modifier.width(8.dp))
                Text(text = date, style = StatsType.caption, color = colors.textMuted, maxLines = 1)
            }
            Text(
                text = details.joinToString(" · "),
                style = StatsType.caption,
                color = if (game.won) colors.textSecondary else colors.textMuted,
            )
        }
    }
}

/** The "Ostatnie gry" card of [games]; nothing when there is none. */
@Composable
internal fun RecentGamesCard(games: List<GameRecord>) {
    if (games.isEmpty()) return
    StatsCard(title = stringResource(R.string.stats_recent_section)) {
        RecentGamesList(games)
    }
}
