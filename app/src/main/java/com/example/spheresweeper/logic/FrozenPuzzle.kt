package com.example.spheresweeper.logic

import java.util.concurrent.CancellationException
import kotlin.random.Random

/**
 * Everything that fixes one frozen puzzle ("Zastygła kula"): its [size], the [seed] of the
 * [StableRandom] that draws the layout and the mines, whether the board has walls ([walls]), the
 * version of the clue reduction ([generation]) and the difficulty tier ([hard]).
 * [FrozenPuzzle.build] turns the same spec into the same puzzle.
 *
 * [generation] [GENERATION_ORIGINAL] reduces the clues as the versions before the field existed, so a
 * seed stored without it still rebuilds its puzzle; it is the default here. [GENERATION_TIERS] keeps
 * only clue sets that need at least one step beyond single numbers and the mine counter, and is the
 * only version with the [hard] tier. [FrozenPuzzle.draw] gives new puzzles [CURRENT_GENERATION].
 */
data class FrozenSpec(
    val size: BoardSize,
    val seed: Long,
    val walls: Boolean,
    val generation: Int = GENERATION_ORIGINAL,
    /** True for the hard tier: clues reduced against [DeepSolver] ([FrozenPuzzle.build]). */
    val hard: Boolean = false,
) {
    init {
        require(generation in GENERATION_ORIGINAL..LATEST_GENERATION) { "unknown frozen generation $generation" }
        require(!hard || generation >= GENERATION_TIERS) { "generation $generation has no hard tier" }
    }

    companion object {
        /** Clues reduced against [LogicSolver] from one clue order, with no further condition. */
        const val GENERATION_ORIGINAL = 1

        /**
         * Clues reduced from up to [FrozenPuzzle.REDUCTIONS] clue orders until one needs more than single
         * numbers and the mine counter ([FrozenPuzzle.needsPair]), or for the [hard] tier from up to
         * [FrozenPuzzle.hardReductions] orders reduced against [DeepSolver] until one needs at least
         * [FrozenPuzzle.hardDeepSteps] deep steps. The first order is the one of [GENERATION_ORIGINAL],
         * so a normal puzzle of this version is the original one whenever that one needs a pair step.
         */
        const val GENERATION_TIERS = 2

        /** Version [FrozenPuzzle.draw] gives new puzzles. */
        const val CURRENT_GENERATION = GENERATION_TIERS

        /** Highest version a spec may have. */
        const val LATEST_GENERATION = GENERATION_TIERS
    }
}

/**
 * A frozen puzzle ready to play: [board] has its mines placed and every cell of [clues] revealed with
 * its number; every other safe cell is covered and silent ([MinesweeperBoard.isSilent]).
 */
class PreparedFrozenPuzzle(
    val spec: FrozenSpec,
    val layout: BoardLayout,
    /** Safe cell the view turns to at the start: the start cell of the no-guess layout. */
    val focus: Int,
    /** Mine cells, sorted ascending. */
    val mines: IntArray,
    /** Cells whose number is shown from the start, sorted ascending. */
    val clues: IntArray,
    val board: MinesweeperBoard,
)

/**
 * Frozen puzzles, in the style of Hexcells and Tametsi: every clue is shown from the start and no new
 * number ever appears. The player marks every covered cell as a mine (flag) or as safe (reveal); a
 * revealed safe cell confirms the choice but shows no number. A mine costs a life as in a free game,
 * and the puzzle is won once every safe cell is revealed.
 *
 * A puzzle starts as a no-guess board of its [BoardSize] ([NoGuessGenerator]) with the size's walls,
 * far cells, line cells and portals, but without rooms, locks or ocean. At first every safe cell shows
 * its number. Numbers are then hidden in random order for as long as [LogicSolver] still clears the
 * whole board from the numbers left and the mine count ([reduceClues]). The result is a clue set in
 * which every number is needed: hiding any one of them would leave the solver stuck.
 *
 * The layout and the mines come from [StableRandom] seeded with [FrozenSpec.seed]; the order in which
 * numbers are hidden comes from a second [StableRandom] seeded with the seed xor [CLUE_SEED_SALT]. This
 * code path draws from its own generators only, so free games, matches and campaign levels are not
 * touched by it.
 *
 * From [FrozenSpec.GENERATION_TIERS] on a puzzle must also be worth solving: a clue set that single
 * numbers and the mine counter clear alone ([needsPair] false) is dropped and the numbers are hidden
 * again in a new order from the same clue generator, up to [REDUCTIONS] orders. A hard puzzle
 * ([FrozenSpec.hard]) hides its numbers while [DeepSolver] still clears the board, so it may need three
 * or more numbers together, and keeps only a clue set that needs at least [hardDeepSteps] deep steps,
 * trying up to [hardReductions] orders. When no order of the layout qualifies, [build] fails and
 * [draw] takes the next seed.
 */
object FrozenPuzzle {

    /** Draws of a puzzle with fresh seeds before [draw] gives up. */
    const val ATTEMPTS = 5

    /** Mixed into [FrozenSpec.seed] for the generator that orders the numbers to hide. */
    const val CLUE_SEED_SALT: Long = 0x5A41_5354_5947_4C41L

    /** Most numbers [reduceClues] tries to hide in one solver run; see there. */
    const val MAX_BATCH = 32

    /**
     * Clue orders [build] tries on one layout of a normal puzzle from [FrozenSpec.GENERATION_TIERS] on
     * before the seed fails and [draw] takes another. On the smallest board about half of the clue
     * orders give a clue set without a pair step; on larger boards nearly every first order has one.
     */
    const val REDUCTIONS = 8

    /**
     * Deep steps ([DeepSolver.deepSteps]) a hard puzzle of [size] needs at least ([FrozenSpec.hard]),
     * set by measurement: most layouts reach it within [hardReductions] clue orders, so a draw stays
     * fast. A clue order reduced against [DeepSolver] reaches 1 deep step on the smallest board only in
     * about 1 case in 20, and 7 on the largest in about half of the cases.
     */
    fun hardDeepSteps(size: BoardSize): Int = when (size) {
        BoardSize.TINY -> 1
        BoardSize.SMALL -> 2
        BoardSize.MEDIUM -> 3
        BoardSize.LARGE -> 3
        BoardSize.HUGE -> 4
        BoardSize.GIANT -> 5
        BoardSize.MEGA -> 6
        BoardSize.GARGANTUAN -> 7
    }

    /**
     * Clue orders [build] tries on one layout of a hard puzzle of [size] before the seed fails: many
     * on small boards, where an order is cheap and rarely deep, few on large ones, where an order
     * costs more and mostly reaches [hardDeepSteps].
     */
    fun hardReductions(size: BoardSize): Int = when (size) {
        BoardSize.TINY, BoardSize.SMALL -> 64
        BoardSize.MEDIUM -> 48
        BoardSize.LARGE -> 32
        BoardSize.HUGE -> 16
        BoardSize.GIANT, BoardSize.MEGA -> 8
        BoardSize.GARGANTUAN -> 6
    }

    /**
     * Lock threshold given to silent cells in [LogicSolver]: never reached, so the solver never reads
     * their number and a zero on them never spreads, exactly as [MinesweeperBoard] treats a silent cell.
     */
    private const val NEVER = Int.MAX_VALUE

    /**
     * Builds the puzzle of [spec] on [geometry] (which must have the size's frequency). [cancelled] goes to
     * [NoGuessGenerator.generate] and [reduceClues]; asking it draws nothing from either generator, so
     * the puzzle of a spec never depends on it.
     *
     * @throws IllegalStateException or [IllegalArgumentException] when a generator fails on this seed,
     *   when the reduction leaves every number visible (a puzzle with nothing to work out) or, from
     *   [FrozenSpec.GENERATION_TIERS] on, when no clue order of [REDUCTIONS] (hard tier:
     *   [hardReductions]) meets the condition of the spec's tier; [draw] then tries another seed.
     * @throws CancellationException when [cancelled] returns true.
     */
    fun build(
        spec: FrozenSpec,
        geometry: SphereGeometry,
        cancelled: () -> Boolean = { false },
    ): PreparedFrozenPuzzle {
        val size = spec.size
        require(geometry.frequency == size.frequency) {
            "$size needs frequency ${size.frequency}, got ${geometry.frequency}"
        }
        val random = StableRandom(spec.seed)
        val drawn = BoardLayout.generate(
            geometry, if (spec.walls) size.walls else 0, size.wallMinLength, size.wallMaxLength, size.farCells,
            random, size.lineCells, 0, size.portals, 0, BoardSize.OCEAN_SHARE,
        )
        val mineCount = minesOnLand(size.mineDensity, drawn)
        val generated = NoGuessGenerator.generate(drawn, mineCount, random, forbidEmptyLines = true, cancelled = cancelled)
        val present = drawn.presentMask()
        val mineMask = BooleanArray(drawn.scopes.size)
        for (cell in generated.mines) mineMask[cell] = true
        val clueRandom = StableRandom(spec.seed xor CLUE_SEED_SALT)
        val visible = if (spec.generation == FrozenSpec.GENERATION_ORIGINAL) {
            reduceClues(drawn.scopes, present, mineMask, clueRandom, cancelled)
        } else {
            reduceForTier(spec, drawn.scopes, present, mineMask, clueRandom, cancelled)
        }
        val clues = visible.indices.filter { visible[it] }.toIntArray()
        val safeCount = present.count { it } - generated.mines.size
        check(clues.size < safeCount) { "seed ${spec.seed} keeps every number visible" }
        val silent = BooleanArray(visible.size) { present[it] && !visible[it] }
        val board = MinesweeperBoard(
            drawn.scopes, generated.mines.size, lives = size.lives, present = present, silentCells = silent,
        )
        board.startWithClues(generated.mines, clues)
        return PreparedFrozenPuzzle(spec, drawn, generated.start, generated.mines, clues, board)
    }

    /**
     * A new puzzle of [size] on [geometry], with or without [walls], of the hard tier when [hard]. Every
     * attempt takes a new seed from [seeds] and calls [build] with [FrozenSpec.CURRENT_GENERATION]; up
     * to [ATTEMPTS] seeds are tried. The returned board is always [GameStatus.PLAYING]. [cancelled] is
     * asked before every attempt and passed to [build].
     *
     * @throws IllegalStateException or [IllegalArgumentException] with the error of the last attempt
     *   when every attempt fails.
     * @throws CancellationException when [cancelled] returns true.
     */
    fun draw(
        geometry: SphereGeometry,
        size: BoardSize,
        walls: Boolean,
        seeds: Random = Random.Default,
        cancelled: () -> Boolean = { false },
        hard: Boolean = false,
    ): PreparedFrozenPuzzle {
        var failure: RuntimeException? = null
        repeat(ATTEMPTS) { attempt ->
            if (cancelled()) throw CancellationException("frozen puzzle draw cancelled after $attempt attempts")
            val spec = FrozenSpec(size, seeds.nextLong(), walls, FrozenSpec.CURRENT_GENERATION, hard)
            try {
                val puzzle = build(spec, geometry, cancelled)
                check(puzzle.board.status == GameStatus.PLAYING) {
                    "the clues of seed ${spec.seed} leave the board ${puzzle.board.status}"
                }
                return puzzle
            } catch (e: CancellationException) {
                throw e
            } catch (e: IllegalStateException) {
                failure = e
            } catch (e: IllegalArgumentException) {
                failure = e
            }
        }
        throw checkNotNull(failure)
    }

    /**
     * The visible cells of a puzzle of [spec] from [FrozenSpec.GENERATION_TIERS] on: [reduceClues] with
     * the next clue order drawn from [random] until the clue set meets the condition of the tier. A
     * normal puzzle needs a step beyond single numbers and the mine counter ([needsPair]), within
     * [REDUCTIONS] orders; a hard one is reduced against [DeepSolver] and needs at least
     * [hardDeepSteps] deep steps ([deepStepsFromClues]), within [hardReductions] orders.
     *
     * @throws IllegalStateException when no clue order meets the condition.
     */
    private fun reduceForTier(
        spec: FrozenSpec,
        neighbors: Array<IntArray>,
        present: BooleanArray,
        mines: BooleanArray,
        random: Random,
        cancelled: () -> Boolean,
    ): BooleanArray {
        val target = hardDeepSteps(spec.size)
        val orders = if (spec.hard) hardReductions(spec.size) else REDUCTIONS
        repeat(orders) {
            val visible = reduceClues(neighbors, present, mines, random, cancelled, deep = spec.hard)
            val enough = if (spec.hard) {
                deepStepsFromClues(neighbors, present, mines, visible) >= target
            } else {
                needsPair(neighbors, present, mines, visible)
            }
            if (enough) return visible
        }
        val tier = if (spec.hard) "at least $target deep steps" else "a step beyond single numbers"
        throw IllegalStateException("seed ${spec.seed}: no clue order of $orders needs $tier")
    }

    /**
     * The cells whose numbers stay visible: a clue set from which [LogicSolver] (with [deep]:
     * [DeepSolver]) clears the board of [mines] on [neighbors] ([present] as in [MinesweeperBoard]).
     * Every present safe cell starts visible; the order in which they are hidden is a shuffle drawn
     * from [random].
     *
     * The cells are taken in that order in batches. A batch is hidden when the solver still clears the
     * board without its numbers ([solvesFromClues]); otherwise it is split in halves and each half is
     * tried on its own, down to single cells, and a single cell that cannot be hidden stays visible.
     * The batch size doubles after a hidden batch, up to [MAX_BATCH], and halves after a failed one, so
     * the many hideable numbers early on cost few solver runs, while the needed numbers near the end are
     * tried one at a time. Every visible number of the result was tried alone against a clue set that
     * contained the final one, and the final clue set is solved once more before it is returned.
     *
     * The result depends only on the inputs and the numbers drawn from [random]. [cancelled] is asked
     * before every batch; once it returns true the reduction stops with a [CancellationException].
     */
    fun reduceClues(
        neighbors: Array<IntArray>,
        present: BooleanArray?,
        mines: BooleanArray,
        random: Random,
        cancelled: () -> Boolean = { false },
        deep: Boolean = false,
    ): BooleanArray {
        val cellCount = neighbors.size
        require(mines.size == cellCount) { "mines need $cellCount cells" }
        require(present == null || present.size == cellCount) { "present needs $cellCount cells" }
        val checker = ClueChecker(neighbors, present, mines, deep)
        val order = IntArray(cellCount)
        var count = 0
        for (cell in 0 until cellCount) {
            if ((present == null || present[cell]) && !mines[cell]) order[count++] = cell
        }
        // Fisher-Yates shuffle of the safe cells.
        for (i in count - 1 downTo 1) {
            val j = random.nextInt(i + 1)
            val tmp = order[i]
            order[i] = order[j]
            order[j] = tmp
        }
        for (k in 0 until count) checker.visible[order[k]] = true

        var batch = 1
        var next = 0
        while (next < count) {
            if (cancelled()) throw CancellationException("clue reduction cancelled at $next of $count cells")
            val end = minOf(count, next + batch)
            if (checker.hide(order, next, end)) {
                batch = minOf(MAX_BATCH, batch * 2)
            } else {
                batch = maxOf(1, batch / 2)
            }
            next = end
        }
        check(checker.solves()) { "the reduced clue set does not solve the board" }
        return checker.visible.copyOf()
    }

    /**
     * True when [LogicSolver] (with [deep]: [DeepSolver]) clears the board of [mines] on [neighbors]
     * from the numbers of the revealed [clues] alone, with the mine count. The other safe cells are
     * silent: once deduced safe they are revealed but add no number. A clue showing 0 spreads as in the
     * game, which only reveals cells its number already proves safe.
     */
    fun solvesFromClues(
        neighbors: Array<IntArray>,
        present: BooleanArray?,
        mines: BooleanArray,
        clues: BooleanArray,
        deep: Boolean = false,
    ): Boolean = checkerFor(neighbors, present, mines, clues, deep).solves()

    /**
     * Deep steps ([DeepSolver.deepSteps]) [DeepSolver] needs to clear the board from [clues], read as in
     * [solvesFromClues]; -1 when it does not clear it.
     */
    fun deepStepsFromClues(
        neighbors: Array<IntArray>,
        present: BooleanArray?,
        mines: BooleanArray,
        clues: BooleanArray,
    ): Int {
        val checker = checkerFor(neighbors, present, mines, clues, deep = true)
        return if (checker.solves()) checker.deepSteps else -1
    }

    /**
     * True when single numbers and the mine counter alone do not clear the board of [mines] on
     * [neighbors] from [clues] (read as in [solvesFromClues]): solving it takes at least one step that
     * reads two or more numbers together. The single-number rule and the mine counter are those of
     * [LogicSolver]; deduced safe cells add no number.
     */
    fun needsPair(
        neighbors: Array<IntArray>,
        present: BooleanArray?,
        mines: BooleanArray,
        clues: BooleanArray,
    ): Boolean {
        val cellCount = neighbors.size
        require(mines.size == cellCount && clues.size == cellCount) { "mines and clues need $cellCount cells" }
        require(present == null || present.size == cellCount) { "present needs $cellCount cells" }
        // 0: unknown, 1: revealed or proven safe, 2: proven mine, 3: not present.
        val state = ByteArray(cellCount) { if (present != null && !present[it]) 3 else if (clues[it]) 1 else 0 }
        var unknown = state.count { it == 0.toByte() }
        var minesLeft = mines.count { it }
        var changed = true
        while (unknown > 0 && changed) {
            changed = false
            for (cell in 0 until cellCount) {
                if (!clues[cell]) continue
                var open = 0
                var left = 0
                for (nb in neighbors[cell]) {
                    if (mines[nb]) left++
                    when (state[nb].toInt()) {
                        0 -> open++
                        2 -> left--
                    }
                }
                if (open == 0 || (left != 0 && left != open)) continue
                val proven: Byte = if (left == 0) 1 else 2
                for (nb in neighbors[cell]) {
                    if (state[nb] != 0.toByte()) continue
                    state[nb] = proven
                    unknown--
                    if (proven == 2.toByte()) minesLeft--
                }
                changed = true
            }
            if (!changed && unknown > 0 && (minesLeft == 0 || minesLeft == unknown)) {
                unknown = 0
                changed = true
            }
        }
        return unknown > 0
    }

    /** A [ClueChecker] with [clues] visible, each checked to be a present safe cell. */
    private fun checkerFor(
        neighbors: Array<IntArray>,
        present: BooleanArray?,
        mines: BooleanArray,
        clues: BooleanArray,
        deep: Boolean,
    ): ClueChecker {
        require(clues.size == neighbors.size) { "clues need ${neighbors.size} cells" }
        val checker = ClueChecker(neighbors, present, mines, deep)
        for (cell in clues.indices) {
            if (clues[cell]) {
                require(!mines[cell]) { "clue $cell is a mine" }
                require(present == null || present[cell]) { "clue $cell is not present" }
                checker.visible[cell] = true
            }
        }
        return checker
    }

    /**
     * One [LogicSolver], or with [deep] one [DeepSolver], reused for every check of a clue set over the
     * same board.
     */
    private class ClueChecker(
        val neighbors: Array<IntArray>,
        val present: BooleanArray?,
        val mines: BooleanArray,
        deep: Boolean,
    ) {
        private val logic = if (deep) null else LogicSolver(neighbors, present)
        private val deepSolver = if (deep) DeepSolver(neighbors, present) else null
        private val thresholds = IntArray(neighbors.size)

        /** Cells whose number is shown. */
        val visible = BooleanArray(neighbors.size)

        /** [DeepSolver.deepSteps] of the last [solves]; 0 without [DeepSolver]. */
        val deepSteps: Int get() = deepSolver?.deepSteps ?: 0

        /** True when the solver clears the board from the [visible] numbers. */
        fun solves(): Boolean {
            for (cell in thresholds.indices) thresholds[cell] = if (visible[cell] || mines[cell]) 0 else NEVER
            val logic = logic
            if (logic != null) {
                logic.load(mines, thresholds)
                for (cell in visible.indices) {
                    if (visible[cell] && logic.isUnknown(cell)) logic.reveal(cell)
                }
                return logic.run()
            }
            val solver = checkNotNull(deepSolver)
            solver.load(mines, thresholds)
            for (cell in visible.indices) {
                if (visible[cell] && solver.isUnknown(cell)) solver.reveal(cell)
            }
            return solver.run()
        }

        /**
         * Hides the numbers of order[from until to] if the board stays solved; otherwise splits the range
         * and hides what it can of each half. True when the whole range was hidden at once.
         *
         * [failing] says the range is already known not to be hideable as a whole, so its solver run is
         * skipped: when the first half of a failed range is hidden whole, the clue set is the same as in
         * the failed run, so the second half fails as a whole too.
         */
        fun hide(order: IntArray, from: Int, to: Int, failing: Boolean = false): Boolean {
            if (!failing) {
                for (k in from until to) visible[order[k]] = false
                if (solves()) return true
                for (k in from until to) visible[order[k]] = true
            }
            if (to - from == 1) return false
            val mid = (from + to) ushr 1
            val firstWhole = hide(order, from, mid)
            hide(order, mid, to, failing = firstWhole)
            return false
        }
    }
}
