package com.example.spheresweeper.logic

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.random.Random

/**
 * Frozen puzzles: the visible clues alone let [LogicSolver] clear the board, every visible clue is
 * needed, the same spec gives the same puzzle, and silent cells of [MinesweeperBoard] never give their
 * number away.
 */
class FrozenPuzzleTest {

    private val geometries = HashMap<Int, SphereGeometry>()

    private fun geometry(size: BoardSize): SphereGeometry =
        geometries.getOrPut(size.frequency) { SphereGeometry.build(size.frequency) }

    private fun mineMask(puzzle: PreparedFrozenPuzzle): BooleanArray {
        val mask = BooleanArray(puzzle.layout.scopes.size)
        for (cell in puzzle.mines) mask[cell] = true
        return mask
    }

    private fun clueMask(puzzle: PreparedFrozenPuzzle): BooleanArray {
        val mask = BooleanArray(puzzle.layout.scopes.size)
        for (cell in puzzle.clues) mask[cell] = true
        return mask
    }

    @Test
    fun theVisibleCluesAloneSolveTheBoard() {
        for (size in BoardSize.values()) {
            for (k in 0 until 3) {
                val walls = k != 1
                val puzzle = FrozenPuzzle.draw(geometry(size), size, walls, Random(size.ordinal * 10L + k))
                val label = "$size seed ${puzzle.spec.seed}"
                val layout = puzzle.layout
                assertTrue(
                    "$label is solved from its clues",
                    FrozenPuzzle.solvesFromClues(layout.scopes, layout.presentMask(), mineMask(puzzle), clueMask(puzzle)),
                )
                val safe = layout.presentCount - puzzle.mines.size
                assertTrue("$label hides some numbers", puzzle.clues.size < safe)
                assertTrue("$label shows some numbers", puzzle.clues.isNotEmpty())
            }
        }
    }

    @Test
    fun aPuzzleHasNoRoomsLocksOrOcean() {
        for (size in BoardSize.values()) {
            val puzzle = FrozenPuzzle.draw(geometry(size), size, walls = true, seeds = Random(77L + size.ordinal))
            assertFalse("$size rooms", puzzle.layout.hasRooms)
            assertEquals("$size ocean", puzzle.layout.scopes.size, puzzle.layout.presentCount)
            assertEquals("$size locks", 0, puzzle.board.lockCount)
            assertEquals("$size mines", size.mines, puzzle.board.mineCount)
            assertEquals("$size lives", size.lives, puzzle.board.lives)
        }
    }

    @Test
    fun everyVisibleClueIsNeeded() {
        for (size in listOf(BoardSize.TINY, BoardSize.SMALL, BoardSize.MEDIUM, BoardSize.LARGE)) {
            for (k in 0 until 3) {
                val puzzle = FrozenPuzzle.draw(geometry(size), size, walls = true, seeds = Random(500L + 7 * k + size.ordinal))
                val layout = puzzle.layout
                val mines = mineMask(puzzle)
                val clues = clueMask(puzzle)
                for (cell in puzzle.clues) {
                    clues[cell] = false
                    assertFalse(
                        "$size seed ${puzzle.spec.seed}: clue $cell could be hidden",
                        FrozenPuzzle.solvesFromClues(layout.scopes, layout.presentMask(), mines, clues),
                    )
                    clues[cell] = true
                }
            }
        }
    }

    @Test
    fun theSameSpecGivesTheSamePuzzle() {
        for (size in listOf(BoardSize.SMALL, BoardSize.LARGE, BoardSize.GIANT)) {
            val spec = FrozenSpec(size, seed = 9_876_543_210L + size.ordinal, walls = true)
            val first = FrozenPuzzle.build(spec, geometry(size))
            val second = FrozenPuzzle.build(spec, geometry(size))
            assertEquals("$size focus", first.focus, second.focus)
            assertArrayEquals("$size mines", first.mines, second.mines)
            assertArrayEquals("$size clues", first.clues, second.clues)
            assertEquals("$size walls", first.layout.walls.map { it.toList() }, second.layout.walls.map { it.toList() })
        }
    }

    @Test
    fun aDrawnPuzzleIsRebuiltFromItsSpec() {
        val size = BoardSize.MEDIUM
        for (walls in listOf(true, false)) {
            val drawn = FrozenPuzzle.draw(geometry(size), size, walls, Random(31L))
            assertEquals(walls, drawn.spec.walls)
            val rebuilt = FrozenPuzzle.build(drawn.spec, geometry(size))
            assertArrayEquals("walls=$walls mines", drawn.mines, rebuilt.mines)
            assertArrayEquals("walls=$walls clues", drawn.clues, rebuilt.clues)
            if (!walls) assertTrue("no walls", drawn.layout.walls.isEmpty())
        }
    }

    @Test
    fun theClueOrderComesFromItsOwnStream() {
        // Same layout and mines, another clue seed: the clue set changes, the mines do not.
        val size = BoardSize.LARGE
        val puzzle = FrozenPuzzle.build(FrozenSpec(size, 1234L, true), geometry(size))
        val layout = puzzle.layout
        val mines = mineMask(puzzle)
        val again = FrozenPuzzle.reduceClues(layout.scopes, layout.presentMask(), mines, StableRandom(1234L xor FrozenPuzzle.CLUE_SEED_SALT))
        assertEquals(clueMask(puzzle).toList(), again.toList())
        val other = FrozenPuzzle.reduceClues(layout.scopes, layout.presentMask(), mines, StableRandom(99L))
        assertFalse("another order gives another clue set", clueMask(puzzle).contentEquals(other))
        assertTrue(FrozenPuzzle.solvesFromClues(layout.scopes, layout.presentMask(), mines, other))
    }

    @Test
    fun theBoardStartsWithExactlyTheCluesRevealed() {
        val size = BoardSize.HUGE
        val puzzle = FrozenPuzzle.draw(geometry(size), size, walls = true, seeds = Random(5L))
        val board = puzzle.board
        val clues = clueMask(puzzle)
        assertEquals(GameStatus.PLAYING, board.status)
        assertEquals(puzzle.clues.size, board.revealedCount)
        for (cell in 0 until board.cellCount) {
            assertEquals("revealed $cell", clues[cell], board.isRevealed(cell))
            val silent = !clues[cell]
            assertEquals("silent $cell", silent, board.isSilent(cell))
            assertEquals("number shown $cell", !silent, board.showsNumber(cell))
        }
        assertFalse("the focus cell is safe", board.isMine(puzzle.focus))
    }

    @Test
    fun playingThroughRevealsNoNumberAndWins() {
        val size = BoardSize.MEDIUM
        val puzzle = FrozenPuzzle.draw(geometry(size), size, walls = true, seeds = Random(8L))
        val board = puzzle.board
        val mines = mineMask(puzzle)
        var result = MoveResult.NOTHING
        for (cell in 0 until board.cellCount) {
            if (mines[cell] || board.isRevealed(cell)) continue
            val before = board.revealedCount
            result = board.reveal(cell)
            // A silent cell never spreads, also when it would show 0.
            assertEquals("only $cell is revealed", before + 1, board.revealedCount)
            assertFalse(board.canChord(cell))
            assertNull(board.autoFlagCells(cell))
        }
        assertEquals(MoveResult.WON, result)
        assertEquals(GameStatus.WON, board.status)
    }

    @Test
    fun silentCellsNeverSpreadOrChord() {
        // Chain 0-1-2-3 with the only mine on 3. Cell 1 is silent and shows 0.
        val neighbors = arrayOf(intArrayOf(1), intArrayOf(0, 2), intArrayOf(1, 3), intArrayOf(2))
        val silent = booleanArrayOf(false, true, true, false)
        val board = MinesweeperBoard(neighbors, 1, silentCells = silent)
        assertEquals(MoveResult.REVEALED, board.startWithClues(intArrayOf(3), intArrayOf(0)))
        assertTrue(board.isRevealed(0))
        assertFalse("a clue showing 0 does not spread at the start", board.isRevealed(1))
        assertEquals(MoveResult.REVEALED, board.reveal(1))
        assertFalse("a silent zero does not spread", board.isRevealed(2))
        assertFalse(board.showsNumber(1))
        assertTrue(board.isLockOpen(1))
        assertEquals(0, board.lockThreshold(1))
        assertEquals(0, board.lockCount)
        board.toggleFlag(3)
        assertFalse("a silent cell does not chord", board.canChord(2))
        assertEquals(MoveResult.WON, board.reveal(2))
    }

    @Test
    fun aBoardWithoutSilentCellsShowsEveryNumber() {
        val neighbors = arrayOf(intArrayOf(1), intArrayOf(0, 2), intArrayOf(1))
        val board = MinesweeperBoard(neighbors, 1)
        board.placeMinesAt(intArrayOf(2))
        for (cell in 0 until 3) {
            assertFalse(board.isSilent(cell))
            assertEquals(board.isLockOpen(cell), board.showsNumber(cell))
        }
    }

    @Test
    fun startWithCluesRejectsAClueOnAMine() {
        val neighbors = arrayOf(intArrayOf(1), intArrayOf(0))
        val board = MinesweeperBoard(neighbors, 1)
        try {
            board.startWithClues(intArrayOf(1), intArrayOf(1))
            throw AssertionError("expected IllegalArgumentException")
        } catch (e: IllegalArgumentException) {
            assertFalse(board.minesPlaced)
        }
    }
}
