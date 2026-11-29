package com.example.spheresweeper.ui

import android.content.res.Resources
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.example.spheresweeper.R
import com.example.spheresweeper.logic.BoardSize
import com.example.spheresweeper.logic.Campaign
import com.example.spheresweeper.logic.CampaignProgress
import com.example.spheresweeper.logic.GameKind
import com.example.spheresweeper.logic.LastGame
import com.example.spheresweeper.logic.MatchMode
import com.example.spheresweeper.logic.SphereGeometry
import com.example.spheresweeper.logic.SummaryPart
import com.example.spheresweeper.logic.ZombieProgress
import com.example.spheresweeper.math.Quaternion
import com.example.spheresweeper.ui.theme.LocalGameTheme
import com.example.spheresweeper.ui.theme.UiPalette
import com.example.spheresweeper.ui.theme.numberTextStyle
import com.example.spheresweeper.ui.theme.themeColors
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

/** Horde colour of the zombie tile, the green of the horde on the zombie screens (ZombieUi). */
private val ZombieTileGreen = Color(0xFF6BAD40)

/** Content width from which the home tiles form two columns. */
private val TWO_TILE_COLUMNS_MIN_WIDTH = 520.dp

/** Content width from which the home tiles form three columns. */
private val THREE_TILE_COLUMNS_MIN_WIDTH = 840.dp

/** Tile columns of the home screen for a content [width]. */
private fun tileColumns(width: Dp): Int = when {
    width >= THREE_TILE_COLUMNS_MIN_WIDTH -> 3
    width >= TWO_TILE_COLUMNS_MIN_WIDTH -> 2
    else -> 1
}

/**
 * Home screen: the title with the spinning ball, a "play again" card for the last game started
 * ([GameViewModel.lastGame], hidden before the first game), one tile per mode (campaign, random game,
 * frozen puzzle, zombie pursuit, match) that opens that mode's screen, and a bar of three labelled
 * buttons at the bottom: statistics, how to play and settings. In portrait the tiles form a grid that
 * adapts to the width; in landscape the title, the "play again" card and the bar are on the left and the
 * tiles on the right. With a large font on a narrow screen the bar's buttons go one per row at the end of
 * the scrolling content, where their labels fit.
 */
@Composable
fun MenuScreen(vm: GameViewModel) {
    val orbGeometry = remember { vm.geometryFor(BoardSize.SMALL) }
    val largeFont = LocalDensity.current.fontScale >= STACKED_BAR_FONT_SCALE

    BoxWithConstraints(Modifier.fillMaxSize()) {
        val landscape = maxWidth > maxHeight
        ThemeBackground()

        if (landscape) {
            // With a large font on a narrow column the bar's labels would not fit side by side, so its
            // buttons go one per row at the end of the scrolling column instead.
            val stackedBar = largeFont && (maxWidth - 72.dp) / 2 < STACKED_BAR_MAX_WIDTH
            Row(
                modifier = Modifier
                    .fillMaxSize()
                    .windowInsetsPadding(WindowInsets.safeDrawing)
                    .padding(horizontal = 24.dp),
                horizontalArrangement = Arrangement.spacedBy(24.dp),
            ) {
                Column(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxHeight(),
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .weight(1f)
                            .verticalScroll(rememberScrollState())
                            .padding(vertical = 16.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                    ) {
                        MenuHeader(orbGeometry, orbSize = 112.dp)
                        PlayAgain(vm)
                        if (stackedBar) {
                            Spacer(Modifier.height(20.dp))
                            HomeBar(vm, stacked = true)
                        }
                    }
                    if (!stackedBar) HomeBar(vm, Modifier.padding(bottom = 12.dp))
                }
                BoxWithConstraints(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxHeight(),
                ) {
                    val columns = tileColumns(maxWidth)
                    Column(
                        modifier = Modifier
                            .fillMaxSize()
                            .verticalScroll(rememberScrollState())
                            .padding(vertical = 16.dp),
                    ) {
                        ModeTiles(vm, columns)
                    }
                }
            }
        } else {
            val contentWidth = minOf(maxWidth - 40.dp, HOME_MAX_WIDTH)
            val columns = tileColumns(contentWidth)
            val stackedBar = largeFont && contentWidth < STACKED_BAR_MAX_WIDTH
            Column(
                Modifier
                    .fillMaxSize()
                    .windowInsetsPadding(WindowInsets.safeDrawing),
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .weight(1f)
                        .verticalScroll(rememberScrollState())
                        .padding(horizontal = 20.dp, vertical = 12.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    Column(
                        modifier = Modifier
                            .widthIn(max = if (columns > 1) HOME_MAX_WIDTH else SINGLE_COLUMN_MAX_WIDTH)
                            .fillMaxWidth(),
                        horizontalAlignment = Alignment.CenterHorizontally,
                    ) {
                        MenuHeader(orbGeometry, orbSize = 132.dp)
                        PlayAgain(vm)
                        Spacer(Modifier.height(20.dp))
                        ModeTiles(vm, columns)
                        if (stackedBar) {
                            Spacer(Modifier.height(20.dp))
                            HomeBar(vm, stacked = true)
                        }
                    }
                }
                if (!stackedBar) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 20.dp, vertical = 10.dp),
                        contentAlignment = Alignment.Center,
                    ) {
                        HomeBar(
                            vm,
                            Modifier
                                .widthIn(max = SINGLE_COLUMN_MAX_WIDTH)
                                .fillMaxWidth(),
                        )
                    }
                }
            }
        }
    }
}

/** Widest the home screen's content gets on a large portrait screen. */
private val HOME_MAX_WIDTH = 760.dp

/** Font scale from which the home bar may stack its buttons ([MenuScreen]). */
private const val STACKED_BAR_FONT_SCALE = 1.5f

/** Bar width below which a large font stacks the home bar's buttons, one per row. */
private val STACKED_BAR_MAX_WIDTH = 480.dp

/** Widest a single column of menu content gets, as on the other screens. */
internal val SINGLE_COLUMN_MAX_WIDTH = 560.dp

@Composable
private fun MenuHeader(geometry: SphereGeometry, orbSize: Dp) {
    val colors = themeColors
    Column(horizontalAlignment = Alignment.CenterHorizontally) {
        MenuOrb(geometry, Modifier.size(orbSize))
        Spacer(Modifier.height(8.dp))
        Text(
            text = stringResource(R.string.app_name),
            style = MaterialTheme.typography.displaySmall,
            color = colors.textPrimary,
            textAlign = TextAlign.Center,
        )
        Spacer(Modifier.height(4.dp))
        Text(
            text = stringResource(R.string.menu_subtitle),
            style = MaterialTheme.typography.bodyMedium,
            color = colors.primary,
            textAlign = TextAlign.Center,
        )
    }
}

/** Slowly spinning decorative ball drawn with the game renderer in the current theme. */
@Composable
private fun MenuOrb(geometry: SphereGeometry, modifier: Modifier = Modifier) {
    val theme = LocalGameTheme.current
    val context = LocalContext.current
    val renderer = remember(geometry, theme) {
        SphereRenderer(geometry, theme.sphere, theme.font.canvasTypeface(context))
    }
    val orientation = remember { Quaternion().setFromAxisAngle(1f, 0.3f, 0f, 0.6f) }
    val step = remember { Quaternion() }
    var tick by remember { mutableIntStateOf(0) }
    LaunchedEffect(Unit) {
        var last = withFrameNanos { it }
        while (true) {
            withFrameNanos { now ->
                val dt = ((now - last) / 1e9f).coerceIn(0f, 0.05f)
                last = now
                step.setFromAxisAngle(0.2f, 1f, 0.15f, dt * 0.45f)
                orientation.preMultiply(step).normalize()
                tick++
            }
        }
    }
    Canvas(modifier.graphicsLayer { }) {
        tick
        renderer.draw(
            scope = this,
            orientation = orientation,
            // Slightly zoomed out so the halo stays inside the orb's slot in the menu layout.
            zoom = 0.9f,
            insets = ViewInsets.ZERO,
            board = null,
            effect = SphereEffect.NONE,
            effectStartNanos = 0L,
            nowNanos = 0L,
        )
    }
}

/** The "play again" card of [GameViewModel.lastGame] with a gap above it; nothing before the first game. */
@Composable
private fun PlayAgain(vm: GameViewModel) {
    val last = vm.lastGame ?: return
    val summary = lastGameSummary(last, vm.zombieProgress)
    Spacer(Modifier.height(16.dp))
    PlayAgainCard(summary = summary, onClick = { vm.playAgain() })
}

/**
 * One line that describes [last], such as "Duża · Trudne · ściany": the parts of [LastGame.summary]
 * joined with a middle dot. A zombie pursuit shows the level [zombie] would play it at now.
 */
@Composable
private fun lastGameSummary(last: LastGame, zombie: ZombieProgress): String {
    val resources = LocalContext.current.resources
    return last.summary(zombie).joinToString(" · ") { summaryPartText(it, resources) }
}

/** Text of one part of the "play again" description. */
private fun summaryPartText(part: SummaryPart, resources: Resources): String = when (part) {
    is SummaryPart.Mode -> resources.getString(
        when (part.kind) {
            GameKind.FROZEN -> R.string.frozen_title
            GameKind.ZOMBIE -> R.string.zombie_section
            GameKind.MATCH -> R.string.home_match_title
            GameKind.CAMPAIGN -> R.string.campaign_title
        },
    )
    is SummaryPart.Size -> resources.getString(boardNameRes(part.size))
    is SummaryPart.Hardness -> resources.getString(hardnessNameRes(part.level))
    is SummaryPart.Walls -> resources.getString(if (part.on) R.string.summary_walls_on else R.string.summary_walls_off)
    SummaryPart.Essence -> resources.getString(R.string.setting_essence)
    is SummaryPart.FrozenTier -> resources.getString(
        if (part.hard) R.string.frozen_tier_hard else R.string.frozen_tier_normal,
    )
    is SummaryPart.ZombieLevel -> resources.getString(R.string.summary_zombie_level, part.level)
    is SummaryPart.MatchKind -> resources.getString(
        when (part.mode) {
            MatchMode.TERRITORY -> R.string.match_mode_territory
            MatchMode.WAR -> R.string.match_mode_war
        },
    )
    is SummaryPart.Moves -> resources.getQuantityString(R.plurals.summary_moves, part.count, part.count)
    is SummaryPart.CampaignLevel -> resources.getString(
        R.string.campaign_level_label,
        resources.getString(branchNameRes(part.branch)),
        part.number,
        part.count,
    )
}

/**
 * Wide card that starts the last game once more: a circular arrow, "play again" and [summary] below it,
 * on the accent gradient of the primary buttons.
 */
@Composable
private fun PlayAgainCard(summary: String, onClick: () -> Unit) {
    val shape = RoundedCornerShape(18.dp)
    val colors = themeColors
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 64.dp)
            .clip(shape)
            .background(
                Brush.horizontalGradient(listOf(colors.primary.copy(alpha = 0.9f), colors.secondary.copy(alpha = 0.9f))),
            )
            .border(1.dp, colors.primary.copy(alpha = 0.9f), shape)
            .clickable(role = Role.Button, onClick = onClick)
            .padding(horizontal = 16.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Canvas(Modifier.size(28.dp)) { drawRestartIcon(colors.onAccent) }
        Spacer(Modifier.width(14.dp))
        Column(Modifier.weight(1f)) {
            Text(
                text = stringResource(R.string.home_play_again),
                style = MaterialTheme.typography.titleMedium,
                color = colors.onAccent,
            )
            Text(
                text = summary,
                style = MaterialTheme.typography.bodyMedium,
                color = colors.onAccent,
            )
        }
    }
}

/**
 * The tiles of the modes in [columns] columns; the tiles of a row share its height. Each opens the
 * mode's screen, the campaign tile the campaign map.
 */
@Composable
private fun ModeTiles(vm: GameViewModel, columns: Int) {
    val colors = themeColors
    val zombieSize = vm.zombieSize
    val zombieLevel = vm.zombieProgress.level(zombieSize)
    val tiles = listOf<@Composable (Modifier) -> Unit>(
        { modifier -> CampaignCard(progress = vm.progress, onClick = { vm.openCampaign() }, modifier = modifier) },
        { modifier ->
            ModeTile(
                title = stringResource(R.string.home_free_play),
                subtitle = stringResource(R.string.home_free_play_subtitle),
                accent = colors.primary,
                onClick = { vm.openMenuPage(Screen.FREE_PLAY) },
                modifier = modifier,
            ) { HexBadge(colors.primary, Modifier.size(38.dp)) }
        },
        { modifier ->
            ModeTile(
                title = stringResource(R.string.frozen_title),
                subtitle = stringResource(R.string.frozen_card_subtitle),
                accent = colors.secondary,
                onClick = { vm.openMenuPage(Screen.FROZEN) },
                modifier = modifier,
            ) { HexBadge(colors.secondary, Modifier.size(38.dp)) }
        },
        { modifier ->
            ModeTile(
                title = stringResource(R.string.zombie_title),
                subtitle = stringResource(
                    R.string.home_zombie_subtitle,
                    stringResource(boardNameRes(zombieSize)),
                    zombieLevel,
                    ZombieProgress.MAX_LEVEL,
                ),
                accent = ZombieTileGreen,
                onClick = { vm.openMenuPage(Screen.ZOMBIE) },
                modifier = modifier,
            ) { HexBadge(ZombieTileGreen, Modifier.size(38.dp)) }
        },
        { modifier ->
            val first = colors.players[0]
            val second = colors.players[1]
            ModeTile(
                title = stringResource(R.string.home_match_title),
                subtitle = stringResource(R.string.home_match_subtitle),
                accent = colors.primary,
                onClick = { vm.openMenuPage(Screen.MATCH) },
                modifier = modifier,
            ) { Canvas(Modifier.size(38.dp)) { drawPlayersBadge(first, second) } }
        },
    )
    Column(
        modifier = Modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        for (row in tiles.chunked(columns)) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(IntrinsicSize.Min),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                for (tile in row) {
                    tile(
                        Modifier
                            .weight(1f)
                            .fillMaxHeight(),
                    )
                }
                // A short last row keeps the tile width of the full rows.
                for (k in row.size until columns) Spacer(Modifier.weight(1f))
            }
        }
    }
}

/**
 * Home tile of a mode: [badge] in a 38 dp slot, then [title] and [subtitle], on a panel tinted with
 * [accent]. The whole tile is one button.
 */
@Composable
private fun ModeTile(
    title: String,
    subtitle: String,
    accent: Color,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    badge: @Composable () -> Unit,
) {
    val shape = RoundedCornerShape(18.dp)
    val colors = themeColors
    Row(
        modifier = modifier
            .fillMaxWidth()
            .clip(shape)
            .background(colors.panel.copy(alpha = CARD_PANEL_ALPHA))
            .background(Brush.horizontalGradient(listOf(accent.copy(alpha = 0.16f), accent.copy(alpha = 0f))))
            .border(1.dp, accent.copy(alpha = 0.45f), shape)
            .clickable(role = Role.Button, onClick = onClick)
            .padding(horizontal = 16.dp, vertical = 14.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(Modifier.size(38.dp), contentAlignment = Alignment.Center) { badge() }
        Spacer(Modifier.width(14.dp))
        Column(Modifier.weight(1f)) {
            Text(
                text = title,
                style = MaterialTheme.typography.titleMedium,
                color = colors.textPrimary,
            )
            Text(
                text = subtitle,
                style = MaterialTheme.typography.bodySmall,
                color = colors.textSecondary,
            )
        }
    }
}

/** Entry to the campaign map with the completed levels and the stars collected so far. */
@Composable
private fun CampaignCard(progress: CampaignProgress, onClick: () -> Unit, modifier: Modifier = Modifier) {
    val shape = RoundedCornerShape(18.dp)
    val colors = themeColors
    val accent = colors.gold
    val levelCount = Campaign.all.size
    val completed = Campaign.all.count { progress.isCompleted(it) }
    val stars = progress.totalStars
    val maxStars = levelCount * CampaignProgress.MAX_STARS
    val starsDescription = stringResource(R.string.campaign_stars_total_desc, stars, maxStars)
    Row(
        modifier = modifier
            .fillMaxWidth()
            .clip(shape)
            .background(colors.panel.copy(alpha = CARD_PANEL_ALPHA))
            .background(
                Brush.horizontalGradient(
                    listOf(accent.copy(alpha = 0.18f), colors.secondary.copy(alpha = 0.14f), colors.secondary.copy(alpha = 0f)),
                ),
            )
            .border(1.dp, accent.copy(alpha = 0.55f), shape)
            .clickable(role = Role.Button, onClick = onClick)
            .padding(horizontal = 16.dp, vertical = 14.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Canvas(Modifier.size(38.dp)) { drawStarIcon(accent) }
        Spacer(Modifier.width(14.dp))
        Column(Modifier.weight(1f)) {
            Text(
                text = stringResource(R.string.campaign_title),
                style = MaterialTheme.typography.titleMedium,
                color = colors.textPrimary,
            )
            Text(
                text = stringResource(R.string.campaign_card_subtitle, completed, levelCount),
                style = MaterialTheme.typography.bodySmall,
                color = colors.textSecondary,
            )
        }
        Spacer(Modifier.width(8.dp))
        Text(
            text = stringResource(R.string.campaign_stars_total, stars, maxStars),
            style = numberTextStyle(16f, accent),
            modifier = Modifier.semantics { contentDescription = starsDescription },
        )
    }
}

/**
 * Bar of the home screen: three buttons, each with an icon and a text label, for the statistics, the
 * rules and the settings. Side by side and of equal size, the icon above the label; [stacked] puts
 * them one per row, the icon before the label, for a large font on a narrow screen.
 */
@Composable
private fun HomeBar(vm: GameViewModel, modifier: Modifier = Modifier, stacked: Boolean = false) {
    val buttons: @Composable (Modifier) -> Unit = { buttonModifier ->
        HomeBarButton(
            label = stringResource(R.string.stats_title),
            onClick = { vm.openStats() },
            stacked = stacked,
            modifier = buttonModifier,
        ) { accent -> Canvas(Modifier.size(20.dp)) { drawBarsIcon(accent) } }
        HomeBarButton(
            label = stringResource(R.string.how_to_title),
            onClick = { vm.openHowTo() },
            stacked = stacked,
            modifier = buttonModifier,
        ) { accent ->
            Text(
                text = "?",
                style = numberTextStyle(20f, accent),
                // The mark is decoration; the label next to it names the button.
                modifier = Modifier.clearAndSetSemantics { },
            )
        }
        HomeBarButton(
            label = stringResource(R.string.settings_title),
            onClick = { vm.openMenuPage(Screen.SETTINGS) },
            stacked = stacked,
            modifier = buttonModifier,
        ) { accent -> Canvas(Modifier.size(22.dp)) { drawGearIcon(accent) } }
    }
    if (stacked) {
        Column(
            modifier = modifier.fillMaxWidth(),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            buttons(Modifier.fillMaxWidth())
        }
    } else {
        Row(
            modifier = modifier
                .fillMaxWidth()
                .height(IntrinsicSize.Min),
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            buttons(
                Modifier
                    .weight(1f)
                    .fillMaxHeight(),
            )
        }
    }
}

/**
 * One button of [HomeBar]: [icon] in the accent colour and [label] on a translucent panel with an
 * accent border; the icon above the label, or before it when [stacked]. The label may wrap.
 */
@Composable
private fun HomeBarButton(
    label: String,
    onClick: () -> Unit,
    stacked: Boolean,
    modifier: Modifier = Modifier,
    icon: @Composable (accent: Color) -> Unit,
) {
    val shape = RoundedCornerShape(16.dp)
    val colors = themeColors
    val accent = colors.primary
    val frame = modifier
        .heightIn(min = if (stacked) 56.dp else 64.dp)
        .clip(shape)
        .background(colors.panel.copy(alpha = CARD_PANEL_ALPHA))
        .border(1.dp, accent.copy(alpha = 0.55f), shape)
        .clickable(role = Role.Button, onClick = onClick)
    if (stacked) {
        Row(
            modifier = frame.padding(horizontal = 16.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Box(Modifier.size(24.dp), contentAlignment = Alignment.Center) { icon(accent) }
            Spacer(Modifier.width(14.dp))
            Text(
                text = label,
                style = MaterialTheme.typography.labelLarge,
                color = colors.textPrimary,
                modifier = Modifier.weight(1f),
            )
        }
    } else {
        Column(
            modifier = frame.padding(horizontal = 4.dp, vertical = 8.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center,
        ) {
            Box(Modifier.size(24.dp), contentAlignment = Alignment.Center) { icon(accent) }
            Spacer(Modifier.height(4.dp))
            Text(
                text = label,
                style = MaterialTheme.typography.labelLarge,
                color = colors.textPrimary,
                textAlign = TextAlign.Center,
            )
        }
    }
}

/** Three rising bars on a common base line: "statistics". */
private fun DrawScope.drawBarsIcon(color: Color) {
    val w = size.minDimension
    val bar = w * 0.22f
    val gap = (w - 3f * bar) / 2f
    val heights = floatArrayOf(0.45f, 0.7f, 1f)
    for (k in heights.indices) {
        val h = w * heights[k]
        drawRect(
            color = color,
            topLeft = Offset(k * (bar + gap), w - h),
            size = Size(bar, h),
        )
    }
}

/** Cog wheel with eight teeth and a hole: "settings". */
private fun DrawScope.drawGearIcon(color: Color) {
    val c = center
    val r = size.minDimension / 2f
    for (k in 0 until 8) {
        val angle = (k * PI / 4.0).toFloat()
        val dx = cos(angle)
        val dy = sin(angle)
        drawLine(
            color = color,
            start = Offset(c.x + dx * r * 0.5f, c.y + dy * r * 0.5f),
            end = Offset(c.x + dx * r * 0.98f, c.y + dy * r * 0.98f),
            strokeWidth = r * 0.32f,
        )
    }
    // A ring rather than a filled disc, so the hole needs no clearing of the teeth under it.
    drawCircle(color = color, radius = r * 0.52f, center = c, style = Stroke(width = r * 0.36f))
}

/** Two overlapping hexagons in the players' colours: "two players". */
internal fun DrawScope.drawPlayersBadge(first: Color, second: Color) {
    val w = size.minDimension
    val radius = w * 0.3f
    drawPlayerHex(first, filled = true, center = Offset(w * 0.32f, w * 0.38f), radius = radius)
    drawPlayerHex(second, filled = true, center = Offset(w * 0.68f, w * 0.62f), radius = radius)
}

/** Title of a group of choices in a mode card. */
@Composable
internal fun ChoiceLabel(text: String) {
    Text(
        text = text,
        style = MaterialTheme.typography.labelLarge,
        color = themeColors.textSecondary,
        modifier = Modifier.padding(start = 2.dp, bottom = 6.dp),
    )
}

/**
 * One option of a radio group in a mode card: [text] in a rounded box, outlined in the accent colour
 * with a light accent tint when [selected]. [description] replaces [text] for accessibility services.
 */
@Composable
internal fun ChoiceChip(
    text: String,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    description: String? = null,
) {
    val colors = themeColors
    val shape = RoundedCornerShape(12.dp)
    val accent = colors.primary
    Box(
        modifier = modifier
            .heightIn(min = 48.dp)
            .clip(shape)
            .background(if (selected) accent.copy(alpha = 0.16f) else Color.Transparent)
            .border(
                width = if (selected) 2.dp else 1.dp,
                color = if (selected) accent else colors.panelBorder,
                shape = shape,
            )
            .selectable(selected = selected, role = Role.RadioButton, onClick = onClick)
            .then(if (description != null) Modifier.semantics { contentDescription = description } else Modifier)
            .padding(horizontal = 6.dp, vertical = 8.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text = text,
            style = MaterialTheme.typography.labelLarge,
            color = colors.textPrimary,
            textAlign = TextAlign.Center,
        )
    }
}

/** Badge colour of board [index] of [count]: runs through the theme's board accents; the statistics use it too. */
internal fun boardAccent(index: Int, count: Int, colors: UiPalette): Color {
    val stops = colors.boardAccents
    if (stops.size == 1) return stops[0]
    val t = if (count <= 1) 0f else index.toFloat() / (count - 1)
    val scaled = t * (stops.size - 1)
    val k = minOf(stops.size - 2, scaled.toInt())
    return lerp(stops[k], stops[k + 1], scaled - k)
}

/**
 * Name of the board hardness [level] ([com.example.spheresweeper.logic.FreeGameSpec.hardness]), 0 for
 * plain boards.
 */
internal fun hardnessNameRes(level: Int): Int = when (level) {
    1 -> R.string.hard_level_1
    2 -> R.string.hard_level_2
    3 -> R.string.hard_level_3
    else -> R.string.hard_level_0
}

/** Display name of [size] on the board cards and in the statistics. */
internal fun boardNameRes(size: BoardSize): Int = when (size) {
    BoardSize.TINY -> R.string.board_tiny
    BoardSize.SMALL -> R.string.board_small
    BoardSize.MEDIUM -> R.string.board_medium
    BoardSize.LARGE -> R.string.board_large
    BoardSize.HUGE -> R.string.board_huge
    BoardSize.GIANT -> R.string.board_giant
    BoardSize.MEGA -> R.string.board_mega
    BoardSize.GARGANTUAN -> R.string.board_gargantuan
}

@Composable
internal fun SectionTitle(text: String) {
    Text(
        text = text.uppercase(),
        style = MaterialTheme.typography.titleSmall,
        color = themeColors.textMuted,
        modifier = Modifier
            .fillMaxWidth()
            .padding(start = 4.dp, bottom = 10.dp),
    )
}

/** Glowing hexagon used as the board-size badge. */
@Composable
internal fun HexBadge(accent: Color, modifier: Modifier = Modifier) {
    Canvas(modifier) {
        val c = center
        val outer = size.minDimension * 0.48f
        val inner = outer * 0.55f
        val outerPath = Path()
        val innerPath = Path()
        for (k in 0 until 6) {
            val angle = (PI / 6.0 + k * PI / 3.0).toFloat()
            val ox = c.x + cos(angle) * outer
            val oy = c.y + sin(angle) * outer
            val ix = c.x + cos(angle) * inner
            val iy = c.y + sin(angle) * inner
            if (k == 0) {
                outerPath.moveTo(ox, oy)
                innerPath.moveTo(ix, iy)
            } else {
                outerPath.lineTo(ox, oy)
                innerPath.lineTo(ix, iy)
            }
        }
        outerPath.close()
        innerPath.close()
        drawPath(
            outerPath,
            Brush.radialGradient(
                listOf(accent.copy(alpha = 0.55f), accent.copy(alpha = 0.12f)),
                center = Offset(c.x - outer * 0.3f, c.y - outer * 0.3f),
                radius = outer * 1.6f,
            ),
        )
        drawPath(outerPath, accent, style = Stroke(width = 1.5.dp.toPx()))
        drawPath(innerPath, accent.copy(alpha = 0.85f))
    }
}

/** A switch with a title and a description on a panel row; the whole row toggles it. */
@Composable
internal fun SettingRow(
    title: String,
    description: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
) {
    val shape = RoundedCornerShape(18.dp)
    val colors = themeColors
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(shape)
            .background(colors.panel.copy(alpha = CARD_PANEL_ALPHA))
            .border(1.dp, colors.panelBorder.copy(alpha = 0.7f), shape)
            .toggleable(value = checked, role = Role.Switch, onValueChange = onCheckedChange)
            .padding(horizontal = 16.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f)) {
            Text(text = title, style = MaterialTheme.typography.titleMedium, color = colors.textPrimary)
            Text(text = description, style = MaterialTheme.typography.bodySmall, color = colors.textSecondary)
        }
        Spacer(Modifier.width(12.dp))
        Switch(
            checked = checked,
            onCheckedChange = null,
            colors = SwitchDefaults.colors(
                checkedThumbColor = colors.switchThumb,
                checkedTrackColor = colors.primary,
                checkedBorderColor = colors.primary,
                uncheckedThumbColor = colors.textSecondary,
                uncheckedTrackColor = colors.backgroundMid,
                // The track blends into the row, so the outline in the thumb colour marks the switch.
                uncheckedBorderColor = colors.textSecondary,
            ),
        )
    }
}
