package com.example.spheresweeper.logic

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test
import java.util.concurrent.CancellationException
import kotlin.random.Random

/** Boards of the "Esencja" mode and its statistics, kept apart from ordinary free games. */
class EssenceGameTest {

    private val geometries = HashMap<Int, SphereGeometry>()

    private fun geometry(size: BoardSize): SphereGeometry =
        geometries.getOrPut(size.frequency) { SphereGeometry.build(size.frequency) }

    @Test
    fun aDrawnGameLeavesThePlayerTheTargetMovesAndStartsFresh() {
        for (size in listOf(BoardSize.SMALL, BoardSize.MEDIUM, BoardSize.LARGE)) {
            for (seed in 0 until 4) {
                val label = "$size seed=$seed"
                // A clock that never moves: only the target or the draw limit ends the search.
                val game = EssenceGame.draw(geometry(size), size, walls = seed % 2 == 0, seeds = Random(seed + 31L), clock = { 0L })
                assertEquals("$label status", GameStatus.PLAYING, game.board.status)
                assertEquals("$label flags", 0, game.board.flagCount)
                // Only the start area is open, exactly as a fresh build of the spec.
                val rebuilt = FreeGame.build(game.spec, geometry(size))
                assertEquals("$label revealed", rebuilt.board.revealedCount, game.board.revealedCount)
                assertEquals("$label start", rebuilt.start, game.start)
                // The game leaves real decisions, so the first local run from the start cannot finish it.
                Autopilot(rebuilt.board, rebuilt.layout.links).run(rebuilt.start)
                assertEquals("$label after the first run", GameStatus.PLAYING, rebuilt.board.status)
                val moves = EssenceGame.playerMoves(game.board)
                // Boards without walls seldom need the player, so only those with walls reach the target.
                val needed = if (game.spec.walls) EssenceGame.targetMoves(size) else 1
                assertTrue("$label: $moves moves", moves >= needed)
                assertEquals("$label end", GameStatus.WON, game.board.status)
            }
        }
    }

    @Test
    fun theTimeBudgetStopsTheSearchOnceAGameLeavesAMove() {
        val size = BoardSize.SMALL
        var calls = 0
        // Every reading of the clock is past the budget.
        val game = EssenceGame.draw(geometry(size), size, walls = true, seeds = Random(5L), budgetNanos = 0L, clock = { calls++.toLong() })
        assertEquals(GameStatus.PLAYING, game.board.status)
        assertTrue(EssenceGame.playerMoves(game.board) >= 1)
    }

    @Test
    fun aDrawThatRunsTooLongIsGivenUpForAnotherSeed() {
        val size = BoardSize.MEDIUM
        val budget = 1_000L
        // With these seeds the first draw already leaves the target, so it is picked when time stands still.
        val firstSeed = Random(5L).nextLong()
        val still = EssenceGame.draw(geometry(size), size, walls = true, seeds = Random(5L), budgetNanos = budget, clock = { 0L })
        assertEquals(firstSeed, still.spec.seed)
        // The first draw has begun when time jumps past half the budget: it is given up, the next one ends.
        var readings = 0
        val clock = { if (readings++ < 3) 0L else budget * 6 / 10 }
        val game = EssenceGame.draw(geometry(size), size, walls = true, seeds = Random(5L), budgetNanos = budget, clock = clock)
        assertEquals(GameStatus.PLAYING, game.board.status)
        assertTrue("the first seed was given up", game.spec.seed != firstSeed)
        // The game is an ordinary free game of its spec.
        val rebuilt = FreeGame.build(game.spec, geometry(size))
        assertEquals(rebuilt.start, game.start)
        assertEquals(rebuilt.mines.toList(), game.mines.toList())
        assertTrue(EssenceGame.playerMoves(game.board) >= 1)
    }

    @Test
    fun aCancelEndsTheSearchWhileTimeRunsFast() {
        val size = BoardSize.LARGE
        for (afterCalls in listOf(1, 3, 8)) {
            var calls = 0
            var clockReadings = 0L
            try {
                // Time runs fast, so draws are also given up: the player's cancel must still end the search.
                EssenceGame.draw(
                    geometry(size), size, walls = true, seeds = Random(7L), budgetNanos = 100L,
                    clock = { clockReadings++ * 10 }, cancelled = { calls++ >= afterCalls },
                )
                fail("cancel after $afterCalls calls was ignored")
            } catch (e: CancellationException) {
                // Expected.
            }
        }
    }

    @Test
    fun aHardDrawIsAnOrdinaryHardGameThatLeavesTheTarget() {
        for (size in listOf(BoardSize.SMALL, BoardSize.MEDIUM, BoardSize.LARGE)) {
            for (hardness in 1..BoardSize.HARD_LEVELS) {
                for (walls in listOf(true, false)) {
                    val label = "$size hardness=$hardness walls=$walls"
                    val seeds = Random(size.ordinal * 100L + hardness * 10L + if (walls) 1 else 0)
                    // A clock that never moves: only the target or the draw limit ends the search.
                    val game = EssenceGame.draw(geometry(size), size, walls, seeds, clock = { 0L }, hardness = hardness)
                    assertEquals("$label hardness", hardness, game.spec.hardness)
                    assertEquals("$label generator", FreeGameSpec.CURRENT_HARD_GENERATOR, game.spec.generator)
                    assertEquals("$label walls", walls, game.spec.walls)
                    assertEquals("$label status", GameStatus.PLAYING, game.board.status)
                    assertEquals("$label flags", 0, game.board.flagCount)
                    // The spec alone rebuilds the game, with only the start area open.
                    val rebuilt = FreeGame.build(game.spec, geometry(size))
                    assertEquals("$label mines", rebuilt.mines.toList(), game.mines.toList())
                    assertEquals("$label start", rebuilt.start, game.start)
                    assertEquals("$label revealed", rebuilt.board.revealedCount, game.board.revealedCount)
                    // The first local run from the start cannot finish the game.
                    Autopilot(rebuilt.board, rebuilt.layout.links).run(rebuilt.start)
                    assertEquals("$label after the first run", GameStatus.PLAYING, rebuilt.board.status)
                    val moves = EssenceGame.playerMoves(game.board)
                    assertTrue("$label: $moves moves", moves >= EssenceGame.targetMoves(size))
                    assertEquals("$label end", GameStatus.WON, game.board.status)
                }
            }
        }
    }

    @Test
    fun aHardDrawKeepsItsFirstGameHoweverLongItTakes() {
        val size = BoardSize.MEDIUM
        val budget = 1_000L
        for (hardness in 1..BoardSize.HARD_LEVELS) {
            // The first hard game of these seeds leaves the target.
            val plain = FreeGame.draw(geometry(size), size, walls = true, seeds = Random(5L), hardness = hardness)
            val target = EssenceGame.targetMoves(size)
            val plainMoves = EssenceGame.playerMoves(FreeGame.build(plain.spec, geometry(size)).board)
            assertTrue("hardness $hardness: $plainMoves moves", plainMoves >= target)
            // Time jumps past half the budget during the first draw, which would give up a plain board's
            // first draw (aDrawThatRunsTooLongIsGivenUpForAnotherSeed).
            var readings = 0
            val clock = { if (readings++ < 3) 0L else budget * 6 / 10 }
            val game = EssenceGame.draw(
                geometry(size), size, walls = true, seeds = Random(5L), budgetNanos = budget, clock = clock,
                hardness = hardness,
            )
            assertEquals("hardness $hardness", plain.spec, game.spec)
            assertEquals("hardness $hardness mines", plain.mines.toList(), game.mines.toList())
        }
    }

    @Test
    fun aHardnessTheSizeDoesNotTakeFailsAtOnce() {
        val size = BoardSize.MEDIUM
        for (hardness in listOf(-1, BoardSize.HARD_LEVELS + 1)) {
            try {
                EssenceGame.draw(geometry(size), size, walls = true, seeds = Random(1L), hardness = hardness)
                fail("hardness $hardness was taken")
            } catch (e: IllegalArgumentException) {
                // Expected.
            }
        }
    }

    @Test
    fun playerMovesStopsAtItsLimit() {
        val size = BoardSize.LARGE
        val game = FreeGame.draw(geometry(size), size, walls = true, seeds = Random(3L))
        val all = EssenceGame.playerMoves(FreeGame.build(game.spec, geometry(size)).board)
        for (limit in 0..all + 1) {
            val board = FreeGame.build(game.spec, geometry(size)).board
            assertEquals("limit $limit", minOf(all, limit), EssenceGame.playerMoves(board, limit))
        }
    }

    /**
     * The count of [EssenceGame.playerMoves] with one number, two numbers and the mine counter only
     * ([PublicDeduction]), without its deep rule: the same moves, in the same order, up to the point
     * where these rules prove nothing. Changes [board].
     */
    private fun movesWithoutDeepRule(board: MinesweeperBoard): Int {
        val autopilot = Autopilot(board, board.neighbors)
        val deduction = PublicDeduction(board)
        val known = BooleanArray(board.cellCount)
        val proven = BooleanArray(board.cellCount)
        var moves = 0
        autopilot.settle()
        while (board.status == GameStatus.PLAYING) {
            for (cell in 0 until board.cellCount) known[cell] = proven[cell] || autopilot.isKnownMine(cell)
            val state = deduction.solve(known)
            var safe = -1
            var mine = -1
            for (cell in 0 until board.cellCount) {
                if (board.isFlagged(cell) || known[cell]) continue
                if (state[cell] == PublicDeduction.SAFE) {
                    safe = cell
                    break
                }
                if (mine < 0 && state[cell] == PublicDeduction.MINE) mine = cell
            }
            when {
                safe >= 0 -> board.reveal(safe)
                mine >= 0 -> {
                    board.toggleFlag(mine)
                    proven[mine] = true
                }
                else -> return moves
            }
            moves++
            autopilot.settle()
        }
        return moves
    }

    @Test
    fun playerMovesGoesOnWithTheDeepRuleWhereTwoNumbersStop() {
        val size = BoardSize.SMALL
        // A very hard board of the generator version 4 whose play one and two numbers cannot finish.
        val spec = FreeGameSpec(
            size, seed = 3L, rooms = 0, walls = false,
            generator = FreeGameSpec.GENERATOR_HARD_V4, hardness = BoardSize.HARD_LEVELS,
        )
        val stuck = FreeGame.build(spec, geometry(size)).board
        val withoutDeep = movesWithoutDeepRule(stuck)
        assertEquals("without the deep rule", GameStatus.PLAYING, stuck.status)
        assertTrue("$withoutDeep moves before the deep rule", withoutDeep > 0)
        val board = FreeGame.build(spec, geometry(size)).board
        val moves = EssenceGame.playerMoves(board)
        assertEquals("with the deep rule", GameStatus.WON, board.status)
        assertTrue("$moves moves, $withoutDeep without the deep rule", moves > withoutDeep)
    }

    @Test
    fun onAPlainBoardPlayerMovesCountsOnlyOneAndTwoNumbers() {
        for (size in listOf(BoardSize.SMALL, BoardSize.MEDIUM)) {
            for (seed in 0 until 3) {
                for (walls in listOf(true, false)) {
                    val label = "$size seed=$seed walls=$walls"
                    val game = FreeGame.draw(geometry(size), size, walls, seeds = Random(seed + 11L))
                    val plain = FreeGame.build(game.spec, geometry(size)).board
                    val withoutDeep = movesWithoutDeepRule(plain)
                    assertEquals("$label without the deep rule", GameStatus.WON, plain.status)
                    val board = FreeGame.build(game.spec, geometry(size)).board
                    assertEquals(label, withoutDeep, EssenceGame.playerMoves(board))
                    assertEquals("$label end", GameStatus.WON, board.status)
                }
            }
        }
    }

    @Test
    fun theTinySizeIsNotOffered() {
        assertFalse(EssenceGame.supports(BoardSize.TINY))
        for (size in BoardSize.values()) {
            if (size != BoardSize.TINY) assertTrue("$size", EssenceGame.supports(size))
            assertTrue("$size target", EssenceGame.targetMoves(size) >= 1)
        }
    }

    @Test
    fun essenceGamesCountInTheirOwnRow() {
        val plain = GameRecord(1L, GameMode.Free(BoardSize.LARGE, 7L, 0, false), won = true, timeMillis = 90_000L, livesLost = 0, hintsUsed = 0)
        val essence = GameRecord(
            2L, GameMode.Free(BoardSize.LARGE, 8L, 6, true, essence = true),
            won = true, timeMillis = 30_000L, livesLost = 1, hintsUsed = 0,
        )
        val stats = GameStats.EMPTY.add(plain).add(essence)
        assertEquals(StatsKey.EssenceSize(BoardSize.LARGE), essence.mode.key)
        assertEquals(1, stats.totals(BoardSize.LARGE).played)
        assertEquals(90_000L, stats.totals(BoardSize.LARGE).bestTimeMillis)
        assertEquals(1, stats.essenceTotals(BoardSize.LARGE).played)
        assertEquals(30_000L, stats.essenceTotals(BoardSize.LARGE).bestTimeMillis)
        assertNull(stats.essenceTotals(BoardSize.SMALL).bestTimeMillis)

        val text = stats.serialize()
        assertTrue(text, text.contains("T,E,LARGE,"))
        assertTrue(text, text.contains(",E,LARGE,8,6,1"))
        val restored = GameStats.parse(text)
        assertEquals(stats, restored)
        assertEquals(text, restored.serialize())
        assertTrue((restored.history.last().mode as GameMode.Free).essence)
        assertFalse((restored.history.first().mode as GameMode.Free).essence)
    }

    @Test
    fun essenceGamesWithoutTotalsGetTotalsFromTheHistory() {
        val text = "V,1;G,5,1,1234,0,0,E,HUGE,3,0,0;G,6,0,99,0,0,F,HUGE,4,0,0"
        val stats = GameStats.parse(text)
        assertEquals(1, stats.essenceTotals(BoardSize.HUGE).wins)
        assertEquals(1234L, stats.essenceTotals(BoardSize.HUGE).bestTimeMillis)
        assertEquals(0, stats.totals(BoardSize.HUGE).wins)
        assertEquals(1, stats.totals(BoardSize.HUGE).played)
    }

    @Test
    fun bestTimesOfFreeGamesLeaveEssenceAlone() {
        val essence = GameRecord(2L, GameMode.Free(BoardSize.MEDIUM, 8L, 0, false, essence = true), true, 50_000L, 0, 0)
        val stats = GameStats.EMPTY.add(essence).withBestTimesAtMost(mapOf(BoardSize.MEDIUM to 10_000L))
        assertEquals(50_000L, stats.essenceTotals(BoardSize.MEDIUM).bestTimeMillis)
    }
}
