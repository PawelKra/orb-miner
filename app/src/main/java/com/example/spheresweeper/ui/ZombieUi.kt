package com.example.spheresweeper.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.ReadOnlyComposable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.example.spheresweeper.R
import com.example.spheresweeper.logic.BoardSize
import com.example.spheresweeper.logic.ZombieProgress
import com.example.spheresweeper.ui.theme.LocalGameTheme
import com.example.spheresweeper.ui.theme.themeColors
import kotlin.math.ceil

/**
 * Horde colour on the screens: the theme's green that the ball mixes into eaten cells and fills the arrow
 * to the horde with ([com.example.spheresweeper.ui.theme.SpherePalette.horde]), darker on light themes.
 */
private val hordeGreen: Color
    @Composable
    @ReadOnlyComposable
    get() = LocalGameTheme.current.sphere.horde.let { Color(it.r, it.g, it.b) }

/** Seconds of advantage that fill the whole bar of [ZombieAdvantageBar]. */
private const val ZOMBIE_BAR_FULL_SECONDS = 60f

/** Width of [ZombieAdvantageBar]; it fits the corner beside the ball on a 360 dp screen. */
private val ZOMBIE_BAR_WIDTH = 132.dp

/** Board sizes per row in the zombie card, as in the match card. */
private const val ZOMBIE_SIZE_COLUMNS = 2

/**
 * The zombie pursuit in the menu: title and rules in short, the board size as a radio group, the level
 * of the chosen size with the highest level survived on it, and a button that starts the pursuit. The
 * walls follow the free-play switch.
 */
@Composable
internal fun ColumnScope.ZombieSection(vm: GameViewModel) {
    SectionTitle(stringResource(R.string.zombie_section))
    val shape = RoundedCornerShape(18.dp)
    val colors = themeColors
    val horde = hordeGreen
    val selected = vm.zombieSize
    val progress = vm.zombieProgress
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(shape)
            .background(colors.panel.copy(alpha = CARD_PANEL_ALPHA))
            .background(Brush.horizontalGradient(listOf(horde.copy(alpha = 0.16f), horde.copy(alpha = 0f))))
            .border(1.dp, colors.panelBorder.copy(alpha = 0.7f), shape)
            .padding(horizontal = 16.dp, vertical = 14.dp),
    ) {
        Text(
            text = stringResource(R.string.zombie_title),
            style = MaterialTheme.typography.titleMedium,
            color = colors.textPrimary,
        )
        Text(
            text = stringResource(R.string.zombie_card_subtitle),
            style = MaterialTheme.typography.bodySmall,
            color = colors.textSecondary,
        )
        Spacer(Modifier.height(8.dp))
        Text(
            text = stringResource(R.string.zombie_rules),
            style = MaterialTheme.typography.bodySmall,
            color = colors.textSecondary,
        )
        Spacer(Modifier.height(12.dp))
        ChoiceLabel(stringResource(R.string.match_size))
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .selectableGroup(),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            for (row in BoardSize.values().toList().chunked(ZOMBIE_SIZE_COLUMNS)) {
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    for (boardSize in row) {
                        ChoiceChip(
                            text = stringResource(boardNameRes(boardSize)),
                            selected = boardSize == selected,
                            onClick = { vm.updateZombieSize(boardSize) },
                            modifier = Modifier.weight(1f),
                        )
                    }
                    for (k in row.size until ZOMBIE_SIZE_COLUMNS) Spacer(Modifier.weight(1f))
                }
            }
        }
        Spacer(Modifier.height(10.dp))
        val level = progress.level(selected)
        val best = progress.bestLevel(selected)
        Text(
            text = if (best > 0) {
                stringResource(R.string.zombie_level_info_best, level, ZombieProgress.MAX_LEVEL, best)
            } else {
                stringResource(R.string.zombie_level_info, level, ZombieProgress.MAX_LEVEL)
            },
            style = MaterialTheme.typography.labelLarge,
            color = colors.textPrimary,
        )
        Spacer(Modifier.height(14.dp))
        GlowTextButton(
            text = stringResource(R.string.match_start),
            onClick = { vm.startZombie() },
            modifier = Modifier.fillMaxWidth(),
            primary = true,
            accent = colors.primary,
        )
    }
}

/**
 * The advantage of the player over the horde during a zombie pursuit: the level, a bar that empties as
 * the horde closes in on the last frontier cell ([GameViewModel.zombieSecondsLeft], full at
 * [ZOMBIE_BAR_FULL_SECONDS] or more) and the seconds left, or a note that the horde is stuck. It also
 * plays the explosion vibration once when the horde overruns the player.
 */
@Composable
internal fun ZombieAdvantageBar(vm: GameViewModel, modifier: Modifier = Modifier) {
    val haptics = rememberHaptics(vm.hapticsEnabled)
    val overrunFeedback = vm.zombieOverrunFeedback
    LaunchedEffect(overrunFeedback) {
        if (overrunFeedback) {
            haptics.perform(Feedback.EXPLOSION)
            vm.consumeZombieOverrunFeedback()
        }
    }
    val colors = themeColors
    val level = vm.zombieLevel
    val seconds = vm.zombieSecondsLeft
    val stalled = seconds.isInfinite()
    val whole = if (stalled) 0 else ceil(seconds.toDouble()).toInt()
    val fraction = if (stalled) 1f else (seconds / ZOMBIE_BAR_FULL_SECONDS).coerceIn(0f, 1f)
    val fillColor = lerp(colors.danger, hordeGreen, fraction)
    val description = if (stalled) {
        stringResource(R.string.zombie_stalled_desc, level)
    } else {
        stringResource(R.string.zombie_advantage_desc, level, whole)
    }
    val shape = RoundedCornerShape(14.dp)
    val barShape = RoundedCornerShape(50)
    Column(
        modifier = modifier
            .width(ZOMBIE_BAR_WIDTH)
            .clip(shape)
            .background(colors.panel.copy(alpha = 0.85f))
            .border(1.dp, colors.panelBorder.copy(alpha = 0.7f), shape)
            .padding(horizontal = 10.dp, vertical = 6.dp)
            .clearAndSetSemantics { contentDescription = description },
    ) {
        Text(
            text = stringResource(R.string.zombie_level, level),
            style = MaterialTheme.typography.labelLarge,
            color = colors.textPrimary,
        )
        Spacer(Modifier.height(4.dp))
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(8.dp)
                .clip(barShape)
                .background(colors.panelBorder.copy(alpha = 0.5f)),
        ) {
            Box(
                Modifier
                    .fillMaxHeight()
                    .fillMaxWidth(fraction)
                    .background(fillColor),
            )
        }
        Spacer(Modifier.height(4.dp))
        Text(
            text = if (stalled) stringResource(R.string.zombie_stalled) else stringResource(R.string.zombie_advantage, whole),
            style = MaterialTheme.typography.labelMedium,
            color = colors.textSecondary,
        )
    }
}

/**
 * End of a zombie pursuit: escape, the horde, or a mine that took the last life; the level played and
 * the level of the next game; the time; a new pursuit on the same size and the way back to the zombie screen.
 */
@Composable
internal fun ZombieResultCard(
    won: Boolean,
    overrun: Boolean,
    level: Int,
    nextLevel: Int,
    timeMillis: Long,
    compact: Boolean,
    onPlayAgain: () -> Unit,
    onMenu: () -> Unit,
) {
    val colors = themeColors
    val accent = if (won) colors.success else colors.danger
    val shape = RoundedCornerShape(if (compact) 20.dp else 24.dp)
    Column(
        modifier = Modifier
            .widthIn(max = if (compact) 272.dp else 420.dp)
            .fillMaxWidth()
            .clip(shape)
            .background(colors.panel.copy(alpha = 0.9f))
            .border(1.dp, accent.copy(alpha = 0.6f), shape)
            .padding(if (compact) 14.dp else 20.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Text(
            text = stringResource(
                when {
                    won -> R.string.zombie_result_won
                    overrun -> R.string.zombie_result_overrun
                    else -> R.string.result_lost
                },
            ),
            style = MaterialTheme.typography.headlineSmall,
            color = accent,
            textAlign = TextAlign.Center,
        )
        Spacer(Modifier.height(4.dp))
        Text(
            text = stringResource(
                if (won) R.string.zombie_result_level_won else R.string.zombie_result_level_lost,
                level,
                nextLevel,
            ),
            style = MaterialTheme.typography.bodyMedium,
            color = colors.textSecondary,
            textAlign = TextAlign.Center,
        )
        Spacer(Modifier.height(10.dp))
        Text(
            text = stringResource(R.string.result_time, formatDuration(timeMillis)),
            style = MaterialTheme.typography.titleMedium,
            color = colors.textPrimary,
        )
        Spacer(Modifier.height(if (compact) 10.dp else 16.dp))
        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(if (compact) 8.dp else 12.dp)) {
            GlowTextButton(
                text = stringResource(R.string.action_play_again),
                onClick = onPlayAgain,
                modifier = Modifier.weight(if (compact) 1.4f else 1f),
                primary = true,
                accent = accent,
            )
            GlowTextButton(
                text = stringResource(R.string.action_menu_short),
                onClick = onMenu,
                modifier = Modifier.weight(1f),
                primary = false,
                accent = colors.secondary,
            )
        }
    }
}

/**
 * Tells the player that the stored zombie pursuit could not be continued ([GameViewModel.zombieRestoreFailed]):
 * the pursuit is gone and counts neither as won nor as lost. Closed by its button or by back.
 */
@Composable
internal fun ZombieRestoreFailedDialog(vm: GameViewModel) {
    val colors = themeColors
    AlertDialog(
        onDismissRequest = { vm.dismissZombieRestoreFailed() },
        confirmButton = {
            GlowTextButton(
                text = stringResource(R.string.zombie_restore_failed_ok),
                onClick = { vm.dismissZombieRestoreFailed() },
                primary = true,
                accent = colors.primary,
            )
        },
        title = { Text(stringResource(R.string.zombie_restore_failed_title)) },
        text = { Text(stringResource(R.string.zombie_restore_failed_message)) },
        containerColor = colors.panel,
        titleContentColor = colors.textPrimary,
        textContentColor = colors.textSecondary,
    )
}
