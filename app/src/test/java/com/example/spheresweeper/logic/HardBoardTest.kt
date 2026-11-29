package com.example.spheresweeper.logic

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test
import java.util.concurrent.CancellationException
import kotlin.random.Random

/**
 * Hard boards: [LogicSolver.reasoningSteps], the search of [NoGuessGenerator.generate] with a reasoning
 * target, the hard levels of [BoardSize] and hard free games ([FreeGameSpec.hardness]).
 */
class HardBoardTest {

    private val geometries = HashMap<Int, SphereGeometry>()

    private fun geometry(size: BoardSize): SphereGeometry =
        geometries.getOrPut(size.frequency) { SphereGeometry.build(size.frequency) }

    /** A layout as [FreeGame.build] draws it, with the random source that goes on to place the mines. */
    private class Drawn(val layout: BoardLayout, val mines: Int, val seed: Long)

    /**
     * The layout of [size] with its walls and rooms ([rooms]) or without walls, from the first seed at
     * or after [seed] (in steps of 100 000) whose layout can be drawn.
     */
    private fun draw(size: BoardSize, rooms: Boolean, seed: Long): Drawn {
        var s = seed
        while (true) {
            try {
                val random = StableRandom(s)
                val layout = BoardLayout.generate(
                    geometry(size), if (rooms) size.walls else 0, size.wallMinLength, size.wallMaxLength,
                    size.farCells, random, size.lineCells, size.islands, size.portals, if (rooms) size.rooms else 0,
                    BoardSize.OCEAN_SHARE,
                )
                return Drawn(layout, minesOnLand(size.mineDensity, layout, size.locks), s)
            } catch (e: IllegalStateException) {
                s += 100_000L
            } catch (e: IllegalArgumentException) {
                s += 100_000L
            }
        }
    }

    /** The random source of [drawn] after its layout, as [FreeGame.build] passes it on. */
    private fun randomAfterLayout(drawn: Drawn, size: BoardSize): Random {
        val random = StableRandom(drawn.seed)
        BoardLayout.generate(
            geometry(size), if (drawn.layout.hasRooms) size.walls else 0, size.wallMinLength, size.wallMaxLength,
            size.farCells, random, size.lineCells, size.islands, size.portals,
            if (drawn.layout.hasRooms) size.rooms else 0, BoardSize.OCEAN_SHARE,
        )
        return random
    }

    private fun place(
        drawn: Drawn,
        size: BoardSize,
        target: Int,
        proposals: Int,
        random: Random = randomAfterLayout(drawn, size),
        cancelled: () -> Boolean = { false },
    ): NoGuessLayout = NoGuessGenerator.generate(
        drawn.layout, drawn.mines, random, size.locks, forbidEmptyLines = !drawn.layout.hasRooms,
        regionRepairs = true, reasoningTarget = target, maxProposals = proposals, cancelled = cancelled,
    )

    /** A solver that has cleared as far as it can [mines] on [layout] from the start of [placed]. */
    private fun solve(layout: BoardLayout, placed: NoGuessLayout, mines: IntArray = placed.mines): Pair<LogicSolver, Int> {
        val mask = BooleanArray(layout.scopes.size)
        for (cell in mines) mask[cell] = true
        val solver = LogicSolver(layout.scopes, layout.presentMask())
        solver.load(mask, placed.lockThresholds, placed.lockRegions)
        solver.reveal(placed.start)
        val opening = solver.revealedCount
        solver.run()
        return solver to opening
    }

    @Test
    fun reasoningStepsCountPairsAndTheMineCounterOnly() {
        // 0 is the start; 1 sees {3, 4} and 2 sees {3, 4, 5} with the mine on 3: only the pair of 1 and 2
        // shows 5 safe, and 5, which sees 3, then finishes the board with single numbers.
        val pair = arrayOf(intArrayOf(1, 2), intArrayOf(3, 4), intArrayOf(3, 4, 5), intArrayOf(), intArrayOf(), intArrayOf(3))
        val mines = booleanArrayOf(false, false, false, true, false, false)
        val solver = LogicSolver(pair)
        solver.load(mines)
        solver.reveal(0)
        assertTrue(solver.run())
        assertEquals("one pair step", 1, solver.reasoningSteps)
        solver.load(mines)
        assertEquals("load starts the count over", 0, solver.reasoningSteps)

        // 2 and 3 are seen by no number: only the mine counter settles them, once for both.
        val hidden = arrayOf(intArrayOf(1), intArrayOf(0), intArrayOf(), intArrayOf())
        for (mined in listOf(booleanArrayOf(false, false, false, false), booleanArrayOf(false, false, true, true))) {
            val counter = LogicSolver(hidden)
            counter.load(mined)
            counter.reveal(0)
            assertTrue(counter.run())
            assertEquals("one counter step", 1, counter.reasoningSteps)
        }

        // Zeros spreading over the whole board need no reasoning.
        val open = LogicSolver(arrayOf(intArrayOf(1, 2), intArrayOf(0, 2), intArrayOf(0, 1)))
        open.load(BooleanArray(3))
        open.reveal(0)
        assertTrue(open.run())
        assertEquals("single numbers are not counted", 0, open.reasoningSteps)
    }

    /** The plain generator reports the reasoning of its own result. */
    @Test
    fun aPlainLayoutReportsItsReasoning() {
        for (size in listOf(BoardSize.MEDIUM, BoardSize.GIANT)) {
            for (rooms in listOf(true, false)) {
                for (seed in 0L until 4L) {
                    val drawn = draw(size, rooms, seed * 31L + 7L)
                    val placed = place(drawn, size, 0, 0)
                    val (solver, _) = solve(drawn.layout, placed)
                    assertTrue(solver.isSolved)
                    assertEquals("$size rooms=$rooms seed $seed", solver.reasoningSteps, placed.reasoning)
                }
            }
        }
    }

    /**
     * Without a target, or without proposals, the search does nothing and draws nothing, so the result is
     * the plain one; with both it starts from the plain result, drawing only after it.
     */
    @Test
    fun theSearchStartsFromThePlainLayoutAndChangesNothingWithoutATarget() {
        val size = BoardSize.HUGE
        for (rooms in listOf(true, false)) {
            val drawn = draw(size, rooms, 77L)
            val plain = place(drawn, size, 0, 0)
            for ((target, proposals) in listOf(0 to 4000, 30 to 0)) {
                val same = place(drawn, size, target, proposals)
                assertArrayEquals("rooms=$rooms $target/$proposals", plain.mines, same.mines)
                assertEquals(plain.reasoning, same.reasoning)
            }
            val hard = place(drawn, size, size.hardReasoning(rooms, 3), size.hardProposals(3))
            assertEquals("start", plain.start, hard.start)
            assertArrayEquals("locks", plain.lockThresholds, hard.lockThresholds)
            assertEquals("lock regions", plain.lockRegions?.toList(), hard.lockRegions?.toList())
            assertEquals("repairs", plain.repairs, hard.repairs)
            assertEquals("redraws", plain.redraws, hard.redraws)
            assertTrue("reasoning ${hard.reasoning} below plain ${plain.reasoning}", hard.reasoning >= plain.reasoning)
            assertFalse("search changed nothing", plain.mines.contentEquals(hard.mines))
        }
    }

    @Test
    fun theSameInputsGiveTheSameHardLayout() {
        for (size in listOf(BoardSize.SMALL, BoardSize.LARGE, BoardSize.MEGA)) {
            for (rooms in listOf(true, false)) {
                val drawn = draw(size, rooms, 1234L + size.ordinal)
                val target = size.hardReasoning(rooms, 2)
                val first = place(drawn, size, target, size.hardProposals(2))
                val second = place(drawn, size, target, size.hardProposals(2))
                assertEquals("$size rooms=$rooms start", first.start, second.start)
                assertArrayEquals("$size rooms=$rooms mines", first.mines, second.mines)
                assertEquals("$size rooms=$rooms reasoning", first.reasoning, second.reasoning)
            }
        }
    }

    /**
     * Every hard layout keeps what the plain one guarantees and what the search promises: solved from
     * the start with the reported reasoning, the same mine count, no mine on ocean, portals, locks, the
     * start or its list, no mine newly in the start ring, every region's mine count (with rooms), a mine
     * in every line's row (without rooms) and an opening at least as large. It mostly reaches its
     * target: never more than 2 steps short on 9 boards in 10, and on target on 3 in 4.
     */
    @Test
    fun hardLayoutsKeepTheGuaranteesAndMostlyReachTheirTarget() {
        val sizes = listOf(BoardSize.SMALL, BoardSize.MEDIUM, BoardSize.LARGE, BoardSize.HUGE, BoardSize.GIANT)
        var boards = 0
        var onTarget = 0
        var near = 0
        for (size in sizes) {
            for (rooms in listOf(true, false)) {
                for (level in 1..BoardSize.HARD_LEVELS) {
                    for (seed in 0L until 4L) {
                        val label = "$size rooms=$rooms level $level seed $seed"
                        val drawn = draw(size, rooms, seed * 7919L + size.ordinal * 13L + level)
                        val layout = drawn.layout
                        assertEquals(label, rooms, layout.hasRooms)
                        val target = size.hardReasoning(rooms, level)
                        val plain = place(drawn, size, 0, 0)
                        val hard = place(drawn, size, target, size.hardProposals(level))
                        checkHard(label, layout, plain, hard)
                        boards++
                        if (hard.reasoning >= target) onTarget++
                        if (hard.reasoning >= target - 2) near++
                    }
                }
            }
        }
        val summary = "$boards boards, $onTarget on target, $near within 2"
        assertTrue(summary, near * 10 >= boards * 9)
        assertTrue(summary, onTarget * 4 >= boards * 3)
    }

    private fun checkHard(label: String, layout: BoardLayout, plain: NoGuessLayout, hard: NoGuessLayout) {
        val cells = layout.scopes.size
        assertEquals("$label mine count", plain.mines.size, hard.mines.size)
        assertEquals("$label mines distinct and sorted", hard.mines.toList(), hard.mines.toSortedSet().toList())
        val (solver, opening) = solve(layout, hard)
        val (_, plainOpening) = solve(layout, plain)
        assertTrue("$label solved", solver.isSolved)
        assertEquals("$label reasoning", solver.reasoningSteps, hard.reasoning)
        assertTrue("$label reasoning ${hard.reasoning} below plain ${plain.reasoning}", hard.reasoning >= plain.reasoning)
        assertTrue("$label opening $opening below plain $plainOpening", opening >= plainOpening)
        val mask = BooleanArray(cells)
        for (cell in hard.mines) mask[cell] = true
        val wasMine = BooleanArray(cells)
        for (cell in plain.mines) wasMine[cell] = true
        val portals = layout.portalMask()
        for (cell in hard.mines) {
            assertTrue("$label mine $cell on land", layout.isPresent(cell))
            assertFalse("$label mine on portal $cell", portals[cell])
            assertFalse("$label mine on lock $cell", hard.lockThresholds[cell] > 0)
        }
        assertFalse("$label start mined", mask[hard.start])
        val ring = HashSet<Int>()
        for (near in layout.scopes[hard.start]) {
            assertFalse("$label mine $near in the start's list", mask[near])
            ring.add(near)
            for (cell in layout.scopes[near]) ring.add(cell)
        }
        for (cell in ring) assertTrue("$label mine moved into the start ring at $cell", !mask[cell] || wasMine[cell])
        if (layout.hasRooms) {
            val before = IntArray(layout.regionCount)
            val after = IntArray(layout.regionCount)
            for (cell in plain.mines) before[layout.regionOf(cell)]++
            for (cell in hard.mines) after[layout.regionOf(cell)]++
            assertArrayEquals("$label mines per region", before, after)
        } else {
            for (cell in 0 until cells) {
                if (!layout.isLine(cell)) continue
                assertTrue("$label line $cell without a mine", layout.scopes[cell].any { mask[it] })
            }
        }
    }

    /** A Random that counts its draws, to show that nothing is drawn after a cancel. */
    private class CountingRandom(seed: Long) : Random() {
        private val inner = StableRandom(seed)
        var draws = 0

        override fun nextBits(bitCount: Int): Int {
            draws++
            return inner.nextBits(bitCount)
        }
    }

    /**
     * The search asks `cancelled` too; a check that never cancels changes nothing, and a cancel during
     * the search stops it with nothing drawn after the answer.
     */
    @Test
    fun cancellingTheSearchStopsItWithoutDrawing() {
        val size = BoardSize.GARGANTUAN
        val drawn = draw(size, true, 5L)
        val target = size.hardReasoning(true, 3)
        val proposals = size.hardProposals(3)
        var plainAsks = 0
        place(drawn, size, 0, 0, CountingRandom(8L)) {
            plainAsks++
            false
        }
        var hardAsks = 0
        val watched = place(drawn, size, target, proposals, CountingRandom(8L)) {
            hardAsks++
            false
        }
        val unwatched = place(drawn, size, target, proposals, CountingRandom(8L))
        assertArrayEquals("asking changed the layout", unwatched.mines, watched.mines)
        assertTrue("the search asked $hardAsks times, the plain generator $plainAsks", hardAsks > plainAsks + 2)
        val random = CountingRandom(8L)
        var asks = 0
        var drawsAtCancel = -1
        try {
            place(drawn, size, target, proposals, random) {
                asks++
                if (asks <= plainAsks + 2) return@place false
                drawsAtCancel = random.draws
                true
            }
            fail("not cancelled")
        } catch (e: CancellationException) {
            assertEquals("drew after the cancel", drawsAtCancel, random.draws)
        }
    }

    @Test
    fun hardLevelsOfTheBoardSizes() {
        assertFalse(BoardSize.TINY.supportsHard)
        for (size in BoardSize.values()) {
            if (!size.supportsHard) continue
            assertEquals("$size walls", size.hardRoomReasoning, size.hardReasoning(true, BoardSize.HARD_LEVELS))
            assertEquals("$size open", size.hardOpenReasoning, size.hardReasoning(false, BoardSize.HARD_LEVELS))
            assertEquals("$size proposals", size.hardMaxProposals, size.hardProposals(BoardSize.HARD_LEVELS))
            for (rooms in listOf(true, false)) {
                val full = if (rooms) size.hardRoomReasoning else size.hardOpenReasoning
                for (level in 1..BoardSize.HARD_LEVELS) {
                    val target = size.hardReasoning(rooms, level)
                    assertTrue("$size $level a third rounded up", target * 3 >= full * level && (target - 1) * 3 < full * level)
                    if (level > 1) assertTrue("$size $level rises", target > size.hardReasoning(rooms, level - 1))
                }
            }
            for (level in 2..BoardSize.HARD_LEVELS) {
                assertTrue("$size proposals rise", size.hardProposals(level) > size.hardProposals(level - 1))
            }
        }
        for (bad in listOf(0, BoardSize.HARD_LEVELS + 1)) {
            try {
                BoardSize.LARGE.hardReasoning(true, bad)
                fail("level $bad accepted")
            } catch (e: IllegalArgumentException) {
                // expected
            }
        }
        try {
            BoardSize.TINY.hardProposals(1)
            fail("TINY has hard boards")
        } catch (e: IllegalArgumentException) {
            // expected
        }
    }

    @Test
    fun aHardSpecNeedsTheHardGeneratorAndASizeWithHardBoards() {
        val size = BoardSize.LARGE
        FreeGameSpec(size, 1L, size.rooms, true, generator = FreeGameSpec.GENERATOR_HARD, hardness = 1)
        val bad = listOf(
            { FreeGameSpec(size, 1L, 0, false, generator = FreeGameSpec.GENERATOR_REGION_REPAIRS, hardness = 2) },
            { FreeGameSpec(size, 1L, 0, false, generator = FreeGameSpec.GENERATOR_HARD) },
            { FreeGameSpec(size, 1L, 0, false, generator = FreeGameSpec.GENERATOR_HARD, hardness = 4) },
            { FreeGameSpec(size, 1L, 0, false, generator = FreeGameSpec.GENERATOR_HARD, hardness = -1) },
            { FreeGameSpec(BoardSize.TINY, 1L, 0, false, generator = FreeGameSpec.GENERATOR_HARD, hardness = 1) },
            { FreeGameSpec(size, 1L, 0, false, generator = FreeGameSpec.LATEST_GENERATOR + 1) },
        )
        for ((k, make) in bad.withIndex()) {
            try {
                make()
                fail("spec $k accepted")
            } catch (e: IllegalArgumentException) {
                // expected
            }
        }
        try {
            FreeGame.draw(geometry(BoardSize.TINY), BoardSize.TINY, walls = false, seeds = NoDraws, hardness = 1)
            fail("TINY drew a hard game")
        } catch (e: IllegalArgumentException) {
            // expected
        }
    }

    /** A Random that fails on any draw. */
    private object NoDraws : Random() {
        override fun nextBits(bitCount: Int): Int = throw AssertionError("drew from the random source")
    }

    /**
     * A hard game is drawn with the hard version and its level, rebuilds from its spec, and has the same
     * layout, start and locks as the plain game of the same seed, with mines that need more reasoning.
     */
    @Test
    fun aHardFreeGameRebuildsAndKeepsThePlainLayout() {
        for (size in listOf(BoardSize.MEDIUM, BoardSize.HUGE, BoardSize.GIANT)) {
            for (walls in listOf(true, false)) {
                val label = "$size walls=$walls"
                val hard = FreeGame.draw(geometry(size), size, walls, Random(size.ordinal * 5L + 1), hardness = 3)
                assertEquals("$label version", FreeGameSpec.CURRENT_HARD_GENERATOR, hard.spec.generator)
                assertEquals("$label hardness", 3, hard.spec.hardness)
                val rebuilt = FreeGame.build(hard.spec, geometry(size))
                assertArrayEquals("$label rebuilt mines", hard.mines, rebuilt.mines)
                assertEquals("$label rebuilt start", hard.start, rebuilt.start)
                assertEquals("$label rebuilt reasoning", hard.reasoning, rebuilt.reasoning)
                val plainSpec = hard.spec.copy(generator = FreeGameSpec.GENERATOR_REGION_REPAIRS, hardness = 0)
                val plain = FreeGame.build(plainSpec, geometry(size))
                assertEquals("$label start", plain.start, hard.start)
                assertEquals("$label mine count", plain.mines.size, hard.mines.size)
                assertEquals("$label walls", plain.layout.walls.map { it.toList() }, hard.layout.walls.map { it.toList() })
                for (cell in hard.layout.scopes.indices) {
                    assertEquals("$label lock $cell", plain.board.lockThreshold(cell), hard.board.lockThreshold(cell))
                }
                assertTrue("$label reasoning ${hard.reasoning} vs plain ${plain.reasoning}", hard.reasoning > plain.reasoning)
                assertEquals("$label board in play", GameStatus.PLAYING, hard.board.status)
            }
        }
        val plainDraw = FreeGame.draw(geometry(BoardSize.LARGE), BoardSize.LARGE, true, Random(3))
        assertEquals(FreeGameSpec.CURRENT_GENERATOR, plainDraw.spec.generator)
        assertEquals(0, plainDraw.spec.hardness)
    }
}
