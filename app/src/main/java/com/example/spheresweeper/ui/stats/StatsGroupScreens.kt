package com.example.spheresweeper.ui.stats

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.example.spheresweeper.R
import com.example.spheresweeper.logic.BoardFilter
import com.example.spheresweeper.logic.BoardGroup
import com.example.spheresweeper.logic.BoardSize
import com.example.spheresweeper.logic.BoardTable
import com.example.spheresweeper.logic.ComparisonGroup
import com.example.spheresweeper.logic.ComparisonRow
import com.example.spheresweeper.logic.LossTiming
import com.example.spheresweeper.logic.ShareTrend
import com.example.spheresweeper.logic.SizeSummary
import com.example.spheresweeper.logic.SizeWinTime
import com.example.spheresweeper.logic.StatsAnalysis
import com.example.spheresweeper.logic.StatsKey
import com.example.spheresweeper.logic.StatsScope
import com.example.spheresweeper.ui.boardNameRes
import com.example.spheresweeper.ui.formatDuration
import com.example.spheresweeper.ui.hardnessNameRes
import com.example.spheresweeper.ui.theme.themeColors

// ---------------------------------------------------------------- group screen

/**
 * The screen of a mode with board sizes ([group]) under [filter]: the filter chips ([onFilter] picks
 * another filter), then the "Plansze" table ([onOpenSize] opens a size), win times per size, the spread
 * of recent times, win rate and self-reliance, loss timing, the hardness and walls comparison (the
 * tiers for frozen puzzles) and the recent games of the filter. Without games under the filter just
 * a note.
 */
@Composable
internal fun BoardGroupStats(
    analysis: StatsAnalysis,
    group: BoardGroup,
    filter: BoardFilter,
    onFilter: (BoardFilter) -> Unit,
    onOpenSize: (BoardSize) -> Unit,
) {
    FilterChips(analysis, group, size = null, filter = filter, onFilter = onFilter)
    val table = remember(analysis, group, filter) { analysis.boardTable(group, filter) }
    if (table.rows.isEmpty()) {
        StatsCard(title = null) { Note(stringResource(R.string.stats_group_empty)) }
        return
    }
    val scope = StatsScope.Boards(group, filter)
    BoardsCard(table, onOpenSize)
    WinTimesCard(analysis, group, filter)
    SpreadCard(analysis, group, filter)
    RateAndSelfCard(analysis, scope)
    LossCard(analysis, scope)
    if (group == BoardGroup.FROZEN) TiersCard(analysis) else DifficultyCard(analysis, group, filter.hardness)
    val recent = remember(analysis, scope) { analysis.recentGames(StatsAnalysis.RECENT_SHORT, scope) }
    RecentGamesCard(recent)
}

/**
 * Chips of [filter]: hardness levels and walls, or the tiers for frozen puzzles. A hardness or tier
 * without games on [size] (any size when null) is disabled.
 */
@Composable
private fun FilterChips(
    analysis: StatsAnalysis,
    group: BoardGroup,
    size: BoardSize?,
    filter: BoardFilter,
    onFilter: (BoardFilter) -> Unit,
) {
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        if (group == BoardGroup.FROZEN) {
            val tiers = remember(analysis, size) { analysis.availableFrozenTiers(size) }
            WrapRow(Modifier.selectableGroup()) {
                for (hard in listOf(false, true)) {
                    StatsChip(
                        text = stringResource(tierNameRes(hard)),
                        selected = filter.hard == hard,
                        enabled = hard in tiers,
                    ) { onFilter(filter.copy(hard = hard)) }
                }
            }
        } else {
            val levels = remember(analysis, group, size) { analysis.availableHardness(group, size) }
            WrapRow(Modifier.selectableGroup()) {
                for (h in 0..BoardSize.HARD_LEVELS) {
                    StatsChip(
                        text = stringResource(hardnessNameRes(h)),
                        selected = filter.hardness == h,
                        enabled = h in levels,
                    ) { onFilter(filter.copy(hardness = h)) }
                }
            }
            val walls = listOf(
                null to R.string.stats_filter_walls_all,
                true to R.string.stats_filter_walls_on,
                false to R.string.stats_filter_walls_off,
            )
            WrapRow(Modifier.selectableGroup()) {
                for ((value, res) in walls) {
                    StatsChip(
                        text = stringResource(res),
                        selected = filter.walls == value,
                        enabled = true,
                    ) { onFilter(filter.copy(walls = value)) }
                }
            }
        }
    }
}

/** The "Plansze" table: all-time games, wins and best, the median from the history; a row opens its size. */
@Composable
private fun BoardsCard(table: BoardTable, onOpenSize: (BoardSize) -> Unit) {
    val palette = chartPalette
    val gamesHeader = stringResource(R.string.stats_col_games)
    val winsHeader = stringResource(R.string.stats_col_wins)
    val medianHeader = stringResource(R.string.stats_col_median)
    val bestHeader = stringResource(R.string.stats_col_best)
    val gamesWidth = columnWidth(gamesHeader, table.rows.map { it.played.toString() })
    val winsWidth = columnWidth(winsHeader, table.rows.map { percentText(it.winRate) })
    val medianWidth = columnWidth(medianHeader, table.rows.map { durationText(it.medianMillis) })
    val bestWidth = columnWidth(bestHeader, table.rows.map { durationText(it.bestMillis) })
    StatsCard(title = stringResource(R.string.stats_boards_title), source = StatsSource.AllTime) {
        TableHeader {
            HeaderCell(stringResource(R.string.stats_col_board), null)
            HeaderCell(gamesHeader, gamesWidth)
            HeaderCell(winsHeader, winsWidth)
            HeaderCell(medianHeader, medianWidth)
            HeaderCell(bestHeader, bestWidth)
            Spacer(Modifier.width(ChevronColumn))
        }
        for (row in table.rows) {
            TableRow(onClick = { onOpenSize(row.size) }) {
                NameCell(stringResource(boardNameRes(row.size)), rate = row.winRate, barColor = palette.accent)
                ValueCell(row.played.toString(), gamesWidth)
                RateCell(row.winRate, winsWidth)
                ValueCell(durationText(row.medianMillis), medianWidth)
                ValueCell(durationText(row.bestMillis), bestWidth)
                ChevronCell()
            }
        }
        var rule = stringResource(R.string.stats_boards_rule, StatsAnalysis.MEDIAN_WINDOW, StatsAnalysis.MIN_TABLE_MEDIAN)
        if (table.untimedWins > 0) rule += " " + stringResource(R.string.stats_untimed_rule, table.untimedWins)
        Caption(rule)
    }
}

/** A bold label on the left and a muted note on the right, above a chart. */
@Composable
private fun ChartTitleRow(title: String, note: String, top: Dp = 8.dp) {
    val colors = themeColors
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(top = top, bottom = 2.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(text = title, style = StatsType.subHeading, color = colors.textPrimary, modifier = Modifier.weight(1f))
        Spacer(Modifier.width(8.dp))
        Text(text = note, style = StatsType.caption, color = colors.textMuted, maxLines = 1)
    }
}

/** The description of a win-time chart: its size, latest median and record. */
@Composable
private fun winTimeDescription(sizeName: String, medianMillis: Long?, recordMillis: Long?): String =
    stringResource(R.string.stats_desc_time, sizeName, durationText(medianMillis), durationText(recordMillis))

/** "Czas wygranej": a small chart per size with enough timed wins, a note naming the others. */
@Composable
private fun WinTimesCard(analysis: StatsAnalysis, group: BoardGroup, filter: BoardFilter) {
    val charts = remember(analysis, group, filter) { analysis.winTimeCharts(group, filter) }
    StatsCard(title = stringResource(R.string.stats_time_title), source = StatsSource.History(analysis.historySize)) {
        if (charts.charts.isNotEmpty()) {
            WinTimeLegend()
            charts.charts.forEachIndexed { i, chart ->
                val last = i == charts.charts.lastIndex
                val name = stringResource(boardNameRes(chart.size))
                ChartTitleRow(name, quantityString(R.plurals.stats_wins_count, chart.wins.size, chart.wins.size))
                WinTimeChartView(
                    chart = chart,
                    x0 = analysis.xStart,
                    x1 = analysis.xEnd,
                    height = if (last) 92.dp else 72.dp,
                    big = false,
                    axis = last,
                    description = winTimeDescription(name, chart.latestMedianMillis, chart.records.currentMillis),
                )
            }
        }
        if (charts.tooFew.isNotEmpty()) {
            val names = charts.tooFew.map { "${stringResource(boardNameRes(it.size))} ${it.count}" }
            Note(stringResource(R.string.stats_time_few, StatsAnalysis.MIN_TIME_TREND, names.joinToString(", ")))
        }
        Caption(stringResource(R.string.stats_time_rule))
    }
}

/** "Równość tempa" of a group: the log-scale strip; nothing when no size has enough timed wins. */
@Composable
private fun SpreadCard(analysis: StatsAnalysis, group: BoardGroup, filter: BoardFilter) {
    val strip = remember(analysis, group, filter) { analysis.spread(group, filter) } ?: return
    StatsCard(title = stringResource(R.string.stats_spread_title), source = StatsSource.History(analysis.historySize)) {
        val names = strip.rows.map { stringResource(boardNameRes(it.size)) }
        val description = strip.rows.mapIndexed { i, r ->
            stringResource(
                R.string.stats_desc_spread_row,
                names[i],
                formatDuration(r.medianMillis),
                formatDuration(r.lowerQuartile.toLong()),
                formatDuration(r.upperQuartile.toLong()),
            )
        }.joinToString("; ")
        SpreadStripView(strip, names, description)
        Caption(stringResource(R.string.stats_spread_rule, StatsAnalysis.STRIP_N))
    }
}

// ---------------------------------------------------------------- shared history cards

/**
 * "Skuteczność i samodzielność" over the history games of [scope]: the rolling win rate and the rolling
 * share of wins without help, sharing the x range; a note in place of a line with too few games. The
 * date axis sits under the last chart.
 */
@Composable
internal fun RateAndSelfCard(analysis: StatsAnalysis, scope: StatsScope) {
    val data = remember(analysis, scope) { analysis.rateAndSelf(scope) }
    StatsCard(title = stringResource(R.string.stats_rate_title), source = StatsSource.History(analysis.historySize)) {
        val selfLine = data.unassisted is ShareTrend.Line
        when (val rate = data.winRate) {
            is ShareTrend.Line -> {
                val name = stringResource(R.string.stats_rate_line)
                ChartTitleRow(name, stringResource(R.string.stats_rate_window, StatsAnalysis.RATE_WINDOW), top = 0.dp)
                ShareChartView(
                    points = rate.points,
                    x0 = analysis.xStart,
                    x1 = analysis.xEnd,
                    height = if (selfLine) 86.dp else 106.dp,
                    axis = !selfLine,
                    description = stringResource(R.string.stats_desc_share, name, percentText(rate.latest)),
                )
            }
            is ShareTrend.TooFew -> Note(stringResource(R.string.stats_rate_few, rate.need, rate.have))
            ShareTrend.NoHistory -> Unit
        }
        when (val self = data.unassisted) {
            is ShareTrend.Line -> {
                val name = stringResource(R.string.stats_self_line)
                ChartTitleRow(name, stringResource(R.string.stats_self_window, StatsAnalysis.SELF_WINDOW))
                ShareChartView(
                    points = self.points,
                    x0 = analysis.xStart,
                    x1 = analysis.xEnd,
                    height = 106.dp,
                    axis = true,
                    description = stringResource(R.string.stats_desc_share, name, percentText(self.latest)),
                )
            }
            is ShareTrend.TooFew -> Note(stringResource(R.string.stats_self_few, self.need, self.have))
            ShareTrend.NoHistory -> Unit
        }
        Caption(stringResource(R.string.stats_self_rule))
    }
}

/**
 * "Kiedy przegrywasz" over the lost games of [scope]: the share of losses per part of the typical win
 * time, older vs recent half from [StatsAnalysis.MIN_LOSS_SPLIT] losses on; a note with too few.
 */
@Composable
internal fun LossCard(analysis: StatsAnalysis, scope: StatsScope) {
    val timing = remember(analysis, scope) { analysis.lossTiming(scope) }
    val palette = chartPalette
    val title = stringResource(R.string.stats_loss_title)
    val bins = stringResource(R.string.stats_loss_bins).split(", ")
    StatsCard(title = title, source = StatsSource.History(analysis.historySize)) {
        when (timing) {
            is LossTiming.TooFew -> Note(stringResource(R.string.stats_loss_few, timing.have, timing.need))
            is LossTiming.All -> {
                LossHeadline(percentText(timing.shares[0]), stringResource(R.string.stats_loss_head, timing.count))
                val description = title + ": " + bins.zip(timing.shares).joinToString(", ") { (b, s) -> "$b ${percentText(s)}" }
                LossChartView(older = null, recent = timing.shares, binLabels = bins, description = description)
                LossAxisLabel()
                Caption(stringResource(R.string.stats_loss_rule, StatsAnalysis.MIN_LOSS_SPLIT))
            }
            is LossTiming.Split -> {
                LossHeadline(
                    percentText(timing.recent[0]),
                    stringResource(R.string.stats_loss_head_split, percentOf(timing.older[0])),
                )
                val olderName = stringResource(R.string.stats_spread_older, timing.olderCount)
                val recentName = stringResource(R.string.stats_spread_recent, timing.recentCount)
                WrapRow(Modifier.padding(top = 4.dp, bottom = 6.dp), horizontalGap = 14.dp, verticalGap = 4.dp) {
                    LegendSquare(olderName, palette.context)
                    LegendSquare(recentName, palette.accent)
                }
                val description = title + ": " + bins.indices.joinToString(", ") { i ->
                    "${bins[i]} ${percentText(timing.older.getOrNull(i))} → ${percentText(timing.recent.getOrNull(i))}"
                }
                LossChartView(older = timing.older, recent = timing.recent, binLabels = bins, description = description)
                LossAxisLabel()
                Caption(stringResource(R.string.stats_loss_rule_split))
            }
        }
    }
}

/** The large share and its sentence above the loss columns. */
@Composable
private fun LossHeadline(value: String, text: String) {
    val colors = themeColors
    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(bottom = 4.dp)) {
        Text(text = value, style = StatsType.lossValue, color = colors.textPrimary)
        Spacer(Modifier.width(6.dp))
        Text(text = text, style = StatsType.caption, color = colors.textMuted, modifier = Modifier.weight(1f))
    }
}

@Composable
private fun LossAxisLabel() {
    Text(
        text = stringResource(R.string.stats_loss_axis),
        style = StatsType.caption,
        color = themeColors.textMuted,
        textAlign = TextAlign.Center,
        modifier = Modifier.fillMaxWidth(),
    )
}

// ---------------------------------------------------------------- comparisons

private fun hardnessOf(key: StatsKey): Int = when (key) {
    is StatsKey.FreeSize -> key.hardness
    is StatsKey.EssenceSize -> key.hardness
    else -> 0
}

private fun wallsOf(key: StatsKey): Boolean? = when (key) {
    is StatsKey.FreeSize -> key.walls
    is StatsKey.EssenceSize -> key.walls
    else -> null
}

/** Widths of the number columns of the comparison tables of one card. */
private class ComparisonWidths(val games: Dp, val wins: Dp, val median: Dp, val change: Dp)

/** [ComparisonWidths] fitted to the headers and to every row of [groups], so the tables of a card line up. */
@Composable
private fun comparisonWidths(groups: List<ComparisonGroup>): ComparisonWidths {
    val rows = groups.flatMap { it.rows }
    return ComparisonWidths(
        games = columnWidth(stringResource(R.string.stats_col_games), rows.map { it.played.toString() }),
        wins = columnWidth(stringResource(R.string.stats_col_wins), rows.map { percentText(it.winRate) }),
        median = columnWidth(stringResource(R.string.stats_col_median), rows.map { durationText(it.medianMillis) }),
        change = columnWidth(stringResource(R.string.stats_col_diff), rows.map { row -> row.change?.let { deltaText(it) } ?: "" }),
    )
}

/** The header of a comparison table. */
@Composable
private fun ComparisonHeader(widths: ComparisonWidths) {
    TableHeader {
        HeaderCell("", null)
        HeaderCell(stringResource(R.string.stats_col_games), widths.games)
        HeaderCell(stringResource(R.string.stats_col_wins), widths.wins)
        HeaderCell(stringResource(R.string.stats_col_median), widths.median)
        HeaderCell(stringResource(R.string.stats_col_diff), widths.change)
    }
}

/**
 * The rows of one size of a comparison: the size name, the header when [header], then per row its
 * name and colour from [label] with the win-rate bar under the name, games, the win rate, the median
 * and the change against the base row.
 */
@Composable
private fun ComparisonGroupView(
    group: ComparisonGroup,
    header: Boolean,
    widths: ComparisonWidths,
    label: @Composable (ComparisonRow) -> Pair<String, Color>,
) {
    Text(
        text = stringResource(boardNameRes(group.size)),
        style = StatsType.subHeading,
        color = themeColors.textPrimary,
        modifier = Modifier.padding(top = 10.dp, bottom = 2.dp),
    )
    if (header) ComparisonHeader(widths)
    for (row in group.rows) {
        val (name, color) = label(row)
        TableRow {
            NameCell(name, swatch = color, rate = row.winRate, barColor = color)
            ValueCell(row.played.toString(), widths.games)
            RateCell(row.winRate, widths.wins)
            ValueCell(durationText(row.medianMillis), widths.median)
            ValueCell(row.change?.let { deltaText(it) } ?: "", widths.change)
        }
    }
}

/**
 * "Trudność i ściany": hardness levels per size (every board), then walls against no walls per size at
 * the [hardness] of the filter.
 */
@Composable
private fun DifficultyCard(analysis: StatsAnalysis, group: BoardGroup, hardness: Int) {
    val palette = chartPalette
    val levels = remember(analysis, group) { analysis.hardnessComparison(group) }
    val walls = remember(analysis, group, hardness) { analysis.wallsComparison(group, hardness) }
    val widths = comparisonWidths(levels + walls)
    StatsCard(title = stringResource(R.string.stats_difficulty_title), source = StatsSource.AllTime) {
        SubHeading(stringResource(R.string.stats_difficulty_levels), top = 0.dp)
        if (levels.isEmpty()) {
            Note(stringResource(R.string.stats_difficulty_levels_empty))
        } else {
            for (g in levels) {
                ComparisonGroupView(g, header = true, widths = widths) { row ->
                    val h = hardnessOf(row.key)
                    stringResource(hardnessNameRes(h)) to palette.hardness[h.coerceIn(0, palette.hardness.lastIndex)]
                }
            }
        }
        SubHeading(stringResource(R.string.stats_difficulty_walls, stringResource(hardnessNameRes(hardness))))
        if (walls.isEmpty()) {
            Note(stringResource(R.string.stats_difficulty_walls_empty))
        } else {
            for (g in walls) {
                ComparisonGroupView(g, header = true, widths = widths) { row ->
                    if (wallsOf(row.key) == true) {
                        stringResource(R.string.stats_walls_on_short) to palette.walls
                    } else {
                        stringResource(R.string.stats_walls_off_short) to palette.accent
                    }
                }
            }
        }
        Caption(stringResource(R.string.stats_difficulty_rule))
    }
}

/** "Zwykła i Trudna": the two tiers of frozen puzzles per size with both played. */
@Composable
private fun TiersCard(analysis: StatsAnalysis) {
    val palette = chartPalette
    val groups = remember(analysis) { analysis.tierComparison() }
    val widths = comparisonWidths(groups)
    StatsCard(title = stringResource(R.string.stats_tiers_title), source = StatsSource.AllTime) {
        if (groups.isEmpty()) {
            Note(stringResource(R.string.stats_tiers_empty))
        } else {
            ComparisonHeader(widths)
            for (g in groups) {
                ComparisonGroupView(g, header = false, widths = widths) { row ->
                    val hard = (row.key as? StatsKey.FrozenSize)?.hard ?: false
                    stringResource(tierNameRes(hard)) to if (hard) palette.hardness[2] else palette.hardness[0]
                }
            }
        }
        Caption(stringResource(R.string.stats_tiers_rule))
    }
}

// ---------------------------------------------------------------- size screen

/**
 * The screen of one [size] of [group] under [filter]: the filter chips, the all-time card, the win-time
 * chart, older vs recent spread, win rate and self-reliance, loss timing and the recent games of the size.
 */
@Composable
internal fun BoardSizeStats(
    analysis: StatsAnalysis,
    group: BoardGroup,
    size: BoardSize,
    filter: BoardFilter,
    onFilter: (BoardFilter) -> Unit,
) {
    FilterChips(analysis, group, size = size, filter = filter, onFilter = onFilter)
    val summary = remember(analysis, group, filter, size) { analysis.sizeSummary(group, filter, size) }
    if (summary.totals.played == 0) {
        StatsCard(title = null) { Note(stringResource(R.string.stats_group_empty)) }
        return
    }
    val sizeName = stringResource(boardNameRes(size))
    SizeSummaryCard(sizeName, summary)
    SizeWinTimeCard(analysis, group, filter, size, sizeName)
    SpreadPairCard(analysis, group, filter, size, sizeName)
    val scope = StatsScope.Boards(group, filter, size)
    RateAndSelfCard(analysis, scope)
    LossCard(analysis, scope)
    val recent = remember(analysis, scope) { analysis.recentGames(StatsAnalysis.RECENT_SHORT, scope) }
    RecentGamesCard(recent)
}

/** The all-time card of a size: a 3×2 grid, then help and untimed-win lines. */
@Composable
private fun SizeSummaryCard(sizeName: String, summary: SizeSummary) {
    val colors = themeColors
    val t = summary.totals
    StatsCard(title = sizeName, source = StatsSource.AllTime) {
        StatGrid(
            listOf(
                stringResource(R.string.stats_kpi_games) to t.played.toString(),
                stringResource(R.string.stats_cell_wins) to percentText(t.winRate),
                stringResource(R.string.best_label) to durationText(t.bestTimeMillis),
                stringResource(R.string.stats_average) to durationText(t.averageWinMillis),
                stringResource(R.string.stats_streak) to t.currentStreak.toString(),
                stringResource(R.string.stats_best_streak) to t.bestStreak.toString(),
            ),
        )
        val help = summary.help
        if (help.games > 0) {
            Text(
                text = stringResource(R.string.stats_unassisted_line, summary.unassistedWins, t.wins, help.hintsUsed, help.livesLost),
                style = StatsType.body13,
                color = colors.textSecondary,
                modifier = Modifier.padding(top = 10.dp),
            )
            if (summary.helpPartial) Caption(stringResource(R.string.stats_help_recent, help.games, t.played))
        }
        if (summary.hasUntimedWins) Caption(stringResource(R.string.stats_record_wins, t.timedWins, t.wins))
    }
}

/** "Czas wygranej" of one size: the big chart, or a note with the recent median. */
@Composable
private fun SizeWinTimeCard(analysis: StatsAnalysis, group: BoardGroup, filter: BoardFilter, size: BoardSize, sizeName: String) {
    val winTime = remember(analysis, group, filter, size) { analysis.sizeWinTime(group, filter, size) }
    StatsCard(title = stringResource(R.string.stats_time_title), source = StatsSource.History(analysis.historySize)) {
        when (winTime) {
            is SizeWinTime.Chart -> {
                val chart = winTime.chart
                WinTimeLegend()
                WinTimeChartView(
                    chart = chart,
                    x0 = analysis.xStart,
                    x1 = analysis.xEnd,
                    height = 190.dp,
                    big = true,
                    axis = true,
                    description = winTimeDescription(sizeName, chart.latestMedianMillis, chart.records.currentMillis),
                )
                val start = chart.records.startMillis
                if (chart.records.predatesHistory && start != null) {
                    Caption(stringResource(R.string.stats_record_before_history, formatDuration(start)))
                }
            }
            is SizeWinTime.TooFew -> {
                var text = stringResource(R.string.stats_time_few_size, winTime.have, winTime.need)
                val median = winTime.recentMedianMillis
                if (median != null) text += " " + stringResource(R.string.stats_recent_median, formatDuration(median))
                Note(text)
            }
        }
    }
}

/** "Równość tempa" of one size: older vs recent wins; nothing below [StatsAnalysis.MIN_PAIR] timed wins. */
@Composable
private fun SpreadPairCard(analysis: StatsAnalysis, group: BoardGroup, filter: BoardFilter, size: BoardSize, sizeName: String) {
    val pair = remember(analysis, group, filter, size) { analysis.spreadPair(group, filter, size) } ?: return
    StatsCard(title = stringResource(R.string.stats_spread_title), source = StatsSource.History(analysis.historySize)) {
        val older = stringResource(R.string.stats_spread_older, pair.count)
        val recent = stringResource(R.string.stats_spread_recent, pair.count)
        val description = listOf(older to pair.older, recent to pair.recent).map { (name, band) ->
            stringResource(
                R.string.stats_desc_spread_row,
                "$sizeName, $name",
                formatDuration(band.medianMillis),
                formatDuration(band.lowerQuartile.toLong()),
                formatDuration(band.upperQuartile.toLong()),
            )
        }.joinToString("; ")
        SpreadPairView(pair, older, recent, description)
        Caption(stringResource(R.string.stats_spread_pair_rule, pair.count))
    }
}
