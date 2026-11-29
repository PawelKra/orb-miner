package com.example.spheresweeper.logic

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.random.Random

/**
 * Territory match rules of [MatchEngine]: ownership, claims, explosions and their penalty, turns, the
 * first player and the end of a match.
 */
class MatchEngineTest {

    /**
     * Cells 0..11 in a row, each the neighbour of the next, with mines on 4 and 8, opened at 0. The start
     * reveals 0..3 (3 touches the mine on 4); 5..7 and 9..11 are safe and 6 and 10 are zeros.
     */
    private fun rowBoard(lockThresholds: IntArray? = null): MinesweeperBoard {
        val neighbors = Array(ROW) { cell -> listOf(cell - 1, cell + 1).filter { it in 0 until ROW }.toIntArray() }
        val board = MinesweeperBoard(neighbors, 2, lockThresholds = lockThresholds)
        board.startWith(intArrayOf(4, 8), 0)
        return board
    }

    @Test
    fun theStartAreaIsNeutral() {
        val engine = MatchEngine(rowBoard())
        for (cell in 0..3) assertEquals("cell $cell", MatchEngine.NO_OWNER, engine.owner(cell))
        assertEquals(0, engine.score(0))
        assertEquals(0, engine.score(1))
        assertEquals(8, engine.hiddenCount)
        assertEquals(0, engine.currentPlayer)
        assertFalse(engine.isOver)
    }

    @Test
    fun aRevealGivesTheMoverTheWholeFlood() {
        val engine = MatchEngine(rowBoard())
        val move = engine.reveal(6)
        assertEquals(MatchMoveKind.REVEAL, move.kind)
        assertEquals(0, move.mover)
        assertEquals(0, move.gainer)
        assertArrayEquals(intArrayOf(5, 6, 7), move.cells)
        for (cell in 5..7) assertEquals("cell $cell", 0, engine.owner(cell))
        assertEquals(3, engine.score(0))
        assertEquals(0, engine.score(1))
        assertEquals(5, engine.hiddenCount)
        for (cell in 0..3) assertEquals("start cell $cell", MatchEngine.NO_OWNER, engine.owner(cell))
    }

    @Test
    fun aCorrectClaimGivesTheMoverTheMine() {
        val board = rowBoard()
        val engine = MatchEngine(board)
        val move = engine.claim(4)
        assertEquals(MatchMoveKind.MINE_FOUND, move.kind)
        assertEquals(0, move.gainer)
        assertArrayEquals(intArrayOf(4), move.cells)
        assertEquals(0, engine.owner(4))
        assertTrue(engine.isFound(4))
        assertTrue("the board shows the found mine", board.isFlagged(4))
        assertEquals(1, engine.score(0))
        assertFalse(engine.isHidden(4))
    }

    @Test
    fun aWrongClaimRevealsTheCellForTheOpponent() {
        val board = rowBoard()
        val engine = MatchEngine(board)
        val move = engine.claim(6)
        assertEquals(MatchMoveKind.WRONG_CLAIM, move.kind)
        assertEquals(0, move.mover)
        assertEquals(1, move.gainer)
        assertArrayEquals(intArrayOf(5, 6, 7), move.cells)
        for (cell in 5..7) {
            assertEquals("cell $cell", 1, engine.owner(cell))
            assertTrue("cell $cell revealed", board.isRevealed(cell))
            assertFalse("cell $cell flagged", board.isFlagged(cell))
        }
        assertEquals(0, engine.score(0))
        assertEquals(3, engine.score(1))
    }

    @Test
    fun anExplosionGivesTheMineToTheOpponentAndTheGameGoesOn() {
        val board = rowBoard()
        val livesBefore = board.livesLeft
        val engine = MatchEngine(board)
        val move = engine.reveal(4)
        assertEquals(MatchMoveKind.EXPLOSION, move.kind)
        assertEquals(0, move.mover)
        assertEquals(1, move.gainer)
        assertEquals(1, engine.owner(4))
        assertTrue(engine.isFound(4))
        assertEquals(GameStatus.PLAYING, board.status)
        assertEquals("no life is lost", livesBefore, board.livesLeft)
        assertFalse("the mine is not revealed", board.isRevealed(4))
        assertFalse(engine.isOver)
        // The match goes on with the other player.
        assertEquals(1, engine.currentPlayer)
        assertEquals(MatchMoveKind.REVEAL, engine.reveal(6).kind)
    }

    @Test
    fun explosionsNeverEndAMatchOnAOneLifeBoard() {
        val board = rowBoard()
        assertEquals(1, board.lives)
        val engine = MatchEngine(board)
        engine.reveal(4)
        engine.reveal(8)
        assertEquals(GameStatus.PLAYING, board.status)
        assertEquals(1 + PENALTY, engine.score(0))
        assertEquals(1 + PENALTY, engine.score(1))
    }

    @Test
    fun oneMovePerTurnAlternatesThePlayers() {
        val engine = MatchEngine(rowBoard(), movesPerTurn = 1)
        val first = engine.reveal(6)
        assertTrue(first.turnEnded)
        assertEquals(1, engine.currentPlayer)
        assertEquals(1, engine.movesLeft)
        // Revealing 10 would solve the board and end the match, so the second move claims a mine.
        val second = engine.claim(4)
        assertEquals(1, second.mover)
        assertTrue(second.turnEnded)
        assertEquals(0, engine.currentPlayer)
        assertEquals(3, engine.score(0))
        assertEquals(1, engine.score(1))
    }

    @Test
    fun aTurnHasTheChosenNumberOfMoves() {
        val engine = MatchEngine(rowBoard(), movesPerTurn = 3)
        assertEquals(3, engine.movesLeft)
        assertFalse(engine.reveal(6).turnEnded)
        assertEquals(0, engine.currentPlayer)
        assertEquals(2, engine.movesLeft)
        // An ignored move costs nothing.
        assertSame(MatchMove.IGNORED, engine.reveal(6))
        assertSame(MatchMove.IGNORED, engine.claim(2))
        assertSame(MatchMove.IGNORED, engine.reveal(-1))
        assertSame(MatchMove.IGNORED, engine.reveal(ROW))
        assertEquals(2, engine.movesLeft)
        assertFalse(engine.claim(4).turnEnded)
        assertEquals(1, engine.movesLeft)
        val third = engine.reveal(8)
        assertEquals(MatchMoveKind.EXPLOSION, third.kind)
        assertTrue(third.turnEnded)
        assertEquals(1, engine.currentPlayer)
        assertEquals(3, engine.movesLeft)
        // A found mine takes no more moves.
        assertSame(MatchMove.IGNORED, engine.claim(8))
        assertSame(MatchMove.IGNORED, engine.reveal(4))
    }

    @Test
    fun theMatchEndsWithTheLastSafeCell() {
        val board = rowBoard()
        val engine = MatchEngine(board)
        engine.claim(4) // player 0: 4
        engine.reveal(6) // player 1: 5, 6, 7
        assertFalse(engine.isOver)
        val last = engine.reveal(10) // player 0: 9, 10, 11
        assertTrue(last.matchOver)
        assertFalse(last.turnEnded)
        assertTrue(engine.isOver)
        assertEquals(GameStatus.WON, board.status)
        assertEquals(4, engine.score(0))
        assertEquals(3, engine.score(1))
        assertEquals(0, engine.leader)
        // The mine on 8 was never found: it stays hidden and belongs to nobody.
        assertEquals(1, engine.hiddenCount)
        assertEquals(MatchEngine.NO_OWNER, engine.owner(8))
        assertFalse(engine.isFound(8))
        assertFalse(board.isFlagged(8))
        assertSame(MatchMove.IGNORED, engine.claim(8))
        assertSame(MatchMove.IGNORED, engine.reveal(8))
        assertSame(MatchMove.IGNORED, engine.reveal(1))
        assertEquals(4, engine.score(0))
        assertEquals(3, engine.score(1))
    }

    @Test
    fun aWrongClaimOnTheLastSafeCellsEndsTheMatch() {
        val board = rowBoard()
        val engine = MatchEngine(board)
        engine.reveal(6) // player 0: 5, 6, 7
        val last = engine.claim(10) // player 1 is wrong: 9, 10, 11 go to player 0
        assertEquals(MatchMoveKind.WRONG_CLAIM, last.kind)
        assertEquals(0, last.gainer)
        assertTrue(last.matchOver)
        assertTrue(engine.isOver)
        assertEquals(6, engine.score(0))
        assertEquals(0, engine.score(1))
        for (mine in intArrayOf(4, 8)) assertEquals("mine $mine", MatchEngine.NO_OWNER, engine.owner(mine))
        assertEquals(0, engine.leader)
    }

    @Test
    fun equalScoresAreADraw() {
        val engine = MatchEngine(rowBoard())
        engine.reveal(6) // player 0: 5, 6, 7
        engine.claim(4) // player 1: 4
        engine.claim(8) // player 0: 8
        assertFalse(engine.isOver)
        assertEquals(0, engine.leader)
        engine.reveal(10) // player 1: 9, 10, 11
        assertTrue(engine.isOver)
        assertEquals(4, engine.score(0))
        assertEquals(4, engine.score(1))
        assertEquals(-1, engine.leader)
    }

    @Test
    fun anExplosionDoesNotEndTheMatchWhileSafeCellsAreHidden() {
        val engine = MatchEngine(rowBoard())
        engine.reveal(6) // player 0: 5, 6, 7
        engine.reveal(4) // player 1 explodes: 4 and the penalty go to player 0
        engine.reveal(8) // player 0 explodes: 8 and the penalty go to player 1
        assertFalse(engine.isOver)
        assertEquals(3, engine.hiddenCount)
        val last = engine.reveal(10) // player 1: 9, 10, 11
        assertTrue(last.matchOver)
        assertEquals(4 + PENALTY, engine.score(0))
        assertEquals(4 + PENALTY, engine.score(1))
        assertEquals(-1, engine.leader)
    }

    @Test
    fun cellsALockReleasesGoToTheMoverWhoOpenedIt() {
        // Cell 10 shows its number once 6 cells are revealed; the start reveals 4.
        val locks = IntArray(ROW).also { it[10] = 6 }
        val board = rowBoard(locks)
        val engine = MatchEngine(board)
        val first = engine.reveal(10)
        assertArrayEquals("a locked zero does not spread", intArrayOf(10), first.cells)
        assertFalse(board.isRevealed(9))
        val second = engine.reveal(6)
        assertEquals(1, second.mover)
        assertArrayEquals(intArrayOf(5, 6, 7, 9, 11), second.cells)
        for (cell in intArrayOf(9, 11)) assertEquals("cell $cell", 1, engine.owner(cell))
        assertEquals(0, engine.owner(10))
    }

    @Test(expected = IllegalArgumentException::class)
    fun tooManyMovesPerTurnAreRejected() {
        MatchEngine(rowBoard(), movesPerTurn = MatchEngine.MAX_MOVES_PER_TURN + 1)
    }

    @Test(expected = IllegalArgumentException::class)
    fun noMovesPerTurnAreRejected() {
        MatchEngine(rowBoard(), movesPerTurn = 0)
    }

    @Test(expected = IllegalArgumentException::class)
    fun aBoardWithFlagsIsRejected() {
        val board = rowBoard()
        board.toggleFlag(4)
        MatchEngine(board)
    }

    @Test
    fun randomMatchesOnFreeGameBoardsShareOutEverySafeCell() {
        val sizes = listOf(BoardSize.TINY, BoardSize.SMALL, BoardSize.MEDIUM)
        for (size in sizes) {
            val geometry = SphereGeometry.build(size.frequency)
            for (walls in listOf(true, false)) {
                val label = "$size walls=$walls"
                val game = FreeGame.draw(geometry, size, walls, Random(size.ordinal * 31L + if (walls) 1 else 0))
                val board = game.board
                val neutral = (0 until board.cellCount).count { board.isRevealed(it) }
                val engine = MatchEngine(board, movesPerTurn = 1 + size.ordinal)
                val picker = Random(size.ordinal * 97L)
                var moves = 0
                var explosions = 0
                while (!engine.isOver) {
                    val hidden = (0 until board.cellCount).filter { engine.isHidden(it) }
                    val cell = hidden[picker.nextInt(hidden.size)]
                    val player = engine.currentPlayer
                    val before = engine.score(0) + engine.score(1)
                    val move = if (picker.nextBoolean()) engine.claim(cell) else engine.reveal(cell)
                    assertTrue("$label move on $cell applies", move.kind != MatchMoveKind.IGNORED)
                    assertEquals("$label mover", player, move.mover)
                    val penalty = if (move.kind == MatchMoveKind.EXPLOSION) PENALTY else 0
                    assertEquals("$label score grows by the cells", before + move.cells.size + penalty, engine.score(0) + engine.score(1))
                    for (taken in move.cells) assertEquals("$label owner of $taken", move.gainer, engine.owner(taken))
                    assertTrue("$label board never lost", board.status != GameStatus.LOST)
                    if (move.kind == MatchMoveKind.EXPLOSION) {
                        explosions++
                        assertTrue("$label an explosion ends the turn", move.turnEnded || move.matchOver)
                    }
                    moves++
                }
                assertEquals("$label the board is solved", GameStatus.WON, board.status)
                val unfound = (0 until board.cellCount).count { board.isPresent(it) && board.isMine(it) && !engine.isFound(it) }
                assertEquals("$label unfound mines stay hidden", unfound, engine.hiddenCount)
                assertEquals(
                    "$label every cell is neutral, owned or an unfound mine; the scores add the penalties",
                    board.presentCount, neutral + engine.score(0) + engine.score(1) - PENALTY * explosions + unfound,
                )
                for (cell in 0 until board.cellCount) {
                    if (!board.isPresent(cell)) continue
                    val owned = engine.owner(cell) != MatchEngine.NO_OWNER
                    if (board.isMine(cell)) {
                        assertEquals("$label mine $cell owned exactly when found", engine.isFound(cell), owned)
                        assertEquals("$label mine $cell flagged exactly when found", engine.isFound(cell), board.isFlagged(cell))
                    } else {
                        assertTrue("$label safe cell $cell revealed", board.isRevealed(cell))
                        assertFalse("$label safe cell $cell never found", engine.isFound(cell))
                    }
                }
                assertTrue("$label took moves", moves > 0)
            }
        }
    }

    /**
     * Cells 1 and 8 show 2 for the mines on 2 and 3. Cell 8 touches nothing else, so it proves both mines;
     * cell 1 also touches the zero 4, which floods 5. Cell 6 shows 1 for the mine on 7. Opened at 0, which
     * reveals 0, 1 and 8; 2..7 are hidden, 4, 5 and 6 are safe.
     */
    private fun fanBoard(): MinesweeperBoard {
        val neighbors = arrayOf(
            intArrayOf(1, 8),
            intArrayOf(0, 2, 3, 4),
            intArrayOf(1, 8),
            intArrayOf(1, 8),
            intArrayOf(1, 5),
            intArrayOf(4),
            intArrayOf(7),
            intArrayOf(6),
            intArrayOf(0, 2, 3),
        )
        val board = MinesweeperBoard(neighbors, 3)
        board.startWith(intArrayOf(2, 3, 7), 0)
        return board
    }

    @Test
    fun anAutoClaimGivesTheMoverEveryProvenMineInOneMove() {
        val board = fanBoard()
        val engine = MatchEngine(board, movesPerTurn = 2)
        assertSame("three hidden cells around 1 for two mines", MatchMove.IGNORED, engine.autoClaim(1))
        val move = engine.autoClaim(8)
        assertEquals(MatchMoveKind.MINE_FOUND, move.kind)
        assertEquals(0, move.mover)
        assertEquals(0, move.gainer)
        assertEquals(2, move.points)
        assertArrayEquals(intArrayOf(2, 3), move.cells)
        for (mine in intArrayOf(2, 3)) {
            assertEquals("mine $mine", 0, engine.owner(mine))
            assertTrue("mine $mine found", engine.isFound(mine))
            assertTrue("mine $mine flagged", board.isFlagged(mine))
        }
        assertEquals(2, engine.score(0))
        assertEquals("one move for both mines", 1, engine.movesLeft)
        assertFalse(move.turnEnded)
        assertEquals(4, engine.hiddenCount)
        assertSame("nothing is left to claim around 8", MatchMove.IGNORED, engine.autoClaim(8))
        assertEquals(1, engine.movesLeft)
    }

    @Test
    fun anAutoClaimWithoutACertainNumberIsIgnored() {
        val board = rowBoard()
        val engine = MatchEngine(board, movesPerTurn = 3)
        engine.reveal(9) // 9 shows 1 with 8 and 10 hidden
        assertSame("two hidden cells for one mine", MatchMove.IGNORED, engine.autoClaim(9))
        assertSame("a hidden cell", MatchMove.IGNORED, engine.autoClaim(5))
        assertSame("a zero", MatchMove.IGNORED, engine.autoClaim(0))
        assertSame(MatchMove.IGNORED, engine.autoClaim(-1))
        assertSame(MatchMove.IGNORED, engine.autoClaim(ROW))
        assertEquals("ignored moves cost nothing", 2, engine.movesLeft)
        assertFalse(board.isFlagged(8))
        assertFalse(board.isFlagged(10))
    }

    @Test
    fun aChordRevealsTheRestForTheMoverInOneMove() {
        val board = fanBoard()
        val engine = MatchEngine(board, movesPerTurn = 2)
        engine.autoClaim(8)
        val move = engine.chord(1)
        assertEquals(MatchMoveKind.REVEAL, move.kind)
        assertEquals(0, move.mover)
        assertEquals(0, move.gainer)
        assertArrayEquals("the zero 4 floods 5", intArrayOf(4, 5), move.cells)
        assertEquals(2, move.points)
        for (cell in intArrayOf(4, 5)) {
            assertEquals("cell $cell", 0, engine.owner(cell))
            assertTrue("cell $cell revealed", board.isRevealed(cell))
        }
        assertEquals(4, engine.score(0))
        assertTrue("the chord is the second move of the turn", move.turnEnded)
        assertEquals(1, engine.currentPlayer)
        assertEquals(2, engine.hiddenCount)
        assertEquals(GameStatus.PLAYING, board.status)
    }

    @Test
    fun aChordOnTheRowTakesTheFloodToo() {
        val board = rowBoard()
        val engine = MatchEngine(board, movesPerTurn = 3)
        engine.autoClaim(3) // 4
        engine.reveal(5) // 5
        val move = engine.chord(5) // 6 floods 7
        assertEquals(MatchMoveKind.REVEAL, move.kind)
        assertArrayEquals(intArrayOf(6, 7), move.cells)
        assertEquals(4, engine.score(0))
        assertTrue(move.turnEnded)
    }

    @Test
    fun aChordWithoutEveryMineFoundIsIgnored() {
        val board = rowBoard()
        val engine = MatchEngine(board, movesPerTurn = 3)
        engine.reveal(5) // 5 shows 1, but the mine on 4 is not found
        assertSame(MatchMove.IGNORED, engine.chord(5))
        assertSame("a hidden cell", MatchMove.IGNORED, engine.chord(6))
        assertSame("a zero", MatchMove.IGNORED, engine.chord(1))
        assertSame("the mine of 3 is not found either", MatchMove.IGNORED, engine.chord(3))
        assertSame(MatchMove.IGNORED, engine.chord(-1))
        assertSame(MatchMove.IGNORED, engine.chord(ROW))
        assertEquals("ignored moves cost nothing", 2, engine.movesLeft)
        assertFalse(board.isRevealed(6))
    }

    @Test
    fun aClosedLockTakesNoChordAndNoAutoClaim() {
        // 3 and 5 show their numbers once 9 cells are revealed; the start reveals 4.
        val locks = IntArray(ROW).also {
            it[3] = 9
            it[5] = 9
        }
        val board = rowBoard(locks)
        val engine = MatchEngine(board, movesPerTurn = 3)
        assertSame("the number of 3 is hidden", MatchMove.IGNORED, engine.autoClaim(3))
        engine.reveal(5)
        engine.claim(4)
        assertFalse(board.isLockOpen(5))
        assertSame("the number of 5 is hidden", MatchMove.IGNORED, engine.chord(5))
        assertEquals(1, engine.movesLeft)
        assertFalse(board.isRevealed(6))
    }

    @Test
    fun aChordThatWouldHitAMineIsIgnoredAndChangesNothing() {
        val board = rowBoard()
        val livesBefore = board.livesLeft
        val engine = MatchEngine(board)
        engine.reveal(7) // player 0: 7 shows 1
        // A wrong flag set outside the engine makes the chord on 7 aim at the mine on 8. A match never
        // sets such a flag; the engine must still not let the chord go off.
        board.toggleFlag(6)
        assertTrue(board.canChord(7))
        assertSame(MatchMove.IGNORED, engine.chord(7))
        assertFalse(board.isRevealed(8))
        assertFalse(board.isDetonated(8))
        assertEquals(livesBefore, board.livesLeft)
        assertEquals(GameStatus.PLAYING, board.status)
        assertFalse(engine.isFound(8))
        assertEquals(1, engine.currentPlayer)
        assertEquals(1, engine.movesLeft)
        assertEquals(1, engine.score(0))
        assertEquals(0, engine.score(1))
        assertEquals(7, engine.hiddenCount)
    }

    @Test
    fun randomMatchesWithChordsAndAutoClaimsNeverHitAMine() {
        for (size in listOf(BoardSize.TINY, BoardSize.SMALL)) {
            val geometry = SphereGeometry.build(size.frequency)
            for (walls in listOf(true, false)) {
                val label = "$size walls=$walls"
                val game = FreeGame.draw(geometry, size, walls, Random(size.ordinal * 43L + if (walls) 1 else 0))
                val board = game.board
                val engine = MatchEngine(board, movesPerTurn = 2)
                val picker = Random(size.ordinal * 89L + 7)
                var gestures = 0
                while (!engine.isOver) {
                    val player = engine.currentPlayer
                    val before = engine.score(0) + engine.score(1)
                    val chords = (0 until board.cellCount).filter { board.canChord(it) }
                    val claims = (0 until board.cellCount).filter { board.autoFlagCells(it)?.isNotEmpty() == true }
                    val move = when {
                        picker.nextInt(3) == 0 || (chords.isEmpty() && claims.isEmpty()) -> {
                            val hidden = (0 until board.cellCount).filter { engine.isHidden(it) }
                            val cell = hidden[picker.nextInt(hidden.size)]
                            if (picker.nextBoolean()) engine.claim(cell) else engine.reveal(cell)
                        }
                        claims.isEmpty() || (chords.isNotEmpty() && picker.nextBoolean()) -> {
                            gestures++
                            val chord = engine.chord(chords[picker.nextInt(chords.size)])
                            assertEquals("$label a chord reveals", MatchMoveKind.REVEAL, chord.kind)
                            chord
                        }
                        else -> {
                            gestures++
                            val claim = engine.autoClaim(claims[picker.nextInt(claims.size)])
                            assertEquals("$label an auto claim finds mines", MatchMoveKind.MINE_FOUND, claim.kind)
                            for (mine in claim.cells) assertTrue("$label $mine is a mine", board.isMine(mine))
                            claim
                        }
                    }
                    assertTrue("$label the move applies", move.kind != MatchMoveKind.IGNORED)
                    assertEquals("$label mover", player, move.mover)
                    val penalty = if (move.kind == MatchMoveKind.EXPLOSION) PENALTY else 0
                    assertEquals("$label score grows by the cells", before + move.cells.size + penalty, engine.score(0) + engine.score(1))
                    for (taken in move.cells) assertEquals("$label owner of $taken", move.gainer, engine.owner(taken))
                    assertTrue("$label board never lost", board.status != GameStatus.LOST)
                    assertEquals("$label no mine goes off on the board", 0, board.detonatedCount)
                }
                assertTrue("$label some chords or auto claims were played", gestures > 0)
                assertEquals("$label the board is solved", GameStatus.WON, board.status)
            }
        }
    }

    // ---------------------------------------------------------------- explosion penalty and turn end

    @Test
    fun anExplosionGivesTheOpponentTheMineAndThePenalty() {
        val engine = MatchEngine(rowBoard())
        val move = engine.reveal(4)
        assertEquals(MatchMoveKind.EXPLOSION, move.kind)
        assertEquals(1, move.gainer)
        assertEquals(1 + PENALTY, move.points)
        assertArrayEquals("only the mine changes owner", intArrayOf(4), move.cells)
        assertEquals(1 + PENALTY, engine.score(1))
        assertEquals(0, engine.score(0))
        for (cell in 0 until ROW) {
            assertEquals("owner of $cell", if (cell == 4) 1 else MatchEngine.NO_OWNER, engine.owner(cell))
        }
    }

    @Test
    fun anExplosionEndsTheTurnWithMovesLeft() {
        val engine = MatchEngine(rowBoard(), movesPerTurn = 3)
        val move = engine.reveal(4)
        assertEquals(MatchMoveKind.EXPLOSION, move.kind)
        assertTrue("the first of three moves ends the turn", move.turnEnded)
        assertFalse(move.matchOver)
        assertEquals(1, engine.currentPlayer)
        assertEquals(3, engine.movesLeft)
        // The next turn is a whole one; a move in it that does not explode keeps it going.
        assertFalse(engine.reveal(6).turnEnded)
        assertEquals(1, engine.currentPlayer)
        assertEquals(2, engine.movesLeft)
        val second = engine.reveal(8)
        assertTrue(second.turnEnded)
        assertEquals(0, engine.currentPlayer)
        assertEquals(3, engine.movesLeft)
        assertEquals(1 + PENALTY, engine.score(0))
        assertEquals(3 + 1 + PENALTY, engine.score(1))
    }

    @Test
    fun aWrongClaimKeepsTheTurnAndGivesNoPenalty() {
        val engine = MatchEngine(rowBoard(), movesPerTurn = 3)
        val move = engine.claim(6)
        assertEquals(MatchMoveKind.WRONG_CLAIM, move.kind)
        assertFalse(move.turnEnded)
        assertEquals(0, engine.currentPlayer)
        assertEquals(2, engine.movesLeft)
        assertEquals(3, move.points)
        assertEquals(3, engine.score(1))
    }

    @Test
    fun aWarExplosionKeepsTheTurnGoing() {
        val engine = MatchEngine(rowBoard(), WarRules)
        val move = engine.reveal(4)
        assertEquals(MatchMoveKind.EXPLOSION, move.kind)
        assertFalse(move.turnEnded)
        assertEquals(0, engine.currentPlayer)
        assertEquals(WarRules.MOVES_PER_TURN - 1, engine.movesLeft)
        assertEquals(WarRules.EXPLOSION_POINTS, engine.score(0))
    }

    // ---------------------------------------------------------------- first player

    @Test
    fun theSecondPlayerCanStart() {
        val engine = MatchEngine(rowBoard(), TerritoryRules(2), firstPlayer = 1)
        assertEquals(1, engine.firstPlayer)
        assertEquals(1, engine.currentPlayer)
        assertEquals(0, engine.moveCount)
        assertEquals(1, engine.reveal(6).mover)
        val second = engine.claim(4)
        assertEquals(1, second.mover)
        assertTrue(second.turnEnded)
        assertEquals("a round ends only after the other player's turn", 0, engine.round)
        assertEquals(0, engine.currentPlayer)
        val third = engine.reveal(8) // player 0 explodes: the turn and the round end
        assertTrue(third.turnEnded)
        assertEquals(1, engine.round)
        assertEquals(1, engine.currentPlayer)
        assertEquals(3 + 1 + 1 + PENALTY, engine.score(1))
        assertEquals(3, engine.moveCount)
    }

    @Test
    fun aRematchLetsTheOtherPlayerStart() {
        var first = MatchEngine(rowBoard()).firstPlayer
        assertEquals("a new match starts with player 0", 0, first)
        val starts = ArrayList<Int>()
        repeat(4) {
            val engine = MatchEngine(rowBoard(), firstPlayer = first)
            starts.add(engine.currentPlayer)
            first = engine.rematchFirstPlayer
        }
        assertEquals(listOf(0, 1, 0, 1), starts)
    }

    @Test
    fun ignoredMovesDoNotCount() {
        val engine = MatchEngine(rowBoard())
        assertSame(MatchMove.IGNORED, engine.reveal(1))
        assertEquals(0, engine.moveCount)
        engine.reveal(6)
        assertEquals(1, engine.moveCount)
    }

    @Test(expected = IllegalArgumentException::class)
    fun aFirstPlayerWhoIsNotAPlayerIsRejected() {
        MatchEngine(rowBoard(), firstPlayer = MatchEngine.PLAYERS)
    }

    private companion object {
        const val ROW = 12
        const val PENALTY = TerritoryRules.EXPLOSION_PENALTY
    }
}
