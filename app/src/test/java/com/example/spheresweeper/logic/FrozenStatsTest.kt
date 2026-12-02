package com.example.spheresweeper.logic

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** Frozen puzzles count under their own statistics key and never mix with free games of the same size. */
class FrozenStatsTest {

    private fun frozen(size: BoardSize, won: Boolean, time: Long, at: Long = 1_000L, livesLost: Int = 0) =
        GameRecord(at, GameMode.Frozen(size, seed = -42L, walls = true), won, time, livesLost = livesLost, hintsUsed = 0)

    private fun free(size: BoardSize, won: Boolean, time: Long, at: Long = 2_000L) =
        GameRecord(at, GameMode.Free(size, seed = 7L, rooms = 0, walls = false), won, time, livesLost = 0, hintsUsed = 0)

    @Test
    fun frozenGamesHaveTheirOwnTotals() {
        val stats = GameStats.EMPTY
            .add(frozen(BoardSize.SMALL, won = true, time = 5_000L))
            .add(free(BoardSize.SMALL, won = true, time = 9_000L))
            .add(frozen(BoardSize.SMALL, won = false, time = 1_000L))
        assertEquals(StatsKey.FrozenSize(BoardSize.SMALL), GameMode.Frozen(BoardSize.SMALL, 1L, false).key)
        assertEquals(2, stats.frozenTotals(BoardSize.SMALL).played)
        assertEquals(1, stats.frozenTotals(BoardSize.SMALL).wins)
        assertEquals(5_000L, stats.frozenTotals(BoardSize.SMALL).bestTimeMillis)
        assertEquals(1, stats.totals(BoardSize.SMALL).played)
        assertEquals(9_000L, stats.totals(BoardSize.SMALL).bestTimeMillis)
        assertEquals(0, stats.frozenTotals(BoardSize.LARGE).played)
    }

    @Test
    fun frozenWinWithALostLifeCountsAsWonAndSetsTheBestTime() {
        val stats = GameStats.EMPTY.add(frozen(BoardSize.SMALL, won = true, time = 3_000L, livesLost = 1))
        val totals = stats.frozenTotals(BoardSize.SMALL)
        assertEquals(1, totals.played)
        assertEquals(1, totals.wins)
        assertEquals(3_000L, totals.bestTimeMillis)
        assertEquals(HelpTotals(games = 1, assistedWins = 1, hintsUsed = 0, livesLost = 1), stats.frozenHelp(BoardSize.SMALL))
    }

    @Test
    fun serializeAndParseRoundTrip() {
        val stats = GameStats.EMPTY
            .add(frozen(BoardSize.GARGANTUAN, won = true, time = 600_000L))
            .add(free(BoardSize.TINY, won = false, time = 3_000L))
        val text = stats.serialize()
        assertTrue(text, text.contains("T,Z,GARGANTUAN,"))
        assertTrue(text, text.contains(",Z,GARGANTUAN,-42,1"))
        val restored = GameStats.parse(text)
        assertEquals(stats, restored)
        assertEquals(text, restored.serialize())
        assertEquals(GameMode.Frozen(BoardSize.GARGANTUAN, -42L, true), restored.history.first().mode)
    }

    @Test
    fun bestTimesOfFreeGamesDoNotLowerFrozenTotals() {
        val stats = GameStats.EMPTY.add(frozen(BoardSize.MEDIUM, won = true, time = 50_000L))
        val lowered = stats.withBestTimesAtMost(mapOf(BoardSize.MEDIUM to 1_000L))
        assertEquals(50_000L, lowered.frozenTotals(BoardSize.MEDIUM).bestTimeMillis)
        assertNull(lowered.totals(BoardSize.MEDIUM).bestTimeMillis)
    }

    @Test
    fun malformedFrozenEntriesAreSkipped() {
        val good = GameStats.EMPTY.add(frozen(BoardSize.SMALL, won = true, time = 4_000L)).serialize()
        val head = good.substringBefore(";G,")
        assertEquals(1, GameStats.parse("$head;G,1,1,10,0,0,Z,SMALL,5").frozenTotals(BoardSize.SMALL).played)
        assertEquals(0, GameStats.parse("V,1;G,1,1,10,0,0,Z,NOPE,5,1").history.size)
        assertEquals(0, GameStats.parse("V,1;G,1,1,10,0,0,Z,SMALL,x,1").history.size)
        assertEquals(1, GameStats.parse("V,1;G,1,1,10,0,0,Z,SMALL,5,0").history.size)
    }
}
