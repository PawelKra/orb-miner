package com.example.spheresweeper.ui.stats

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.example.spheresweeper.R
import com.example.spheresweeper.logic.GameStats
import com.example.spheresweeper.logic.ModeHeadline
import com.example.spheresweeper.logic.ModeRow
import com.example.spheresweeper.logic.PaceDelta
import com.example.spheresweeper.logic.PaceHeadline
import com.example.spheresweeper.logic.PaceTrend
import com.example.spheresweeper.logic.ShareTrend
import com.example.spheresweeper.logic.StatsAnalysis
import com.example.spheresweeper.logic.StatsGroup
import com.example.spheresweeper.ui.boardNameRes
import com.example.spheresweeper.ui.formatDuration
import com.example.spheresweeper.ui.theme.themeColors

/**
 * The overview: the "Podsumowanie" card (all-time games and win rate, history captions, pace
 * headline), the "Tryby" card with one row per mode ([onOpenGroup] opens it), the recent games and a
 * note on where the numbers come from. Before the first finished game, zombie games included, an
 * empty-state panel instead.
 */
@Composable
internal fun StatsOverview(analysis: StatsAnalysis, onOpenGroup: (StatsGroup) -> Unit) {
    if (analysis.isEmpty) {
        EmptyPanel()
        return
    }
    SummaryCard(analysis)
    ModesCard(analysis, onOpenGroup)
    OverviewRecentCard(analysis)
    SourcesFootnote()
}

/** Shown instead of the overview before the first finished game. */
@Composable
private fun EmptyPanel() {
    StatsCard(title = stringResource(R.string.stats_empty_title)) {
        Text(
            text = stringResource(R.string.stats_empty),
            style = MaterialTheme.typography.bodyMedium,
            color = themeColors.textSecondary,
        )
    }
}

// ---------------------------------------------------------------- summary

@Composable
private fun SummaryCard(analysis: StatsAnalysis) {
    val summary = remember(analysis) { analysis.summary() }
    val pace = remember(analysis) { analysis.pace() }
    StatsCard(title = stringResource(R.string.stats_summary_title)) {
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            val last30 = (if (summary.gamesLast30DaysAtLeast) "≥ " else "") + countText(summary.gamesLast30Days.toLong())
            Kpi(
                label = stringResource(R.string.stats_kpi_games),
                value = countText(summary.games),
                caption = stringResource(R.string.stats_kpi_last_30_days, last30),
                modifier = Modifier.weight(1f),
            )
            Kpi(
                label = stringResource(R.string.stats_kpi_win_rate),
                value = percentText(summary.winRate),
                caption = summary.recentWinRate?.let {
                    stringResource(R.string.stats_kpi_last_games, summary.recentGames, percentOf(it))
                },
                modifier = Modifier.weight(1f),
            )
            val earlier = summary.earlierUnassistedShare
            Kpi(
                label = stringResource(R.string.stats_kpi_unassisted),
                value = percentText(summary.unassistedShare),
                caption = when {
                    earlier != null -> stringResource(R.string.stats_kpi_before, percentOf(earlier))
                    summary.recentWins > 0 -> stringResource(R.string.stats_kpi_last_wins, summary.recentWins)
                    else -> null
                },
                modifier = Modifier.weight(1f),
            )
        }
        Spacer(Modifier.height(12.dp))
        Hairline()
        Spacer(Modifier.height(10.dp))
        PaceBlock(pace)
        Caption(stringResource(R.string.stats_summary_rule))
    }
}

/** A tile of the summary: [label], a large [value] and an optional [caption]; read out as one item. */
@Composable
private fun Kpi(label: String, value: String, caption: String?, modifier: Modifier = Modifier) {
    val colors = themeColors
    Column(modifier.semantics(mergeDescendants = true) {}) {
        Text(text = label, style = StatsType.caption, color = colors.textSecondary, maxLines = 1)
        Text(text = value, style = StatsType.kpiValue, color = colors.textPrimary, maxLines = 1)
        if (caption != null) Text(text = caption, style = StatsType.caption, color = colors.textMuted)
    }
}

/** The pace headline: how many sizes got faster, then the change per size; or why there is none. */
@Composable
private fun PaceBlock(pace: PaceHeadline) {
    val colors = themeColors
    if (pace.deltas.isEmpty()) {
        Text(text = stringResource(R.string.stats_pace_empty_title), style = StatsType.paceHead, color = colors.textMuted)
        Caption(stringResource(R.string.stats_pace_empty, StatsAnalysis.PACE_N, StatsAnalysis.PACE_DAYS))
        return
    }
    val head = if (pace.faster > 0) {
        quantityString(R.plurals.stats_pace_faster, pace.compared, pace.faster, pace.compared)
    } else {
        quantityString(R.plurals.stats_pace_none, pace.compared, pace.compared)
    }
    Text(text = head, style = StatsType.paceHead, color = colors.textPrimary)
    WrapRow(Modifier.padding(top = 4.dp), horizontalGap = 12.dp, verticalGap = 4.dp) {
        for (delta in pace.deltas) PaceDeltaText(delta)
    }
    Caption(stringResource(R.string.stats_pace_rule, StatsAnalysis.PACE_N, StatsAnalysis.PACE_DAYS))
}

/** "Mała ▼ −27%": the arrow and the change in the good or bad colour, so colour is never the only cue. */
@Composable
private fun PaceDeltaText(delta: PaceDelta) {
    val colors = themeColors
    val name = stringResource(boardNameRes(delta.size))
    val (arrow, color) = when (delta.trend) {
        PaceTrend.FASTER -> "▼" to colors.success
        PaceTrend.SLOWER -> "▲" to colors.danger
        PaceTrend.FLAT -> "•" to colors.textMuted
    }
    val text = buildAnnotatedString {
        append(name)
        append(' ')
        withStyle(SpanStyle(color = color)) { append("$arrow ${deltaText(delta.change)}") }
    }
    Text(text = text, style = StatsType.table, color = colors.textPrimary)
}

// ---------------------------------------------------------------- modes

@Composable
private fun ModesCard(analysis: StatsAnalysis, onOpenGroup: (StatsGroup) -> Unit) {
    val colors = themeColors
    val modes = remember(analysis) { analysis.modes() }
    val winsHeader = stringResource(R.string.stats_col_wins)
    val noValue = stringResource(R.string.stats_no_value)
    val rateWidth = columnWidth(
        winsHeader,
        modes.map { if (it.played == 0L) noValue else percentText(it.winRate) },
        valueStyle = StatsType.modeRate,
    )
    StatsCard(title = stringResource(R.string.stats_modes_title)) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(bottom = 2.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Spacer(Modifier.weight(1f))
            Text(
                text = winsHeader,
                style = StatsType.tableHeader,
                color = colors.textMuted,
                textAlign = TextAlign.End,
                maxLines = 1,
                modifier = Modifier.width(rateWidth),
            )
            Text(
                text = stringResource(R.string.stats_col_trend),
                style = StatsType.tableHeader,
                color = colors.textMuted,
                maxLines = 1,
                modifier = Modifier.width(ModeTrendColumn),
            )
            Spacer(Modifier.width(ModeChevronColumn))
        }
        for (row in modes) ModeRowView(row, rateWidth) { onOpenGroup(row.group) }
        Caption(stringResource(R.string.stats_modes_rule, StatsAnalysis.RATE_WINDOW))
    }
}

private val ModeTrendColumn = 64.dp
private val ModeChevronColumn = 12.dp

/**
 * A mode: name, games and the headline under it, the all-time win rate in a column [rateWidth] wide
 * and the sparkline of the rolling win rate. A mode without games is muted ("brak gier") and still
 * opens its screen.
 */
@Composable
private fun ModeRowView(row: ModeRow, rateWidth: Dp, onClick: () -> Unit) {
    val colors = themeColors
    val empty = row.played == 0L
    val sub = if (empty) {
        stringResource(R.string.stats_mode_no_games)
    } else {
        val games = quantityString(R.plurals.stats_games_count, countForPlural(row.played), countText(row.played))
        val headline = row.headline?.let { headlineText(it) }
        if (headline == null) games else "$games · $headline"
    }
    Column(Modifier.fillMaxWidth()) {
        Hairline()
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .clickable(role = Role.Button, onClick = onClick)
                .heightIn(min = 44.dp)
                .padding(vertical = 9.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(Modifier.weight(1f)) {
                Text(
                    text = stringResource(statsGroupNameRes(row.group)),
                    style = StatsType.modeName,
                    color = if (empty) colors.textMuted else colors.textPrimary,
                )
                Text(text = sub, style = StatsType.caption, color = colors.textSecondary)
            }
            Text(
                text = if (empty) stringResource(R.string.stats_no_value) else percentText(row.winRate),
                style = StatsType.modeRate,
                color = if (empty) colors.textMuted else colors.textPrimary,
                textAlign = TextAlign.End,
                maxLines = 1,
                modifier = Modifier.width(rateWidth),
            )
            Box(Modifier.width(ModeTrendColumn), contentAlignment = Alignment.CenterStart) {
                if (!empty) ModeTrend(row.trend)
            }
            Text(
                text = "›",
                style = StatsType.cardTitle,
                color = colors.textMuted,
                textAlign = TextAlign.End,
                modifier = Modifier.width(ModeChevronColumn),
            )
        }
    }
}

/** The sparkline of a mode, or a muted word on why there is none. */
@Composable
private fun ModeTrend(trend: ShareTrend) {
    val colors = themeColors
    when (trend) {
        is ShareTrend.Line -> {
            val description = stringResource(
                R.string.stats_desc_share,
                stringResource(R.string.stats_col_trend),
                percentText(trend.latest),
            )
            Sparkline(trend.points, Modifier.semantics { contentDescription = description })
        }
        is ShareTrend.TooFew -> Text(
            text = stringResource(R.string.stats_spark_few, trend.have),
            style = StatsType.tableHeader,
            color = colors.textMuted,
        )
        ShareTrend.NoHistory -> Text(
            text = stringResource(R.string.stats_spark_no_history),
            style = StatsType.tableHeader,
            color = colors.textMuted,
        )
    }
}

/** The text after the game count of a mode row. */
@Composable
private fun headlineText(headline: ModeHeadline): String = when (headline) {
    is ModeHeadline.Median -> stringResource(
        R.string.stats_mode_median,
        stringResource(boardNameRes(headline.size)),
        formatDuration(headline.millis),
    )
    is ModeHeadline.Record -> stringResource(
        R.string.stats_mode_record,
        stringResource(boardNameRes(headline.size)),
        formatDuration(headline.millis),
    )
    is ModeHeadline.CampaignDone -> stringResource(R.string.stats_mode_campaign, headline.completed, headline.total)
    is ModeHeadline.ZombieBest -> stringResource(
        R.string.stats_mode_zombie,
        headline.level,
        headline.maxLevel,
        stringResource(boardNameRes(headline.size)),
    )
}

/** [count] as the quantity of a plural string. */
internal fun countForPlural(count: Long): Int = count.coerceIn(0L, Int.MAX_VALUE.toLong()).toInt()

// ---------------------------------------------------------------- recent games and footnote

/** The last [StatsAnalysis.RECENT_SHORT] games, with a button that shows [StatsAnalysis.RECENT_GAMES]. */
@Composable
private fun OverviewRecentCard(analysis: StatsAnalysis) {
    var showAll by rememberSaveable { mutableStateOf(false) }
    val limit = if (showAll) StatsAnalysis.RECENT_GAMES else StatsAnalysis.RECENT_SHORT
    val games = remember(analysis, limit) { analysis.recentGames(limit) }
    if (games.isEmpty()) return
    val colors = themeColors
    StatsCard(title = stringResource(R.string.stats_recent_section)) {
        RecentGamesList(games)
        if (analysis.historySize > StatsAnalysis.RECENT_SHORT) {
            Text(
                text = stringResource(if (showAll) R.string.stats_recent_less else R.string.stats_recent_more),
                style = MaterialTheme.typography.labelLarge,
                color = colors.primary,
                modifier = Modifier
                    .clickable(role = Role.Button) { showAll = !showAll }
                    .heightIn(min = 44.dp)
                    .padding(top = 12.dp, end = 12.dp),
            )
        }
    }
}

/** "Skąd liczby": which numbers are all-time and which come from the history. */
@Composable
private fun SourcesFootnote() {
    val title = stringResource(R.string.stats_sources_title)
    val rule = stringResource(R.string.stats_sources_rule, GameStats.MAX_HISTORY)
    Text(
        text = buildAnnotatedString {
            withStyle(SpanStyle(fontWeight = FontWeight.SemiBold)) { append(title) }
            append(' ')
            append(rule)
        },
        style = StatsType.caption,
        color = themeColors.textMuted,
        modifier = Modifier.padding(horizontal = 4.dp),
    )
}
