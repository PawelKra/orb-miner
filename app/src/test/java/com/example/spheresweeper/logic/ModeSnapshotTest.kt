package com.example.spheresweeper.logic

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.random.Random

/**
 * The stored forms of the Essence and frozen-puzzle games: their statistics entries next to the generator
 * version of free games, their game snapshots, and the replay of the autopilot's moves.
 */
class ModeSnapshotTest {

    private val view = SnapshotView(1f, 0f, 0f, 0f, 1f)

    private fun snapshot(mode: GameMode, moves: List<SnapshotMove>, fingerprint: Int, match: SnapshotMatch? = null) =
        GameSnapshot(mode, match, fingerprint, moves, hintsLeft = 2, playerMoved = true, elapsedMillis = 5_000L, view = view)

    // ---------------------------------------------------------------- statistics

    @Test
    fun anEssenceGameKeepsItsGeneratorAndItsOwnStatisticsRow() {
        val essence = GameMode.Free(BoardSize.MEDIUM, 77L, 2, true, FreeGameSpec.CURRENT_GENERATOR, essence = true)
        val plain = essence.copy(essence = false)
        val frozen = GameMode.Frozen(BoardSize.SMALL, -5L, false)
        var stats = GameStats.EMPTY
        for (mode in listOf(essence, plain, frozen)) {
            stats = stats.add(GameRecord(1_000L, mode, won = true, timeMillis = 9_000L, livesLost = 0, hintsUsed = 0))
        }
        val text = stats.serialize()
        assertTrue(text, text.contains("E,MEDIUM,77,2,1,${FreeGameSpec.CURRENT_GENERATOR}"))
        assertTrue(text, text.contains("Z,SMALL,-5,0"))
        val parsed = GameStats.parse(text)
        assertEquals(stats, parsed)
        assertEquals(listOf<GameMode>(essence, plain, frozen), parsed.history.map { it.mode })
        assertEquals(1, parsed.essenceTotals(BoardSize.MEDIUM).played)
        assertEquals(1, parsed.totals(BoardSize.MEDIUM).played)
        assertEquals(1, parsed.frozenTotals(BoardSize.SMALL).played)
    }

    @Test
    fun statisticsTextWithoutTheNewTagsReadsAsBefore() {
        val old = "V,1;T,F,SMALL,1,1,4000,4000,1,1;G,10,1,4000,0,0,F,SMALL,3,0,0"
        val parsed = GameStats.parse(old)
        assertEquals(1, parsed.totals(BoardSize.SMALL).played)
        assertEquals(GameMode.Free(BoardSize.SMALL, 3L, 0, false), parsed.history.single().mode)
        // Written again, the text only gains the marker of the time rule after the version.
        assertEquals(old.replaceFirst("V,1;", "V,1;R,1;"), parsed.serialize())
    }

    // ---------------------------------------------------------------- snapshots

    @Test
    fun essenceAndFrozenSnapshotsSurviveTheTextForm() {
        val moves = listOf(SnapshotMove(SnapshotAction.REVEAL, 3), SnapshotMove(SnapshotAction.FLAG, 9))
        val essence = snapshot(
            GameMode.Free(BoardSize.LARGE, 12L, 4, true, FreeGameSpec.CURRENT_GENERATOR, essence = true), moves, 99,
        )
        val frozen = snapshot(GameMode.Frozen(BoardSize.MEDIUM, Long.MIN_VALUE, true), moves, -3)
        for (s in listOf(essence, frozen)) assertEquals(s, GameSnapshot.parse(s.serialize()))
        assertNull(frozen.freeGameSpec())
        assertEquals(FreeGameSpec.CURRENT_GENERATOR, essence.freeGameSpec()?.generator)
    }

    @Test
    fun aMatchIsNeverReadOnAnEssenceOrFrozenBoard() {
        val match = SnapshotMatch(MatchMode.TERRITORY, 3, false, listOf(view, view))
        val plain = snapshot(GameMode.Free(BoardSize.SMALL, 1L, 0, false), emptyList(), 1, match).serialize()
        assertNotNull(GameSnapshot.parse(plain))
        assertNull(GameSnapshot.parse(plain.replace(";B,F,", ";B,E,")))
        assertNull(GameSnapshot.parse(plain.replace(";B,F,SMALL,1,0,0;", ";B,Z,SMALL,1,0;")))
    }

    @Test
    fun theAutopilotMovesReplayOnTheRebuiltBoard() {
        val geometry = SphereGeometry.build(BoardSize.MEDIUM.frequency)
        val game = FreeGame.draw(geometry, BoardSize.MEDIUM, walls = true, seeds = Random(2024))
        val run = Autopilot(game.board, game.layout.links).run(game.start)
        assertEquals(run.reveals + run.flags, run.moves.size)
        assertTrue("the start area leaves the autopilot some move", run.moves.isNotEmpty())
        val rebuilt = FreeGame.build(game.spec, geometry)
        val saved = snapshot(GameSnapshot.modeOf(game.spec).copy(essence = true), run.moves, GameSnapshot.fingerprint(rebuilt.board))
        if (run.result == MoveResult.WON) return
        assertTrue(GameSnapshot.parse(saved.serialize())!!.replayOn(rebuilt.board))
        for (cell in 0 until game.board.cellCount) {
            assertEquals("revealed $cell", game.board.isRevealed(cell), rebuilt.board.isRevealed(cell))
            assertEquals("flagged $cell", game.board.isFlagged(cell), rebuilt.board.isFlagged(cell))
        }
    }

    @Test
    fun aFrozenPuzzleReplaysOnItsRebuiltBoard() {
        val geometry = SphereGeometry.build(BoardSize.SMALL.frequency)
        val puzzle = FrozenPuzzle.draw(geometry, BoardSize.SMALL, walls = false, seeds = Random(7))
        val board = puzzle.board
        val safe = (0 until board.cellCount).first { board.isPresent(it) && !board.isRevealed(it) && !board.isMine(it) }
        val mine = puzzle.mines.first()
        assertEquals(MoveResult.REVEALED, board.reveal(safe))
        assertTrue(board.toggleFlag(mine))
        val moves = listOf(SnapshotMove(SnapshotAction.REVEAL, safe), SnapshotMove(SnapshotAction.FLAG, mine))
        val rebuilt = FrozenPuzzle.build(puzzle.spec, geometry)
        assertEquals(GameSnapshot.fingerprint(board), GameSnapshot.fingerprint(rebuilt.board))
        val mode = GameMode.Frozen(puzzle.spec.size, puzzle.spec.seed, puzzle.spec.walls)
        val saved = GameSnapshot.parse(snapshot(mode, moves, GameSnapshot.fingerprint(board)).serialize())!!
        assertTrue(saved.replayOn(rebuilt.board))
        assertTrue(rebuilt.board.isRevealed(safe) && rebuilt.board.isSilent(safe))
        assertTrue(rebuilt.board.isFlagged(mine))
    }

    @Test
    fun aCancelledFrozenDrawStops() {
        val geometry = SphereGeometry.build(BoardSize.SMALL.frequency)
        try {
            FrozenPuzzle.draw(geometry, BoardSize.SMALL, walls = false, seeds = Random(1), cancelled = { true })
            throw AssertionError("the draw went on")
        } catch (e: java.util.concurrent.CancellationException) {
            // expected
        }
    }
}
