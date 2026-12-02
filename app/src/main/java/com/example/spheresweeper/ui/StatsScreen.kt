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
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.example.spheresweeper.R
import com.example.spheresweeper.logic.BoardSize
import com.example.spheresweeper.logic.Branch
import com.example.spheresweeper.logic.Campaign
import com.example.spheresweeper.logic.GameMode
import com.example.spheresweeper.logic.GameRecord
import com.example.spheresweeper.logic.GameStats
import com.example.spheresweeper.logic.HelpTotals
import com.example.spheresweeper.logic.StatsTotals
import com.example.spheresweeper.logic.ZombieProgress
import com.example.spheresweeper.logic.ZombieRecord
import com.example.spheresweeper.ui.theme.numberTextStyle
import com.example.spheresweeper.ui.theme.themeColors
import java.text.DateFormat
import java.util.Date
import kotlin.math.roundToInt

/**
 * Statistics of finished games: a free-play section with the cards of each board size, sections of
 * the free games on hard boards per hardness and board size, a section of the "Esencja" games per
 * board size and sections of the "Esencja" games on hard boards per hardness (each shown only once
 * such a game is finished), a campaign section with
 * one card per branch (the trunk is a card of its own) and a section of frozen puzzles with one card
 * per board size. Then the zombie pursuit ([zombieProgress]), one card per board size with a game,
 * shown only once such a game is finished, and the last [RECENT_GAMES] finished games, newest first.
 * Only sizes and branches with at least one finished game get a card; a section without any shows a
 * short note, and with no games at all, zombie games included, the screen shows a single empty-state
 * panel. Back, including the system back, calls [onBack].
 * A free size has a card for boards with walls and one for boards without, and a card of every board
 * while that one still counts games neither of them does ([GameStats.earlierGames]). The best time of
 * the card of every plain board also counts [bestTimes], the per-size records kept before the cards of
 * walls ([GameStats.bestTimesMergedWith]).
 */
@Composable
fun StatsScreen(
    stats: GameStats,
    bestTimes: Map<BoardSize, Long>,
    zombieProgress: ZombieProgress,
    onBack: () -> Unit,
) {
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
                    if (stats.isEmpty && zombieProgress.totalPlayed == 0L) {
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
                        ZombieSection(zombieProgress)
                        RecentGamesSection(stats)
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
                help = stats.freeHelp(size, essence, hardness, walls),
            )
            Spacer(Modifier.height(10.dp))
        }
        if (stats.earlierGames(size, essence, hardness) > 0) {
            TotalsCard(
                name = stringResource(R.string.stats_all_boards, sizeName),
                accent = accent,
                totals = stats.freeTotals(size, essence, hardness),
                bestTimeMillis = allBoardsBest(size),
                help = stats.freeHelp(size, essence, hardness),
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
            help = stats.help(branch),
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
                help = stats.frozenHelp(size, hard),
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
 * Zombie pursuit, one card per board size with a finished pursuit; the section shows only once such a
 * game is finished. Zombie games never count in the other sections ([ZombieProgress]).
 */
@Composable
private fun ColumnScope.ZombieSection(zombieProgress: ZombieProgress) {
    val colors = themeColors
    val sizes = BoardSize.values()
    val played = sizes.indices.filter { zombieProgress.record(sizes[it]).played > 0 }
    if (played.isEmpty()) return
    Spacer(Modifier.height(10.dp))
    StatsSectionTitle(stringResource(R.string.zombie_section))
    for (index in played) {
        val size = sizes[index]
        ZombieCard(
            name = stringResource(boardNameRes(size)),
            accent = boardAccent(index, sizes.size, colors),
            record = zombieProgress.record(size),
        )
        Spacer(Modifier.height(10.dp))
    }
}

/**
 * The last [RECENT_GAMES] finished games ([GameStats.recentGames]), newest first, one compact row each
 * in a single panel; the section shows only while the history holds a game.
 */
@Composable
private fun ColumnScope.RecentGamesSection(stats: GameStats) {
    val games = stats.recentGames(RECENT_GAMES)
    if (games.isEmpty()) return
    val colors = themeColors
    Spacer(Modifier.height(10.dp))
    StatsSectionTitle(stringResource(R.string.stats_recent_section))
    // Date and time in the device's locale, short style.
    val dateFormat = remember(LocalConfiguration.current) { DateFormat.getDateTimeInstance(DateFormat.SHORT, DateFormat.SHORT) }
    StatsCard(accent = colors.primary) {
        for (i in games.indices) {
            if (i > 0) {
                Spacer(Modifier.height(8.dp))
                Box(
                    Modifier
                        .fillMaxWidth()
                        .height(1.dp)
                        .background(colors.primary.copy(alpha = 0.2f)),
                )
                Spacer(Modifier.height(8.dp))
            }
            RecentGameRow(games[i], dateFormat.format(Date(games[i].finishedAt)))
        }
    }
}

/**
 * One finished [game]: what was played and [date] on the first line, then the result, the time and
 * the hints and lives the game took (each only when above 0). Read out as one item by screen readers.
 */
@Composable
private fun RecentGameRow(game: GameRecord, date: String) {
    val colors = themeColors
    val time = game.timeMillis?.let { formatDuration(it) } ?: stringResource(R.string.stats_no_value)
    val details = mutableListOf(
        stringResource(if (game.won) R.string.stats_result_won else R.string.stats_result_lost),
        stringResource(R.string.stats_recent_time, time),
    )
    if (game.hintsUsed > 0) details.add(stringResource(R.string.stats_recent_hints, game.hintsUsed))
    if (game.livesLost > 0) details.add(stringResource(R.string.stats_recent_lives, game.livesLost))
    Column(
        Modifier
            .fillMaxWidth()
            .semantics(mergeDescendants = true) {},
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(
                text = gameModeLabel(game.mode),
                style = MaterialTheme.typography.bodyMedium,
                color = colors.textPrimary,
                modifier = Modifier.weight(1f),
            )
            Spacer(Modifier.width(8.dp))
            Text(text = date, style = MaterialTheme.typography.bodySmall, color = colors.textMuted)
        }
        Text(
            text = details.joinToString(" · "),
            style = MaterialTheme.typography.bodySmall,
            color = if (game.won) colors.textSecondary else colors.textMuted,
        )
    }
}

/**
 * What a game was played on: a free game by its board size, walls, hardness (above 0) and the
 * "Esencja" mode; a campaign level by its branch and place in it, as in "Walls · 7/20"; a frozen puzzle
 * by its board size and the hard tier.
 */
@Composable
private fun gameModeLabel(mode: GameMode): String = when (mode) {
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

/**
 * Panel of one card of the statistics: [accent] tints it the way the menu tints its board cards; the
 * text stays in the theme's text colours.
 */
@Composable
private fun StatsCard(accent: Color, content: @Composable ColumnScope.() -> Unit) {
    val shape = RoundedCornerShape(18.dp)
    val colors = themeColors
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(shape)
            .background(colors.panel.copy(alpha = CARD_PANEL_ALPHA))
            .background(Brush.horizontalGradient(listOf(accent.copy(alpha = 0.16f), accent.copy(alpha = 0f))))
            .border(1.dp, accent.copy(alpha = 0.45f), shape)
            .padding(horizontal = 16.dp, vertical = 14.dp),
        content = content,
    )
}

/**
 * Top of a card: [name] with [played] games and [wins] and the win rate on the right; [note], when not
 * null, as a muted line under the games.
 */
@Composable
private fun CardHeader(name: String, played: Int, wins: Int, note: String? = null) {
    val colors = themeColors
    val percent = if (played > 0) (wins.toDouble() / played * 100).roundToInt() else 0
    val rateDescription = stringResource(R.string.stats_win_rate_desc, percent)
    Row(verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) {
            Text(text = name, style = MaterialTheme.typography.titleMedium, color = colors.textPrimary)
            Text(
                text = stringResource(R.string.stats_games_wins, played, wins),
                style = MaterialTheme.typography.bodySmall,
                color = colors.textSecondary,
            )
            if (note != null) {
                Text(text = note, style = MaterialTheme.typography.bodySmall, color = colors.textMuted)
            }
        }
        Spacer(Modifier.width(8.dp))
        Text(
            text = stringResource(R.string.stats_win_rate, percent),
            style = numberTextStyle(20f, colors.gold),
            modifier = Modifier.semantics { contentDescription = rateDescription },
        )
    }
}

/**
 * Totals of one board size or branch, sized for a phone width: the name with games and wins and the
 * win rate on the right, then best time, average winning time, current and best streak in a
 * two-by-two grid. Every won game with a time counts in the times, with a hint or a lost life or not;
 * when some wins have no time ([StatsTotals.untimedWins], an "Esencja" game the autopilot finished
 * before the player's first move), a line tells how many of the wins the times are taken over.
 * [bestTimeMillis] is the best time to show, null for none. [help], once it counts a game, adds a line
 * of the wins with help and the hints and lives the games took, and a note when it covers only the last
 * games of [totals] ([HelpTotals.games]). [accent] tints the card the way the menu tints its board
 * cards; the text stays in the theme's text colours.
 */
@Composable
private fun TotalsCard(name: String, accent: Color, totals: StatsTotals, bestTimeMillis: Long?, help: HelpTotals) {
    val colors = themeColors
    val none = stringResource(R.string.stats_no_value)
    StatsCard(accent) {
        CardHeader(
            name = name,
            played = totals.played,
            wins = totals.wins,
            note = if (totals.timedWins < totals.wins) {
                stringResource(R.string.stats_record_wins, totals.timedWins, totals.wins)
            } else {
                null
            },
        )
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
        if (help.games > 0) {
            Spacer(Modifier.height(8.dp))
            Text(
                text = stringResource(R.string.stats_help, help.assistedWins, help.hintsUsed, help.livesLost),
                style = MaterialTheme.typography.bodySmall,
                color = colors.textSecondary,
            )
            if (help.games < totals.played) {
                Text(
                    text = stringResource(R.string.stats_help_recent, help.games, totals.played),
                    style = MaterialTheme.typography.bodySmall,
                    color = colors.textMuted,
                )
            }
        }
    }
}

/**
 * Zombie pursuits of one board size ([record]): the name with games and wins and the win rate on the
 * right, then the level the next game is played at and the highest level survived. [accent] as in
 * [TotalsCard].
 */
@Composable
private fun ZombieCard(name: String, accent: Color, record: ZombieRecord) {
    StatsCard(accent) {
        CardHeader(name = name, played = record.played, wins = record.wins)
        Spacer(Modifier.height(10.dp))
        StatRow(
            R.string.stats_zombie_next_level,
            stringResource(R.string.stats_zombie_level_value, record.level, ZombieProgress.MAX_LEVEL),
            R.string.stats_zombie_best_level,
            if (record.bestLevel > 0) record.bestLevel.toString() else stringResource(R.string.stats_no_value),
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

/** Games the section of recent games shows. */
private const val RECENT_GAMES = 20
