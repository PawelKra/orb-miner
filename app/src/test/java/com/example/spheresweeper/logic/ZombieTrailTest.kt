package com.example.spheresweeper.logic

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ZombieTrailTest {

    /** Symmetric graph from an edge list, each list sorted ascending. */
    private fun graph(cells: Int, vararg edges: Pair<Int, Int>): Array<IntArray> {
        val lists = Array(cells) { ArrayList<Int>() }
        for ((a, b) in edges) {
            lists[a].add(b)
            lists[b].add(a)
        }
        return Array(cells) { lists[it].sorted().toIntArray() }
    }

    private fun board(neighbors: Array<IntArray>, mines: IntArray, start: Int): MinesweeperBoard {
        val board = MinesweeperBoard(neighbors, mines.size)
        board.startWith(mines, start)
        return board
    }

    /**
     * Path 0-1-...-9 with a mine on 8: the start at 0 opens the zeros 0..6 and the 1 on 7; cell 9 stays
     * covered behind the mine, so the game goes on. The only frontier cell is 7.
     */
    private fun pathBoard(): Pair<MinesweeperBoard, Array<IntArray>> {
        val links = graph(10, 0 to 1, 1 to 2, 2 to 3, 3 to 4, 4 to 5, 5 to 6, 6 to 7, 7 to 8, 8 to 9)
        return board(links, intArrayOf(8), 0) to links
    }

    @Test
    fun eatsRevealedCellsInBreadthFirstOrderAndOverrunsAtTheLastFrontierCell() {
        val (board, links) = pathBoard()
        assertEquals(GameStatus.PLAYING, board.status)
        val trail = ZombieTrail(board, links, 0, unitsPerSecond = 1.0, startDelayMillis = 0L)
        assertEquals(1, trail.uneatenFrontierCount())
        assertEquals(4.5, trail.unitsToOverrun(), 1e-9)

        // Seven zeros at 0.5 cost 3.5 units; the 1 on cell 7 needs one more.
        assertEquals(7, trail.advance(4_000L))
        assertArrayEquals(intArrayOf(0, 1, 2, 3, 4, 5, 6), trail.eatenOrder())
        assertFalse(trail.isOverrun)
        assertEquals(0.5, trail.unitsToOverrun(), 1e-9)

        assertEquals(1, trail.advance(500L))
        assertTrue(trail.isOverrun)
        assertEquals(7, trail.headCell)
        assertFalse("never enters a covered cell", trail.isEaten(8) || trail.isEaten(9))
        assertEquals(0, trail.advance(10_000L))
    }

    @Test
    fun waitsForTheStartDelay() {
        val (board, links) = pathBoard()
        val trail = ZombieTrail(board, links, 0, unitsPerSecond = 1.0, startDelayMillis = 15_000L)
        assertEquals(0, trail.advance(14_999L))
        assertFalse(trail.isRunning)
        assertEquals(1L, trail.delayLeftMillis)
        assertEquals(0, trail.advance(1L))
        assertTrue(trail.isRunning)
        assertEquals(0.0, trail.units, 0.0)
        // The first half second after the delay pays for the start cell, a zero.
        assertEquals(1, trail.advance(500L))
        assertEquals(0, trail.headCell)
        assertEquals(4.0, trail.secondsToOverrun(), 1e-9)
    }

    @Test
    fun delayCountsInTheSecondsLeft() {
        val (board, links) = pathBoard()
        val trail = ZombieTrail(board, links, 0, unitsPerSecond = 0.5, startDelayMillis = 15_000L)
        trail.advance(5_000L)
        // 10 s of delay left, then 4.5 units at 0.5 units per second.
        assertEquals(10.0 + 9.0, trail.secondsToOverrun(), 1e-9)
    }

    /**
     * 0 - {1, 5}, 1 - {2 mine, 3 - 4}, 5 - 2: the start 0 opens the 1 on cell 1 and the 1 on cell 5. The
     * only covered cell next to 5 is 2, so the shown numbers prove the mine there, and then cell 3 safe.
     */
    private fun provenFlagBoard(): Pair<MinesweeperBoard, Array<IntArray>> {
        val links = graph(6, 0 to 1, 0 to 5, 1 to 2, 1 to 3, 3 to 4, 2 to 5)
        return board(links, intArrayOf(2), 0) to links
    }

    @Test
    fun aNumberWithAllItsMinesProvenAndFlaggedIsABarricade() {
        val (board, links) = provenFlagBoard()
        assertTrue(board.isRevealed(1) && board.isRevealed(5) && !board.isRevealed(3))
        val trail = ZombieTrail(board, links, 0, unitsPerSecond = 1.0, startDelayMillis = 0L)
        assertEquals(ZombieTrail.NUMBER_COST, trail.cost(1), 0.0)
        // The zero 0 and the numbers 1 and 5, both frontier cells.
        assertEquals(2.5, trail.unitsToOverrun(), 1e-9)

        board.toggleFlag(2)
        assertEquals(ZombieTrail.BARRICADE_COST, trail.cost(1), 0.0)
        assertTrue("cell 3 is still covered without a flag", trail.isFrontier(1))
        assertFalse("the flag leaves nothing to act on next to cell 5", trail.isFrontier(5))
        assertEquals(3.5, trail.unitsToOverrun(), 1e-9)
        trail.advance(3_000L)
        assertFalse(trail.isOverrun)
        trail.advance(500L)
        assertTrue(trail.isOverrun)
    }

    @Test
    fun aWrongFlagDoesNotMakeABarricade() {
        val (board, links) = provenFlagBoard()
        val trail = ZombieTrail(board, links, 0, unitsPerSecond = 1.0, startDelayMillis = 0L)
        board.toggleFlag(3)
        assertEquals(ZombieTrail.NUMBER_COST, trail.cost(1), 0.0)
        // The proven flag next to the wrong one still makes it a barricade.
        board.toggleFlag(2)
        assertEquals(ZombieTrail.BARRICADE_COST, trail.cost(1), 0.0)
    }

    @Test
    fun aRightFlagTheBoardDoesNotProveMakesNoBarricade() {
        // 0 - 1 - {2 mine, 3 - 4}: the 1 on cell 1 leaves the mine on 2 or 3, so a flag on 2 is a guess.
        val links = graph(5, 0 to 1, 1 to 2, 1 to 3, 3 to 4)
        val board = board(links, intArrayOf(2), 0)
        val trail = ZombieTrail(board, links, 0, unitsPerSecond = 1.0, startDelayMillis = 0L)
        board.toggleFlag(2)
        assertEquals("a guessed right flag", ZombieTrail.NUMBER_COST, trail.cost(1), 0.0)
        val right = trail.unitsToOverrun()
        board.toggleFlag(2)
        board.toggleFlag(3)
        assertEquals("a guessed wrong flag", ZombieTrail.NUMBER_COST, trail.cost(1), 0.0)
        assertEquals("the horde cannot tell the right guess from the wrong one", right, trail.unitsToOverrun(), 1e-9)
    }

    @Test
    fun aFlagCountsOnceARevealProvesIt() {
        // 0 - 1 - {2 mine, 3}, 3 - 4 - 5, 4 - 2: from 0 the flag on 2 is a guess. Opening 3 leaves 2 the
        // only covered cell next to the 1 on cell 1, which proves the mine.
        val links = graph(6, 0 to 1, 1 to 2, 1 to 3, 3 to 4, 4 to 5, 4 to 2)
        val board = board(links, intArrayOf(2), 0)
        val trail = ZombieTrail(board, links, 0, unitsPerSecond = 1.0, startDelayMillis = 0L)
        board.toggleFlag(2)
        assertEquals(ZombieTrail.NUMBER_COST, trail.cost(1), 0.0)
        assertEquals(MoveResult.REVEALED, board.reveal(3))
        assertEquals(ZombieTrail.BARRICADE_COST, trail.cost(1), 0.0)
    }

    @Test
    fun noOverrunWhileNoFrontierCellIsLeftUneaten() {
        val (board, links) = pathBoard()
        // With the mine 8 flagged, cell 7 has nothing left to act on: no frontier cell at all.
        board.toggleFlag(8)
        val trail = ZombieTrail(board, links, 0, unitsPerSecond = 1.0, startDelayMillis = 0L)
        assertEquals(0, trail.uneatenFrontierCount())
        assertEquals(Double.POSITIVE_INFINITY, trail.unitsToOverrun(), 0.0)
        // Seven zeros and the barricade on cell 7 cost 6.5 units; nothing is crossed without a frontier.
        assertEquals(8, trail.advance(100_000L))
        assertFalse(trail.isOverrun)
        assertEquals(0, trail.crossedCells().size)
        assertTrue("stalled units ${trail.units}", trail.units <= ZombieTrail.STALL_CAP)
    }

    /**
     * Two halves 0-1-2 and 3-4-5 with no link between them: only the mine 6 touches both, so the horde
     * from 0 can never reach 3..5 even when the player opens them. Cell 7 is a second mine, cell 8 a
     * safe cell behind the mine 6.
     */
    private fun splitLinks(portal: Boolean): Array<IntArray> {
        val edges = mutableListOf(0 to 1, 1 to 2, 2 to 6, 3 to 6, 3 to 4, 4 to 5, 5 to 7, 6 to 8)
        if (portal) edges.add(0 to 5)
        return graph(9, *edges.toTypedArray())
    }

    /** [splitLinks] without the portal and with a wall between the mine 6 and cell 3. */
    private fun walledLinks(): Array<IntArray> =
        graph(9, 0 to 1, 1 to 2, 2 to 6, 3 to 4, 4 to 5, 5 to 7, 6 to 8)

    @Test
    fun aMissingLinkStopsTheHordeAndItsUnitsDoNotPileUp() {
        val board = board(splitLinks(portal = false), intArrayOf(6, 7), 0)
        assertEquals(MoveResult.REVEALED, board.reveal(4))
        assertTrue(board.isRevealed(3) && board.isRevealed(5))
        val links = walledLinks()
        val trail = ZombieTrail(board, links, 0, unitsPerSecond = 1.0, startDelayMillis = 0L)
        assertEquals(Double.POSITIVE_INFINITY, trail.unitsToOverrun(), 0.0)

        trail.advance(100_000L)
        assertArrayEquals(intArrayOf(0, 1, 2), trail.eatenOrder())
        // It crosses the covered 6 and 8 looking for the frontier, but the wall keeps it from 3.
        assertArrayEquals(intArrayOf(6, 8), trail.crossedCells())
        assertFalse(trail.isOverrun)
        assertTrue("stalled units ${trail.units}", trail.units <= ZombieTrail.STALL_CAP)
    }

    @Test
    fun aStalledHordeCrossesCoveredCellsToReachAFrontierKeptBehindThem() {
        val links = splitLinks(portal = false)
        val board = board(links, intArrayOf(6, 7), 0)
        board.reveal(4)
        val trail = ZombieTrail(board, links, 0, unitsPerSecond = 1.0, startDelayMillis = 0L)
        // Cells 0, 1 (zeros) and 2 cost 2, crossing the covered mine 6 costs 2, then 3, the zero 4 and 5.
        assertEquals(6.5, trail.unitsToOverrun(), 1e-9)
        trail.advance(6_400L)
        assertFalse(trail.isOverrun)
        assertArrayEquals(intArrayOf(6), trail.crossedCells())
        trail.advance(100L)
        assertTrue(trail.isOverrun)
        assertArrayEquals(intArrayOf(0, 1, 2, 3, 4, 5), trail.eatenOrder())
        assertFalse("a crossed cell is neither eaten nor revealed", trail.isEaten(6) || board.isRevealed(6))
        assertEquals(GameStatus.PLAYING, board.status)
    }

    @Test
    fun aCrossedCellJoinsTheQueueOnceRevealed() {
        // The walled board with a safe cell 9 behind 8, so revealing 8 does not end the game.
        val neighbors = graph(10, 0 to 1, 1 to 2, 2 to 6, 3 to 6, 3 to 4, 4 to 5, 5 to 7, 6 to 8, 8 to 9)
        val links = graph(10, 0 to 1, 1 to 2, 2 to 6, 3 to 4, 4 to 5, 5 to 7, 6 to 8, 8 to 9)
        val board = board(neighbors, intArrayOf(6, 7), 0)
        board.reveal(4)
        val trail = ZombieTrail(board, links, 0, unitsPerSecond = 1.0, startDelayMillis = 0L)
        trail.advance(100_000L)
        assertArrayEquals(intArrayOf(0, 1, 2), trail.eatenOrder())
        assertArrayEquals(intArrayOf(6, 8, 9), trail.crossedCells())
        // Cell 8 shows a 1 for the mine 6 and is a frontier cell the horde can eat.
        assertEquals(MoveResult.REVEALED, board.reveal(8))
        assertEquals(GameStatus.PLAYING, board.status)
        assertTrue(trail.unitsToOverrun().isInfinite())
        trail.advance(100_000L)
        assertTrue(trail.isEaten(8))
        assertArrayEquals(intArrayOf(6, 9), trail.crossedCells())
        assertFalse("3 and 5 stay out of reach behind the wall", trail.isOverrun)
    }

    @Test
    fun aPortalCarriesTheHordeOver() {
        val links = splitLinks(portal = true)
        val board = board(links, intArrayOf(6, 7), 0)
        board.reveal(4)
        val trail = ZombieTrail(board, links, 0, unitsPerSecond = 1.0, startDelayMillis = 0L)
        trail.advance(100_000L)
        assertTrue(trail.isOverrun)
        // From 0 the queue takes 1 and the portal partner 5, then 2 (after 1) and 4 (after 5); 3 is last.
        assertArrayEquals(intArrayOf(0, 1, 5, 2, 4, 3), trail.eatenOrder())
    }

    @Test
    fun aCellRevealedNextToTheHordeJoinsTheQueue() {
        val links = splitLinks(portal = true)
        val board = board(links, intArrayOf(6, 7), 0)
        val trail = ZombieTrail(board, links, 0, unitsPerSecond = 1.0, startDelayMillis = 0L)
        // The zeros 0 and 1 at 0.5 each and the 1 on cell 5 (next to the mine 7) leave 0.5 units, too few
        // for the 1 on cell 2; cell 4 is still covered.
        trail.advance(2_500L)
        assertArrayEquals(intArrayOf(0, 1, 5), trail.eatenOrder())
        board.reveal(4)
        trail.advance(100_000L)
        assertArrayEquals(intArrayOf(0, 1, 5, 2, 4, 3), trail.eatenOrder())
    }

    @Test
    fun aHintBoostsTheHorde() {
        val (board, links) = pathBoard()
        val trail = ZombieTrail(board, links, 0, unitsPerSecond = 0.001, startDelayMillis = 0L)
        trail.boost(ZombieTrail.HINT_UNITS)
        trail.advance(1L)
        assertTrue(trail.isOverrun)
    }

    @Test
    fun theHordeStopsWhenTheBoardIsNoLongerInPlay() {
        val (board, links) = pathBoard()
        val trail = ZombieTrail(board, links, 0, unitsPerSecond = 1.0, startDelayMillis = 0L)
        assertTrue(board.forfeit())
        assertEquals(0, trail.advance(100_000L))
        assertEquals(0, trail.eatenCount)
    }

    @Test
    fun forfeitEndsTheGameWithoutTouchingTheCells() {
        val (board, _) = pathBoard()
        val revealed = BooleanArray(board.cellCount) { board.isRevealed(it) }
        board.toggleFlag(8)
        assertTrue(board.forfeit())
        assertEquals(GameStatus.LOST, board.status)
        assertEquals(-1, board.explodedCell)
        assertEquals(0, board.livesLeft)
        assertEquals(0, board.detonatedCount)
        assertTrue(board.isFlagged(8))
        for (cell in 0 until board.cellCount) assertEquals(revealed[cell], board.isRevealed(cell))
        assertFalse("only a game in play can be forfeited", board.forfeit())
        assertEquals(MoveResult.NOTHING, board.reveal(9))
    }

    // ---------------------------------------------------------------- real boards

    private fun freeGame(size: BoardSize, seed: Long): PreparedFreeGame =
        FreeGame.draw(SphereGeometry.build(size.frequency), size, walls = true, seeds = StableRandom(seed))

    private fun snapshot(board: MinesweeperBoard): List<Any> = listOf(
        board.status, board.revealedCount, board.flagCount, board.mineCount, board.livesLeft,
        (0 until board.cellCount).map { listOf(board.isRevealed(it), board.isFlagged(it), board.isMine(it), board.adjacentMines(it)) },
    )

    @Test
    fun onARealBoardTheHordeFollowsLinksOverRevealedCellsAndLeavesTheBoardAlone() {
        for (seed in 1L..4L) {
            val game = freeGame(BoardSize.MEDIUM, seed)
            val board = game.board
            val before = snapshot(board)
            val trail = ZombieTrail(board, game.layout.links, game.start, unitsPerSecond = 2.0, startDelayMillis = 0L)
            var steps = 0
            while (!trail.isOverrun && steps < 10_000) {
                trail.advance(100L)
                steps++
            }
            assertTrue("seed $seed overruns", trail.isOverrun)
            assertEquals("seed $seed board unchanged", before, snapshot(board))
            val order = trail.eatenOrder()
            assertEquals(game.start, order[0])
            val seen = HashSet<Int>()
            seen.add(order[0])
            for (k in 1 until order.size) {
                val cell = order[k]
                assertTrue("seed $seed eats revealed cells only", board.isRevealed(cell))
                assertTrue("seed $seed cell $cell is linked to an eaten cell", game.layout.links[cell].any { it in seen })
                assertTrue(seen.add(cell))
            }
            assertEquals(0, trail.uneatenFrontierCount())
        }
    }

    @Test
    fun theUnitsToOverrunMatchTheRealRun() {
        val game = freeGame(BoardSize.LARGE, 11L)
        val needed = ZombieTrail(game.board, game.layout.links, game.start, 1.0, 0L).unitsToOverrun()
        assertTrue(needed.isFinite() && needed > 0.0)
        val millis = needed * 1000.0
        val early = ZombieTrail(game.board, game.layout.links, game.start, 1.0, 0L)
        early.advance(millis.toLong() - 5L)
        assertFalse(early.isOverrun)
        val late = ZombieTrail(game.board, game.layout.links, game.start, 1.0, 0L)
        late.advance(millis.toLong() + 5L)
        assertTrue(late.isOverrun)
    }

    @Test
    fun theSameBoardAndCallsGiveTheSameHorde() {
        val runs = (0 until 2).map {
            val game = freeGame(BoardSize.LARGE, 5L)
            val trail = ZombieTrail(game.board, game.layout.links, game.start, 0.7, 1_000L)
            val dts = longArrayOf(300L, 1_700L, 50L, 4_000L, 900L, 2_500L)
            val heads = ArrayList<Int>()
            for (dt in dts) {
                trail.advance(dt)
                heads.add(trail.headCell)
            }
            heads to trail.eatenOrder().toList()
        }
        assertEquals(runs[0], runs[1])
    }
}
