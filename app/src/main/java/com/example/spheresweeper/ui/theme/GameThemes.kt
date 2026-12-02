package com.example.spheresweeper.ui.theme

import android.graphics.Typeface
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import com.example.spheresweeper.R

/**
 * Registry of the themes, in the order the settings show them; the first one is the default.
 *
 * A new theme needs one entry in [all], its name in both strings_ui.xml files, a window colour and
 * style in colors.xml and themes.xml and, for a bundled font, a static TTF file in res/font together
 * with the font's licence in assets/licenses.
 */
object GameThemes {

    val all: List<GameTheme> = listOf(
        GameTheme(
            id = "akwarela",
            nameRes = R.string.theme_akwarela,
            dark = false,
            windowStyle = R.style.Theme_SphereSweeper_Akwarela,
            backdrop = Backdrop.GRADIENT,
            font = ThemeFont.Bundled(R.font.lora_semibold, FontWeight.SemiBold),
            sphere = pastelSphere(
                covered = listOf(0xFFB2C2D2, 0xFFBDB9CE),
                revealed = 0xFFF7F7F5,
                border = 0xFF8693A2,
                ocean = 0xFF7F96AB to 0xFF6C8296,
                coast = 0xFF29303C,
                numbers = listOf(0xFF3E5A79, 0xFF4B6D58, 0xFF985A4B, 0xFF655484, 0xFF85663F, 0xFF3F6D70, 0xFF4F5058, 0xFF895870),
                ink = 0xFF2C3644,
                far = 0xFF856419,
                farOutline = 0xFF3B2B07,
                line = 0xFF003F36,
                wallCore = 0xFF9A5A2C,
                wallGlow = 0xFFE3A46E,
                hint = 0xFF4D6C90,
                lock = 0xFF857A55,
                flag = 0xFFC4847B,
                pole = 0xFF5E6672,
                portals = listOf(0xFFA77A99, 0xFF5F86B0, 0xFF6E9A78, 0xFF7C6AA8, 0xFFB9675F, 0xFF5E6672),
                core = listOf(0xFF9AA6B4, 0xFF8693A2, 0xFF6B7787),
                playerCells = listOf(0xFFDBF0FF, 0xFFFFEDDB),
                ownedFlag = 0xFFA56F67,
            ),
            ui = pastelUi(
                background = listOf(0xFFE9EDF1, 0xFFDEE4EA, 0xFFD2DAE2),
                text = listOf(0xFF2C3644, 0xFF424955, 0xFF555E6B),
                panelTop = 0xFFFAFBFC,
                panelBorder = 0xFFB4BFCC,
                primary = 0xFF446080,
                secondary = 0xFF6C5C8C,
                blue = 0xFF4A6F96,
                gold = 0xFF7A5B16,
                success = 0xFF456F4C,
                danger = 0xFFA04F48,
                heart = 0xFFA4566F,
                walls = 0xFF9A5A2C,
                lines = 0xFF23756A,
                portals = 0xFF8E5F80,
                locks = 0xFF7A6F48,
                boardAccents = listOf(0xFF5B8A94, 0xFF4D6C90, 0xFF7A6A9E),
                players = listOf(0xFF2D5C94, 0xFF934612),
                onAccent = 0xFFFFFFFF,
                branchText = BranchTextColors(
                    trunk = Color(0xFF415B79),
                    walls = Color(0xFF814C25),
                    far = Color(0xFF705415),
                    lines = Color(0xFF1E635A),
                    mixed = Color(0xFF5F517B),
                    portals = Color(0xFF734D68),
                    locks = Color(0xFF62593A),
                    islands = Color(0xFF3D5C7C),
                ),
            ),
        ),
        GameTheme(
            id = "szalwia",
            nameRes = R.string.theme_szalwia,
            dark = false,
            windowStyle = R.style.Theme_SphereSweeper_Szalwia,
            backdrop = Backdrop.GRADIENT,
            font = ThemeFont.Bundled(R.font.libre_baskerville_bold, FontWeight.Bold, scale = 0.94f),
            sphere = pastelSphere(
                covered = listOf(0xFFBAC9BC, 0xFFD6C1B9),
                revealed = 0xFFFAFAF7,
                border = 0xFF8D998E,
                ocean = 0xFF8AA1A7 to 0xFF768E97,
                coast = 0xFF323B4A,
                numbers = listOf(0xFF45607E, 0xFF4E7055, 0xFF9C5C4B, 0xFF6D5887, 0xFF87683A, 0xFF467579, 0xFF55594F, 0xFF8D5971),
                ink = 0xFF363C35,
                far = 0xFF86661E,
                farOutline = 0xFF3C2C0B,
                line = 0xFF00453C,
                wallCore = 0xFF9C5B2E,
                wallGlow = 0xFFE2A472,
                hint = 0xFF557560,
                lock = 0xFF857A4E,
                flag = 0xFFBD7169,
                pole = 0xFF5D635C,
                portals = listOf(0xFF7C8FB0, 0xFFA0708F, 0xFF7D6AA6, 0xFFB9675F, 0xFF5F8A6A, 0xFF5D635C),
                core = listOf(0xFFA3AEA4, 0xFF8D998E, 0xFF717D72),
                playerCells = listOf(0xFFE3F3FF, 0xFFFFF0E0),
                ownedFlag = 0xFFB46B64,
            ),
            ui = pastelUi(
                background = listOf(0xFFECEEEA, 0xFFE2E6E0, 0xFFD8DDD5),
                text = listOf(0xFF353A34, 0xFF474C46, 0xFF5B615A),
                panelTop = 0xFFFBFBF9,
                panelBorder = 0xFFBCC5BB,
                primary = 0xFF4A6654,
                secondary = 0xFF7B5C75,
                blue = 0xFF51708E,
                gold = 0xFF785B1B,
                success = 0xFF4C6D53,
                danger = 0xFF9C5147,
                heart = 0xFFA45A72,
                walls = 0xFF9C5B2E,
                lines = 0xFF2A766C,
                portals = 0xFF5D7099,
                locks = 0xFF7A7046,
                boardAccents = listOf(0xFF6A8F84, 0xFF557560, 0xFF8E6A84),
                players = listOf(0xFF2F5A8E, 0xFF934612),
                onAccent = 0xFFFFFFFF,
                branchText = BranchTextColors(
                    trunk = Color(0xFF46604F),
                    walls = Color(0xFF834C27),
                    far = Color(0xFF6E5418),
                    lines = Color(0xFF23635B),
                    mixed = Color(0xFF6C5267),
                    portals = Color(0xFF4A5A7A),
                    locks = Color(0xFF625A38),
                    islands = Color(0xFF425C74),
                ),
            ),
        ),
        GameTheme(
            id = "porcelana",
            nameRes = R.string.theme_porcelana,
            dark = false,
            windowStyle = R.style.Theme_SphereSweeper_Porcelana,
            backdrop = Backdrop.GRADIENT,
            font = ThemeFont.Bundled(R.font.eb_garamond_semibold, FontWeight.SemiBold, scale = 1.1f),
            sphere = pastelSphere(
                covered = listOf(0xFFC4CCDA, 0xFFAFBACE),
                revealed = 0xFFFCFCFD,
                border = 0xFF6B7C99,
                ocean = 0xFF647A98 to 0xFF536987,
                // Nearly black: the darkest of the pastel oceans needs it for 3:1 against the coast.
                coast = 0xFF11151A,
                numbers = listOf(0xFF36508A, 0xFF3F6A57, 0xFF954B48, 0xFF5E4F88, 0xFF8A6337, 0xFF3E6B72, 0xFF434858, 0xFF874E69),
                ink = 0xFF25324E,
                far = 0xFF80601C,
                farOutline = 0xFF392A0A,
                line = 0xFF00362D,
                wallCore = 0xFF955528,
                wallGlow = 0xFFDE9E68,
                hint = 0xFF36508A,
                lock = 0xFF7C6E45,
                flag = 0xFFB5695F,
                pole = 0xFF465066,
                portals = listOf(0xFFA98455, 0xFFA0708F, 0xFF5E8C6E, 0xFF7C6AA8, 0xFFB9675F, 0xFF465066),
                core = listOf(0xFF8494AD, 0xFF6B7C99, 0xFF515F78),
                playerCells = listOf(0xFFDBF0FF, 0xFFFFEBD6),
                ownedFlag = 0xFFB3685E,
            ),
            ui = pastelUi(
                background = listOf(0xFFEEF1F5, 0xFFE5E9EF, 0xFFDCE2EA),
                text = listOf(0xFF25324E, 0xFF424C65, 0xFF576179),
                panelTop = 0xFFFCFCFD,
                panelBorder = 0xFFB3BDCF,
                primary = 0xFF36508A,
                secondary = 0xFF5E4F88,
                blue = 0xFF3E5F96,
                gold = 0xFF7B5C1A,
                success = 0xFF3F6A57,
                danger = 0xFF9E4A45,
                heart = 0xFF9C4E6C,
                walls = 0xFF955528,
                lines = 0xFF1F6F6A,
                portals = 0xFF8A6A40,
                locks = 0xFF6F6340,
                boardAccents = listOf(0xFF4F7A90, 0xFF36508A, 0xFF6A5A96),
                players = listOf(0xFF2A5592, 0xFF934612),
                onAccent = 0xFFFCFCFD,
                branchText = BranchTextColors(
                    trunk = Color(0xFF36508A),
                    walls = Color(0xFF864C24),
                    far = Color(0xFF745719),
                    lines = Color(0xFF1C6560),
                    mixed = Color(0xFF5E4F88),
                    portals = Color(0xFF735835),
                    locks = Color(0xFF665B3B),
                    islands = Color(0xFF3C5B90),
                ),
            ),
        ),
        GameTheme(
            id = "zmierzch",
            nameRes = R.string.theme_zmierzch,
            dark = true,
            windowStyle = R.style.Theme_SphereSweeper_Zmierzch,
            backdrop = Backdrop.GRADIENT,
            font = ThemeFont.Bundled(R.font.crimson_pro_semibold, FontWeight.SemiBold, scale = 1.08f),
            sphere = pastelSphere(
                covered = listOf(0xFFC4A8B5, 0xFFD0BCA6),
                revealed = 0xFF4A4757,
                border = 0xFF2B2933,
                borderAlpha = 0.7f,
                ocean = 0xFF2E3546 to 0xFF242B3A,
                // A light coast on the dark ocean and the dark revealed cells; the dark casing sets it
                // off from the light covered cells.
                coast = 0xFFC9D6EA,
                coastCasing = 0xFF1C1A22,
                wave = 0xFF96C3FF,
                waveAlpha = 0.45f,
                numbers = listOf(0xFFB2C6DC, 0xFFB3CAB4, 0xFFE2BBB3, 0xFFCBBFDD, 0xFFDCC4A0, 0xFFA9CBC9, 0xFFDEDAE4, 0xFFDCBBCB),
                ink = 0xFF25232E,
                far = 0xFFE3C47E,
                farOutline = 0xFF221C0E,
                line = 0xFF87FFE1,
                wallCore = 0xFFF6D9B4,
                wallGlow = 0xFFE08A50,
                hint = 0xFFA9BFD8,
                lock = 0xFFCDBB8C,
                lockText = 0xFF2B2933,
                // Darker than a pastel pennant so that flags stand out on the light covered cells.
                flag = 0xFFB65A55,
                pole = 0xFF2B2933,
                portals = listOf(0xFF9FC2B8, 0xFFE3A6BE, 0xFFA9B8E8, 0xFFF2E6C8, 0xFF8FCF9A, 0xFFE89A8F),
                core = listOf(0xFF3A3746, 0xFF2B2933, 0xFF1C1A22),
                // Light numbers on dark revealed cells: a dark shadow and dark outlines, as in space.
                digitShadow = 0xFF000000,
                digitShadowAlpha = 0.35f,
                decalOutline = 0xFF25232E,
                decalOutlineAlpha = 0.55f,
                lostMineCell = 0xFF8E8A9A,
                detonatedCell = 0xFF9A5550,
                wrongFlagCell = 0xFF8C5A60,
                wrongFlag = 0xFF9A9CA3,
                wrongPole = 0xFF7D8089,
                confetti = listOf(0xFFE3C47E, 0xFFA9CDA9, 0xFFA9BFD8, 0xFFC3B5D8, 0xFFE3A6BE, 0xFFE8A397),
                halo = 0xFFC4A8B5,
                haloAlpha = 0.25f,
                pool = 0x60000000,
                // A white gloss lowers the contrast of light digits on dark cells, least when it covers
                // the digits as well, so the dusk theme draws a faint gloss over everything.
                glossAlpha = 0.06f,
                decalsOverGloss = false,
                win = 0xFFE3C47E to 0xFFA9CDA9,
                lighting = DUSK_LIGHTING,
                // Dark tints under the light digits, shaded like the revealed cells.
                playerCells = listOf(0xFF23477E, 0xFF703A16),
                playerCellMinShade = 0f,
                // The dark flag of the light covered cells vanishes on the dark player cells.
                ownedFlag = 0xFFF2C2BC,
                ownedPole = 0xFFF5F3F8,
                horde = DARK_HORDE,
            ),
            ui = UiPalette(
                backgroundTop = Color(0xFF3A3746),
                backgroundMid = Color(0xFF302D3A),
                backgroundBottom = Color(0xFF25232E),
                nebulaPrimary = Color.Transparent,
                nebulaSecondary = Color.Transparent,
                primary = Color(0xFFA9BFD8),
                secondary = Color(0xFFC3B5D8),
                blue = Color(0xFF9DB6E0),
                gold = Color(0xFFE3C47E),
                success = Color(0xFFA9CDA9),
                danger = Color(0xFFE8A397),
                heart = Color(0xFFE3A6BE),
                walls = Color(0xFFEBA36F),
                lines = Color(0xFF8FD3C4),
                portals = Color(0xFF9FC2B8),
                locks = Color(0xFFCDBB8C),
                players = listOf(Color(0xFF9EC2F2), Color(0xFFF2B486)),
                boardAccents = listOf(Color(0xFFA9CBC9), Color(0xFFA9BFD8), Color(0xFFC3B5D8)),
                textPrimary = Color(0xFFF5F3F8),
                textSecondary = Color(0xFFD8D4DF),
                textMuted = Color(0xFFBAB5C6),
                panel = Color(0xFF2F2C3A),
                panelTop = Color(0xFF3A3746),
                panelBorder = Color(0xFF575268),
                onAccent = Color(0xFF25232E),
                switchThumb = Color(0xFF25232E),
                completedFill = 0.35f,
                glow = 0.8f,
            ),
        ),
        GameTheme(
            id = "kosmos",
            nameRes = R.string.theme_kosmos,
            dark = true,
            windowStyle = R.style.Theme_SphereSweeper_Kosmos,
            backdrop = Backdrop.STARS,
            font = ThemeFont.System("sans-serif-condensed", Typeface.BOLD),
            sphere = spaceSphere(),
            ui = spaceUi(),
        ),
    )

    /** The theme of a fresh install and of an unknown stored identifier. */
    val default: GameTheme get() = all.first()

    /** Theme with identifier [id], or [default] for null or an unknown identifier. */
    fun byId(id: String?): GameTheme = all.firstOrNull { it.id == id } ?: default
}

/**
 * Soft lighting of the pastel themes: high ambient light and little modelling, so that the cells read
 * as paper and watercolour rather than glossy plastic. The revealed-cell terms are parameters because a
 * dark theme needs them lower (see [DUSK_LIGHTING]).
 */
private fun pastelLighting(
    revealedFlat: Float = 0.86f,
    revealedLit: Float = 0.16f,
    revealedSheen: Float = 0.04f,
): SphereLighting = SphereLighting(
    ambient = 0.62f,
    diffuse = 0.42f,
    coveredFlat = 0.78f,
    coveredLit = 0.28f,
    coveredGloss = 0.1f,
    rim = Rgb.BLACK,
    revealedFlat = revealedFlat,
    revealedLit = revealedLit,
    revealedSheen = revealedSheen,
    revealedLift = Rgb.BLACK,
    oceanFlat = 0.9f,
    oceanLit = 0.2f,
    oceanSheen = 0.08f,
    oceanGlint = 0.1f,
    oceanJitter = 0.12f,
    oceanGlossTint = Rgb(1f, 1f, 1f),
    oceanRim = Rgb.BLACK,
)

private val PASTEL_LIGHTING = pastelLighting()

/**
 * Pastel lighting for light digits on dark revealed cells. Brighter shading would lower the contrast of
 * the digits, so the revealed cells get no sheen and a slightly lower flat part. The dusk theme draws
 * its gloss over the digits; at full light and full gloss every number colour, the far colour and the
 * line colour of the dusk theme stay above 4.5:1 against the revealed cell.
 */
private val DUSK_LIGHTING = pastelLighting(revealedFlat = 0.82f, revealedSheen = 0f)

/** Horde colour of the dark themes ([SpherePalette.horde]): a sickly green that shows on dark revealed cells. */
private val DARK_HORDE = Rgb(0.42f, 0.68f, 0.25f)

/**
 * Horde colour of the light themes ([SpherePalette.horde]): darker and more saturated than [DARK_HORDE]
 * at about the same hue (CIE L* 53 and chroma 72 against 65 and 63). The renderer mixes 40 % of it into
 * an eaten cell; on the near-white revealed cells of the light themes that puts the eaten cell 18 to 19
 * CIE L* units below a revealed one and changes its hue as well. A darker mix would drop the brown and
 * teal numbers below 3:1 against the eaten cell; at this colour every number keeps 3:1 against the
 * unshaded eaten cell and about 2.75:1 at the dimmest pastel shade.
 */
private val LIGHT_HORDE = Rgb.hex(0xFF3C9006)

/**
 * Ball palette of a pastel theme. The defaults fit a light theme: paper-coloured revealed cells with
 * dark numbers and no digit shadow, light outlines around icons, a soft shadow under the ball and a
 * faint white halo and gloss. The gloss lies under the digits, which keeps dark digits at their
 * contrast against the cell. Ocean waves are translucent white and the dark [coast] needs no casing;
 * the dot on covered cells takes half black, which keeps it at 3:1 or more against the lit fill.
 * [playerCells] are pale tints shown at full colour at every light ([playerCellMinShade] 1); a light
 * theme's tints are chosen so that every number, far and line colour keeps 4.5:1 on them.
 * [line] lies at an OKLab distance of 0.12 or more from every number colour and the far colour, so a
 * line number never reads as a plain digit; on light revealed cells that takes a deep teal, darker
 * than the numbers, as a lighter teal would sit too close to number 6 or drop below 4.5:1.
 * [horde] takes the dark green of the light themes ([LIGHT_HORDE]); a dark theme sets [DARK_HORDE].
 */
private fun pastelSphere(
    covered: List<Long>,
    revealed: Long,
    border: Long,
    ocean: Pair<Long, Long>,
    coast: Long,
    numbers: List<Long>,
    ink: Long,
    far: Long,
    farOutline: Long,
    line: Long,
    wallCore: Long,
    wallGlow: Long,
    hint: Long,
    lock: Long,
    flag: Long,
    pole: Long,
    portals: List<Long>,
    core: List<Long>,
    playerCells: List<Long>,
    playerCellMinShade: Float = 1f,
    ownedFlag: Long = flag,
    ownedPole: Long = pole,
    unownedMine: Long = ink,
    borderAlpha: Float = 0.55f,
    coastCasing: Long = 0x00000000,
    wave: Long = 0xFFFFFFFF,
    waveAlpha: Float = 0.6f,
    coveredDotDarken: Float = 0.5f,
    coveredDotLighten: Float = 0f,
    lockText: Long = revealed,
    digitShadow: Long = ink,
    digitShadowAlpha: Float = 0f,
    decalOutline: Long = revealed,
    decalOutlineAlpha: Float = 0.6f,
    lostMineCell: Long = 0xFFB0B3BA,
    detonatedCell: Long = 0xFFA0605B,
    wrongFlagCell: Long = 0xFFD4A9A3,
    wrongFlag: Long = 0xFF7D8089,
    wrongPole: Long = 0xFF6A6D75,
    confetti: List<Long> = listOf(0xFFD9B26A, 0xFF8FB89A, 0xFF8FB0D0, 0xFFB49ACB, 0xFFD79AB0, 0xFFD98C7A),
    halo: Long = 0xFFFFFFFF,
    haloAlpha: Float = 0.35f,
    pool: Long = 0x38282846,
    glossAlpha: Float = 0.22f,
    decalsOverGloss: Boolean = true,
    win: Pair<Long, Long> = 0xFFE8C77A to 0xFF9BC4A0,
    lighting: SphereLighting = PASTEL_LIGHTING,
    horde: Rgb = LIGHT_HORDE,
): SpherePalette = SpherePalette(
    covered = covered.map { Rgb.hex(it) },
    revealed = Rgb.hex(revealed),
    revealedDesaturation = 0f,
    revealedSwatch = argb(revealed),
    lighting = lighting,
    border = withAlpha(border, borderAlpha),
    oceanSouth = Rgb.hex(ocean.first),
    oceanNorth = Rgb.hex(ocean.second),
    wave = withAlpha(wave, waveAlpha),
    coast = argb(coast),
    coastCasing = argb(coastCasing),
    coveredDotDarken = coveredDotDarken,
    coveredDotLighten = coveredDotLighten,
    numbers = IntArray(numbers.size + 1) { if (it == 0) argb(ink) else argb(numbers[it - 1]) },
    digitShadow = argb(digitShadow),
    digitShadowAlpha = digitShadowAlpha,
    decalOutline = argb(decalOutline),
    decalOutlineAlpha = decalOutlineAlpha,
    far = argb(far),
    farOutline = argb(farOutline),
    line = argb(line),
    wallCore = argb(wallCore),
    wallGlow = argb(wallGlow),
    hint = argb(hint),
    lock = argb(lock),
    lockText = argb(lockText),
    flag = argb(flag),
    pole = argb(pole),
    wrongFlag = argb(wrongFlag),
    wrongPole = argb(wrongPole),
    mine = argb(ink),
    mineOnRed = argb(0xFF2A1A1C),
    mineHighlight = argb(0x8CFFFFFF),
    explodedCell = Rgb.hex(0xFFC9655C),
    detonatedCell = Rgb.hex(detonatedCell),
    lostMineCell = Rgb.hex(lostMineCell),
    wrongFlagCell = Rgb.hex(wrongFlagCell),
    tint = argb(0xFFC4605A),
    portals = IntArray(portals.size) { argb(portals[it]) },
    confetti = IntArray(confetti.size) { argb(confetti[it]) },
    halo = intArrayOf(
        withAlpha(halo, haloAlpha), withAlpha(halo, haloAlpha), withAlpha(halo, haloAlpha * 0.5f), withAlpha(halo, 0f),
    ),
    pool = intArrayOf(argb(pool), withAlpha(pool, 0f)),
    core = IntArray(3) { argb(core[it]) },
    gloss = intArrayOf(
        withAlpha(0xFFFFFFFF, glossAlpha), withAlpha(0xFFFFFFFF, glossAlpha * 0.3f), withAlpha(0xFFFFFFFF, 0f),
    ),
    decalsOverGloss = decalsOverGloss,
    win = intArrayOf(
        withAlpha(win.first, 0f), withAlpha(win.first, 0f), withAlpha(win.first, 0.63f),
        withAlpha(win.second, 0.31f), withAlpha(win.second, 0f),
    ),
    explosion = intArrayOf(
        argb(0xFFFFFFFF), argb(0xFFFFE6B0), argb(0xCCE89A6A), argb(0x66C4605A), argb(0x00C4605A),
    ),
    playerCells = playerCells.map { Rgb.hex(it) },
    playerCellMinShade = playerCellMinShade,
    ownedFlag = argb(ownedFlag),
    ownedPole = argb(ownedPole),
    unownedMine = argb(unownedMine),
    horde = horde,
)

/**
 * Screen colours of a light pastel theme: white panels over the gradient. [text] lists the primary,
 * secondary and muted text colours; even the muted one keeps 4.5:1 on the bare gradient and on the
 * card panels. Each of them is at least 1.3 times the contrast of the next one, so the three levels
 * stay apart where they sit side by side. [branchText] holds darker shades of the branch colours for
 * text, at 4.5:1 or more on the gradient and on the tinted level nodes. [players] are darker shades of
 * the players' cell tints, at 4.5:1 or more on the gradient and on the panels.
 * [primary], [secondary], [success] and [danger] stay dark enough that [onAccent] keeps 4.5:1 on a
 * filled button, whose gradient runs from one of them to [secondary] at 0.9 alpha over a white panel.
 */
private fun pastelUi(
    background: List<Long>,
    text: List<Long>,
    panelTop: Long,
    panelBorder: Long,
    primary: Long,
    secondary: Long,
    blue: Long,
    gold: Long,
    success: Long,
    danger: Long,
    heart: Long,
    walls: Long,
    lines: Long,
    portals: Long,
    locks: Long,
    boardAccents: List<Long>,
    players: List<Long>,
    onAccent: Long,
    branchText: BranchTextColors,
): UiPalette = UiPalette(
    backgroundTop = Color(background[0]),
    backgroundMid = Color(background[1]),
    backgroundBottom = Color(background[2]),
    nebulaPrimary = Color.Transparent,
    nebulaSecondary = Color.Transparent,
    primary = Color(primary),
    secondary = Color(secondary),
    blue = Color(blue),
    gold = Color(gold),
    success = Color(success),
    danger = Color(danger),
    heart = Color(heart),
    walls = Color(walls),
    lines = Color(lines),
    portals = Color(portals),
    locks = Color(locks),
    players = players.map { Color(it) },
    boardAccents = boardAccents.map { Color(it) },
    textPrimary = Color(text[0]),
    textSecondary = Color(text[1]),
    textMuted = Color(text[2]),
    panel = Color(0xFFFFFFFF),
    panelTop = Color(panelTop),
    panelBorder = Color(panelBorder),
    onAccent = Color(onAccent),
    switchThumb = Color(0xFFFFFFFF),
    completedFill = 0.32f,
    glow = 0.6f,
    branchText = branchText,
)

/** The original space look: strongly lit glossy cells, dark revealed cells and bright decals. */
private fun spaceSphere(): SpherePalette = SpherePalette(
    covered = listOf(Rgb(0.05f, 0.82f, 0.78f), Rgb(0.16f, 0.46f, 1.00f), Rgb(0.64f, 0.30f, 1.00f)),
    revealed = null,
    revealedDesaturation = 0.62f,
    revealedSwatch = argb(0xFF2E3341),
    lighting = SphereLighting(
        ambient = 0.30f,
        diffuse = 0.75f,
        coveredFlat = 0f,
        coveredLit = 1f,
        coveredGloss = 0.42f,
        rim = Rgb(0.18f, 0.25f, 0.55f),
        revealedFlat = 0.08f,
        revealedLit = 0.25f,
        revealedSheen = 0.15f,
        revealedLift = Rgb(0.03f, 0.035f, 0.05f),
        oceanFlat = 0f,
        oceanLit = 1f,
        oceanSheen = 0.2f,
        oceanGlint = 0.18f,
        oceanJitter = 0.25f,
        oceanGlossTint = Rgb(0.45f, 0.7f, 1f),
        oceanRim = Rgb(0.04f, 0.08f, 0.2f),
    ),
    border = argb(0xF00A0C12),
    oceanSouth = Rgb(0.03f, 0.1f, 0.3f),
    oceanNorth = Rgb(0.03f, 0.1f, 0.3f),
    wave = withAlpha(0xFF96C3FF, 0.45f),
    coast = argb(0xFFC9D6EA),
    coastCasing = argb(0xFF05060B),
    // The covered cells run from dim to bright neon under the strong lighting: a nearly black dot on
    // the bright ones, a light one where the cell is too dark for any darker dot to stand out.
    coveredDotDarken = 0.85f,
    coveredDotLighten = 0.7f,
    numbers = intArrayOf(
        argb(0xFFFFFFFF),
        argb(0xFF5AA8FF), // 1 blue
        argb(0xFF5ED66E), // 2 green
        argb(0xFFFF5A5A), // 3 red
        argb(0xFFB98CFF), // 4 violet
        argb(0xFFFF9F45), // 5 orange
        argb(0xFF3ED8D8), // 6 cyan
        argb(0xFFE6E8EE), // 7 light grey
        argb(0xFFFF80C8), // 8 pink
    ),
    digitShadow = argb(0xFF000000),
    digitShadowAlpha = 0.45f,
    decalOutline = argb(0xFF000000),
    decalOutlineAlpha = 0.45f,
    far = argb(0xFFFFD166),
    farOutline = argb(0xFF000000),
    // Aquamarine, at an OKLab distance of 0.12 or more from the cyan 6, the green 2 and the other numbers.
    line = argb(0xFF6CFFCF),
    wallCore = argb(0xFFFFF3D6),
    wallGlow = argb(0xFFFF9A3C),
    hint = argb(0xFF4FE3FF),
    lock = argb(0xFFC6F25A),
    lockText = argb(0xFF16200A),
    flag = argb(0xFFFF4A57),
    pole = argb(0xFFF2F4F8),
    wrongFlag = argb(0xFF9A9CA3),
    wrongPole = argb(0xFF7D8089),
    mine = argb(0xFF0D0F16),
    mineOnRed = argb(0xFF1A0508),
    mineHighlight = argb(0x8CC8CCD6),
    explodedCell = Rgb(0.95f, 0.13f, 0.16f),
    detonatedCell = Rgb(0.62f, 0.10f, 0.14f),
    lostMineCell = Rgb(0.31f, 0.32f, 0.36f),
    wrongFlagCell = Rgb(0.50f, 0.16f, 0.19f),
    tint = argb(0xFFFF2040),
    // Clearly apart from each other and from the gold of far cells, the turquoise of line cells, the
    // orange of walls and the lime of locks.
    portals = intArrayOf(
        argb(0xFFFF5CD8), // magenta
        argb(0xFF4FA3FF), // azure
        argb(0xFFF4F6FF), // white
        argb(0xFF9B7BFF), // violet
        argb(0xFF4CEB7E), // green
        argb(0xFFFF5C6E), // rose red
    ),
    confetti = intArrayOf(
        argb(0xFFFFD166), argb(0xFF5CF2A8), argb(0xFF4FE3FF), argb(0xFFA77BFF), argb(0xFFFF7AD9), argb(0xFFFF6B6B),
    ),
    halo = intArrayOf(argb(0x5545A0FF), argb(0x5545A0FF), argb(0x3045A0FF), argb(0x00203060)),
    pool = intArrayOf(argb(0x663A6BFF), argb(0x00203080)),
    core = intArrayOf(argb(0xFF1E2C66), argb(0xFF0B1030), argb(0xFF020308)),
    gloss = intArrayOf(argb(0x3CFFFFFF), argb(0x12FFFFFF), argb(0x00FFFFFF)),
    decalsOverGloss = false,
    win = intArrayOf(argb(0x00FFD166), argb(0x00FFD166), argb(0xB0FFD166), argb(0x505CF2A8), argb(0x005CF2A8)),
    explosion = intArrayOf(argb(0xFFFFFFFF), argb(0xFFFFE08A), argb(0xCCFF7A2E), argb(0x66E0203A), argb(0x00E0203A)),
    // Deep blue and deep orange: the bright digits keep 4.5:1 on them at full light wherever the gloss
    // stays at or below its middle stop. Under its brightest spot, which lies over the digits too, they
    // drop to about 3.1:1; the untinted revealed cells drop to about 2.2:1 there.
    playerCells = listOf(Rgb.hex(0xFF0A3C8C), Rgb.hex(0xFF703808)),
    playerCellMinShade = 0f,
    // The neon flag keeps 4.3:1 or more on both player cells.
    ownedFlag = argb(0xFFFF4A57),
    ownedPole = argb(0xFFF2F4F8),
    // The dark mine colour nearly vanishes on the dim lost-mine cells; a light grey keeps 3.9:1.
    unownedMine = argb(0xFFC8CCD6),
    horde = DARK_HORDE,
)

/** Deep-space screen colours: dark translucent panels and bright neon accents. */
private fun spaceUi(): UiPalette = UiPalette(
    backgroundTop = Color(0xFF0B1238),
    backgroundMid = Color(0xFF070A22),
    backgroundBottom = Color(0xFF02030A),
    nebulaPrimary = Color(0xFF6B3BD6),
    nebulaSecondary = Color(0xFF1AA7B8),
    primary = Color(0xFF4FE3FF),
    secondary = Color(0xFFA77BFF),
    blue = Color(0xFF5882FF),
    gold = Color(0xFFFFD166),
    success = Color(0xFF5CF2A8),
    danger = Color(0xFFFF4D6A),
    heart = Color(0xFFFF6FA8),
    walls = Color(0xFFFF9A3C),
    lines = Color(0xFF7DF9E1),
    portals = Color(0xFFFF5CD8),
    locks = Color(0xFFC6F25A),
    players = listOf(Color(0xFF6FA8FF), Color(0xFFFFA65C)),
    boardAccents = listOf(Color(0xFF2EE6D6), Color(0xFF4F8BFF), Color(0xFFB07BFF)),
    textPrimary = Color(0xFFE9EDFF),
    textSecondary = Color(0xFFBCC3E0),
    textMuted = Color(0xFF9EA6C9),
    panel = Color(0xFF141A44),
    panelTop = Color(0xFF1C2460),
    panelBorder = Color(0xFF3A4590),
    onAccent = Color(0xFF071022),
    switchThumb = Color(0xFF04161C),
    // Low enough that the level number in textPrimary keeps 4.5:1 on the brightest branch colour.
    completedFill = 0.42f,
    glow = 1f,
    // The branch colours themselves, except lighter shades of the mixed and islands branches: on the
    // translucent result card over the brightest cells of the ball those two keep 4.5:1 only lighter.
    branchText = BranchTextColors(
        trunk = Color(0xFF4FE3FF),
        walls = Color(0xFFFF9A3C),
        far = Color(0xFFFFD166),
        lines = Color(0xFF7DF9E1),
        mixed = Color(0xFFB18AFF),
        portals = Color(0xFFFF5CD8),
        locks = Color(0xFFC6F25A),
        islands = Color(0xFF799BFF),
    ),
    // The window colour of the original space theme, a shade lighter than the backdrop's bottom.
    windowBackground = Color(0xFF05060F),
    schemeOverrides = SchemeOverrides(
        onPrimary = Color(0xFF00222B),
        primaryContainer = Color(0xFF123B5C),
        onPrimaryContainer = Color(0xFFE9EDFF),
        onSecondary = Color(0xFF1C0A40),
        secondaryContainer = Color(0xFF2E1F66),
        onSecondaryContainer = Color(0xFFE9EDFF),
        onTertiary = Color(0xFF2B1D00),
        onError = Color(0xFF2B0008),
    ),
)
