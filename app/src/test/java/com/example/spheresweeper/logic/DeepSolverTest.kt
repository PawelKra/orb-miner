package com.example.spheresweeper.logic

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.random.Random

/**
 * [DeepSolver]: the moves of [LogicSolver] where those suffice, sound deep steps where they do not, and
 * the view of a player through [DeepSolver.deduce].
 */
class DeepSolverTest {

    /**
     * Three numbers that no pair of them decides: A sees {a, b} with 1 mine, B sees {b, c} with 1, C sees
     * {a, c, d} with 1. A and B give a = c, so C forces a = c = 0 and d = 1, then b = 1. Cells: A 0,
     * B 1, C 2, a 3, b 4, c 5, d 6; the start 7 shows 0 and reveals A, B and C.
     */
    private val triple = arrayOf(
        intArrayOf(3, 4), intArrayOf(4, 5), intArrayOf(3, 5, 6),
        intArrayOf(), intArrayOf(), intArrayOf(), intArrayOf(), intArrayOf(0, 1, 2),
    )
    private val tripleMines = booleanArrayOf(false, false, false, false, true, false, true, false)

    @Test
    fun threeNumbersTogetherNeedTheDeepRule() {
        assertFalse("pairs are stuck", LogicSolver.solves(triple, tripleMines, 7))
        val solver = DeepSolver(triple)
        solver.load(tripleMines)
        solver.reveal(7)
        assertTrue(solver.run())
        assertEquals("one deep step", 1, solver.deepSteps)
        assertEquals("no pair step", 0, solver.reasoningSteps)
        assertTrue(solver.isMarked(4) && solver.isMarked(6))
        assertTrue(solver.isRevealed(3) && solver.isRevealed(5))
        assertTrue(DeepSolver.solves(triple, tripleMines, 7))
    }

    @Test
    fun aClosedLockKeepsItsNumberOutOfTheDeepRule() {
        val locks = IntArray(triple.size).also { it[2] = 100 }
        val solver = DeepSolver(triple)
        solver.load(tripleMines, locks)
        solver.reveal(7)
        assertFalse(solver.run())
        assertEquals(0, solver.deepSteps)
        for (cell in 3..6) assertTrue("cell $cell stays unknown", solver.isUnknown(cell))
    }

    @Test
    fun aWindowTooSmallOrASearchCutShortResolvesNothing() {
        for (solver in listOf(DeepSolver(triple, windowCells = 2), DeepSolver(triple, windowNodes = 1))) {
            solver.load(tripleMines)
            solver.reveal(7)
            assertFalse(solver.run())
            assertEquals(0, solver.deepSteps)
        }
    }

    @Test
    fun theViewOfAPlayerGivesTheSameDeductions() {
        val shown = BooleanArray(triple.size) { it <= 2 }
        val numbers = IntArray(triple.size).also {
            it[0] = 1
            it[1] = 1
            it[2] = 1
        }
        val revealed = BooleanArray(triple.size) { it <= 2 || it == 7 }
        val deduction = DeepSolver.deduce(triple, null, numbers, shown, revealed, BooleanArray(triple.size), 2)
        assertArrayEquals(intArrayOf(3, 5), deduction.safe)
        assertArrayEquals(intArrayOf(4, 6), deduction.mines)
        assertEquals(1, deduction.deepSteps)
        assertTrue(deduction.needsDeep)

        // With b known as a mine, A alone clears a, then single numbers do the rest: no deep step.
        val known = BooleanArray(triple.size).also { it[4] = true }
        val simple = DeepSolver.deduce(triple, null, numbers, shown, revealed, known, 2)
        assertArrayEquals(intArrayOf(3, 5), simple.safe)
        assertArrayEquals(intArrayOf(6), simple.mines)
        assertFalse(simple.needsDeep)
    }

    /**
     * On every board [LogicSolver] clears, [DeepSolver] makes the same moves: it clears it too, with the
     * same reasoning steps and no deep step. On random boards it reveals and marks at least what
     * [LogicSolver] does, and every deduction matches the layout (the solver checks each against it).
     */
    @Test
    fun onBoardsThePairRulesClearItMatchesLogicSolverAndElsewhereGoesFurther() {
        var deeper = 0
        for (size in listOf(BoardSize.SMALL, BoardSize.MEDIUM, BoardSize.LARGE, BoardSize.HUGE)) {
            val geometry = SphereGeometry.build(size.frequency)
            for (seed in 0 until 12) {
                val walls = seed % 3 != 0
                val rooms = if (seed % 3 == 1) size.rooms else 0
                val random = StableRandom(seed * 101L + size.ordinal)
                val layout = try {
                    BoardLayout.generate(
                        geometry, if (walls) size.walls else 0, size.wallMinLength, size.wallMaxLength, size.farCells,
                        random, size.lineCells, size.islands, size.portals, rooms, BoardSize.OCEAN_SHARE,
                    )
                } catch (e: IllegalStateException) {
                    continue
                }
                val label = "$size seed $seed"
                val present = layout.presentMask()
                val mineCount = size.minesFor(layout)
                val placed = NoGuessGenerator.generate(layout, mineCount, random, size.locks, regionRepairs = true)
                val mines = BooleanArray(layout.scopes.size)
                for (cell in placed.mines) mines[cell] = true
                val logic = LogicSolver(layout.scopes, present)
                logic.load(mines, placed.lockThresholds, placed.lockRegions)
                logic.reveal(placed.start)
                assertTrue(label, logic.run())
                val deep = DeepSolver(layout.scopes, present)
                deep.load(mines, placed.lockThresholds, placed.lockRegions)
                deep.reveal(placed.start)
                assertTrue(label, deep.run())
                assertEquals("$label reasoning", logic.reasoningSteps, deep.reasoningSteps)
                assertEquals("$label deep", 0, deep.deepSteps)

                // A random layout from a random safe start, without repairs: usually a guess is needed.
                val randomMines = BooleanArray(layout.scopes.size)
                val start = placed.start
                val free = layout.scopes.indices.filter {
                    present[it] && it != start && it !in layout.scopes[start] && placed.lockThresholds[it] == 0
                }.shuffled(Random(seed.toLong()))
                for (i in 0 until minOf(mineCount, free.size)) randomMines[free[i]] = true
                logic.load(randomMines, placed.lockThresholds, placed.lockRegions)
                logic.reveal(start)
                logic.run()
                deep.load(randomMines, placed.lockThresholds, placed.lockRegions)
                deep.reveal(start)
                deep.run()
                for (cell in layout.scopes.indices) {
                    if (logic.isRevealed(cell)) assertTrue("$label revealed $cell", deep.isRevealed(cell))
                    if (logic.isMarked(cell)) assertTrue("$label marked $cell", deep.isMarked(cell))
                }
                if (deep.revealedCount > logic.revealedCount) deeper++
            }
        }
        assertTrue("the deep rule never went further: $deeper", deeper > 0)
    }

    /**
     * Every step, deep ones included, follows from what the player saw before it: among all layouts with
     * the same mine count that agree with every number revealed earlier, the resolved cell has the same
     * state. Checked by enumerating layouts on a small grid, with some cells counting two steps away.
     */
    @Test
    fun everyStepIsForcedByEarlierNumbers() {
        val width = 5
        val height = 4
        val cellCount = width * height
        val mineCount = 6
        val grid = kingGrid(width, height)
        val layouts = allLayouts(cellCount, mineCount)
        val random = Random(77)
        var checkedSteps = 0
        var deepBoards = 0
        repeat(150) { round ->
            val scopes = Array(cellCount) { grid[it] }
            repeat(2) {
                val cell = random.nextInt(cellCount)
                scopes[cell] = twoStep(grid, cell)
            }
            var start: Int
            var free: List<Int>
            do {
                start = random.nextInt(cellCount)
                free = (0 until cellCount).filter { it != start && it !in scopes[start] }.shuffled(random)
            } while (free.size < mineCount)
            val mines = BooleanArray(cellCount)
            for (i in 0 until mineCount) mines[free[i]] = true

            val solver = DeepSolver(scopes)
            solver.load(mines)
            solver.reveal(start)
            solver.run()
            if (solver.deepSteps > 0) deepBoards++

            val order = IntArray(cellCount) { solver.resolveOrder(it) }
            val numbers = IntArray(cellCount) { solver.number(it) }
            // For each candidate layout: order of the first revealed cell it contradicts.
            val firstConflict = IntArray(layouts.size) { index ->
                val mask = layouts[index]
                var first = Int.MAX_VALUE
                for (cell in 0 until cellCount) {
                    if (!solver.isRevealed(cell) || order[cell] >= first) continue
                    val conflict = mask and (1 shl cell) != 0 ||
                        scopes[cell].count { mask and (1 shl it) != 0 } != numbers[cell]
                    if (conflict) first = order[cell]
                }
                first
            }
            for (cell in 0 until cellCount) {
                val step = order[cell]
                if (step <= 0) continue
                checkedSteps++
                for (index in layouts.indices) {
                    if (firstConflict[index] < step) continue
                    val mined = layouts[index] and (1 shl cell) != 0
                    assertEquals("round $round cell $cell step $step", mines[cell], mined)
                }
            }
        }
        assertTrue("too few steps checked: $checkedSteps", checkedSteps > 500)
        assertTrue("too few boards with a deep step: $deepBoards", deepBoards >= 5)
    }

    /**
     * A frozen puzzle's clue check run with [DeepSolver] in place of [LogicSolver], numbers of hidden
     * cells behind locks that never open: the same clues clear the board with no deep step, as the
     * puzzle was reduced against [LogicSolver]. This is how a harder tier of the puzzle can use it.
     */
    @Test
    fun aFrozenPuzzleClueCheckWorksWithTheDeepSolver() {
        for (size in listOf(BoardSize.MEDIUM, BoardSize.HUGE)) {
            val geometry = SphereGeometry.build(size.frequency)
            val puzzle = FrozenPuzzle.draw(geometry, size, walls = true, seeds = Random(5L + size.ordinal))
            val cells = puzzle.layout.scopes.size
            val mines = BooleanArray(cells).also { mask -> for (cell in puzzle.mines) mask[cell] = true }
            val clues = BooleanArray(cells).also { mask -> for (cell in puzzle.clues) mask[cell] = true }
            val thresholds = IntArray(cells) { if (clues[it] || mines[it]) 0 else Int.MAX_VALUE }
            val solver = DeepSolver(puzzle.layout.scopes, puzzle.layout.presentMask())
            solver.load(mines, thresholds)
            for (cell in puzzle.clues) if (solver.isUnknown(cell)) solver.reveal(cell)
            assertTrue("$size", solver.run())
            assertEquals("$size deep", 0, solver.deepSteps)
        }
    }

    // ---------------------------------------------------------------- helpers

    /** 8-neighbour grid adjacency, row by row. */
    private fun kingGrid(width: Int, height: Int): Array<IntArray> = Array(width * height) { cell ->
        val x = cell % width
        val y = cell / width
        val list = ArrayList<Int>()
        for (dy in -1..1) {
            for (dx in -1..1) {
                val nx = x + dx
                val ny = y + dy
                if ((dx != 0 || dy != 0) && nx in 0 until width && ny in 0 until height) list.add(ny * width + nx)
            }
        }
        list.toIntArray()
    }

    private fun twoStep(links: Array<IntArray>, cell: Int): IntArray {
        val result = sortedSetOf<Int>()
        for (a in links[cell]) {
            result.add(a)
            for (b in links[a]) if (b != cell) result.add(b)
        }
        return result.toIntArray()
    }

    /** Every [mineCount]-subset of [cellCount] cells as a bit mask. */
    private fun allLayouts(cellCount: Int, mineCount: Int): IntArray {
        val result = ArrayList<Int>()
        fun build(from: Int, left: Int, mask: Int) {
            if (left == 0) {
                result.add(mask)
                return
            }
            for (cell in from..cellCount - left) build(cell + 1, left - 1, mask or (1 shl cell))
        }
        build(0, mineCount, 0)
        return result.toIntArray()
    }
}
