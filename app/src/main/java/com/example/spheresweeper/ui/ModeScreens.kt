package com.example.spheresweeper.ui

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectableGroup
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
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.example.spheresweeper.R
import com.example.spheresweeper.logic.BoardSize
import com.example.spheresweeper.logic.EssenceGame
import com.example.spheresweeper.logic.MatchEngine
import com.example.spheresweeper.logic.MatchMode
import com.example.spheresweeper.ui.theme.numberTextStyle
import com.example.spheresweeper.ui.theme.themeColors

/** Width a landscape page needs before it splits into two panes ([MenuPage]). */
private val TWO_PANES_MIN_WIDTH = 600.dp

/**
 * Frame of a page opened from the home screen: the theme background, a top bar with a back arrow and
 * [title], and [content] below it. [content] gets true when the page is wide and in landscape, so it
 * may split into two panes ([PagePanes]). The back arrow and the system back both call [onBack].
 */
@Composable
internal fun MenuPage(title: String, onBack: () -> Unit, content: @Composable (twoPanes: Boolean) -> Unit) {
    BackHandler(onBack = onBack)
    BoxWithConstraints(Modifier.fillMaxSize()) {
        val twoPanes = maxWidth > maxHeight && maxWidth >= TWO_PANES_MIN_WIDTH
        ThemeBackground()
        Column(
            Modifier
                .fillMaxSize()
                .windowInsetsPadding(WindowInsets.safeDrawing),
        ) {
            PageTopBar(title = title, onBack = onBack)
            Box(
                Modifier
                    .fillMaxWidth()
                    .weight(1f),
            ) {
                content(twoPanes)
            }
        }
    }
}

/** Back arrow and the page title, as in the statistics. */
@Composable
private fun PageTopBar(title: String, onBack: () -> Unit) {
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
            text = title,
            style = MaterialTheme.typography.headlineSmall,
            color = colors.textPrimary,
            modifier = Modifier
                .weight(1f)
                .semantics { heading() },
        )
    }
}

/** One scrolling column of page content, centred and at most [SINGLE_COLUMN_MAX_WIDTH] wide. */
@Composable
internal fun PageColumn(content: @Composable ColumnScope.() -> Unit) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 20.dp, vertical = 8.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Column(
            modifier = Modifier
                .widthIn(max = SINGLE_COLUMN_MAX_WIDTH)
                .fillMaxWidth(),
            content = content,
        )
        Spacer(Modifier.height(16.dp))
    }
}

/** Two scrolling panes of page content side by side, for a wide landscape page. */
@Composable
internal fun PagePanes(left: @Composable ColumnScope.() -> Unit, right: @Composable ColumnScope.() -> Unit) {
    Row(
        modifier = Modifier
            .fillMaxSize()
            .padding(horizontal = 24.dp),
        horizontalArrangement = Arrangement.spacedBy(24.dp),
    ) {
        Column(
            modifier = Modifier
                .weight(1f)
                .fillMaxHeight()
                .verticalScroll(rememberScrollState())
                .padding(vertical = 8.dp),
            content = left,
        )
        Column(
            modifier = Modifier
                .weight(1f)
                .fillMaxHeight()
                .verticalScroll(rememberScrollState())
                .padding(vertical = 8.dp),
            content = right,
        )
    }
}

/**
 * Random games ("Gra losowa"): the hardness of the boards, one card per board size that starts a game,
 * and the switches of walls and the "Esencja" mode below the cards. A wide landscape page shows the
 * choices on the left and the cards on the right.
 */
@Composable
fun FreePlayScreen(vm: GameViewModel) {
    MenuPage(title = stringResource(R.string.home_free_play), onBack = { vm.backToMenu() }) { twoPanes ->
        if (twoPanes) {
            PagePanes(
                left = {
                    HardnessChoice(vm)
                    Spacer(Modifier.height(16.dp))
                    FreePlaySwitches(vm)
                },
                right = { BoardCards(vm) },
            )
        } else {
            PageColumn {
                HardnessChoice(vm)
                Spacer(Modifier.height(12.dp))
                BoardCards(vm)
                FreePlaySwitches(vm)
            }
        }
    }
}

/** Frozen puzzles ("Zastygła kula"): the puzzle card and the walls switch shared with random games. */
@Composable
fun FrozenScreen(vm: GameViewModel) {
    MenuPage(title = stringResource(R.string.frozen_title), onBack = { vm.backToMenu() }) {
        PageColumn {
            FrozenSection(vm)
            Spacer(Modifier.height(16.dp))
            SharedWallsRow(vm)
        }
    }
}

/** Zombie pursuit: its card and the walls switch shared with random games. */
@Composable
fun ZombieScreen(vm: GameViewModel) {
    MenuPage(title = stringResource(R.string.zombie_title), onBack = { vm.backToMenu() }) {
        PageColumn {
            ZombieSection(vm)
            Spacer(Modifier.height(16.dp))
            SharedWallsRow(vm)
        }
    }
}

/** Matches for two players: the match card and the walls switch shared with random games. */
@Composable
fun MatchScreen(vm: GameViewModel) {
    MenuPage(title = stringResource(R.string.home_match_title), onBack = { vm.backToMenu() }) {
        PageColumn {
            MatchSection(vm)
            Spacer(Modifier.height(16.dp))
            SharedWallsRow(vm)
        }
    }
}

/**
 * Hardness levels the free-play menu offers ([com.example.spheresweeper.logic.FreeGameSpec.hardness]):
 * plain, challenging, hard and very hard boards.
 */
private val HARD_MENU_LEVELS = listOf(0, 1, 2, 3)

/** Board sizes per row in the mode cards; two keep the longest size name on one line on a 360 dp screen. */
private const val MATCH_SIZE_COLUMNS = 2

/** The hardness of the boards of random games as a radio group ([HARD_MENU_LEVELS]) with a note below. */
@Composable
private fun HardnessChoice(vm: GameViewModel) {
    val colors = themeColors
    val hardness = vm.boardHardness
    ChoiceLabel(stringResource(R.string.hard_boards_label))
    // Two rows of two, so that the longer names fit a chip on a narrow screen.
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .selectableGroup(),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        for (levels in HARD_MENU_LEVELS.chunked(2)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                for (level in levels) {
                    ChoiceChip(
                        text = stringResource(hardnessNameRes(level)),
                        selected = level == hardness,
                        onClick = { vm.updateBoardHardness(level) },
                        modifier = Modifier.weight(1f),
                    )
                }
            }
        }
    }
    Spacer(Modifier.height(6.dp))
    Text(
        text = stringResource(R.string.hard_boards_desc),
        style = MaterialTheme.typography.bodySmall,
        color = colors.textSecondary,
        modifier = Modifier.padding(start = 2.dp),
    )
}

/**
 * One card per board size that starts a random game on it, with the record of the chosen hardness and
 * mode. In the "Esencja" mode the cards show its own records, and sizes without the mode are left out;
 * hard boards likewise leave out the sizes without them.
 */
@Composable
private fun BoardCards(vm: GameViewModel) {
    val sizes = BoardSize.values()
    val colors = themeColors
    val hardness = vm.boardHardness
    val essence = vm.essence
    for (index in sizes.indices) {
        val boardSize = sizes[index]
        if ((!essence || EssenceGame.supports(boardSize)) && (hardness == 0 || boardSize.supportsHard)) {
            BoardCard(
                boardSize = boardSize,
                accent = boardAccent(index, sizes.size, colors),
                best = vm.bestTimeMillis(boardSize, essence, hardness),
                onClick = { vm.startGame(boardSize) },
            )
            Spacer(Modifier.height(10.dp))
        }
    }
}

/** The switches of walls and of the "Esencja" mode of random games. */
@Composable
private fun FreePlaySwitches(vm: GameViewModel) {
    SettingRow(
        title = stringResource(R.string.setting_random_walls),
        description = stringResource(R.string.setting_random_walls_desc),
        checked = vm.randomWalls,
        onCheckedChange = { vm.updateRandomWalls(it) },
    )
    Spacer(Modifier.height(10.dp))
    SettingRow(
        title = stringResource(R.string.setting_essence),
        description = stringResource(R.string.setting_essence_desc),
        checked = vm.essence,
        onCheckedChange = { vm.updateEssence(it) },
    )
}

/**
 * The walls switch on the pages of the frozen puzzle, the zombie pursuit and the match. It is the same
 * setting as on the random-game page ([GameViewModel.randomWalls]), which all these modes follow.
 */
@Composable
private fun SharedWallsRow(vm: GameViewModel) {
    SettingRow(
        title = stringResource(R.string.setting_walls_shared),
        description = stringResource(R.string.setting_walls_shared_desc),
        checked = vm.randomWalls,
        onCheckedChange = { vm.updateRandomWalls(it) },
    )
}

@Composable
private fun BoardCard(boardSize: BoardSize, accent: Color, best: Long?, onClick: () -> Unit) {
    val shape = RoundedCornerShape(18.dp)
    val colors = themeColors
    val resources = LocalContext.current.resources
    val cells = resources.getQuantityString(R.plurals.cells_count, boardSize.cellCount, boardSize.cellCount)
    // With ocean the mine count follows the drawn land, so the card shows the count for the expected land.
    val mineCount = boardSize.expectedMines
    val mines = resources.getQuantityString(
        if (boardSize.islands > 0) R.plurals.mines_count_approx else R.plurals.mines_count,
        mineCount, mineCount,
    )
    val details = if (boardSize.lives > 1) {
        val lives = resources.getQuantityString(R.plurals.lives_count, boardSize.lives, boardSize.lives)
        stringResource(R.string.board_details_lives, cells, mines, lives)
    } else {
        stringResource(R.string.board_details, cells, mines)
    }
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(shape)
            .background(colors.panel.copy(alpha = CARD_PANEL_ALPHA))
            .background(
                Brush.horizontalGradient(
                    listOf(accent.copy(alpha = 0.16f), accent.copy(alpha = 0f)),
                ),
            )
            .border(1.dp, accent.copy(alpha = 0.45f), shape)
            .clickable(role = Role.Button, onClick = onClick)
            .padding(horizontal = 16.dp, vertical = 14.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        HexBadge(accent, Modifier.size(38.dp))
        Spacer(Modifier.width(14.dp))
        Column(Modifier.weight(1f)) {
            Text(
                text = stringResource(boardNameRes(boardSize)),
                style = MaterialTheme.typography.titleMedium,
                color = colors.textPrimary,
            )
            Text(
                text = details,
                style = MaterialTheme.typography.bodySmall,
                color = colors.textSecondary,
            )
        }
        Spacer(Modifier.width(8.dp))
        Column(horizontalAlignment = Alignment.End) {
            if (best != null) {
                Text(
                    text = stringResource(R.string.best_label),
                    style = MaterialTheme.typography.bodySmall,
                    color = colors.textMuted,
                )
                Text(
                    text = formatDuration(best),
                    style = numberTextStyle(16f, colors.gold),
                )
            } else {
                Text(
                    text = stringResource(R.string.best_time_none),
                    style = MaterialTheme.typography.bodySmall,
                    color = colors.textMuted,
                )
            }
        }
    }
}

/**
 * Frozen puzzles ("Zastygła kula"): a card with the rules in short, the tier (normal or hard) and the
 * board size as radio groups, the record of the chosen size and tier and a button that starts a puzzle.
 * The size and the tier live in the view model and are stored; the walls follow the shared switch. The
 * record comes from the puzzle's own statistics, not from the free-game best times.
 */
@Composable
private fun FrozenSection(vm: GameViewModel) {
    val shape = RoundedCornerShape(18.dp)
    val colors = themeColors
    val accent = colors.secondary
    val best = vm.stats.frozenTotals(vm.frozenSize, vm.frozenHard).bestTimeMillis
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
            HexBadge(accent, Modifier.size(38.dp))
            Spacer(Modifier.width(14.dp))
            Column(Modifier.weight(1f)) {
                Text(
                    text = stringResource(R.string.frozen_title),
                    style = MaterialTheme.typography.titleMedium,
                    color = colors.textPrimary,
                )
                Text(
                    text = stringResource(R.string.frozen_card_subtitle),
                    style = MaterialTheme.typography.bodySmall,
                    color = colors.textSecondary,
                )
            }
        }
        Spacer(Modifier.height(8.dp))
        Text(
            text = stringResource(R.string.frozen_rules),
            style = MaterialTheme.typography.bodySmall,
            color = colors.textSecondary,
        )
        Spacer(Modifier.height(12.dp))
        ChoiceLabel(stringResource(R.string.frozen_tier))
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .selectableGroup(),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            for (hard in listOf(false, true)) {
                ChoiceChip(
                    text = stringResource(if (hard) R.string.frozen_tier_hard else R.string.frozen_tier_normal),
                    selected = hard == vm.frozenHard,
                    onClick = { vm.updateFrozenHard(hard) },
                    modifier = Modifier.weight(1f),
                )
            }
        }
        Spacer(Modifier.height(12.dp))
        ChoiceLabel(stringResource(R.string.frozen_size))
        val sizes = BoardSize.values().toList()
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .selectableGroup(),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            for (row in sizes.chunked(MATCH_SIZE_COLUMNS)) {
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    for (boardSize in row) {
                        ChoiceChip(
                            text = stringResource(boardNameRes(boardSize)),
                            selected = boardSize == vm.frozenSize,
                            onClick = { vm.updateFrozenSize(boardSize) },
                            modifier = Modifier.weight(1f),
                        )
                    }
                    for (k in row.size until MATCH_SIZE_COLUMNS) Spacer(Modifier.weight(1f))
                }
            }
        }
        Spacer(Modifier.height(10.dp))
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(
                text = stringResource(R.string.best_label),
                style = MaterialTheme.typography.bodySmall,
                color = colors.textMuted,
                modifier = Modifier.weight(1f),
            )
            if (best != null) {
                Text(text = formatDuration(best), style = numberTextStyle(16f, colors.gold))
            } else {
                Text(
                    text = stringResource(R.string.best_time_none),
                    style = MaterialTheme.typography.bodySmall,
                    color = colors.textMuted,
                )
            }
        }
        Spacer(Modifier.height(14.dp))
        GlowTextButton(
            text = stringResource(R.string.frozen_start),
            onClick = { vm.startFrozen() },
            modifier = Modifier.fillMaxWidth(),
            primary = true,
            accent = colors.primary,
        )
    }
}

/**
 * Matches for two players on one phone: a card with the mode (territory or five-move war), the rules
 * of that mode in short, the board size and, for a territory match, the moves per turn as radio groups,
 * and a button that starts the match. A war always has its fixed five moves. The choices live in the
 * view model; the walls follow the shared switch.
 */
@Composable
private fun MatchSection(vm: GameViewModel) {
    val shape = RoundedCornerShape(18.dp)
    val colors = themeColors
    val first = colors.players[0]
    val second = colors.players[1]
    val resources = LocalContext.current.resources
    val mode = vm.matchMode
    val war = mode == MatchMode.WAR
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(shape)
            .background(colors.panel.copy(alpha = CARD_PANEL_ALPHA))
            .background(
                Brush.horizontalGradient(
                    listOf(first.copy(alpha = 0.12f), first.copy(alpha = 0f), second.copy(alpha = 0.12f)),
                ),
            )
            .border(1.dp, colors.panelBorder.copy(alpha = 0.7f), shape)
            .padding(horizontal = 16.dp, vertical = 14.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Canvas(Modifier.size(38.dp)) { drawPlayersBadge(first, second) }
            Spacer(Modifier.width(14.dp))
            Column(Modifier.weight(1f)) {
                Text(
                    text = stringResource(if (war) R.string.war_title else R.string.match_title),
                    style = MaterialTheme.typography.titleMedium,
                    color = colors.textPrimary,
                )
                Text(
                    text = stringResource(if (war) R.string.war_card_subtitle else R.string.match_card_subtitle),
                    style = MaterialTheme.typography.bodySmall,
                    color = colors.textSecondary,
                )
            }
        }
        Spacer(Modifier.height(12.dp))
        ChoiceLabel(stringResource(R.string.match_mode))
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .selectableGroup(),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            for (option in MatchMode.values()) {
                ChoiceChip(
                    text = stringResource(
                        when (option) {
                            MatchMode.TERRITORY -> R.string.match_mode_territory
                            MatchMode.WAR -> R.string.match_mode_war
                        },
                    ),
                    selected = option == mode,
                    onClick = { vm.updateMatchMode(option) },
                    modifier = Modifier.weight(1f),
                )
            }
        }
        Spacer(Modifier.height(8.dp))
        Text(
            text = stringResource(if (war) R.string.war_rules else R.string.match_rules),
            style = MaterialTheme.typography.bodySmall,
            color = colors.textSecondary,
        )
        Spacer(Modifier.height(12.dp))
        ChoiceLabel(stringResource(R.string.match_size))
        val sizes = BoardSize.values().toList()
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .selectableGroup(),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            for (row in sizes.chunked(MATCH_SIZE_COLUMNS)) {
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    for (boardSize in row) {
                        ChoiceChip(
                            text = stringResource(boardNameRes(boardSize)),
                            selected = boardSize == vm.matchSize,
                            onClick = { vm.updateMatchSize(boardSize) },
                            modifier = Modifier.weight(1f),
                        )
                    }
                    for (k in row.size until MATCH_SIZE_COLUMNS) Spacer(Modifier.weight(1f))
                }
            }
        }
        // A war has a fixed number of moves, so only a territory match offers the choice.
        if (!war) {
            Spacer(Modifier.height(12.dp))
            ChoiceLabel(stringResource(R.string.match_moves_per_turn))
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .selectableGroup(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                for (moves in MatchEngine.MIN_MOVES_PER_TURN..MatchEngine.MAX_MOVES_PER_TURN) {
                    ChoiceChip(
                        text = moves.toString(),
                        selected = moves == vm.matchMovesPerTurn,
                        onClick = { vm.updateMatchMovesPerTurn(moves) },
                        modifier = Modifier.weight(1f),
                        description = resources.getQuantityString(R.plurals.match_moves_desc, moves, moves),
                    )
                }
            }
        }
        Spacer(Modifier.height(14.dp))
        GlowTextButton(
            text = stringResource(R.string.match_start),
            onClick = { vm.startMatch() },
            modifier = Modifier.fillMaxWidth(),
            primary = true,
            accent = colors.primary,
        )
    }
}
