package com.example.spheresweeper.logic

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.random.Random

/** [MinesweeperBoard.copy], and the Essence draw that scores its boards on copies. */
class BoardCopyTest {

    private val geometries = HashMap<Int, SphereGeometry>()

    private fun geometry(size: BoardSize): SphereGeometry =
        geometries.getOrPut(size.frequency) { SphereGeometry.build(size.frequency) }

    @Test
    fun aCopyHasTheStateOfItsBoardAtEveryStageAndPlaysOnTheSame() {
        for (size in listOf(BoardSize.SMALL, BoardSize.MEDIUM, BoardSize.LARGE, BoardSize.HUGE)) {
            for (walls in listOf(true, false)) {
                for (seed in 0 until 3) {
                    val label = "$size walls=$walls seed=$seed"
                    val game = FreeGame.draw(geometry(size), size, walls, Random(seed * 17L + size.ordinal))
                    val board = game.board
                    val moves = Random(seed + 101L)
                    var stage = 0
                    while (true) {
                        val copy = board.copy()
                        assertSameState("$label stage $stage", board, copy)
                        // The same moves on both keep them equal, locks and lives included.
                        val twin = board.copy()
                        val probe = board.copy()
                        val replay = Random(stage * 31L + seed)
                        repeat(12) { playRandomMove(probe, twin, replay) }
                        assertSameState("$label stage $stage after equal moves", probe, twin)
                        // Neither of those moves reached the board or its first copy.
                        assertSameState("$label stage $stage untouched", board, copy)
                        if (board.status != GameStatus.PLAYING) break
                        repeat(3) { playRandomMove(board, null, moves) }
                        stage++
                    }
                    assertTrue("$label ran some stages", stage > 0)
                }
            }
        }
    }

    @Test
    fun movesOnACopyLeaveTheBoardUnchanged() {
        val size = BoardSize.LARGE
        for (walls in listOf(true, false)) {
            val game = FreeGame.draw(geometry(size), size, walls, Random(if (walls) 3L else 4L))
            val fresh = FreeGame.build(game.spec, geometry(size)).board
            val copy = game.board.copy()
            // The copy is played to its end: reveals, flags and the autopilot's chords.
            EssenceGame.playerMoves(copy)
            assertEquals("walls=$walls", GameStatus.WON, copy.status)
            assertNotEquals("walls=$walls", copy.revealedCount, game.board.revealedCount)
            assertSameState("walls=$walls", fresh, game.board)
            // A lost copy, with every life spent, leaves the board as it was too.
            val lost = game.board.copy()
            for (cell in 0 until lost.cellCount) if (lost.isMine(cell)) lost.reveal(cell)
            assertEquals("walls=$walls", GameStatus.LOST, lost.status)
            assertSameState("walls=$walls after a loss", fresh, game.board)
            // And so do moves on the board for the copy.
            val before = game.board.copy()
            EssenceGame.playerMoves(game.board)
            assertSameState("walls=$walls copy kept", fresh, before)
        }
    }

    @Test
    fun aCopyKeepsTheLocksThatHaveOpened() {
        // Chain 0-1-2-3, pair 4-5 and pair 6-7 with the only mine on 7; cell 1 opens at 3 revealed cells.
        val edges = listOf(0 to 1, 1 to 2, 2 to 3, 4 to 5, 6 to 7)
        val neighbors = Array(8) { cell ->
            edges.mapNotNull { (a, b) -> if (a == cell) b else if (b == cell) a else null }.sorted().toIntArray()
        }
        val thresholds = IntArray(8).also { it[1] = 3 }
        val board = MinesweeperBoard(neighbors, 1, lockThresholds = thresholds)
        board.placeMinesAt(intArrayOf(7))
        board.toggleFlag(2)
        board.reveal(0)
        // The lock opens here: the zero on 1 spreads, but not onto the flagged 2.
        board.reveal(4)
        assertTrue(board.isLockOpen(1))
        val copy = board.copy()
        for (b in listOf(board, copy)) {
            b.toggleFlag(2)
            // Only a new opening of the lock would spread the zero on 1 now.
            assertEquals(MoveResult.REVEALED, b.reveal(6))
            assertEquals(false, b.isRevealed(2))
        }
        assertSameState("opened lock", board, copy)
    }

    @Test
    fun aCopyKeepsSilentCellsAndAReadyBoard() {
        val neighbors = geometry(BoardSize.SMALL).neighbors
        val silent = BooleanArray(neighbors.size) { it % 5 == 0 }
        val clues = (0 until neighbors.size).filter { it % 3 == 0 }.toIntArray()
        val mines = (0 until neighbors.size).filter { it % 3 == 1 }.take(8).toIntArray()
        fun readyBoard(): MinesweeperBoard =
            MinesweeperBoard(neighbors, 9, Random(1L), lives = 2, silentCells = silent).also { it.toggleFlag(4) }
        val ready = readyBoard()
        val readyCopy = ready.copy()
        assertSameState("ready", readyBoard(), readyCopy)
        assertEquals(GameStatus.READY, readyCopy.status)
        // The copy starts like its board would.
        readyCopy.startWithClues(mines, clues)
        assertSameState("ready board kept", readyBoard(), ready)
        ready.startWithClues(mines, clues)
        assertSameState("started copy", ready, readyCopy)
        val started = ready.copy()
        assertSameState("silent", ready, started)
        // A move on the board does not reach its copy.
        assertEquals(MoveResult.REVEALED, ready.reveal(2))
        val reference = readyBoard().also { it.startWithClues(mines, clues) }
        assertSameState("silent copy kept", reference, started)
        assertEquals(MoveResult.REVEALED, started.reveal(2))
        assertSameState("silent after the same move", ready, started)
    }

    @Test
    fun anEssenceDrawReturnsExactlyTheBuildOfItsSpec() {
        val sizes = listOf(
            BoardSize.SMALL, BoardSize.MEDIUM, BoardSize.LARGE, BoardSize.HUGE, BoardSize.GIANT, BoardSize.MEGA,
            BoardSize.GARGANTUAN,
        )
        for (size in sizes) {
            for (hardness in 0..BoardSize.HARD_LEVELS) {
                for (walls in listOf(true, false)) {
                    for (seed in 0 until 2) {
                        val label = "$size hardness=$hardness walls=$walls seed=$seed"
                        // A clock that moves a little at every reading, so the budget ends some searches.
                        var readings = 0L
                        val game = EssenceGame.draw(
                            geometry(size), size, walls,
                            seeds = Random(size.ordinal * 1_000L + hardness * 100L + (if (walls) 10L else 0L) + seed),
                            clock = { readings++ * EssenceGame.DRAW_BUDGET_NANOS / 60 }, hardness = hardness,
                        )
                        val built = FreeGame.build(game.spec, geometry(size))
                        assertEquals("$label start", built.start, game.start)
                        assertArrayEquals("$label mines", built.mines, game.mines)
                        assertEquals("$label reasoning", built.reasoning, game.reasoning)
                        assertTrue("$label scopes", built.layout.scopes.contentDeepEquals(game.layout.scopes))
                        assertTrue("$label links", built.layout.links.contentDeepEquals(game.layout.links))
                        assertEquals("$label land", built.layout.presentCount, game.layout.presentCount)
                        assertSameState(label, built.board, game.board)
                        // Both play on to the same end.
                        assertEquals("$label moves", EssenceGame.playerMoves(built.board), EssenceGame.playerMoves(game.board))
                        assertSameState("$label played", built.board, game.board)
                    }
                }
            }
        }
    }

    /**
     * One move of a random kind on [board], and the same move on [twin] when given, which must answer
     * alike: a reveal (mines included, so lives and detonations change), a flag, a chord or an autopilot
     * flag of a number.
     */
    private fun playRandomMove(board: MinesweeperBoard, twin: MinesweeperBoard?, random: Random) {
        val cell = random.nextInt(board.cellCount)
        when (random.nextInt(4)) {
            0 -> {
                val result = board.reveal(cell)
                if (twin != null) assertEquals("reveal $cell", result, twin.reveal(cell))
            }
            1 -> {
                val result = board.toggleFlag(cell)
                if (twin != null) assertEquals("flag $cell", result, twin.toggleFlag(cell))
            }
            2 -> {
                val result = board.chord(cell)
                if (twin != null) assertEquals("chord $cell", result, twin.chord(cell))
            }
            else -> {
                // A safe reveal, so the game moves on without ending at once.
                val safe = (0 until board.cellCount).firstOrNull {
                    board.isPresent(it) && !board.isRevealed(it) && !board.isMine(it) && !board.isFlagged(it)
                } ?: return
                val result = board.reveal(safe)
                if (twin != null) assertEquals("safe reveal $safe", result, twin.reveal(safe))
            }
        }
    }

    /** Every state a caller can read off [actual] is that of [expected]. */
    private fun assertSameState(label: String, expected: MinesweeperBoard, actual: MinesweeperBoard) {
        assertEquals("$label cells", expected.cellCount, actual.cellCount)
        assertTrue("$label neighbours", expected.neighbors.contentDeepEquals(actual.neighbors))
        assertEquals("$label land", expected.presentCount, actual.presentCount)
        assertEquals("$label locks", expected.lockCount, actual.lockCount)
        assertEquals("$label lives", expected.lives, actual.lives)
        assertEquals("$label lives left", expected.livesLeft, actual.livesLeft)
        assertEquals("$label detonated", expected.detonatedCount, actual.detonatedCount)
        assertEquals("$label last detonated", expected.lastDetonatedCell, actual.lastDetonatedCell)
        assertEquals("$label mine count", expected.mineCount, actual.mineCount)
        assertEquals("$label status", expected.status, actual.status)
        assertEquals("$label placed", expected.minesPlaced, actual.minesPlaced)
        assertEquals("$label exploded", expected.explodedCell, actual.explodedCell)
        assertEquals("$label flags", expected.flagCount, actual.flagCount)
        assertEquals("$label remaining", expected.minesRemaining, actual.minesRemaining)
        assertEquals("$label revealed", expected.revealedCount, actual.revealedCount)
        if (expected.minesPlaced) {
            assertEquals("$label fingerprint", GameSnapshot.fingerprint(expected), GameSnapshot.fingerprint(actual))
        }
        for (cell in 0 until expected.cellCount) {
            val at = "$label cell $cell"
            assertEquals("$at present", expected.isPresent(cell), actual.isPresent(cell))
            assertEquals("$at mine", expected.isMine(cell), actual.isMine(cell))
            assertEquals("$at revealed", expected.isRevealed(cell), actual.isRevealed(cell))
            assertEquals("$at flagged", expected.isFlagged(cell), actual.isFlagged(cell))
            assertEquals("$at detonated", expected.isDetonated(cell), actual.isDetonated(cell))
            assertEquals("$at wrong flag", expected.isWrongFlag(cell), actual.isWrongFlag(cell))
            assertEquals("$at number", expected.adjacentMines(cell), actual.adjacentMines(cell))
            assertEquals("$at known mines", expected.knownMineNeighbors(cell), actual.knownMineNeighbors(cell))
            assertEquals("$at lock", expected.lockThreshold(cell), actual.lockThreshold(cell))
            assertEquals("$at lock open", expected.isLockOpen(cell), actual.isLockOpen(cell))
            assertEquals("$at lock remaining", expected.lockRemaining(cell), actual.lockRemaining(cell))
            assertEquals("$at silent", expected.isSilent(cell), actual.isSilent(cell))
            assertEquals("$at shows number", expected.showsNumber(cell), actual.showsNumber(cell))
            assertEquals("$at chord", expected.canChord(cell), actual.canChord(cell))
            assertEquals("$at auto flag", expected.autoFlagCells(cell)?.toList(), actual.autoFlagCells(cell)?.toList())
        }
    }
}
