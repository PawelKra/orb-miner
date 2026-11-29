package com.example.spheresweeper.ui

import androidx.activity.compose.BackHandler
import androidx.annotation.StringRes
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.example.spheresweeper.R
import com.example.spheresweeper.logic.BoardSize
import com.example.spheresweeper.logic.Branch
import com.example.spheresweeper.logic.GameStats
import com.example.spheresweeper.logic.StatsTotals
import com.example.spheresweeper.ui.theme.numberTextStyle
import com.example.spheresweeper.ui.theme.themeColors
import kotlin.math.roundToInt

/**
 * Statistics of finished games: a free-play section with the cards of each board size, sections of
 * the free games on hard boards per hardness and board size, a section of the "Esencja" games per
 * board size and sections of the "Esencja" games on hard boards per hardness (each shown only once
 * such a game is finished), a campaign section with
 * one card per branch (the trunk is a card of its own) and a section of frozen puzzles with one card
 * per board size. Only sizes and branches with at least one finished game get a card; a section
 * without any shows a short note, and with no games at all the screen shows a single empty-state
 * panel. Back, including the system back, calls [onBack].
 * A free size has a card for boards with walls and one for boards without, and a card of every board
 * while that one still counts games neither of them does ([GameStats.earlierGames]). The best time of
 * the card of every plain board also counts [bestTimes], the per-size records kept before the cards of
 * walls ([GameStats.bestTimesMergedWith]).
 */
@Composable
fun StatsScreen(stats: GameStats, bestTimes: Map<BoardSize, Long>, onBack: () -> Unit) {
    BackHandler(onBack = onBack)

    Box(Modifier.fillMaxSize()) {
        ThemeBackground()
        Column(
            Modifier
                .fillMaxSize()
                .windowInsetsPadding(WindowInsets.safeDrawing),
        ) {
            StatsTopBar(onBack = onBack)
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f)
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = 20.dp, vertical = 8.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                Column(
                    Modifier
                        .widthIn(max = 560.dp)
                        .fillMaxWidth(),
                ) {
                    if (stats.isEmpty) {
                        EmptyPanel()
                    } else {
                        FreeSection(stats, bestTimes)
                        Spacer(Modifier.height(20.dp))
                        val freeName = stringResource(R.string.menu_free_play)
                        for (level in 1..BoardSize.HARD_LEVELS) {
                            val title = stringResource(
                                R.string.stats_hard_section, freeName, stringResource(hardnessNameRes(level)),
                            )
                            OptionalSizeSection(title, stats, essence = false, hardness = level)
                        }
                        val essenceName = stringResource(R.string.stats_essence_section)
                        OptionalSizeSection(essenceName, stats, essence = true, hardness = 0)
                        for (level in 1..BoardSize.HARD_LEVELS) {
                            val title = stringResource(
                                R.string.stats_hard_section, essenceName, stringResource(hardnessNameRes(level)),
                            )
                            OptionalSizeSection(title, stats, essence = true, hardness = level)
                        }
                        CampaignSection(stats)
                        Spacer(Modifier.height(20.dp))
                        FrozenSection(stats)
                    }
                    Spacer(Modifier.height(16.dp))
                }
            }
        }
    }
}

@Composable
private fun StatsTopBar(onBack: () -> Unit) {
    val colors = themeColors
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        GlowIconButton(
            onClick = onBack,
            contentDescription = stringResource(R.string.action_back),
            accent = colors.secondary,
            icon = { drawBackIcon(it) },
        )
        Spacer(Modifier.width(14.dp))
        Text(
            text = stringResource(R.string.stats_title),
            style = MaterialTheme.typography.headlineSmall,
            color = colors.textPrimary,
            modifier = Modifier
                .weight(1f)
                .semantics { heading() },
        )
    }
}

/** Shown instead of both sections before the first finished game. */
@Composable
private fun EmptyPanel() {
    val shape = RoundedCornerShape(18.dp)
    val colors = themeColors
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(shape)
            .background(colors.panel.copy(alpha = CARD_PANEL_ALPHA))
            .border(1.dp, colors.primary.copy(alpha = 0.45f), shape)
            .padding(horizontal = 16.dp, vertical = 14.dp),
    ) {
        Text(
            text = stringResource(R.string.stats_empty_title),
            style = MaterialTheme.typography.titleMedium,
            color = colors.textPrimary,
            modifier = Modifier.semantics { heading() },
        )
        Spacer(Modifier.height(4.dp))
        Text(
            text = stringResource(R.string.stats_empty),
            style = MaterialTheme.typography.bodyMedium,
            color = colors.textSecondary,
        )
    }
}

@Composable
private fun ColumnScope.FreeSection(stats: GameStats, bestTimes: Map<BoardSize, Long>) {
    StatsSectionTitle(stringResource(R.string.menu_free_play))
    val best = stats.bestTimesMergedWith(bestTimes)
    if (BoardSize.values().none { stats.totals(it).played > 0 }) {
        SectionEmptyNote()
        return
    }
    Text(
        text = stringResource(R.string.stats_record_rule),
        style = MaterialTheme.typography.bodySmall,
        color = themeColors.textMuted,
        modifier = Modifier
            .fillMaxWidth()
            .padding(start = 4.dp, bottom = 10.dp),
    )
    SizeCards(stats, essence = false, hardness = 0) { best[it] }
}

/**
 * Free games of one kind kept apart from the plain free games, the cards of each board size as in
 * [SizeCards]: the "Esencja" games ([essence]), or the games on hard boards of one [hardness], with or
 * without the autopilot. The section titled [title] shows only once such a game is finished, so a
 * player who never tried the mode or the hardness does not see it.
 */
@Composable
private fun ColumnScope.OptionalSizeSection(title: String, stats: GameStats, essence: Boolean, hardness: Int) {
    if (BoardSize.values().none { stats.freeTotals(it, essence, hardness).played > 0 }) return
    StatsSectionTitle(title)
    SizeCards(stats, essence, hardness) { stats.freeTotals(it, essence, hardness).bestTimeMillis }
    Spacer(Modifier.height(10.dp))
}

/**
 * Cards of the free games of [essence] and [hardness], per board size with a finished game: boards with
 * walls, boards without, and every board while that row still counts games neither of the others does
 * ([GameStats.earlierGames]), with [allBoardsBest] as its best time.
 */
@Composable
private fun ColumnScope.SizeCards(
    stats: GameStats,
    essence: Boolean,
    hardness: Int,
    allBoardsBest: (BoardSize) -> Long?,
) {
    val colors = themeColors
    val sizes = BoardSize.values()
    for (index in sizes.indices) {
        val size = sizes[index]
        if (stats.freeTotals(size, essence, hardness).played == 0) continue
        val sizeName = stringResource(boardNameRes(size))
        val accent = boardAccent(index, sizes.size, colors)
        for (walls in listOf(true, false)) {
            val totals = stats.freeTotals(size, essence, hardness, walls)
            if (totals.played == 0) continue
            TotalsCard(
                name = stringResource(if (walls) R.string.stats_with_walls else R.string.stats_without_walls, sizeName),
                accent = accent,
                totals = totals,
                bestTimeMillis = totals.bestTimeMillis,
            )
            Spacer(Modifier.height(10.dp))
        }
        if (stats.earlierGames(size, essence, hardness) > 0) {
            TotalsCard(
                name = stringResource(R.string.stats_all_boards, sizeName),
                accent = accent,
                totals = stats.freeTotals(size, essence, hardness),
                bestTimeMillis = allBoardsBest(size),
            )
            Spacer(Modifier.height(10.dp))
        }
    }
}

@Composable
private fun ColumnScope.CampaignSection(stats: GameStats) {
    StatsSectionTitle(stringResource(R.string.campaign_title))
    val colors = themeColors
    val branches = Branch.values().filter { stats.totals(it).played > 0 }
    if (branches.isEmpty()) SectionEmptyNote()
    for (branch in branches) {
        TotalsCard(
            name = stringResource(branchNameRes(branch)),
            accent = branchAccent(branch, colors),
            totals = stats.totals(branch),
            bestTimeMillis = stats.totals(branch).bestTimeMillis,
        )
        Spacer(Modifier.height(10.dp))
    }
}

/**
 * Frozen puzzles, one card per board size, apart from the free games of the same size; the hard tier
 * follows with cards of its own once it has a game.
 */
@Composable
private fun ColumnScope.FrozenSection(stats: GameStats) {
    val colors = themeColors
    val sizes = BoardSize.values()
    val frozenName = stringResource(R.string.stats_frozen_section)
    for (hard in listOf(false, true)) {
        val played = sizes.indices.filter { stats.frozenTotals(sizes[it], hard).played > 0 }
        // The hard tier gets its own title, and only once it has a game.
        if (hard && played.isEmpty()) continue
        if (hard) {
            Spacer(Modifier.height(10.dp))
            StatsSectionTitle(
                stringResource(R.string.stats_hard_section, frozenName, stringResource(R.string.frozen_tier_hard)),
            )
        } else {
            StatsSectionTitle(frozenName)
        }
        if (played.isEmpty()) SectionEmptyNote()
        for (index in played) {
            val size = sizes[index]
            TotalsCard(
                name = stringResource(boardNameRes(size)),
                accent = boardAccent(index, sizes.size, colors),
                totals = stats.frozenTotals(size, hard),
                bestTimeMillis = stats.frozenTotals(size, hard).bestTimeMillis,
            )
            Spacer(Modifier.height(10.dp))
        }
    }
}

@Composable
private fun StatsSectionTitle(text: String) {
    Text(
        text = text.uppercase(),
        style = MaterialTheme.typography.titleSmall,
        color = themeColors.textMuted,
        modifier = Modifier
            .fillMaxWidth()
            .padding(start = 4.dp, bottom = 10.dp)
            .semantics { heading() },
    )
}

@Composable
private fun SectionEmptyNote() {
    Text(
        text = stringResource(R.string.stats_section_empty),
        style = MaterialTheme.typography.bodyMedium,
        color = themeColors.textMuted,
        modifier = Modifier
            .fillMaxWidth()
            .padding(start = 4.dp, bottom = 10.dp),
    )
}

/**
 * Totals of one board size or branch, sized for a phone width: the name with games and wins and the
 * win rate on the right, then best time, average winning time, current and best streak in a
 * two-by-two grid. When some wins have no time for the records ([StatsTotals.untimedWins]), a line
 * tells how many of the wins the times are taken over. [bestTimeMillis] is the best time to show, null
 * for none. [accent] tints the card the way the menu tints its board cards; the text stays in the
 * theme's text colours.
 */
@Composable
private fun TotalsCard(name: String, accent: Color, totals: StatsTotals, bestTimeMillis: Long?) {
    val shape = RoundedCornerShape(18.dp)
    val colors = themeColors
    val none = stringResource(R.string.stats_no_value)
    val percent = ((totals.winRate ?: 0.0) * 100).roundToInt()
    val rateDescription = stringResource(R.string.stats_win_rate_desc, percent)
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(shape)
            .background(colors.panel.copy(alpha = CARD_PANEL_ALPHA))
            .background(Brush.horizontalGradient(listOf(accent.copy(alpha = 0.16f), accent.copy(alpha = 0f))))
            .border(1.dp, accent.copy(alpha = 0.45f), shape)
            .padding(horizontal = 16.dp, vertical = 14.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text(text = name, style = MaterialTheme.typography.titleMedium, color = colors.textPrimary)
                Text(
                    text = stringResource(R.string.stats_games_wins, totals.played, totals.wins),
                    style = MaterialTheme.typography.bodySmall,
                    color = colors.textSecondary,
                )
                if (totals.timedWins < totals.wins) {
                    Text(
                        text = stringResource(R.string.stats_record_wins, totals.timedWins, totals.wins),
                        style = MaterialTheme.typography.bodySmall,
                        color = colors.textMuted,
                    )
                }
            }
            Spacer(Modifier.width(8.dp))
            Text(
                text = stringResource(R.string.stats_win_rate, percent),
                style = numberTextStyle(20f, colors.gold),
                modifier = Modifier.semantics { contentDescription = rateDescription },
            )
        }
        Spacer(Modifier.height(10.dp))
        StatRow(
            R.string.best_label, bestTimeMillis?.let { formatDuration(it) } ?: none,
            R.string.stats_average, totals.averageWinMillis?.let { formatDuration(it) } ?: none,
        )
        Spacer(Modifier.height(8.dp))
        StatRow(
            R.string.stats_streak, totals.currentStreak.toString(),
            R.string.stats_best_streak, totals.bestStreak.toString(),
        )
    }
}

/** Two labelled values side by side, each taking half of the card width. */
@Composable
private fun StatRow(@StringRes leftLabel: Int, leftValue: String, @StringRes rightLabel: Int, rightValue: String) {
    Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        StatCell(stringResource(leftLabel), leftValue, Modifier.weight(1f))
        StatCell(stringResource(rightLabel), rightValue, Modifier.weight(1f))
    }
}

/** One labelled value of a [TotalsCard]; read out as one item by screen readers. */
@Composable
private fun StatCell(label: String, value: String, modifier: Modifier = Modifier) {
    val colors = themeColors
    Column(modifier.semantics(mergeDescendants = true) {}) {
        Text(text = label, style = MaterialTheme.typography.bodySmall, color = colors.textMuted)
        Text(text = value, style = numberTextStyle(16f, colors.textPrimary))
    }
}
