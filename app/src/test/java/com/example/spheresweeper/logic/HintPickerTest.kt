package com.example.spheresweeper.logic

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.random.Random

/** Which cell a hint opens: wrong flags first, then covered safe cells, by contact and facing. */
class HintPickerTest {

    /** Cells 0..11 in a row, each the neighbour of the next. */
    private val row = Array(ROW) { cell -> listOf(cell - 1, cell + 1).filter { it in 0 until ROW }.toIntArray() }

    /** Facing that grows with the cell index, so the last cells face the viewer most. */
    private val towardsTheEnd: (Int) -> Float = { cell -> cell / ROW.toFloat() }

    /** Facing that falls with the cell index, so the first cells face the viewer most. */
    private val towardsTheStart: (Int) -> Float = { cell -> -cell / ROW.toFloat() }

    /** Mines on 4 and 8; revealing 0 opens 0..3, and 5 shows a number next to the mine on 4. */
    private fun rowBoard(): MinesweeperBoard {
        val board = MinesweeperBoard(row, 0)
        board.placeMinesAt(intArrayOf(4, 8))
        assertEquals(MoveResult.REVEALED, board.reveal(0))
        return board
    }

    @Test
    fun withoutFlagsTheCellFacingTheViewerWins() {
        val board = rowBoard()
        assertEquals(11, HintPicker.pick(board, row, towardsTheEnd))
        assertEquals(5, HintPicker.pick(board, row, towardsTheStart))
    }

    @Test
    fun touchingTheRevealedAreaOutweighsFacing() {
        val board = rowBoard()
        assertEquals(MoveResult.REVEALED, board.reveal(5))
        // 6 touches the revealed 5; 11 faces the viewer most but touches nothing revealed.
        assertEquals(6, HintPicker.pick(board, row, towardsTheEnd))
    }

    @Test
    fun aWrongFlagComesBeforeAnyUnflaggedCell() {
        val board = rowBoard()
        assertEquals(MoveResult.REVEALED, board.reveal(5))
        board.toggleFlag(10)
        // 6 touches the revealed area and 5 faces the viewer more, yet the wrong flag on 10 is picked.
        assertEquals(10, HintPicker.pick(board, row, towardsTheStart))
    }

    @Test
    fun theBestPlacedWrongFlagIsPicked() {
        val board = rowBoard()
        board.toggleFlag(7)
        board.toggleFlag(11)
        assertEquals(11, HintPicker.pick(board, row, towardsTheEnd))
        assertEquals(7, HintPicker.pick(board, row, towardsTheStart))
        // Once 6 is revealed, 7 touches the revealed area and beats the better facing 11.
        assertEquals(MoveResult.REVEALED, board.reveal(6))
        assertEquals(7, HintPicker.pick(board, row, towardsTheEnd))
    }

    @Test
    fun aCorrectFlagIsNeverPicked() {
        val board = rowBoard()
        board.toggleFlag(4)
        board.toggleFlag(8)
        val cell = HintPicker.pick(board, row, towardsTheStart)
        assertEquals(5, cell)
        assertTrue(!board.isMine(cell))
    }

    @Test
    fun aWrongFlagIsFoundWhenOnlyFlaggedSafeCellsAreLeft() {
        val board = rowBoard()
        board.toggleFlag(4)
        board.toggleFlag(8)
        board.toggleFlag(10)
        for (cell in intArrayOf(5, 6, 7, 9, 11)) board.reveal(cell)
        assertTrue("the flood stops at the flag", !board.isRevealed(10))
        assertEquals(GameStatus.PLAYING, board.status)
        val cell = HintPicker.pick(board, row, towardsTheStart)
        assertEquals(10, cell)
        // What the game does with the pick: the flag goes, the cell opens and the board is solved.
        board.toggleFlag(cell)
        assertEquals(MoveResult.WON, board.reveal(cell))
        assertEquals(-1, HintPicker.pick(board, row, towardsTheStart))
    }

    @Test
    fun noCellIsPickedOnASolvedBoard() {
        val board = rowBoard()
        for (cell in intArrayOf(5, 6, 7, 9, 10, 11)) board.reveal(cell)
        assertEquals(GameStatus.WON, board.status)
        assertEquals(-1, HintPicker.pick(board, row, towardsTheEnd))
    }

    /** Like [rowBoard], with a lock on 11 that never opens; [ROW_PORTALS] marks 6 and 10 as portals. */
    private fun rowBoardWithLock(): MinesweeperBoard {
        val locks = IntArray(ROW).also { it[11] = 100 }
        val board = MinesweeperBoard(row, 0, lockThresholds = locks)
        board.placeMinesAt(intArrayOf(4, 8))
        assertEquals(MoveResult.REVEALED, board.reveal(0))
        return board
    }

    @Test
    fun lockAndPortalCellsGiveWayToOtherSafeCells() {
        val board = rowBoardWithLock()
        // 11 (lock) and 10 (portal) face the viewer most, 6 (portal) comes right after 5.
        assertEquals(9, HintPicker.pick(board, row, ROW_PORTALS, towardsTheEnd))
        assertEquals(5, HintPicker.pick(board, row, ROW_PORTALS, towardsTheStart))
        // Without the portal mask only the lock is passed over.
        assertEquals(10, HintPicker.pick(board, row, towardsTheEnd))
    }

    @Test
    fun lockAndPortalCellsArePickedWhenNothingElseIsLeft() {
        val board = rowBoardWithLock()
        for (cell in intArrayOf(5, 7, 9)) assertEquals(MoveResult.REVEALED, board.reveal(cell))
        // Left: 6 and 10 (portals, both next to the revealed area) and 11 (lock).
        assertEquals(10, HintPicker.pick(board, row, ROW_PORTALS, towardsTheEnd))
        assertEquals(MoveResult.REVEALED, board.reveal(10))
        assertTrue("the zero on 10 opens the lock cell", board.isRevealed(11))
        assertEquals(6, HintPicker.pick(board, row, ROW_PORTALS, towardsTheEnd))
        assertEquals(MoveResult.WON, board.reveal(6))
        assertEquals(-1, HintPicker.pick(board, row, ROW_PORTALS, towardsTheEnd))
    }

    @Test
    fun aWrongFlagOnALockCellStillComesFirst() {
        val board = rowBoardWithLock()
        board.toggleFlag(11)
        assertEquals(11, HintPicker.pick(board, row, ROW_PORTALS, towardsTheStart))
    }

    /**
     * Plays drawn free games (walls, rooms, far cells, line cells, portals, islands and locks) with hints
     * alone, the way the game applies a hint: a picked flag goes, then the cell is revealed. Before some
     * hints a wrong flag or a correct flag is placed. Every pick must be a present, covered safe cell
     * (a flagged one while a wrong flag exists, otherwise no lock or portal cell while another safe cell
     * is covered), and the reveal must open exactly that cell.
     */
    @Test
    fun everyHintOnADrawnBoardOpensTheCoveredSafeCellItPicked() {
        val sizes = listOf(BoardSize.SMALL, BoardSize.MEDIUM, BoardSize.LARGE, BoardSize.HUGE)
        for (size in sizes) {
            val geometry = SphereGeometry.build(size.frequency)
            val facing: (Int) -> Float = { cell -> geometry.centers[cell * 3 + 2] }
            for (walls in listOf(true, false)) {
                val seeds = Random(size.ordinal * 31L + if (walls) 7 else 0)
                val game = FreeGame.draw(geometry, size, walls, seeds)
                val board = game.board
                val portals = game.layout.portalMask()
                val knownSafe = { cell: Int -> board.lockThreshold(cell) > 0 || portals[cell] }
                val moves = Random(size.ordinal * 101L + if (walls) 3 else 0)
                var hints = 0
                while (board.status == GameStatus.PLAYING) {
                    val label = "$size walls=$walls hint $hints"
                    val covered = (0 until board.cellCount).filter {
                        board.isPresent(it) && !board.isRevealed(it) && !board.isFlagged(it) && !board.isDetonated(it)
                    }
                    when (moves.nextInt(4)) {
                        0 -> covered.filter { !board.isMine(it) }.randomOrNull(moves)?.let { board.toggleFlag(it) }
                        1 -> covered.filter { board.isMine(it) }.randomOrNull(moves)?.let { board.toggleFlag(it) }
                    }
                    val wrongFlags = (0 until board.cellCount).any { board.isFlagged(it) && !board.isMine(it) }
                    val plainLeft = covered.any { !board.isMine(it) && !board.isFlagged(it) && !knownSafe(it) }
                    val cell = HintPicker.pick(board, geometry.neighbors, portals, facing)
                    assertTrue("$label: a cell is picked", cell in 0 until board.cellCount)
                    assertTrue("$label: $cell is present", board.isPresent(cell))
                    assertTrue("$label: $cell is covered", !board.isRevealed(cell))
                    assertTrue("$label: $cell is safe", !board.isMine(cell))
                    assertEquals("$label: a wrong flag comes first", wrongFlags, board.isFlagged(cell))
                    if (!wrongFlags && plainLeft) assertTrue("$label: $cell is no lock or portal", !knownSafe(cell))
                    val revealedBefore = board.revealedCount
                    if (board.isFlagged(cell)) board.toggleFlag(cell)
                    val result = board.reveal(cell)
                    assertTrue("$label: $result", result == MoveResult.REVEALED || result == MoveResult.WON)
                    assertTrue("$label: $cell is revealed", board.isRevealed(cell))
                    assertTrue("$label: the reveal opened cells", board.revealedCount > revealedBefore)
                    hints++
                }
                assertEquals("$size walls=$walls", GameStatus.WON, board.status)
            }
        }
    }

    private companion object {
        const val ROW = 12

        /** Portal cells of the row boards: 6 and 10. */
        val ROW_PORTALS = BooleanArray(ROW) { it == 6 || it == 10 }
    }
}
