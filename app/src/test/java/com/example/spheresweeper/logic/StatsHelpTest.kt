package com.example.spheresweeper.logic

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test

/** Help totals per statistics row ([HelpTotals]) and the last games of the history. */
class StatsHelpTest {

    private val trunkFirst = Campaign.levels(Branch.TRUNK)[0]

    private fun free(
        size: BoardSize,
        walls: Boolean,
        won: Boolean,
        time: Long? = 10_000L,
        lives: Int = 0,
        hints: Int = 0,
        essence: Boolean = false,
        at: Long = 1L,
    ): GameRecord {
        val mode = GameMode.Free(size, 7L, if (walls) size.rooms else 0, walls, FreeGameSpec.GENERATOR_REGION_REPAIRS, essence)
        return GameRecord(at, mode, won, time, lives, hints)
    }

    private fun level(won: Boolean, lives: Int = 0, hints: Int = 0, at: Long = 1L) =
        GameRecord(at, GameMode.Level(trunkFirst.id), won, 5_000L, lives, hints)

    private fun frozen(won: Boolean, lives: Int = 0, hints: Int = 0, hard: Boolean = false) =
        GameRecord(
            1L,
            GameMode.Frozen(BoardSize.SMALL, 3L, true, if (hard) FrozenSpec.GENERATION_TIERS else FrozenSpec.GENERATION_ORIGINAL, hard),
            won, 4_000L, lives, hints,
        )

    private fun GameStats.addAll(games: List<GameRecord>): GameStats = games.fold(this) { s, g -> s.add(g) }

    // ---------------------------------------------------------------- counting

    @Test
    fun everyGameCountsInTheHelpOfEachOfItsRows() {
        val stats = GameStats.EMPTY.addAll(
            listOf(
                free(BoardSize.SMALL, walls = true, won = true),
                free(BoardSize.SMALL, walls = true, won = true, hints = 2),
                free(BoardSize.SMALL, walls = false, won = true, lives = 1, hints = 1),
                // A lost game with help is no assisted win, but its hints and lives count.
                free(BoardSize.SMALL, walls = false, won = false, lives = 3, hints = 1),
                free(BoardSize.SMALL, walls = false, won = true, time = null, essence = true, hints = 1),
                level(won = true, lives = 1),
                level(won = false, hints = 4),
                frozen(won = true, hints = 1),
                frozen(won = true, hard = true),
            ),
        )
        assertEquals(HelpTotals(4, 2, 4, 4), stats.freeHelp(BoardSize.SMALL, essence = false))
        assertEquals(HelpTotals(2, 1, 2, 0), stats.freeHelp(BoardSize.SMALL, essence = false, walls = true))
        assertEquals(HelpTotals(2, 1, 2, 4), stats.freeHelp(BoardSize.SMALL, essence = false, walls = false))
        assertEquals(HelpTotals(1, 1, 1, 0), stats.freeHelp(BoardSize.SMALL, essence = true))
        assertEquals(HelpTotals(1, 1, 1, 0), stats.freeHelp(BoardSize.SMALL, essence = true, walls = false))
        assertEquals(HelpTotals(2, 1, 4, 1), stats.help(Branch.TRUNK))
        assertEquals(HelpTotals(1, 1, 1, 0), stats.frozenHelp(BoardSize.SMALL))
        assertEquals(HelpTotals(1, 0, 0, 0), stats.frozenHelp(BoardSize.SMALL, hard = true))
        assertEquals(stats.help(StatsKey.CampaignBranch(Branch.TRUNK)), stats.help(Branch.TRUNK))
        assertEquals(HelpTotals.EMPTY, stats.freeHelp(BoardSize.MEDIUM, essence = false))
        assertEquals(HelpTotals.EMPTY, stats.help(Branch.WALLS))
        assertEquals(HelpTotals.EMPTY, GameStats.EMPTY.frozenHelp(BoardSize.SMALL))
    }

    @Test
    fun helpSaturatesAtIntMax() {
        val max = Int.MAX_VALUE
        val full = HelpTotals(max, max - 1, max - 2, 5)
        val after = full.add(free(BoardSize.SMALL, walls = true, won = true, lives = 2, hints = 9))
        assertEquals(HelpTotals(max, max, max, 7), after)
        assertEquals(after, after.add(free(BoardSize.SMALL, walls = true, won = true, hints = 1)))
    }

    // ---------------------------------------------------------------- text form

    @Test
    fun helpSurvivesTheTextForm() {
        val stats = GameStats.EMPTY.addAll(
            listOf(
                free(BoardSize.SMALL, walls = true, won = true, hints = 2),
                free(BoardSize.SMALL, walls = false, won = false, lives = 1),
                level(won = true, lives = 1, hints = 1),
                frozen(won = true, hard = true),
            ),
        )
        val text = stats.serialize()
        assertTrue(text, text.contains(";H,F,SMALL,2,1,2,1;"))
        assertTrue(text, text.contains(";H,FW,SMALL,0,1,1,1,2,0;"))
        assertTrue(text, text.contains(";H,FW,SMALL,0,0,1,0,0,1;"))
        assertTrue(text, text.contains(";H,C,TRUNK,1,1,1,1;"))
        assertTrue(text, text.contains(";H,ZH,SMALL,1,0,0,0;"))
        val parsed = GameStats.parse(text)
        assertEquals(stats, parsed)
        assertEquals(text, parsed.serialize())
        assertEquals(stats.help(Branch.TRUNK), parsed.help(Branch.TRUNK))
        assertEquals(stats.freeHelp(BoardSize.SMALL, false, walls = false), parsed.freeHelp(BoardSize.SMALL, false, walls = false))
    }

    @Test
    fun helpTakesPartInEquality() {
        val stats = GameStats.EMPTY.add(free(BoardSize.SMALL, walls = true, won = true, hints = 2))
        val text = stats.serialize()
        val otherHelp = GameStats.parse(text.replace(";H,F,SMALL,1,1,2,0;", ";H,F,SMALL,1,1,3,0;"))
        assertEquals(stats.totals(BoardSize.SMALL), otherHelp.totals(BoardSize.SMALL))
        assertEquals(stats.history, otherHelp.history)
        assertNotEquals(stats, otherHelp)
        assertEquals(HelpTotals(1, 1, 3, 0), otherHelp.freeHelp(BoardSize.SMALL, essence = false))
    }

    @Test
    fun missingHelpIsCountedFromTheGamesStillInTheHistory() {
        // 40 games played, two of them still in the history; no help stored.
        val text = "V,1;R,1;T,F,SMALL,40,30,900,60000,5,9;" +
            "G,1,0,1000,2,1,F,SMALL,5,${BoardSize.SMALL.rooms},1;G,2,1,2000,0,1,F,SMALL,6,0,0"
        val stats = GameStats.parse(text)
        val help = stats.freeHelp(BoardSize.SMALL, essence = false)
        assertEquals(HelpTotals(2, 1, 2, 2), help)
        assertTrue(help.games < stats.totals(BoardSize.SMALL).played)
        // The rows of walls have no totals (their games are not all in the history), so no help.
        assertEquals(HelpTotals.EMPTY, stats.freeHelp(BoardSize.SMALL, essence = false, walls = true))
        assertEquals("help counted from the history is not written", text, stats.serialize())
        assertEquals(stats, GameStats.parse(stats.serialize()))

        // The next game stores it and adds to it.
        val after = stats.add(free(BoardSize.SMALL, walls = false, won = true, lives = 1))
        assertEquals(HelpTotals(3, 2, 2, 3), after.freeHelp(BoardSize.SMALL, essence = false))
        assertEquals(HelpTotals(1, 1, 0, 1), after.freeHelp(BoardSize.SMALL, essence = false, walls = false))
        assertTrue(after.serialize(), after.serialize().contains(";H,F,SMALL,3,2,2,3;"))
        assertEquals(after, GameStats.parse(after.serialize()))
    }

    @Test
    fun missingHelpOfRowsOfWallsCountedFromTheHistoryIsCountedToo() {
        // Statistics of 0.8.0: no rows of walls and no help, every SMALL game in the history.
        val text = "V,1;T,F,SMALL,2,2,1000,3000,2,2;" +
            "G,1,1,1000,0,2,F,SMALL,5,${BoardSize.SMALL.rooms},1;G,2,1,2000,1,0,F,SMALL,6,0,0"
        val stats = GameStats.parse(text)
        assertEquals(StatsTotals(1, 1, 1_000L, 1_000L, 1, 1), stats.totals(BoardSize.SMALL, walls = true))
        assertEquals(HelpTotals(1, 1, 2, 0), stats.freeHelp(BoardSize.SMALL, essence = false, walls = true))
        assertEquals(HelpTotals(1, 1, 0, 1), stats.freeHelp(BoardSize.SMALL, essence = false, walls = false))
        assertEquals(HelpTotals(2, 2, 2, 1), stats.freeHelp(BoardSize.SMALL, essence = false))
    }

    @Test
    fun helpFromTheHistoryNeverCoversMoreGamesThanTheTotals() {
        // The totals count one game, the history holds two: only the last one counts.
        val text = "V,1;R,1;T,C,TRUNK,1,1,5000,5000,1,1;G,1,1,5000,3,3,L,${trunkFirst.id};G,2,1,5000,0,1,L,${trunkFirst.id}"
        val stats = GameStats.parse(text)
        assertEquals(HelpTotals(1, 1, 1, 0), stats.help(Branch.TRUNK))
        val after = stats.add(level(won = false, at = 3L))
        assertEquals(HelpTotals(2, 1, 1, 0), after.help(Branch.TRUNK))
        assertEquals(2, after.totals(Branch.TRUNK).played)
        assertEquals(after, GameStats.parse(after.serialize()))
    }

    @Test
    fun brokenHelpIsSkippedAndCountedFromTheHistory() {
        val head = "V,1;R,1;T,C,TRUNK,2,2,5000,10000,2,2"
        val games = "G,1,1,5000,1,0,L,${trunkFirst.id};G,2,1,5000,0,0,L,${trunkFirst.id}"
        val fromHistory = HelpTotals(2, 1, 0, 1)
        assertEquals(fromHistory, GameStats.parse("$head;$games").help(Branch.TRUNK))
        val broken = listOf(
            "H,C,TRUNK,2,1,0", // a value short
            "H,C,TRUNK,2,1,0,1,0", // a value more
            "H,C,TRUNK,-1,0,0,0",
            "H,C,TRUNK,2,-1,0,0",
            "H,C,TRUNK,2,1,-1,0",
            "H,C,TRUNK,2,1,0,-1",
            "H,C,TRUNK,2,3,0,0", // more assisted wins than games
            "H,C,TRUNK,0,0,0,0", // no games
            "H,C,TRUNK,3,1,0,1", // more games than the totals
            "H,C,TRUNK,x,1,0,1",
            "H,C,TRUNK,2147483648,1,0,1",
            "H,C,NOPE,2,1,0,1",
            "H,Q,TRUNK,2,1,0,1",
            "H,FH,SMALL,0,1,0,0,0", // a hardness not allowed
            "H",
            "H,",
        )
        for (entry in broken) {
            val parsed = GameStats.parse("$head;$entry;$games")
            assertEquals(entry, fromHistory, parsed.help(Branch.TRUNK))
            assertEquals(entry, GameStats.parse("$head;$games"), parsed)
        }
        val good = GameStats.parse("$head;H,C,TRUNK,2,0,7,0;$games")
        assertEquals(HelpTotals(2, 0, 7, 0), good.help(Branch.TRUNK))
        // The last help of a key counts.
        assertEquals(HelpTotals(1, 1, 1, 1), GameStats.parse("$head;H,C,TRUNK,2,0,7,0;H,C,TRUNK,1,1,1,1;$games").help(Branch.TRUNK))
    }

    @Test
    fun helpWithMoreAssistedWinsThanTheTotalsHaveWinsIsCountedFromTheHistory() {
        // Two games, one of them won with a hint.
        val head = "V,1;R,1;T,C,TRUNK,2,1,5000,5000,0,1"
        val games = "G,1,1,5000,0,1,L,${trunkFirst.id};G,2,0,5000,1,1,L,${trunkFirst.id}"
        val fromHistory = HelpTotals(2, 1, 2, 1)
        assertEquals(fromHistory, GameStats.parse("$head;$games").help(Branch.TRUNK))
        val tooMany = GameStats.parse("$head;H,C,TRUNK,2,2,0,0;$games")
        assertEquals(fromHistory, tooMany.help(Branch.TRUNK))
        assertEquals(GameStats.parse("$head;$games"), tooMany)
        // As many assisted wins as the totals have wins is kept.
        assertEquals(HelpTotals(2, 1, 0, 0), GameStats.parse("$head;H,C,TRUNK,2,1,0,0;$games").help(Branch.TRUNK))
    }

    @Test
    fun helpWithoutTotalsIsDropped() {
        assertSame(GameStats.EMPTY, GameStats.parse("V,1;R,1;H,F,SMALL,1,0,0,0"))
        assertSame(GameStats.EMPTY, GameStats.parse("V,1;H,C,TRUNK,1,1,1,1"))
        // A row of walls counted from the history gets its help counted from the history too.
        val text = "V,1;R,1;T,F,SMALL,1,1,1000,1000,1,1;H,FW,SMALL,0,0,1,1,9,9;G,1,1,1000,0,2,F,SMALL,5,0,0"
        val stats = GameStats.parse(text)
        assertEquals(HelpTotals(1, 1, 2, 0), stats.freeHelp(BoardSize.SMALL, essence = false, walls = false))
    }

    @Test
    fun helpEntriesLeaveTheRestOfTheTextAsBefore() {
        // Versions before the help skip the H entries as an unknown tag: without them the totals and
        // the history read the same, and the help is counted from the history again.
        val stats = GameStats.EMPTY.addAll(
            listOf(
                free(BoardSize.SMALL, walls = true, won = true, hints = 2),
                level(won = true, lives = 1),
                frozen(won = false, hints = 1),
            ),
        )
        val text = stats.serialize()
        val entries = text.split(";")
        assertTrue(text, entries.any { it.startsWith("H,") })
        val withoutHelp = GameStats.parse(entries.filter { !it.startsWith("H,") }.joinToString(";"))
        assertEquals(stats.history, withoutHelp.history)
        for (key in stats.history.flatMap { it.mode.keys }) {
            assertEquals(key.toString(), stats.totals(key), withoutHelp.totals(key))
            assertEquals(key.toString(), stats.help(key), withoutHelp.help(key))
        }
        // An H entry with a field more than this version writes is skipped like any broken entry.
        val longer = GameStats.parse(text.replace(";H,C,TRUNK,1,1,0,1;", ";H,C,TRUNK,1,1,0,1,4;"))
        assertEquals(stats.help(Branch.TRUNK), longer.help(Branch.TRUNK))
        assertFalse(longer.isEmpty)
    }

    @Test
    fun helpLeavesGamesPlayedAndTheBestTimeSyncAlone() {
        val stats = GameStats.EMPTY
            .add(free(BoardSize.SMALL, walls = true, won = true, time = 60_000L, hints = 1))
            .add(level(won = true, lives = 1))
        assertEquals(2L, stats.gamesPlayed)
        val synced = stats.withBestTimesAtMost(mapOf(BoardSize.SMALL to 30_000L))
        assertEquals(30_000L, synced.totals(BoardSize.SMALL).bestTimeMillis)
        assertEquals(stats.freeHelp(BoardSize.SMALL, essence = false), synced.freeHelp(BoardSize.SMALL, essence = false))
        assertEquals(stats.help(Branch.TRUNK), synced.help(Branch.TRUNK))
        assertEquals(synced, GameStats.parse(synced.serialize()))
    }

    // ---------------------------------------------------------------- recent games

    @Test
    fun recentGamesAreTheLastOfTheHistoryNewestFirst() {
        val games = (1..5).map { level(won = it % 2 == 0, at = it.toLong()) }
        val stats = GameStats.EMPTY.addAll(games)
        assertEquals(listOf(5L, 4L, 3L), stats.recentGames(3).map { it.finishedAt })
        assertEquals(games.reversed(), stats.recentGames(10))
        assertEquals(emptyList<GameRecord>(), stats.recentGames(0))
        assertEquals(emptyList<GameRecord>(), stats.recentGames(-2))
        assertEquals(emptyList<GameRecord>(), GameStats.EMPTY.recentGames(5))
        assertEquals(stats.history.last(), stats.recentGames(1).single())
    }
}
