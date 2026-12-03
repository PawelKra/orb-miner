package com.example.spheresweeper.ui.stats

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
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
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.Saver
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.spheresweeper.R
import com.example.spheresweeper.logic.BoardFilter
import com.example.spheresweeper.logic.BoardGroup
import com.example.spheresweeper.logic.BoardSize
import com.example.spheresweeper.logic.Branch
import com.example.spheresweeper.logic.CampaignProgress
import com.example.spheresweeper.logic.GameStats
import com.example.spheresweeper.logic.StatsAnalysis
import com.example.spheresweeper.logic.StatsGroup
import com.example.spheresweeper.logic.ZombieProgress
import com.example.spheresweeper.ui.GlowIconButton
import com.example.spheresweeper.ui.ThemeBackground
import com.example.spheresweeper.ui.boardNameRes
import com.example.spheresweeper.ui.branchNameRes
import com.example.spheresweeper.ui.drawBackIcon
import com.example.spheresweeper.ui.hardnessNameRes
import com.example.spheresweeper.ui.theme.themeColors

/** A place inside the statistics screen. */
internal sealed class StatsDest {
    /** The overview: summary, modes and recent games. */
    object Overview : StatsDest()

    /** The screen of one mode of the "Tryby" card. */
    data class Group(val group: StatsGroup) : StatsDest()

    /** One board size of a mode with board sizes, under the mode's filter. */
    data class Size(val group: BoardGroup, val size: BoardSize) : StatsDest()

    /** One campaign branch. */
    data class BranchLevels(val branch: Branch) : StatsDest()

    /** A short text that names the place, for the saved back stack and the saved state of each place. */
    fun encode(): String = when (this) {
        Overview -> "o"
        is Group -> "g:${group.name}"
        is Size -> "s:${group.name}:${size.name}"
        is BranchLevels -> "b:${branch.name}"
    }

    companion object {
        /** The place [encode] wrote, or null for text it did not write. */
        fun decode(text: String): StatsDest? = runCatching {
            val parts = text.split(':')
            when (parts[0]) {
                "o" -> Overview
                "g" -> Group(StatsGroup.valueOf(parts[1]))
                "s" -> Size(BoardGroup.valueOf(parts[1]), BoardSize.valueOf(parts[2]))
                "b" -> BranchLevels(Branch.valueOf(parts[1]))
                else -> null
            }
        }.getOrNull()
    }
}

/** Saves the back stack as one text; a stack that cannot be read back starts at the overview. */
private val BackStackSaver = Saver<List<StatsDest>, String>(
    save = { stack -> stack.joinToString(";") { it.encode() } },
    restore = { text ->
        text.split(';').mapNotNull { StatsDest.decode(it) }.ifEmpty { listOf(StatsDest.Overview) }
    },
)

/** Saves a filter as "hardness,walls,hard" with walls n (every board), 1 or 0. */
private val FilterSaver = Saver<BoardFilter, String>(
    save = { f -> "${f.hardness},${f.walls?.let { if (it) "1" else "0" } ?: "n"},${if (f.hard) 1 else 0}" },
    restore = { text ->
        runCatching {
            val p = text.split(',')
            val walls = when (p[1]) {
                "1" -> true
                "0" -> false
                else -> null
            }
            BoardFilter(hardness = p[0].toInt(), walls = walls, hard = p[2] == "1")
        }.getOrNull() ?: BoardFilter()
    },
)

/**
 * Statistics of finished games, computed by [StatsAnalysis] from [stats], [zombieProgress] and
 * [campaignProgress]; [bestTimes] are the menu's per-size records, merged into the plain free rows.
 *
 * The overview leads to the screen of each mode, a mode with board sizes to the screen of one size and
 * the campaign to the screen of one branch. Back, the system back included, goes up one level, and from
 * the overview calls [onBack]. The filter of each mode and the scroll position of each open place
 * survive the way down and back and a recreation of the activity.
 */
@Composable
fun StatsScreen(
    stats: GameStats,
    bestTimes: Map<BoardSize, Long>,
    zombieProgress: ZombieProgress,
    campaignProgress: CampaignProgress,
    onBack: () -> Unit,
) {
    val best = bestTimes.toMap()
    val analysis = remember(stats, zombieProgress, campaignProgress, best) {
        StatsAnalysis(stats, zombieProgress, campaignProgress, System.currentTimeMillis(), best)
    }

    var stack by rememberSaveable(stateSaver = BackStackSaver) { mutableStateOf(listOf<StatsDest>(StatsDest.Overview)) }
    var freeFilter by rememberSaveable(stateSaver = FilterSaver) { mutableStateOf(BoardFilter()) }
    var essenceFilter by rememberSaveable(stateSaver = FilterSaver) { mutableStateOf(BoardFilter()) }
    var frozenFilter by rememberSaveable(stateSaver = FilterSaver) { mutableStateOf(BoardFilter()) }
    val holder = rememberSaveableStateHolder()

    val top = stack.last()
    val goUp: () -> Unit = {
        if (stack.size > 1) {
            holder.removeState(stack.last().encode())
            stack = stack.dropLast(1)
        } else {
            onBack()
        }
    }
    val open: (StatsDest) -> Unit = { dest -> stack = stack + dest }
    BackHandler(onBack = goUp)

    fun storedFilter(group: BoardGroup): BoardFilter = when (group) {
        BoardGroup.FREE -> freeFilter
        BoardGroup.ESSENCE -> essenceFilter
        BoardGroup.FROZEN -> frozenFilter
    }

    val setFilter: (BoardGroup, BoardFilter) -> Unit = { group, filter ->
        when (group) {
            BoardGroup.FREE -> freeFilter = filter
            BoardGroup.ESSENCE -> essenceFilter = filter
            BoardGroup.FROZEN -> frozenFilter = filter
        }
    }

    Box(Modifier.fillMaxSize()) {
        ThemeBackground()
        Column(
            Modifier
                .fillMaxSize()
                .windowInsetsPadding(WindowInsets.safeDrawing),
        ) {
            val (title, crumb) = titleAndCrumb(top, analysis) { storedFilter(it) }
            StatsTopBar(title = title, crumb = crumb, onBack = goUp)
            holder.SaveableStateProvider(top.encode()) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .weight(1f)
                        .verticalScroll(rememberScrollState())
                        .padding(horizontal = 20.dp, vertical = 8.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    Column(
                        modifier = Modifier
                            .widthIn(max = 560.dp)
                            .fillMaxWidth(),
                        verticalArrangement = Arrangement.spacedBy(CardGap),
                    ) {
                        when (top) {
                            StatsDest.Overview -> StatsOverview(analysis) { open(StatsDest.Group(it)) }
                            is StatsDest.Group -> when (val group = top.group) {
                                StatsGroup.CAMPAIGN -> CampaignStats(analysis) { open(StatsDest.BranchLevels(it)) }
                                StatsGroup.ZOMBIE -> ZombieStats(analysis)
                                else -> {
                                    val boards = boardGroupOf(group)
                                    BoardGroupStats(
                                        analysis = analysis,
                                        group = boards,
                                        filter = effectiveFilter(analysis, boards, storedFilter(boards)),
                                        onFilter = { setFilter(boards, it) },
                                        onOpenSize = { open(StatsDest.Size(boards, it)) },
                                    )
                                }
                            }
                            is StatsDest.Size -> BoardSizeStats(
                                analysis = analysis,
                                group = top.group,
                                size = top.size,
                                filter = effectiveFilter(analysis, top.group, storedFilter(top.group)),
                                onFilter = { setFilter(top.group, it) },
                            )
                            is StatsDest.BranchLevels -> BranchStats(analysis, top.branch)
                        }
                        Spacer(Modifier.height(4.dp))
                    }
                }
            }
        }
    }
}

/** The board group of a mode row with board sizes. */
private fun boardGroupOf(group: StatsGroup): BoardGroup = when (group) {
    StatsGroup.ESSENCE -> BoardGroup.ESSENCE
    StatsGroup.FROZEN -> BoardGroup.FROZEN
    else -> BoardGroup.FREE
}

/**
 * The filter a screen of [group] shows: [stored], unless its hardness (or tier) has no game while
 * another one has; then the lowest one with games, so the screen does not open on an empty table.
 */
private fun effectiveFilter(analysis: StatsAnalysis, group: BoardGroup, stored: BoardFilter): BoardFilter =
    if (group == BoardGroup.FROZEN) {
        val tiers = analysis.availableFrozenTiers()
        if (tiers.isEmpty() || stored.hard in tiers) stored else stored.copy(hard = false !in tiers)
    } else {
        val levels = analysis.availableHardness(group)
        if (levels.isEmpty() || stored.hardness in levels) stored else stored.copy(hardness = levels.min())
    }

/** Title of [dest] and the line above it naming where it was opened from (null on the overview). */
@Composable
private fun titleAndCrumb(dest: StatsDest, analysis: StatsAnalysis, filterOf: (BoardGroup) -> BoardFilter): Pair<String, String?> =
    when (dest) {
        StatsDest.Overview -> stringResource(R.string.stats_title) to null
        is StatsDest.Group -> stringResource(statsGroupNameRes(dest.group)) to stringResource(R.string.stats_title)
        is StatsDest.Size -> {
            val filter = effectiveFilter(analysis, dest.group, filterOf(dest.group))
            val level = if (dest.group == BoardGroup.FROZEN) {
                stringResource(tierNameRes(filter.hard))
            } else {
                stringResource(hardnessNameRes(filter.hardness))
            }
            stringResource(boardNameRes(dest.size)) to "${stringResource(boardGroupNameRes(dest.group))} · $level"
        }
        is StatsDest.BranchLevels -> stringResource(branchNameRes(dest.branch)) to stringResource(R.string.campaign_title)
    }

@Composable
private fun StatsTopBar(title: String, crumb: String?, onBack: () -> Unit) {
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
        Column(Modifier.weight(1f)) {
            if (crumb != null) {
                Text(
                    text = crumb,
                    style = StatsType.caption,
                    color = colors.textMuted,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            Text(
                text = title,
                style = StatsType.screenTitle,
                color = colors.textPrimary,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.semantics { heading() },
            )
        }
    }
}
