package com.example.spheresweeper.logic

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Rows that version 0.8.1 timed by other rules (wins with a hint or a lost life untimed in the rows of
 * walls, of the campaign branches and of the frozen puzzles) are counted again from a complete history
 * when the text has no `R,1` entry.
 */
class StatsMigrationTest {

    private val trunkFirst = Campaign.levels(Branch.TRUNK)[0]

    /**
     * Statistics as 0.8.1 wrote them: every game of every row is still in the history. G,2 (a lost life),
     * G,3 (a hint), G,4 (a lost life) and G,6 (hints) are wins with help, which 0.8.1 counted as untimed
     * in the rows of walls, of the branch and of the frozen size, but timed in the row of every board.
     */
    private val games081 = listOf(
        "G,1,1,30000,0,0,F,SMALL,11,3,1,2",
        "G,2,1,20000,1,0,F,SMALL,12,3,1,2",
        "G,3,1,25000,0,1,F,SMALL,13,0,0,2",
        "G,4,1,7000,1,0,L,${trunkFirst.id}",
        "G,5,1,9000,0,0,L,${trunkFirst.id}",
        "G,6,1,5000,0,2,Z,SMALL,5,1",
    )

    private val totals081 = listOf(
        "T,F,SMALL,3,3,20000,75000,3,3",
        "T,C,TRUNK,2,2,9000,9000,2,2,1",
        "T,Z,SMALL,1,1,-,0,1,1,1",
        "T,FW,SMALL,0,1,2,2,30000,30000,2,2,1",
        "T,FW,SMALL,0,0,1,1,-,0,1,1,1",
    )

    private val text081 = (listOf("V,1") + totals081 + games081).joinToString(";")

    @Test
    fun rowsOf081WithACompleteHistoryAreCountedAgainWithEveryTimedWin() {
        val stats = GameStats.parse(text081)
        assertEquals(StatsTotals(2, 2, 20_000L, 50_000L, 2, 2), stats.totals(BoardSize.SMALL, walls = true))
        assertEquals(StatsTotals(1, 1, 25_000L, 25_000L, 1, 1), stats.totals(BoardSize.SMALL, walls = false))
        assertEquals(StatsTotals(2, 2, 7_000L, 16_000L, 2, 2), stats.totals(Branch.TRUNK))
        assertEquals(StatsTotals(1, 1, 5_000L, 5_000L, 1, 1), stats.frozenTotals(BoardSize.SMALL))
        // The row of every board always timed every win and stays as stored.
        assertEquals(StatsTotals(3, 3, 20_000L, 75_000L, 3, 3), stats.totals(BoardSize.SMALL))
        assertEquals(6, stats.history.size)
        assertEquals(6L, stats.gamesPlayed)
    }

    @Test
    fun theRecountedRowsSurviveTheTextFormAndAreNotCountedTwice() {
        val stats = GameStats.parse(text081)
        val text = stats.serialize()
        assertTrue(text, text.startsWith("V,1;R,1;"))
        assertTrue(text, text.contains(";T,C,TRUNK,2,2,7000,16000,2,2;"))
        assertTrue(text, text.contains(";T,Z,SMALL,1,1,5000,5000,1,1;"))
        assertTrue(text, text.contains(";T,FW,SMALL,0,1,2,2,20000,50000,2,2;"))
        val again = GameStats.parse(text)
        assertEquals(stats, again)
        assertEquals(text, again.serialize())
        assertEquals(again, GameStats.parse(again.serialize()))
    }

    @Test
    fun rowsWithGamesBeyondTheHistoryStayAsStored() {
        // The branch and the row of walls count more games than the history holds; the frozen row is
        // complete and is counted again.
        val text = listOf(
            "V,1",
            "T,F,SMALL,5,5,20000,95000,5,5",
            "T,C,TRUNK,4,4,9000,9000,4,4,3",
            "T,Z,SMALL,1,1,-,0,1,1,1",
            "T,FW,SMALL,0,1,4,4,30000,50000,4,4,2",
            "T,FW,SMALL,0,0,1,1,-,0,1,1,1",
        ).plus(games081).joinToString(";")
        val stats = GameStats.parse(text)
        assertEquals(StatsTotals(4, 4, 9_000L, 9_000L, 4, 4, untimedWins = 3), stats.totals(Branch.TRUNK))
        assertEquals(
            StatsTotals(4, 4, 30_000L, 50_000L, 4, 4, untimedWins = 2),
            stats.totals(BoardSize.SMALL, walls = true),
        )
        assertEquals(StatsTotals(1, 1, 25_000L, 25_000L, 1, 1), stats.totals(BoardSize.SMALL, walls = false))
        assertEquals(StatsTotals(1, 1, 5_000L, 5_000L, 1, 1), stats.frozenTotals(BoardSize.SMALL))
        assertEquals(stats, GameStats.parse(stats.serialize()))
    }

    @Test
    fun textWithTheMarkerIsNotCountedAgain() {
        val stats = GameStats.parse(text081.replaceFirst("V,1;", "V,1;R,1;"))
        assertEquals(StatsTotals(2, 2, 9_000L, 9_000L, 2, 2, untimedWins = 1), stats.totals(Branch.TRUNK))
        assertEquals(StatsTotals(1, 1, null, 0L, 1, 1, untimedWins = 1), stats.frozenTotals(BoardSize.SMALL))
        assertEquals(
            StatsTotals(2, 2, 30_000L, 30_000L, 2, 2, untimedWins = 1),
            stats.totals(BoardSize.SMALL, walls = true),
        )
        // The marker may stand anywhere after the version.
        assertEquals(stats, GameStats.parse("$text081;R,1"))
    }

    @Test
    fun anotherMarkerValueCountsAsNoMarker() {
        val stats = GameStats.parse(text081.replaceFirst("V,1;", "V,1;R,2;"))
        assertFalse(stats.isEmpty)
        assertEquals(GameStats.parse(text081), stats)
    }

    @Test
    fun rowsCountedFromTheHistoryFollowTheRuleOfEveryTimedWin() {
        // No stored totals at all: every row comes from the history.
        val stats = GameStats.parse((listOf("V,1") + games081).joinToString(";"))
        assertEquals(StatsTotals(2, 2, 7_000L, 16_000L, 2, 2), stats.totals(Branch.TRUNK))
        assertEquals(StatsTotals(1, 1, 5_000L, 5_000L, 1, 1), stats.frozenTotals(BoardSize.SMALL))
        assertEquals(StatsTotals(2, 2, 20_000L, 50_000L, 2, 2), stats.totals(BoardSize.SMALL, walls = true))
        assertEquals(StatsTotals(1, 1, 25_000L, 25_000L, 1, 1), stats.totals(BoardSize.SMALL, walls = false))
        val withMarker = GameStats.parse((listOf("V,1", "R,1") + games081).joinToString(";"))
        assertEquals(stats, withMarker)
    }

    @Test
    fun theTextAnOlderVersionWritesAgainIsCountedAgain() {
        // A version before the marker reads the newer text, skips the R and H entries and writes the
        // rest again; the next read counts the complete rows again and the help from the history.
        val newer = GameStats.parse(text081).add(GameRecord(7L, GameMode.Level(trunkFirst.id), true, 6_000L, 0, 1))
        val olderWritten = newer.serialize().split(";").filter { !it.startsWith("R,") && !it.startsWith("H,") }
            .joinToString(";")
        val read = GameStats.parse(olderWritten)
        assertEquals(newer.totals(Branch.TRUNK), read.totals(Branch.TRUNK))
        assertEquals(newer.frozenTotals(BoardSize.SMALL), read.frozenTotals(BoardSize.SMALL))
        assertEquals(newer.totals(BoardSize.SMALL, walls = true), read.totals(BoardSize.SMALL, walls = true))
        assertEquals(newer.help(Branch.TRUNK), read.help(Branch.TRUNK))
        assertEquals(newer.freeHelp(BoardSize.SMALL, essence = false), read.freeHelp(BoardSize.SMALL, essence = false))
    }

    @Test
    fun emptyStatisticsWriteTheMarkerAndReadBackAsEmpty() {
        assertEquals("V,1;R,1", GameStats.EMPTY.serialize())
        assertTrue(GameStats.parse("V,1;R,1") === GameStats.EMPTY)
    }
}
