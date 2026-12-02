package com.example.spheresweeper.logic

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Rows of boards with and without walls, best times of every timed win, and games left after the first
 * move counted as lost.
 */
class StatsRulesTest {

    private val trunkFirst = Campaign.levels(Branch.TRUNK)[0]

    private fun free(
        size: BoardSize,
        walls: Boolean,
        won: Boolean,
        time: Long?,
        lives: Int = 0,
        hints: Int = 0,
        essence: Boolean = false,
        hardness: Int = 0,
        at: Long = 1L,
    ): GameRecord {
        val generator = if (hardness > 0) FreeGameSpec.GENERATOR_HARD else FreeGameSpec.GENERATOR_REGION_REPAIRS
        val mode = GameMode.Free(size, 7L, if (walls) size.rooms else 0, walls, generator, essence, hardness)
        return GameRecord(at, mode, won, time, lives, hints)
    }

    private fun frozen(won: Boolean, time: Long, lives: Int = 0, hints: Int = 0) =
        GameRecord(1L, GameMode.Frozen(BoardSize.SMALL, 3L, true), won, time, lives, hints)

    private fun GameStats.addAll(games: List<GameRecord>): GameStats = games.fold(this) { s, g -> s.add(g) }

    // ---------------------------------------------------------------- rows of walls

    @Test
    fun aFreeGameCountsInTheRowOfEveryBoardAndInTheRowOfItsWalls() {
        val walled = free(BoardSize.SMALL, walls = true, won = true, time = 30_000L)
        val open = free(BoardSize.SMALL, walls = false, won = false, time = 9_000L)
        assertEquals(StatsKey.FreeSize(BoardSize.SMALL), walled.mode.key)
        assertEquals(
            listOf(StatsKey.FreeSize(BoardSize.SMALL), StatsKey.FreeSize(BoardSize.SMALL, 0, true)),
            walled.mode.keys,
        )
        val stats = GameStats.EMPTY.add(walled).add(open)
        assertEquals(StatsTotals.EMPTY.add(true, 30_000L).add(false, 9_000L), stats.totals(BoardSize.SMALL))
        assertEquals(StatsTotals.EMPTY.add(true, 30_000L), stats.totals(BoardSize.SMALL, walls = true))
        assertEquals(StatsTotals.EMPTY.add(false, 9_000L), stats.totals(BoardSize.SMALL, walls = false))
        assertEquals(0, stats.earlierGames(BoardSize.SMALL, essence = false))
        assertEquals("a free game counts once", 2L, stats.gamesPlayed)
        assertEquals(listOf<StatsKey>(StatsKey.FrozenSize(BoardSize.SMALL)), frozen(true, 1L).mode.keys)
    }

    @Test
    fun rowsOfWallsOfEveryKindSurviveTheTextForm() {
        val stats = GameStats.EMPTY.addAll(
            listOf(
                free(BoardSize.SMALL, walls = true, won = true, time = 30_000L),
                free(BoardSize.SMALL, walls = false, won = true, time = 20_000L, hints = 1),
                free(BoardSize.MEDIUM, walls = true, won = true, time = 80_000L, hardness = 2),
                free(BoardSize.LARGE, walls = false, won = false, time = 5_000L, essence = true),
                free(BoardSize.LARGE, walls = true, won = true, time = 70_000L, essence = true, hardness = 3),
            ),
        )
        val text = stats.serialize()
        assertTrue(text, text.contains(";T,FW,SMALL,0,1,1,1,30000,30000,1,1;"))
        assertTrue(text, text.contains(";T,FW,SMALL,0,0,1,1,20000,20000,1,1;"))
        assertTrue(text, text.contains(";T,FW,MEDIUM,2,1,1,1,80000,80000,1,1;"))
        assertTrue(text, text.contains(";T,EW,LARGE,0,0,1,0,-,0,0,0;"))
        assertTrue(text, text.contains(";T,EW,LARGE,3,1,1,1,70000,70000,1,1;"))
        val parsed = GameStats.parse(text)
        assertEquals(stats, parsed)
        assertEquals(text, parsed.serialize())
        assertEquals(StatsTotals.EMPTY.add(true, 80_000L), parsed.totals(BoardSize.MEDIUM, 2, walls = true))
        assertEquals(StatsTotals.EMPTY.add(true, 70_000L), parsed.freeTotals(BoardSize.LARGE, true, 3, walls = true))
        assertEquals(StatsTotals.EMPTY, parsed.freeTotals(BoardSize.LARGE, true, 3, walls = false))
        assertEquals(5L, parsed.gamesPlayed)
    }

    @Test
    fun brokenRowsOfWallsAreSkipped() {
        val broken = listOf(
            "T,FW,SMALL,0,2,1,1,1000,1000,1,1", // walls flag
            "T,FW,SMALL,x,1,1,1,1000,1000,1,1", // hardness not a number
            "T,FW,SMALL,${BoardSize.HARD_LEVELS + 1},1,1,1,1000,1000,1,1",
            "T,EW,TINY,2,1,1,1,1000,1000,1,1", // a size without hard boards
            "T,FW,NOPE,0,1,1,1,1000,1000,1,1",
            "T,FW,SMALL,0,1,1,1000,1000,1,1", // a value short
            "T,FW,SMALL,1,1,1,1000,1000,1,1", // the walls missing
            "T,FW,SMALL,0,1,1,2,1000,1000,1,1", // more wins than games
        )
        for (entry in broken) assertTrue(entry, GameStats.parse("V,1;$entry").isEmpty)
        val good = GameStats.parse("V,1;T,FW,SMALL,0,1,1,1,1000,1000,1,1")
        assertEquals(StatsTotals(1, 1, 1000L, 1000L, 1, 1), good.totals(BoardSize.SMALL, walls = true))
    }

    /**
     * A real text of version 0.8.0: no rows of walls. SMALL, the "Esencja" LARGE and the hard MEDIUM
     * still have every game in the history; the plain MEDIUM row counts 40 games, two of them there.
     */
    private val text080 = listOf(
        "V,1",
        "T,F,SMALL,4,3,40000,150000,1,2",
        "T,F,MEDIUM,40,30,300000,12000000,5,9",
        "T,C,TRUNK,1,1,20000,20000,1,1",
        "T,Z,SMALL,1,1,8000,8000,1,1",
        "T,E,LARGE,1,1,-,0,1,1,1",
        "T,FH,MEDIUM,1,2,1,90000,90000,1,1",
        "G,1,1,50000,0,0,F,SMALL,11,3,1,2",
        "G,2,1,40000,0,1,F,SMALL,12,0,0,2",
        "G,3,0,9000,1,0,F,SMALL,13,3,1,2",
        "G,4,1,60000,1,0,F,SMALL,14,0,0,2",
        "G,5,1,400000,0,0,F,MEDIUM,21,4,1,2",
        "G,6,0,1000,0,0,F,MEDIUM,22,0,0,2",
        "G,7,1,-,0,0,E,LARGE,31,0,0,2",
        "G,8,0,5000,2,0,F,MEDIUM,40,4,1,3,1",
        "G,9,1,90000,0,0,F,MEDIUM,41,4,1,3,1",
        "G,10,1,20000,1,2,L,${trunkFirst.id}",
        "G,11,1,8000,1,0,Z,SMALL,5,1",
    ).joinToString(";")

    @Test
    fun statisticsOf080GetRowsOfWallsWithoutLosingAGame() {
        val stats = GameStats.parse(text080)
        assertEquals(
            "nothing but the marker of the time rule is written before the next game",
            text080.replaceFirst("V,1;", "V,1;R,1;"),
            stats.serialize(),
        )
        // The rows of every board stay as they were.
        assertEquals(StatsTotals(4, 3, 40_000L, 150_000L, 1, 2), stats.totals(BoardSize.SMALL))
        assertEquals(StatsTotals(40, 30, 300_000L, 12_000_000L, 5, 9), stats.totals(BoardSize.MEDIUM))
        assertEquals(StatsTotals(2, 1, 90_000L, 90_000L, 1, 1), stats.totals(BoardSize.MEDIUM, 1))
        assertEquals(StatsTotals(1, 1, null, 0L, 1, 1, untimedWins = 1), stats.essenceTotals(BoardSize.LARGE))
        assertEquals(StatsTotals(1, 1, 8_000L, 8_000L, 1, 1), stats.frozenTotals(BoardSize.SMALL))
        assertEquals(49L, stats.gamesPlayed)

        // SMALL: every game is in the history, so both rows of walls are counted from it; the wins with
        // a hint or a lost life count for the times like any other win.
        assertEquals(StatsTotals(2, 1, 50_000L, 50_000L, 0, 1), stats.totals(BoardSize.SMALL, walls = true))
        assertEquals(StatsTotals(2, 2, 40_000L, 100_000L, 2, 2), stats.totals(BoardSize.SMALL, walls = false))
        assertEquals(0, stats.earlierGames(BoardSize.SMALL, essence = false))
        assertEquals(
            StatsTotals(1, 1, null, 0L, 1, 1, untimedWins = 1),
            stats.essenceTotals(BoardSize.LARGE, walls = false),
        )
        assertEquals(0, stats.earlierGames(BoardSize.LARGE, essence = true))
        assertEquals(StatsTotals(2, 1, 90_000L, 90_000L, 1, 1), stats.totals(BoardSize.MEDIUM, 1, walls = true))
        // MEDIUM: 38 games are no longer in the history; none is attributed, all stay in the row of
        // every board.
        assertEquals(StatsTotals.EMPTY, stats.totals(BoardSize.MEDIUM, walls = true))
        assertEquals(StatsTotals.EMPTY, stats.totals(BoardSize.MEDIUM, walls = false))
        assertEquals(40, stats.earlierGames(BoardSize.MEDIUM, essence = false))

        // The next game stores the rows counted from the history and starts the rows of MEDIUM.
        val after = stats.add(free(BoardSize.MEDIUM, walls = true, won = true, time = 350_000L, at = 12L))
        assertEquals(StatsTotals(41, 31, 300_000L, 12_350_000L, 6, 9), after.totals(BoardSize.MEDIUM))
        assertEquals(StatsTotals.EMPTY.add(true, 350_000L), after.totals(BoardSize.MEDIUM, walls = true))
        assertEquals(40, after.earlierGames(BoardSize.MEDIUM, essence = false))
        assertEquals(stats.totals(BoardSize.SMALL, walls = false), after.totals(BoardSize.SMALL, walls = false))
        val written = after.serialize()
        assertTrue(written, written.contains(";T,FW,SMALL,0,1,2,1,50000,50000,0,1;"))
        assertTrue(written, written.contains(";T,FW,SMALL,0,0,2,2,40000,100000,2,2;"))
        assertTrue(written, written.contains(";T,FW,MEDIUM,0,1,1,1,350000,350000,1,1;"))
        assertTrue(written, written.contains(";T,FW,MEDIUM,1,1,2,1,90000,90000,1,1;"))
        assertTrue(written, written.contains(";T,EW,LARGE,0,0,1,1,-,0,1,1,1;"))
        assertEquals(after, GameStats.parse(written))
        assertEquals(50L, after.gamesPlayed)

        // A version from before the rows of walls drops them: their entries have more fields than any
        // totals entry it reads (6 or 7 values after a two-field key). The rest reads as before.
        val wallsEntries = written.split(";").filter { it.startsWith("T,FW,") || it.startsWith("T,EW,") }
        assertEquals(5, wallsEntries.size)
        for (entry in wallsEntries) assertTrue(entry, entry.split(",").size !in 9..10)
        val olderView = GameStats.parse(written.split(";").filter { it !in wallsEntries }.joinToString(";"))
        for (size in BoardSize.values()) {
            for (hardness in 0..BoardSize.HARD_LEVELS) {
                if (hardness > 0 && !size.supportsHard) continue
                assertEquals(after.totals(size, hardness), olderView.totals(size, hardness))
                assertEquals(after.essenceTotals(size, hardness), olderView.essenceTotals(size, hardness))
            }
        }
    }

    @Test
    fun rowsCountedFromTheHistoryAreKeptWhenTheHistoryDropsTheirGames() {
        val stats = GameStats.parse(text080)
        var later = stats
        repeat(GameStats.MAX_HISTORY) {
            later = later.add(GameRecord(100L + it, GameMode.Level(trunkFirst.id), true, 1_000L, 0, 0))
        }
        assertTrue(later.history.none { it.mode is GameMode.Free })
        assertEquals(stats.totals(BoardSize.SMALL, walls = true), later.totals(BoardSize.SMALL, walls = true))
        assertEquals(stats.totals(BoardSize.SMALL, walls = false), later.totals(BoardSize.SMALL, walls = false))
        assertEquals(later, GameStats.parse(later.serialize()))
    }

    @Test
    fun rowsOfWallsAnOlderVersionDroppedAreCountedAgainFromACompleteHistory() {
        val stats = GameStats.EMPTY.addAll(
            listOf(
                free(BoardSize.SMALL, walls = true, won = true, time = 30_000L, at = 1L),
                free(BoardSize.SMALL, walls = false, won = true, time = 20_000L, lives = 1, at = 2L),
                free(BoardSize.SMALL, walls = false, won = false, time = 5_000L, at = 3L),
            ),
        )
        val withoutWalls = stats.serialize().split(";").filter { !it.startsWith("T,FW,") }.joinToString(";")
        val parsed = GameStats.parse(withoutWalls)
        assertEquals(stats.totals(BoardSize.SMALL, walls = true), parsed.totals(BoardSize.SMALL, walls = true))
        assertEquals(stats.totals(BoardSize.SMALL, walls = false), parsed.totals(BoardSize.SMALL, walls = false))
        assertEquals(StatsTotals(1, 1, 30_000L, 30_000L, 1, 1), parsed.totals(BoardSize.SMALL, walls = true))
    }

    // ---------------------------------------------------------------- best times

    @Test
    fun everyTimedWinSetsTheTimesOfTheRowsOfWalls() {
        val stats = GameStats.EMPTY.addAll(
            listOf(
                free(BoardSize.SMALL, walls = true, won = true, time = 30_000L),
                free(BoardSize.SMALL, walls = true, won = true, time = 20_000L, hints = 1),
                free(BoardSize.SMALL, walls = true, won = true, time = 10_000L, lives = 2),
            ),
        )
        val walls = stats.totals(BoardSize.SMALL, walls = true)
        assertEquals(3, walls.played)
        assertEquals("every win counts as won", 3, walls.wins)
        assertEquals(3, walls.currentStreak)
        assertEquals(3, walls.bestStreak)
        assertEquals(0, walls.untimedWins)
        assertEquals(3, walls.timedWins)
        assertEquals(10_000L, walls.bestTimeMillis)
        assertEquals(20_000L, walls.averageWinMillis)
        assertTrue(walls.isConsistent)
        assertEquals(10_000L, stats.totals(BoardSize.SMALL).bestTimeMillis)
    }

    @Test
    fun theRuleHoldsForHardAndEssenceRowsOfWalls() {
        val stats = GameStats.EMPTY.addAll(
            listOf(
                free(BoardSize.LARGE, walls = false, won = true, time = 40_000L, hints = 2, hardness = 3),
                free(BoardSize.LARGE, walls = false, won = true, time = 50_000L, lives = 1, essence = true),
                free(BoardSize.LARGE, walls = false, won = true, time = 60_000L, essence = true),
            ),
        )
        assertEquals(40_000L, stats.totals(BoardSize.LARGE, 3, walls = false).bestTimeMillis)
        assertEquals(1, stats.totals(BoardSize.LARGE, 3, walls = false).wins)
        assertEquals(50_000L, stats.essenceTotals(BoardSize.LARGE, walls = false).bestTimeMillis)
        assertEquals(55_000L, stats.essenceTotals(BoardSize.LARGE, walls = false).averageWinMillis)
        assertEquals(2, stats.essenceTotals(BoardSize.LARGE, walls = false).wins)
    }

    @Test
    fun aFrozenWinWithALostLifeOrAHintSetsTheBestTime() {
        val assisted = GameStats.EMPTY
            .add(frozen(won = true, time = 5_000L, lives = 1))
            .add(frozen(won = true, time = 4_000L, hints = 1))
        val t = assisted.frozenTotals(BoardSize.SMALL)
        assertEquals(2, t.wins)
        assertEquals(2, t.currentStreak)
        assertEquals(4_000L, t.bestTimeMillis)
        assertEquals(4_500L, t.averageWinMillis)
        val clean = assisted.add(frozen(won = true, time = 9_000L)).frozenTotals(BoardSize.SMALL)
        assertEquals(4_000L, clean.bestTimeMillis)
        assertEquals(6_000L, clean.averageWinMillis)
        assertEquals(3, clean.wins)
        // The history keeps the real times, and totals counted from it follow the same rule.
        val historyOnly = assisted.serialize().split(";").filter { !it.startsWith("T,") }.joinToString(";")
        assertEquals(t, GameStats.parse(historyOnly).frozenTotals(BoardSize.SMALL))
    }

    @Test
    fun aCampaignWinWithALostLifeOrAHintSetsTheBestTimeOfItsBranch() {
        val level = GameMode.Level(trunkFirst.id)
        val assisted = GameStats.EMPTY
            .add(GameRecord(1L, level, true, 7_000L, 2, 1))
            .add(GameRecord(2L, level, true, 6_000L, 0, 1))
            .add(GameRecord(3L, level, true, 5_000L, 1, 0))
        val t = assisted.totals(Branch.TRUNK)
        assertEquals(3, t.played)
        assertEquals("every win counts as won", 3, t.wins)
        assertEquals(3, t.currentStreak)
        assertEquals(0, t.untimedWins)
        assertEquals(3, t.timedWins)
        assertEquals(5_000L, t.bestTimeMillis)
        assertEquals(6_000L, t.averageWinMillis)
        assertTrue(t.isConsistent)
        val clean = assisted.add(GameRecord(4L, level, true, 9_000L, 0, 0)).totals(Branch.TRUNK)
        assertEquals(5_000L, clean.bestTimeMillis)
        assertEquals(6_750L, clean.averageWinMillis)
        assertEquals(4, clean.wins)
        assertEquals(4, clean.timedWins)
        assertTrue(clean.isConsistent)
        // The totals survive the text form, and totals counted from the history follow the same rule.
        assertEquals(t, GameStats.parse(assisted.serialize()).totals(Branch.TRUNK))
        val historyOnly = assisted.serialize().split(";").filter { !it.startsWith("T,") }.joinToString(";")
        assertEquals(t, GameStats.parse(historyOnly).totals(Branch.TRUNK))
    }

    @Test
    fun unassistedMeansNoHintAndNoLostLife() {
        assertTrue(free(BoardSize.SMALL, true, true, 1L).unassisted)
        assertFalse(free(BoardSize.SMALL, true, true, 1L, hints = 1).unassisted)
        assertFalse(free(BoardSize.SMALL, true, true, 1L, lives = 1).unassisted)
    }

    // ---------------------------------------------------------------- games left mid-play

    @Test
    fun leavingCountsAsALossOnlyAfterTheFirstMoveOfAGameInPlay() {
        assertTrue(AbandonedGame.countsAsLoss(inPlay = true, playerMoved = true, recorded = false))
        assertFalse("before the first move", AbandonedGame.countsAsLoss(inPlay = true, playerMoved = false, recorded = false))
        assertFalse("a finished game", AbandonedGame.countsAsLoss(inPlay = false, playerMoved = true, recorded = false))
        assertFalse("counted once", AbandonedGame.countsAsLoss(inPlay = true, playerMoved = true, recorded = true))
    }

    @Test
    fun aGameLeftMidPlayBreaksTheStreakOfItsRows() {
        val mode = free(BoardSize.SMALL, walls = true, won = true, time = 1L).mode
        var stats = GameStats.EMPTY
        repeat(3) { stats = stats.add(free(BoardSize.SMALL, walls = true, won = true, time = 30_000L + it)) }
        val left = AbandonedGame.record(mode, finishedAt = 9L, timeMillis = 2_000L, livesLost = 1, hintsUsed = 0)
        assertFalse(left.won)
        stats = stats.add(left)
        for (t in listOf(stats.totals(BoardSize.SMALL), stats.totals(BoardSize.SMALL, walls = true))) {
            assertEquals(4, t.played)
            assertEquals(3, t.wins)
            assertEquals(0, t.currentStreak)
            assertEquals(3, t.bestStreak)
            assertEquals(30_000L, t.bestTimeMillis)
        }
        assertEquals(left, GameStats.parse(stats.serialize()).history.last())
    }
}
