package com.example.spheresweeper.logic

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** The first player of a match in a [GameSnapshot]: text form, older snapshots without it, and replay. */
class MatchFirstPlayerSnapshotTest {

    /** Cells 0..11 in a row, each the neighbour of the next, with mines on 4 and 8, opened at 0. */
    private fun rowBoard(): MinesweeperBoard {
        val neighbors = Array(ROW) { cell -> listOf(cell - 1, cell + 1).filter { it in 0 until ROW }.toIntArray() }
        val board = MinesweeperBoard(neighbors, 2)
        board.startWith(intArrayOf(4, 8), 0)
        return board
    }

    private val view = SnapshotView(0.5f, -0.5f, 0.5f, 0.5f, 1.25f)

    private fun snapshot(firstPlayer: Int, moves: List<SnapshotMove>, fingerprint: Int = 99) = GameSnapshot(
        mode = GameMode.Free(BoardSize.SMALL, 1L, 0, false),
        match = SnapshotMatch(MatchMode.TERRITORY, 2, handoffPending = false, playerViews = listOf(view, view), firstPlayer = firstPlayer),
        fingerprint = fingerprint,
        moves = moves,
        hintsLeft = 0,
        playerMoved = true,
        elapsedMillis = 0L,
        view = view,
    )

    private val someMoves = listOf(SnapshotMove(SnapshotAction.REVEAL, 6), SnapshotMove(SnapshotAction.CLAIM, 4))

    @Test
    fun aMatchStartedByPlayerTwoSurvivesTheTextForm() {
        val stored = snapshot(1, someMoves)
        val text = stored.serialize()
        assertTrue(text, text.contains(";X,TERRITORY,2,0,1;"))
        val parsed = GameSnapshot.parse(text)
        assertEquals(stored, parsed)
        assertEquals(1, parsed!!.match!!.firstPlayer)
    }

    @Test
    fun aMatchStoredWithoutTheFirstPlayerWasStartedByPlayerOne() {
        val text = snapshot(0, someMoves).serialize()
        // The form of version 2, written before the first player was stored.
        val old = text
            .replace(Regex("^V,\\d+"), "V,2")
            .replace(";X,TERRITORY,2,0,0;", ";X,TERRITORY,2,0;")
        assertNotEquals(text, old)
        val parsed = GameSnapshot.parse(old)
        assertNotNull(old, parsed)
        assertEquals(0, parsed!!.match!!.firstPlayer)
        assertEquals(snapshot(0, someMoves), parsed)
    }

    @Test
    fun aDamagedFirstPlayerIsIgnored() {
        val text = snapshot(1, someMoves).serialize()
        val damaged = listOf(
            text.replace(";X,TERRITORY,2,0,1;", ";X,TERRITORY,2,0,2;"),
            text.replace(";X,TERRITORY,2,0,1;", ";X,TERRITORY,2,0,-1;"),
            text.replace(";X,TERRITORY,2,0,1;", ";X,TERRITORY,2,0,x;"),
            text.replace(";X,TERRITORY,2,0,1;", ";X,TERRITORY,2,0,1,0;"),
        )
        for (bad in damaged) {
            assertNotEquals(text, bad)
            assertNull(bad, GameSnapshot.parse(bad))
        }
    }

    @Test(expected = IllegalArgumentException::class)
    fun aSnapshotMatchWithAFirstPlayerWhoIsNotAPlayerIsRejected() {
        SnapshotMatch(MatchMode.WAR, WarRules.MOVES_PER_TURN, false, listOf(view, view), firstPlayer = MatchEngine.PLAYERS)
    }

    @Test
    fun replayedMovesGiveBackAMatchStartedByPlayerTwo() {
        val played = MatchEngine(rowBoard(), TerritoryRules(2), firstPlayer = 1)
        val moves = ArrayList<SnapshotMove>()
        fun move(action: MatchAction, cell: Int): MatchMove {
            val result = when (action) {
                MatchAction.REVEAL -> played.reveal(cell)
                MatchAction.CLAIM -> played.claim(cell)
                MatchAction.CHORD -> played.chord(cell)
                MatchAction.AUTO_CLAIM -> played.autoClaim(cell)
            }
            assertNotEquals(MatchMoveKind.IGNORED, result.kind)
            moves.add(SnapshotMove(SnapshotAction.of(action), cell))
            return result
        }
        move(MatchAction.REVEAL, 6) // player 1: 5, 6, 7
        move(MatchAction.CLAIM, 4) // player 1: 4, the turn ends
        val explosion = move(MatchAction.REVEAL, 8) // player 0 explodes: the turn ends after one move
        assertTrue(explosion.turnEnded)
        assertEquals(1, played.currentPlayer)

        val stored = snapshot(played.firstPlayer, moves, GameSnapshot.fingerprint(played.board))
        val restored = GameSnapshot.parse(stored.serialize())!!
        val rebuilt = MatchEngine(rowBoard(), TerritoryRules(2), restored.match!!.firstPlayer)
        assertTrue(restored.replayOn(rebuilt))
        assertEquals(played.firstPlayer, rebuilt.firstPlayer)
        assertEquals(played.currentPlayer, rebuilt.currentPlayer)
        assertEquals(played.movesLeft, rebuilt.movesLeft)
        assertEquals(played.round, rebuilt.round)
        assertEquals(played.moveCount, rebuilt.moveCount)
        for (player in 0 until MatchEngine.PLAYERS) assertEquals(played.score(player), rebuilt.score(player))
        assertArrayEquals(IntArray(ROW) { played.owner(it) }, IntArray(ROW) { rebuilt.owner(it) })
        assertEquals(4 + 1 + TerritoryRules.EXPLOSION_PENALTY, rebuilt.score(1))

        // The same moves on a match started by the other player do not replay.
        assertFalse(restored.replayOn(MatchEngine(rowBoard(), TerritoryRules(2), firstPlayer = 0)))
    }

    private companion object {
        const val ROW = 12
    }
}
