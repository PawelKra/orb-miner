package com.example.spheresweeper.logic

import kotlin.math.ceil
import kotlin.math.roundToInt

/**
 * Parts of the campaign tree. [TRUNK] is the classic introduction; the other branches grow out of
 * it, each built around board features: walls, far cells, line cells ([MIXED] combines those three),
 * portals, rooms followed by locks at their passages, and islands joined by portals.
 */
enum class Branch { TRUNK, WALLS, FAR, LINES, MIXED, PORTALS, LOCKS, ISLANDS }

/**
 * One fixed campaign level. The meaning of the board fields matches [BoardSize]; [index] counts from 0
 * within [branch] and [id] (for example "walls-07") uses the 1-based [number]. [seed] fixes the ocean,
 * walls, portals, far cells, line cells, locks, mines and the start cell, so the level is the same on
 * every play.
 *
 * [islands] is the island count of [BoardLayout.generate] (0: no ocean), [portals] the extra portal
 * pairs on top of those joining the islands, [locks] the lock count of [NoGuessGenerator.generate] and
 * [rooms] the room count of [BoardLayout.generate] (0: no rooms). With rooms, [locks] is an upper
 * limit: locks stand only at passages between rooms, so a built level may have fewer of them.
 *
 * [mines] is the nominal mine count. Without ocean the built board has exactly that many. With
 * islands the land size is drawn, so [Campaign.buildLevel] puts the branch's mine density on the
 * real land instead ([Campaign.mineCount]); the board then has [PreparedLevel.mines].size mines,
 * which [MinesweeperBoard.mineCount] also reports, and [mines] is only the count for the expected land.
 *
 * [reasoning] is the reasoning target ([LogicSolver.reasoningSteps]) the mines are moved towards by
 * the search of [NoGuessGenerator.generate], with at most [proposals] solved proposals; 0 for both
 * places the mines without the search. [variant] picks the seed among the candidates of the id
 * ([Campaign.seedFor]); the campaign pins the variant whose board meets the quality rules of
 * [Campaign] (see [LevelPin]).
 *
 * [work] and [steps] are measured on the built board and pinned with the variant: the safe cells
 * still covered after the start has been revealed, and the reasoning steps [LogicSolver] needs to clear
 * the board. They set [timeLimitSeconds], the time for the third star ([StarTime]).
 */
data class LevelSpec(
    val id: String,
    val branch: Branch,
    val index: Int,
    val frequency: Int,
    val mines: Int,
    val lives: Int,
    val hints: Int,
    val walls: Int,
    val wallMinLength: Int,
    val wallMaxLength: Int,
    val farCells: Int,
    val lineCells: Int,
    val seed: Long,
    val islands: Int = 0,
    val portals: Int = 0,
    val locks: Int = 0,
    val rooms: Int = 0,
    val reasoning: Int = 0,
    val proposals: Int = 0,
    val variant: Int = 0,
    val work: Int = 0,
    val steps: Int = 0,
) {
    /** 1-based position in the branch, as shown to the player. */
    val number: Int get() = index + 1

    val cellCount: Int get() = 10 * frequency * frequency + 2

    /**
     * Cells in play: all of them without ocean, otherwise the expected land ([Campaign.expectedLand]).
     * The real land of a built level differs by a few cells, since the ocean size is drawn.
     */
    val playCells: Int get() = if (islands > 0) Campaign.expectedLand(cellCount) else cellCount

    /** Share of [playCells] holding a mine, nominal like [mines]. */
    val mineDensity: Double get() = mines.toDouble() / playCells

    /** Seconds within which a win earns the third star; see [StarTime.limitSeconds]. */
    val timeLimitSeconds: Int get() = StarTime.limitSeconds(work, steps)
}

/** A campaign level ready to play: [board] already has its mines and [start] revealed. */
class PreparedLevel(
    val spec: LevelSpec,
    val layout: BoardLayout,
    /** Cell revealed at the start; it shows 0. */
    val start: Int,
    /** Mine cells, sorted ascending; their count is [Campaign.mineCount] of the level. */
    val mines: IntArray,
    val board: MinesweeperBoard,
    /** Mine layouts [NoGuessGenerator] drew from scratch after the first one ([NoGuessLayout.redraws]). */
    val redraws: Int = 0,
    /** Per cell: the region its lock counts, as [NoGuessLayout.lockRegions]; null when locks count the whole board. */
    val lockRegions: IntArray? = null,
    /** Reasoning steps the solver needs to clear the board from [start] ([NoGuessLayout.reasoning]). */
    val reasoning: Int = 0,
)

/**
 * The time for the third star of a level, from two measured properties of its board: [LevelSpec.work]
 * (safe cells left after the start) and [LevelSpec.steps] (reasoning steps). The single place to tune
 * it. The constants were fitted to a modelled player that, per move, reads the numbers that give a
 * move (0.6 s each, twice as long for far, line and lock numbers), opens a group of safe cells with
 * one tap or chord (1 s) and flags every mine it finds (0.8 s), and spends 8 s on a deduction from two
 * numbers and 10 s on one from the mine counter. On the pinned levels the limit gives that player
 * 1.2 to 5 times the time of its clean run, 1.5 times on half of them; the small trunk levels get the
 * most room because of [BASE_SECONDS].
 */
object StarTime {
    /** Seconds every level gets on top of its work: finding the start and the first moves. */
    const val BASE_SECONDS = 15.0

    /** Seconds per safe cell left after the start. */
    const val SECONDS_PER_CELL = 0.75

    /** Seconds per reasoning step (two numbers or the mine counter together). */
    const val SECONDS_PER_STEP = 26.0

    /** Limits are rounded up to whole multiples of this many seconds. */
    const val ROUNDING_SECONDS = 5

    /** Time for the third star on a board with [work] safe cells left after the start and [steps] reasoning steps. */
    fun limitSeconds(work: Int, steps: Int): Int {
        val raw = BASE_SECONDS + SECONDS_PER_CELL * work + SECONDS_PER_STEP * steps
        return (ceil(raw / ROUNDING_SECONDS) * ROUNDING_SECONDS).toInt()
    }
}

/**
 * Value of one level parameter along a branch: [at] gets the level's index and the branch size.
 */
interface Curve {
    fun at(index: Int, size: Int): Double
}

/**
 * Piecewise linear curve through evenly spaced control points: [at] 0 gives the first point, [at] 1
 * the last, and a middle point (if any) sits at 0.5. Two points make a straight ramp. As a [Curve] it
 * runs over the whole branch, from its first level to its last.
 */
class Ramp(vararg val points: Double) : Curve {
    init {
        require(points.isNotEmpty()) { "a ramp needs at least one point" }
    }

    fun at(t: Double): Double {
        if (points.size == 1) return points[0]
        val x = t.coerceIn(0.0, 1.0) * (points.size - 1)
        val k = minOf(x.toInt(), points.size - 2)
        return points[k] + (points[k + 1] - points[k]) * (x - k)
    }

    override fun at(index: Int, size: Int): Double = at(if (size > 1) index.toDouble() / (size - 1) else 0.0)

    /** This ramp run over the levels numbered [levels] (1-based) only, and 0 on the other levels. */
    fun onLevels(levels: IntRange): Curve = LevelWindow(levels, this)

    companion object {
        val ZERO = Ramp(0.0)
    }
}

/** [ramp] from the first to the last level of [levels] (1-based numbers), 0 outside them. */
private class LevelWindow(val levels: IntRange, val ramp: Ramp) : Curve {
    override fun at(index: Int, size: Int): Double {
        val number = index + 1
        if (number !in levels) return 0.0
        val span = levels.last - levels.first
        return ramp.at(if (span > 0) (number - levels.first).toDouble() / span else 0.0)
    }
}

/**
 * How the levels of one branch grow. Every value is read from its [Curve] at the level's index and
 * rounded to the nearest integer; [density] is the share of cells in play holding a mine
 * ([LevelSpec.playCells]: the expected land when the level has islands). [reasoning] is the target of
 * [LevelSpec.reasoning] and [proposals] the search limit [LevelSpec.proposals].
 */
class BranchTuning(
    val prefix: String,
    val size: Int,
    val frequency: Curve,
    val density: Curve,
    val lives: Curve,
    val hints: Curve,
    val reasoning: Curve,
    val proposals: Int,
    val walls: Curve = Ramp.ZERO,
    val wallMaxLength: Curve = Ramp.ZERO,
    val farCells: Curve = Ramp.ZERO,
    val lineCells: Curve = Ramp.ZERO,
    val islands: Curve = Ramp.ZERO,
    val portals: Curve = Ramp.ZERO,
    val locks: Curve = Ramp.ZERO,
    val rooms: Curve = Ramp.ZERO,
)

/**
 * The seed variant of a level and what its built board measures: [work] safe cells left after the
 * start and [steps] reasoning steps ([LevelSpec.work], [LevelSpec.steps]).
 */
class LevelPin(val variant: Int, val work: Int, val steps: Int)

/**
 * The campaign: a trunk of classic levels and seven branches of fixed levels, all derived from
 * [TUNING] and [PINS]. Levels never change between runs: parameters come from the tables and every
 * level's seed comes from its id and pinned variant ([seedFor]).
 *
 * Quality rules, checked on the pinned boards by CampaignQualityTest (they are what the variants
 * were searched for):
 * - every board is solved by [LogicSolver] from its start without guessing;
 * - every level of a feature branch needs its feature: the solver gets stuck when it may not read
 *   the numbers of the feature's cells (cells showing 0 still spread, as they do in the game).
 *   Walls: the cells beside a free wall with a mine behind it. Far, lines, portals, locks: those
 *   cells. Rooms (the first levels of the locks branch): the cells beside a wall between rooms with a
 *   mine behind it. Islands: the portals. Mixed: at least two of walls, far and lines, three from
 *   [MIXED_ALL_FEATURES_FROM] on;
 * - the board needs at least [LevelSpec.reasoning] reasoning steps;
 * - the start reveals between [MIN_OPENING] and [MAX_OPENING] of the safe cells, so every level
 *   leaves at least half of its safe cells to work out, and two neighbouring levels of a branch
 *   differ by at most [MAX_OPENING_JUMP].
 */
object Campaign {
    /** Smallest share of the safe cells the start reveals. */
    const val MIN_OPENING = 0.05

    /** Largest share of the safe cells the start reveals. */
    const val MAX_OPENING = 0.45

    /** Largest difference of the opening share between neighbouring levels of a branch. */
    const val MAX_OPENING_JUMP = 0.15

    /** First mixed level (1-based) that needs all three of its features. */
    const val MIXED_ALL_FEATURES_FROM = 11

    /** Levels (1-based) of the locks branch with rooms alone, before the first lock. */
    val ROOMS_ONLY_LEVELS: IntRange = 1..5

    /**
     * The single place to tune the campaign. Each ramp lists the first and last value of a branch;
     * add middle points to bend a curve. Every branch has its own board sizes, mine density, lives,
     * hints and reasoning target:
     *
     * - Trunk: frequency 2 to 4, density 12% to 17%, 3 lives and 2 hints down to 1 and 0, reasoning
     *   0 to 3 (0 on the first three levels). Plain boards that teach the rules.
     * - Walls: frequency 3 to 7, density 15% to 20%, 2 lives and 1 hint down to 1 and 0, 3 to 8 walls
     *   of up to 6 to 12 edges, reasoning 1 to 10.
     * - Far: frequency 3 to 6, density 13% to 19% (far numbers tell a lot), 3 to 1 lives and 2 to 0
     *   hints, 3 to 14 far cells, reasoning 1 to 8.
     * - Lines: frequency 3 to 7, density 14% to 19%, 2 to 1 lives and 2 to 0 hints, 3 to 10 line
     *   cells on an open board (no rooms; every row holds a mine), reasoning 1 to 10.
     * - Mixed: frequency 4 to 8, density 16% to 21%, 2 to 1 lives and 1 to 0 hints, 2 to 5 walls, 3
     *   to 10 far cells and 2 to 6 line cells, reasoning 3 to 16.
     * - Portals: frequency 3 to 6, density 16% to 21%, 1 life, 1 to 0 hints, 1 to 5 portal pairs,
     *   reasoning 1 to 8.
     * - Locks: frequency 4 to 8, density 13% to 18%, 3 to 1 lives and 2 to 1 hints, 3 to 8 rooms.
     *   Levels 1 to 5 have rooms alone ([ROOMS_ONLY_LEVELS]), so rooms are met on their own before any
     *   other feature joins them; locks follow from level 6, 1 to 5 of them. Reasoning 1 to 8.
     * - Islands: frequency 4 to 8, density 15% to 20% of the land, 2 to 1 lives and no hints, 2 to 4
     *   islands and 0 to 2 extra portal pairs, reasoning 2 to 10.
     *
     * A change here changes the boards: [PINS] then has to be searched again with the main function
     * of CampaignQualityTest. It builds each level of a branch in play order with variants 0, 1, 2 and
     * so on, takes the first variant whose board meets the quality rules above (the opening jump
     * counted against the level picked before it) and prints the pins with the board's measures.
     * CampaignGoldenTest then needs its values recorded again.
     */
    val TUNING: Map<Branch, BranchTuning> = mapOf(
        Branch.TRUNK to BranchTuning(
            prefix = "trunk", size = 10,
            frequency = Ramp(2.0, 4.0), density = Ramp(0.12, 0.17),
            lives = Ramp(3.0, 1.0), hints = Ramp(2.0, 0.0),
            reasoning = Ramp(0.0, 0.9, 2.6), proposals = 2000,
        ),
        Branch.WALLS to BranchTuning(
            prefix = "walls", size = 20,
            frequency = Ramp(3.0, 7.0), density = Ramp(0.15, 0.20),
            lives = Ramp(2.0, 1.0), hints = Ramp(1.0, 0.0),
            reasoning = Ramp(1.0, 10.0), proposals = 2000,
            walls = Ramp(3.0, 8.0), wallMaxLength = Ramp(6.0, 12.0),
        ),
        Branch.FAR to BranchTuning(
            prefix = "far", size = 20,
            frequency = Ramp(3.0, 6.0), density = Ramp(0.13, 0.19),
            lives = Ramp(3.0, 1.0), hints = Ramp(2.0, 0.0),
            reasoning = Ramp(1.0, 8.0), proposals = 2000,
            farCells = Ramp(3.0, 14.0),
        ),
        Branch.LINES to BranchTuning(
            prefix = "lines", size = 20,
            frequency = Ramp(3.0, 7.0), density = Ramp(0.14, 0.19),
            lives = Ramp(2.0, 1.0), hints = Ramp(2.0, 0.0),
            reasoning = Ramp(1.0, 10.0), proposals = 2000,
            lineCells = Ramp(3.0, 10.0),
        ),
        Branch.MIXED to BranchTuning(
            prefix = "mixed", size = 20,
            frequency = Ramp(4.0, 8.0), density = Ramp(0.16, 0.21),
            lives = Ramp(2.0, 1.0), hints = Ramp(1.0, 0.0),
            reasoning = Ramp(3.0, 16.0), proposals = 3000,
            walls = Ramp(2.0, 5.0), wallMaxLength = Ramp(4.0, 12.0),
            farCells = Ramp(3.0, 10.0), lineCells = Ramp(2.0, 6.0),
        ),
        Branch.PORTALS to BranchTuning(
            prefix = "portals", size = 20,
            frequency = Ramp(3.0, 6.0), density = Ramp(0.16, 0.21),
            lives = Ramp(1.0), hints = Ramp(1.0, 0.0),
            reasoning = Ramp(1.0, 8.0), proposals = 2000,
            portals = Ramp(1.0, 5.0),
        ),
        Branch.LOCKS to BranchTuning(
            prefix = "locks", size = 20,
            frequency = Ramp(4.0, 8.0), density = Ramp(0.13, 0.18),
            lives = Ramp(3.0, 1.0), hints = Ramp(2.0, 1.0),
            reasoning = Ramp(1.0, 8.0), proposals = 4000,
            rooms = Ramp(3.0, 8.0),
            locks = Ramp(1.0, 5.0).onLevels(ROOMS_ONLY_LEVELS.last + 1..20),
        ),
        Branch.ISLANDS to BranchTuning(
            prefix = "islands", size = 20,
            frequency = Ramp(4.0, 8.0), density = Ramp(0.15, 0.20),
            lives = Ramp(2.0, 1.0), hints = Ramp(0.0),
            reasoning = Ramp(2.0, 10.0), proposals = 2000,
            islands = Ramp(2.0, 4.0), portals = Ramp(0.0, 2.0),
        ),
    )

    /**
     * Pinned seed variant and measured board of every level, by branch in play order. A level
     * missing here (only while the table is being searched) builds with variant 0 and no measures.
     */
    private val PINS: Map<Branch, List<LevelPin>> = mapOf(
        Branch.TRUNK to listOf(
            LevelPin(16, 31, 0), LevelPin(68, 27, 0), LevelPin(31, 22, 0), LevelPin(80, 49, 1), LevelPin(17, 49, 1),
            LevelPin(106, 43, 1), LevelPin(100, 54, 1), LevelPin(14, 76, 2), LevelPin(6, 82, 2), LevelPin(1, 87, 3),
        ),
        Branch.WALLS to listOf(
            LevelPin(101, 68, 1), LevelPin(400, 57, 1), LevelPin(625, 50, 2), LevelPin(34, 77, 2), LevelPin(115, 76, 3),
            LevelPin(36, 88, 3), LevelPin(8, 88, 4), LevelPin(10, 76, 4), LevelPin(5, 141, 5), LevelPin(2, 122, 5),
            LevelPin(3, 117, 7), LevelPin(1, 142, 6), LevelPin(0, 202, 7), LevelPin(0, 175, 8), LevelPin(0, 177, 8),
            LevelPin(0, 196, 8), LevelPin(0, 205, 9), LevelPin(1, 235, 9), LevelPin(2, 285, 11), LevelPin(0, 237, 10),
        ),
        Branch.FAR to listOf(
            LevelPin(91, 51, 1), LevelPin(82, 51, 1), LevelPin(13, 56, 3), LevelPin(53, 53, 2), LevelPin(18, 106, 2),
            LevelPin(2, 92, 3), LevelPin(51, 89, 3), LevelPin(0, 79, 5), LevelPin(12, 80, 4), LevelPin(13, 81, 4),
            LevelPin(26, 145, 5), LevelPin(1, 136, 5), LevelPin(9, 132, 5), LevelPin(1, 121, 7), LevelPin(0, 135, 6),
            LevelPin(0, 151, 7), LevelPin(1, 187, 8), LevelPin(9, 199, 7), LevelPin(0, 196, 8), LevelPin(0, 216, 8),
        ),
        Branch.LINES to listOf(
            LevelPin(92, 60, 1), LevelPin(351, 59, 1), LevelPin(245, 51, 2), LevelPin(310, 84, 2), LevelPin(241, 101, 3),
            LevelPin(22, 89, 5), LevelPin(221, 102, 4), LevelPin(0, 106, 4), LevelPin(40, 138, 5), LevelPin(33, 130, 5),
            LevelPin(15, 125, 6), LevelPin(0, 120, 6), LevelPin(2, 200, 7), LevelPin(5, 173, 7), LevelPin(6, 183, 9),
            LevelPin(4, 169, 8), LevelPin(5, 180, 9), LevelPin(6, 287, 10), LevelPin(11, 252, 11), LevelPin(2, 290, 10),
        ),
        Branch.MIXED to listOf(
            LevelPin(42, 107, 4), LevelPin(200, 104, 4), LevelPin(59, 104, 5), LevelPin(15, 152, 5), LevelPin(0, 121, 6),
            LevelPin(2, 147, 6), LevelPin(21, 134, 7), LevelPin(12, 144, 10), LevelPin(0, 236, 8), LevelPin(7, 208, 9),
            LevelPin(11, 167, 10), LevelPin(2, 209, 11), LevelPin(0, 302, 11), LevelPin(3, 338, 12), LevelPin(5, 323, 13),
            LevelPin(0, 358, 15), LevelPin(1, 359, 14), LevelPin(3, 434, 15), LevelPin(0, 462, 15), LevelPin(3, 429, 16),
        ),
        Branch.PORTALS to listOf(
            LevelPin(30, 49, 1), LevelPin(188, 51, 1), LevelPin(7, 50, 2), LevelPin(8, 49, 2), LevelPin(49, 91, 2),
            LevelPin(21, 74, 3), LevelPin(137, 78, 3), LevelPin(36, 74, 4), LevelPin(5, 83, 4), LevelPin(58, 93, 4),
            LevelPin(5, 121, 5), LevelPin(0, 122, 5), LevelPin(3, 118, 5), LevelPin(5, 117, 6), LevelPin(0, 128, 6),
            LevelPin(0, 117, 7), LevelPin(1, 191, 7), LevelPin(0, 223, 7), LevelPin(5, 259, 8), LevelPin(3, 219, 8),
        ),
        Branch.LOCKS to listOf(
            LevelPin(0, 92, 1), LevelPin(1, 84, 1), LevelPin(7, 91, 2), LevelPin(2, 146, 2), LevelPin(0, 165, 2),
            LevelPin(6, 135, 3), LevelPin(22, 144, 3), LevelPin(13, 122, 4), LevelPin(3, 201, 4), LevelPin(1, 208, 4),
            LevelPin(27, 227, 5), LevelPin(25, 230, 5), LevelPin(0, 310, 5), LevelPin(0, 360, 6), LevelPin(6, 332, 6),
            LevelPin(1, 367, 7), LevelPin(6, 374, 7), LevelPin(0, 447, 7), LevelPin(7, 477, 9), LevelPin(2, 493, 8),
        ),
        Branch.ISLANDS to listOf(
            LevelPin(1, 55, 2), LevelPin(2, 59, 2), LevelPin(2, 62, 3), LevelPin(2, 97, 3), LevelPin(4, 101, 4),
            LevelPin(4, 95, 4), LevelPin(0, 121, 5), LevelPin(5, 144, 6), LevelPin(1, 194, 5), LevelPin(0, 192, 6),
            LevelPin(3, 158, 6), LevelPin(1, 158, 7), LevelPin(2, 259, 7), LevelPin(1, 253, 7), LevelPin(0, 253, 8),
            LevelPin(2, 200, 8), LevelPin(0, 240, 10), LevelPin(0, 351, 9), LevelPin(2, 320, 10), LevelPin(2, 350, 10),
        ),
    )

    private val byBranch: Map<Branch, List<LevelSpec>> =
        Branch.values().associateWith { buildBranch(it, TUNING.getValue(it)) }

    /** Every level: the trunk first, then the branches in [Branch] order, each in play order. */
    val all: List<LevelSpec> = Branch.values().flatMap { byBranch.getValue(it) }

    private val byIdMap: Map<String, LevelSpec> = all.associateBy { it.id }

    fun levels(branch: Branch): List<LevelSpec> = byBranch.getValue(branch)

    fun byId(id: String): LevelSpec? = byIdMap[id]

    /** The level after [level] in its branch, or null for the last one. */
    fun next(level: LevelSpec): LevelSpec? = levels(level.branch).getOrNull(level.index + 1)

    /**
     * Expected land on a board of [cellCount] cells with islands: the ocean takes on average the middle
     * of [oceanShare] ([BoardLayout.CAMPAIGN_OCEAN_SHARE] unless given), rounded to whole cells.
     */
    fun expectedLand(
        cellCount: Int,
        oceanShare: ClosedFloatingPointRange<Double> = BoardLayout.CAMPAIGN_OCEAN_SHARE,
    ): Int = cellCount - (cellCount * (oceanShare.start + oceanShare.endInclusive) / 2).roundToInt()

    /**
     * Mine density [TUNING] sets for [spec]: its branch's density curve at the level's position. Levels
     * without ocean round it to [LevelSpec.mines] on the whole sphere when the campaign is built.
     */
    fun nominalDensity(spec: LevelSpec): Double {
        val tuning = TUNING.getValue(spec.branch)
        return tuning.density.at(spec.index, tuning.size)
    }

    /**
     * Mines of [spec] built on [layout]: [LevelSpec.mines] without ocean, otherwise [nominalDensity]
     * of the real land ([minesOnLand]). The ocean takes a drawn share of the sphere, so counting the
     * land keeps the density on it rising along the islands branch like on the other branches.
     */
    fun mineCount(spec: LevelSpec, layout: BoardLayout): Int =
        if (spec.islands == 0) spec.mines else minesOnLand(nominalDensity(spec), layout, spec.locks)

    /**
     * Builds [spec] on [geometry] (which must have the level's frequency). The ocean, rooms, walls,
     * portals, far cells, line cells, locks, the mines and the start cell all come from one
     * [StableRandom] seeded with spec.seed, so every call returns the same board on every Kotlin
     * version, as long as [BoardLayout.generate] and [NoGuessGenerator.generate] draw the same way.
     * CampaignGoldenTest pins the result. The mine count ([mineCount]) is fixed after the layout,
     * without drawing. The mines are placed with `regionRepairs` (it changes nothing without rooms),
     * with `forbidEmptyLines` on boards with line cells and no rooms, so every row a line cell counts
     * holds a mine, and with the search towards [LevelSpec.reasoning]. The board is started at once
     * with [MinesweeperBoard.startWith].
     */
    fun buildLevel(spec: LevelSpec, geometry: SphereGeometry): PreparedLevel {
        require(geometry.frequency == spec.frequency) {
            "level ${spec.id} needs frequency ${spec.frequency}, got ${geometry.frequency}"
        }
        val random = StableRandom(spec.seed)
        val layout = BoardLayout.generate(
            geometry, spec.walls, spec.wallMinLength, spec.wallMaxLength, spec.farCells, random, spec.lineCells,
            spec.islands, spec.portals, spec.rooms,
        )
        val mines = mineCount(spec, layout)
        val generated = NoGuessGenerator.generate(
            layout, mines, random, spec.locks,
            forbidEmptyLines = layout.lineCount > 0 && !layout.hasRooms,
            regionRepairs = true,
            reasoningTarget = spec.reasoning,
            maxProposals = spec.proposals,
        )
        val board = MinesweeperBoard(
            layout.scopes, mines, lives = spec.lives,
            present = layout.presentMask(), lockThresholds = generated.lockThresholds,
            lockRegions = generated.lockRegions,
        )
        board.startWith(generated.mines, generated.start)
        return PreparedLevel(
            spec, layout, generated.start, generated.mines, board, generated.redraws, generated.lockRegions,
            generated.reasoning,
        )
    }

    /**
     * Seed of the level with [id] and seed [variant]: 64-bit FNV-1a over the id, followed by "#" and
     * the variant when it is above 0. It depends on these two only, so retuning or adding levels
     * leaves the seeds of the others as they are.
     */
    fun seedFor(id: String, variant: Int = 0): Long {
        val text = if (variant > 0) "$id#$variant" else id
        var hash = FNV_OFFSET
        for (c in text) {
            hash = hash xor c.code.toLong()
            hash *= FNV_PRIME
        }
        return hash
    }

    private val FNV_OFFSET: Long get() = 0xcbf29ce484222325uL.toLong()

    private const val FNV_PRIME: Long = 0x100000001b3L

    private fun buildBranch(branch: Branch, tuning: BranchTuning): List<LevelSpec> {
        val result = ArrayList<LevelSpec>(tuning.size)
        val pins = PINS[branch]
        var previousMines = 0
        var previousCells = 1
        for (index in 0 until tuning.size) {
            fun value(curve: Curve): Int = curve.at(index, tuning.size).roundToInt()
            val frequency = value(tuning.frequency)
            val islands = value(tuning.islands)
            val allCells = 10 * frequency * frequency + 2
            val cells = if (islands > 0) expectedLand(allCells) else allCells
            // Rounding to whole mines may dip the density below the previous level's; never let it.
            val mines = maxOf(
                (tuning.density.at(index, tuning.size) * cells).roundToInt(),
                ((previousMines.toLong() * cells + previousCells - 1) / previousCells).toInt(),
            )
            val wallMaxLength = value(tuning.wallMaxLength)
            val id = "${tuning.prefix}-${(index + 1).toString().padStart(2, '0')}"
            val pin = pins?.getOrNull(index)
            val variant = pin?.variant ?: 0
            result.add(
                LevelSpec(
                    id = id,
                    branch = branch,
                    index = index,
                    frequency = frequency,
                    mines = mines,
                    lives = value(tuning.lives),
                    hints = value(tuning.hints),
                    walls = value(tuning.walls),
                    wallMinLength = if (wallMaxLength > 0) maxOf(2, wallMaxLength / 2) else 0,
                    wallMaxLength = wallMaxLength,
                    farCells = value(tuning.farCells),
                    lineCells = value(tuning.lineCells),
                    seed = seedFor(id, variant),
                    islands = islands,
                    portals = value(tuning.portals),
                    locks = value(tuning.locks),
                    rooms = value(tuning.rooms),
                    reasoning = value(tuning.reasoning),
                    proposals = tuning.proposals,
                    variant = variant,
                    work = pin?.work ?: 0,
                    steps = pin?.steps ?: 0,
                ),
            )
            previousMines = mines
            previousCells = cells
        }
        return result
    }
}
