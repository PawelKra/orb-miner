package com.example.spheresweeper.ui.stats

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.example.spheresweeper.R
import com.example.spheresweeper.logic.Branch
import com.example.spheresweeper.logic.StatsAnalysis
import com.example.spheresweeper.logic.StatsScope
import com.example.spheresweeper.logic.ZombieProgress
import com.example.spheresweeper.ui.boardNameRes
import com.example.spheresweeper.ui.branchNameRes

// ---------------------------------------------------------------- campaign

/**
 * The campaign: the "Gałęzie" table ([onOpenBranch] opens a branch), a note on why there is no time
 * chart, and win rate and self-reliance over every campaign game of the history. Levels differ, so
 * there is no loss-timing card either: a level rarely has the wins a typical time needs.
 */
@Composable
internal fun CampaignStats(analysis: StatsAnalysis, onOpenBranch: (Branch) -> Unit) {
    val rows = remember(analysis) { analysis.branches() }
    if (rows.isEmpty()) {
        StatsCard(title = null) { Note(stringResource(R.string.stats_campaign_empty)) }
        return
    }
    val palette = chartPalette
    // The "bez pom." header carries the history dot when a share comes from the history.
    val fromHistory = rows.any { it.unassistedFromHistory }
    val gamesHeader = stringResource(R.string.stats_col_games)
    val winsHeader = stringResource(R.string.stats_col_wins)
    val unassistedHeader = stringResource(R.string.stats_col_unassisted)
    val completedHeader = stringResource(R.string.stats_col_completed)
    val completed = rows.map { stringResource(R.string.campaign_fraction, it.completed, it.levelCount) }
    val gamesWidth = columnWidth(gamesHeader, rows.map { it.played.toString() })
    val winsWidth = columnWidth(winsHeader, rows.map { percentText(it.winRate) })
    val unassistedWidth = columnWidth(
        unassistedHeader,
        rows.map { percentText(it.unassistedShare) },
        headerExtra = if (fromHistory) HeaderDotWidth else 0.dp,
    )
    val completedWidth = columnWidth(completedHeader, completed)
    StatsCard(title = stringResource(R.string.stats_branches_title), source = StatsSource.AllTime) {
        TableHeader {
            HeaderCell(stringResource(R.string.stats_col_branch), null)
            HeaderCell(gamesHeader, gamesWidth)
            HeaderCell(winsHeader, winsWidth)
            HeaderCell(unassistedHeader, unassistedWidth, historyDot = fromHistory)
            HeaderCell(completedHeader, completedWidth)
            Spacer(Modifier.width(ChevronColumn))
        }
        rows.forEachIndexed { i, row ->
            TableRow(onClick = { onOpenBranch(row.branch) }) {
                NameCell(stringResource(branchNameRes(row.branch)), rate = row.winRate, barColor = palette.accent)
                ValueCell(row.played.toString(), gamesWidth)
                RateCell(row.winRate, winsWidth)
                ValueCell(percentText(row.unassistedShare), unassistedWidth)
                ValueCell(completed[i], completedWidth)
                ChevronCell()
            }
        }
        Caption(stringResource(R.string.stats_branches_rule))
    }
    Note(stringResource(R.string.stats_campaign_no_time))
    RateAndSelfCard(analysis, StatsScope.Levels())
}

/**
 * One campaign [branch]: all-time games, win rate and best streak, the "Poziomy" table of the history
 * (tries, wins and best time per level number) and win rate and self-reliance of the branch.
 */
@Composable
internal fun BranchStats(analysis: StatsAnalysis, branch: Branch) {
    val detail = remember(analysis, branch) { analysis.branchDetail(branch) }
    val t = detail.totals
    StatsCard(title = stringResource(branchNameRes(branch)), source = StatsSource.AllTime) {
        StatGrid(
            listOf(
                stringResource(R.string.stats_kpi_games) to t.played.toString(),
                stringResource(R.string.stats_cell_wins) to percentText(t.winRate),
                stringResource(R.string.stats_best_streak) to t.bestStreak.toString(),
            ),
        )
    }
    StatsCard(title = stringResource(R.string.stats_levels_title), source = StatsSource.History(analysis.historySize)) {
        if (detail.levels.isEmpty()) {
            Note(stringResource(R.string.stats_branch_no_history))
        } else {
            val triesHeader = stringResource(R.string.stats_col_tries)
            val winsHeader = stringResource(R.string.stats_col_wins)
            val bestHeader = stringResource(R.string.stats_col_best_time)
            // Tries of the most tried level are bold, so the column is measured in the bold style.
            val triesWidth = columnWidth(triesHeader, detail.levels.map { it.tries.toString() }, valueStyle = StatsType.tableBold)
            val winsWidth = columnWidth(winsHeader, detail.levels.map { it.wins.toString() })
            val bestWidth = columnWidth(bestHeader, detail.levels.map { durationText(it.bestMillis) })
            TableHeader {
                HeaderCell(stringResource(R.string.stats_col_level), null)
                HeaderCell(triesHeader, triesWidth)
                HeaderCell(winsHeader, winsWidth)
                HeaderCell(bestHeader, bestWidth)
            }
            for (level in detail.levels) {
                TableRow {
                    NameCell(stringResource(R.string.campaign_fraction, level.number, detail.levelCount), bold = level.mostTried)
                    ValueCell(level.tries.toString(), triesWidth, bold = level.mostTried)
                    ValueCell(level.wins.toString(), winsWidth)
                    ValueCell(durationText(level.bestMillis), bestWidth)
                }
            }
            Caption(stringResource(R.string.stats_levels_rule))
        }
    }
    RateAndSelfCard(analysis, StatsScope.Levels(branch))
}

// ---------------------------------------------------------------- zombie

/**
 * Zombie pursuit, totals only: per board size the games, the win rate and the level meter (the next
 * game's level, the best survived level outlined). Pursuit keeps no list of games, so no charts.
 */
@Composable
internal fun ZombieStats(analysis: StatsAnalysis) {
    val rows = remember(analysis) { analysis.zombieRows() }
    if (rows.isEmpty()) {
        StatsCard(title = null) { Note(stringResource(R.string.stats_zombie_empty)) }
        return
    }
    val palette = chartPalette
    val gamesHeader = stringResource(R.string.stats_col_games)
    val winsHeader = stringResource(R.string.stats_col_wins)
    val gamesWidth = columnWidth(gamesHeader, rows.map { it.record.played.toString() })
    val winsWidth = columnWidth(winsHeader, rows.map { percentText(it.winRate) })
    StatsCard(title = stringResource(R.string.stats_boards_title), source = StatsSource.AllTime) {
        TableHeader {
            HeaderCell(stringResource(R.string.stats_col_board), null)
            HeaderCell(gamesHeader, gamesWidth)
            HeaderCell(winsHeader, winsWidth)
            HeaderCell(stringResource(R.string.stats_col_zombie_level), ZombieLevelColumn)
            Spacer(Modifier.width(ChevronColumn))
        }
        for (row in rows) {
            val record = row.record
            val meter = stringResource(
                R.string.stats_zombie_meter_desc,
                record.level,
                ZombieProgress.MAX_LEVEL,
                record.bestLevel,
            )
            TableRow {
                NameCell(stringResource(boardNameRes(row.size)), rate = row.winRate, barColor = palette.accent)
                ValueCell(record.played.toString(), gamesWidth)
                RateCell(row.winRate, winsWidth)
                Row(
                    modifier = Modifier
                        .width(ZombieLevelColumn)
                        .semantics(mergeDescendants = true) { contentDescription = meter },
                    horizontalArrangement = Arrangement.End,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    ZombieMeter(record.level, record.bestLevel, Modifier.size(width = 62.dp, height = 9.dp))
                    Spacer(Modifier.width(4.dp))
                    ValueCell(record.level.toString(), 20.dp, bold = true)
                }
                Spacer(Modifier.width(ChevronColumn))
            }
        }
        WrapRow(Modifier.padding(top = 8.dp), horizontalGap = 14.dp, verticalGap = 4.dp) {
            LegendSquare(stringResource(R.string.stats_zombie_next_level), palette.accent)
            LegendSquare(stringResource(R.string.stats_zombie_best_level), palette.record, outline = true)
        }
        Caption(stringResource(R.string.stats_zombie_no_history))
    }
}

/** Width of the zombie "poziom" column: a 62 dp meter, a 4 dp gap and the level number. */
private val ZombieLevelColumn = 86.dp
