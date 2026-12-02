package com.example.spheresweeper.logic

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test

/** Hard free games ([FreeGameSpec.hardness]) in the statistics, the stored game and the backup merge. */
class HardStatsTest {

    private fun hardMode(size: BoardSize, hardness: Int, essence: Boolean = false, seed: Long = 5L) =
        GameMode.Free(size, seed, size.rooms, true, FreeGameSpec.GENERATOR_HARD, essence = essence, hardness = hardness)

    private fun plainMode(size: BoardSize, essence: Boolean = false, seed: Long = 5L) =
        GameMode.Free(size, seed, size.rooms, true, FreeGameSpec.CURRENT_GENERATOR, essence = essence)

    private fun game(mode: GameMode, won: Boolean, time: Long, at: Long = 1L) =
        GameRecord(at, mode, won, time, livesLost = 0, hintsUsed = 0)

    @Test
    fun eachHardnessCountsInARowOfItsOwn() {
        val stats = GameStats.EMPTY
            .add(game(plainMode(BoardSize.LARGE), won = true, time = 50_000L))
            .add(game(hardMode(BoardSize.LARGE, 2), won = true, time = 90_000L))
            .add(game(hardMode(BoardSize.LARGE, 3), won = true, time = 120_000L))
            .add(game(hardMode(BoardSize.LARGE, 3), won = false, time = 10_000L))
            .add(game(hardMode(BoardSize.LARGE, 2, essence = true), won = true, time = 70_000L))
            .add(game(plainMode(BoardSize.LARGE, essence = true), won = true, time = 30_000L))

        assertEquals(StatsTotals.EMPTY.add(true, 50_000L), stats.totals(BoardSize.LARGE))
        assertEquals(StatsTotals.EMPTY.add(true, 90_000L), stats.totals(BoardSize.LARGE, 2))
        assertEquals(StatsTotals.EMPTY.add(true, 120_000L).add(false, 10_000L), stats.totals(BoardSize.LARGE, 3))
        assertEquals(StatsTotals.EMPTY, stats.totals(BoardSize.LARGE, 1))
        assertEquals(StatsTotals.EMPTY.add(true, 30_000L), stats.essenceTotals(BoardSize.LARGE))
        assertEquals(StatsTotals.EMPTY.add(true, 70_000L), stats.essenceTotals(BoardSize.LARGE, 2))
        assertEquals(stats.essenceTotals(BoardSize.LARGE, 2), stats.freeTotals(BoardSize.LARGE, essence = true, hardness = 2))
        assertEquals(stats.totals(BoardSize.LARGE, 3), stats.freeTotals(BoardSize.LARGE, essence = false, hardness = 3))
        assertEquals(6L, stats.gamesPlayed)
        assertEquals(StatsKey.FreeSize(BoardSize.LARGE, 3), hardMode(BoardSize.LARGE, 3).key)
        assertEquals(StatsKey.EssenceSize(BoardSize.LARGE, 2), hardMode(BoardSize.LARGE, 2, essence = true).key)
    }

    @Test
    fun hardGamesAndRowsSurviveTheTextForm() {
        val stats = GameStats.EMPTY
            .add(game(plainMode(BoardSize.MEDIUM), won = true, time = 40_000L, at = 1L))
            .add(game(hardMode(BoardSize.MEDIUM, 3, seed = -9L), won = true, time = 80_000L, at = 2L))
            .add(game(hardMode(BoardSize.GIANT, 2, essence = true, seed = 11L), won = false, time = 5_000L, at = 3L))
            .add(game(hardMode(BoardSize.SMALL, 1), won = true, time = 7_000L, at = 4L))
        val text = stats.serialize()
        assertTrue(text, text.contains("T,F,MEDIUM,1,1,40000,40000,1,1"))
        assertTrue(text, text.contains("T,FH,MEDIUM,3,1,1,80000,80000,1,1"))
        assertTrue(text, text.contains("T,EH,GIANT,2,1,0,-,0,0,0"))
        assertTrue(text, text.contains("F,MEDIUM,-9,${BoardSize.MEDIUM.rooms},1,${FreeGameSpec.GENERATOR_HARD},3"))
        assertTrue(text, text.contains("E,GIANT,11,${BoardSize.GIANT.rooms},1,${FreeGameSpec.GENERATOR_HARD},2"))
        val parsed = GameStats.parse(text)
        assertEquals(stats, parsed)
        assertEquals(text, parsed.serialize())
        assertEquals(stats.history.map { it.mode }, parsed.history.map { it.mode })
    }

    /** Text written before hard boards existed reads exactly as before. */
    @Test
    fun statisticsFromBeforeHardBoardsStillParse() {
        val old = "V,1;T,F,SMALL,2,1,60000,60000,1,1;T,E,LARGE,1,1,9000,9000,1,1;" +
            "G,1,1,60000,0,0,F,SMALL,7,3,1,2;G,2,0,1000,1,0,F,SMALL,8,0,0;G,3,1,9000,0,0,E,LARGE,9,6,1,2"
        val stats = GameStats.parse(old)
        assertEquals(StatsTotals(2, 1, 60_000L, 60_000L, 1, 1), stats.totals(BoardSize.SMALL))
        assertEquals(StatsTotals(1, 1, 9_000L, 9_000L, 1, 1), stats.essenceTotals(BoardSize.LARGE))
        assertEquals(
            listOf<GameMode>(
                GameMode.Free(BoardSize.SMALL, 7L, 3, true, 2),
                GameMode.Free(BoardSize.SMALL, 8L, 0, false),
                GameMode.Free(BoardSize.LARGE, 9L, 6, true, 2, essence = true),
            ),
            stats.history.map { it.mode },
        )
        assertTrue(stats.history.all { (it.mode as GameMode.Free).hardness == 0 })
        assertEquals(old.replaceFirst("V,1;", "V,1;R,1;"), stats.serialize())
    }

    @Test
    fun aHardnessThatDoesNotFitIsSkipped() {
        val rooms = BoardSize.MEDIUM.rooms
        val bad = listOf(
            // Hard version without a hardness, a hardness without the hard version.
            "G,1,1,1000,0,0,F,MEDIUM,1,$rooms,1,3",
            "G,1,1,1000,0,0,F,MEDIUM,1,$rooms,1,2,2",
            // Hardness out of range, not a number, on a size without hard boards.
            "G,1,1,1000,0,0,F,MEDIUM,1,$rooms,1,3,0",
            "G,1,1,1000,0,0,F,MEDIUM,1,$rooms,1,3,${BoardSize.HARD_LEVELS + 1}",
            "G,1,1,1000,0,0,F,MEDIUM,1,$rooms,1,3,x",
            "G,1,1,1000,0,0,F,TINY,1,0,1,3,2",
            "T,FH,MEDIUM,0,1,1,1000,1000,1,1",
            "T,FH,MEDIUM,4,1,1,1000,1000,1,1",
            "T,EH,TINY,2,1,1,1000,1000,1,1",
            "T,FH,MEDIUM,1,1000,1000,1,1",
            "T,F,MEDIUM,2,1,1,1000,1000,1,1",
        )
        for (entry in bad) {
            assertTrue(entry, GameStats.parse("V,1;$entry").isEmpty)
        }
        try {
            GameMode.Free(BoardSize.TINY, 1L, 0, false, FreeGameSpec.GENERATOR_HARD, hardness = 2)
            fail("TINY has no hard boards")
        } catch (expected: IllegalArgumentException) {
        }
        try {
            GameMode.Free(BoardSize.SMALL, 1L, 0, false, FreeGameSpec.GENERATOR_HARD)
            fail("the hard version needs a hardness")
        } catch (expected: IllegalArgumentException) {
        }
    }

    /** The menu's best times belong to plain boards: syncing them never touches the rows of hard boards. */
    @Test
    fun bestTimeSyncLeavesHardRowsAlone() {
        val stats = GameStats.EMPTY
            .add(game(hardMode(BoardSize.MEDIUM, 2), won = true, time = 20_000L))
            .add(game(hardMode(BoardSize.MEDIUM, 3), won = true, time = 25_000L))
            .add(game(plainMode(BoardSize.MEDIUM), won = true, time = 60_000L))
        val menu = mapOf(BoardSize.MEDIUM to 50_000L, BoardSize.LARGE to 10_000L)
        val merged = stats.bestTimesMergedWith(menu)
        assertEquals(mapOf(BoardSize.MEDIUM to 50_000L, BoardSize.LARGE to 10_000L), merged)
        val synced = stats.withBestTimesAtMost(mapOf(BoardSize.MEDIUM to 1_000L))
        assertEquals(1_000L, synced.totals(BoardSize.MEDIUM).bestTimeMillis)
        assertEquals(20_000L, synced.totals(BoardSize.MEDIUM, 2).bestTimeMillis)
        assertEquals(25_000L, synced.totals(BoardSize.MEDIUM, 3).bestTimeMillis)
        val onlyHard = GameStats.EMPTY.add(game(hardMode(BoardSize.LARGE, 3), won = true, time = 5_000L))
        assertEquals(emptyMap<BoardSize, Long>(), onlyHard.bestTimesMergedWith(emptyMap()))
        assertTrue(onlyHard.withBestTimesAtMost(mapOf(BoardSize.LARGE to 1_000L)) === onlyHard)
    }

    /** The backup merge keeps the statistics with more games, hard games counted too. */
    @Test
    fun backupMergeCountsHardGames() {
        val current = GameStats.EMPTY.add(game(plainMode(BoardSize.SMALL), won = true, time = 9_000L))
        val imported = GameStats.EMPTY
            .add(game(hardMode(BoardSize.SMALL, 3), won = true, time = 30_000L))
            .add(game(hardMode(BoardSize.SMALL, 2, essence = true), won = false, time = 3_000L))
        val merged = SaveBackup.merge(SaveBackup(gameStats = current.serialize()), SaveBackup(gameStats = imported.serialize()))
        assertEquals(imported, GameStats.parse(merged.gameStats))
    }

    /** A stored hard game names its hardness, so it comes back on the same board after the process ends. */
    @Test
    fun aStoredHardGameRebuildsTheSameBoard() {
        val geometry = SphereGeometry.build(BoardSize.SMALL.frequency)
        val game = FreeGame.draw(geometry, BoardSize.SMALL, walls = true, seeds = StableRandom(31L), hardness = 3)
        val spec = game.spec
        assertEquals(3, spec.hardness)
        assertEquals(FreeGameSpec.CURRENT_HARD_GENERATOR, spec.generator)
        val mode = GameSnapshot.modeOf(spec).copy(essence = true)
        assertEquals(3, mode.hardness)
        val snapshot = GameSnapshot(
            mode = mode,
            match = null,
            fingerprint = GameSnapshot.fingerprint(game.board),
            moves = emptyList(),
            hintsLeft = 1,
            playerMoved = false,
            elapsedMillis = 0L,
            view = SnapshotView(1f, 0f, 0f, 0f, 1f),
        )
        val parsed = GameSnapshot.parse(snapshot.serialize())
        assertEquals(snapshot, parsed)
        assertEquals(spec, parsed?.freeGameSpec())
        val rebuilt = FreeGame.build(parsed!!.freeGameSpec()!!, geometry)
        assertEquals(snapshot.fingerprint, GameSnapshot.fingerprint(rebuilt.board))
        assertTrue(parsed.replayOn(rebuilt.board))

        assertNull("a hardness the size cannot have", GameSnapshot.parse(snapshot.serialize().replace(",${FreeGameSpec.CURRENT_HARD_GENERATOR},3;", ",${FreeGameSpec.CURRENT_HARD_GENERATOR},9;")))
    }
}
