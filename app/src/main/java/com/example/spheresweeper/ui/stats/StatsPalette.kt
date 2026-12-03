package com.example.spheresweeper.ui.stats

import androidx.compose.runtime.Composable
import androidx.compose.runtime.ReadOnlyComposable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.compositeOver
import androidx.compose.ui.graphics.luminance
import com.example.spheresweeper.ui.CARD_PANEL_ALPHA
import com.example.spheresweeper.ui.theme.themeColors

/**
 * Colours of the statistics charts. Text never takes a series colour: labels use the theme's text
 * colours. The hues follow the theme's blue, with enough chroma to read as data and 3:1 contrast
 * against the card panel.
 *
 * - [accent]: the main series, bars, sparklines and the dot of a won game;
 * - [record]: the step line of successive records and the best zombie level;
 * - [walls]: rows of boards with walls (rows without walls use [accent]);
 * - [context]: context dots and the older series of a comparison;
 * - [grid] / [axis]: gridlines and row hairlines / baselines and ticks;
 * - [track]: the empty part of rate bars and level meters;
 * - [hardness]: hardness levels 0..3, an ordinal ramp.
 *
 * The ring around end dots takes the panel colour of the current theme ([chartSurface]), not a colour
 * of this palette, so it matches the card on every theme.
 */
internal class ChartPalette(
    val accent: Color,
    val record: Color,
    val walls: Color,
    val context: Color,
    val grid: Color,
    val axis: Color,
    val track: Color,
    val hardness: List<Color>,
)

internal val LightChartPalette = ChartPalette(
    accent = Color(0xFF346AAC),
    record = Color(0xFFB98918),
    walls = Color(0xFFBC662F),
    // 3.2:1 on the darkest light panel (0xFFF8F9FB, white at 85 % over Akwarela's background) and
    // 3.4:1 on white; lighter and greyer than accent (5.2:1), so it reads as the secondary series.
    context = Color(0xFF808DA1),
    grid = Color(0xFFE4E9EF),
    axis = Color(0xFFC2C9D2),
    track = Color(0xFFDDE6F1),
    hardness = listOf(Color(0xFF79A7E2), Color(0xFF4C82C6), Color(0xFF285E9F), Color(0xFF1D487C)),
)

internal val DarkChartPalette = ChartPalette(
    accent = Color(0xFF689BDB),
    record = Color(0xFFBF9638),
    walls = Color(0xFFD1834B),
    // 3.4:1 on the Zmierzch panel (0xFF312E3C at its lightest) and 4.4:1 on the Kosmos panel
    // (0xFF12183F); darker and greyer than accent (4.6:1 and 5.9:1), so it reads as the secondary series.
    context = Color(0xFF837E9C),
    grid = Color(0xFF3D3A4A),
    axis = Color(0xFF575268),
    track = Color(0xFF3B4258),
    hardness = listOf(Color(0xFF4C82C6), Color(0xFF6295D4), Color(0xFF95BAEA), Color(0xFFC4DBF7)),
)

/** The chart palette of the current theme: the dark one over a dark background, the light one otherwise. */
internal val chartPalette: ChartPalette
    @Composable
    @ReadOnlyComposable
    get() = if (themeColors.backgroundBottom.luminance() < 0.5f) DarkChartPalette else LightChartPalette

/**
 * The opaque colour a stats card shows: the theme's panel at [CARD_PANEL_ALPHA] over the middle of the
 * theme's background. Rings drawn in it around chart marks blend into the card on every theme.
 */
internal val chartSurface: Color
    @Composable
    @ReadOnlyComposable
    get() {
        val colors = themeColors
        return colors.panel.copy(alpha = CARD_PANEL_ALPHA).compositeOver(colors.backgroundMid)
    }
