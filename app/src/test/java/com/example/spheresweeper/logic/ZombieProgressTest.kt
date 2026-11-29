package com.example.spheresweeper.logic

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test

class ZombieProgressTest {

    @Test
    fun everySizeStartsAtLevelThree() {
        for (size in BoardSize.values()) {
            assertEquals(3, ZombieProgress.EMPTY.level(size))
            assertEquals(0, ZombieProgress.EMPTY.bestLevel(size))
        }
    }

    @Test
    fun aWinRaisesTheLevelAndALossLowersItWithinBounds() {
        var p = ZombieProgress.EMPTY
        p = p.record(BoardSize.SMALL, won = true)
        assertEquals(4, p.level(BoardSize.SMALL))
        assertEquals(3, p.bestLevel(BoardSize.SMALL))
        assertEquals(3, p.level(BoardSize.MEDIUM))
        p = p.record(BoardSize.SMALL, won = false)
        assertEquals(3, p.level(BoardSize.SMALL))
        assertEquals(3, p.bestLevel(BoardSize.SMALL))
        repeat(10) { p = p.record(BoardSize.SMALL, won = false) }
        assertEquals(ZombieProgress.MIN_LEVEL, p.level(BoardSize.SMALL))
        repeat(20) { p = p.record(BoardSize.SMALL, won = true) }
        assertEquals(ZombieProgress.MAX_LEVEL, p.level(BoardSize.SMALL))
        assertEquals(ZombieProgress.MAX_LEVEL, p.bestLevel(BoardSize.SMALL))
        assertEquals(ZombieRecord(10, 10, 32, 21), p.record(BoardSize.SMALL))
    }

    @Test
    fun serializeAndParseRoundTrip() {
        val p = ZombieProgress.EMPTY
            .record(BoardSize.TINY, won = true)
            .record(BoardSize.GARGANTUAN, won = false)
        val text = p.serialize()
        assertEquals("V,1;Z,TINY,4,3,1,1;Z,GARGANTUAN,2,0,1,0", text)
        assertEquals(p, ZombieProgress.parse(text))
    }

    @Test
    fun parseNeverThrowsAndSkipsBadEntries() {
        assertSame(ZombieProgress.EMPTY, ZombieProgress.parse(null))
        assertSame(ZombieProgress.EMPTY, ZombieProgress.parse(""))
        assertSame(ZombieProgress.EMPTY, ZombieProgress.parse("V,2;Z,TINY,4,3,1,1"))
        assertSame(ZombieProgress.EMPTY, ZombieProgress.parse("garbage"))
        val p = ZombieProgress.parse(
            "V,1;Z,HUGE,11,0,1,0;Z,NOPE,4,3,1,1;Z,SMALL,x,0,0,0;Z,MEDIUM,4,3,0,0;Q,1;Z,LARGE,5,4,3,2;Z,TINY,1,0,1",
        )
        assertEquals(ZombieRecord(5, 4, 3, 2), p.record(BoardSize.LARGE))
        for (size in listOf(BoardSize.HUGE, BoardSize.SMALL, BoardSize.MEDIUM, BoardSize.TINY)) {
            assertEquals(ZombieRecord(), p.record(size))
        }
    }

    @Test
    fun mergeKeepsTheBusierRecordAndTheHigherBest() {
        val current = "V,1;Z,SMALL,5,4,10,6;Z,TINY,2,0,3,0"
        val imported = "V,1;Z,SMALL,2,7,12,5;Z,HUGE,4,3,1,1;Z,TINY,6,5,3,2"
        val merged = ZombieProgress.parse(ZombieProgress.merge(current, imported))
        assertEquals(ZombieRecord(2, 7, 12, 6), merged.record(BoardSize.SMALL))
        assertEquals(ZombieRecord(4, 3, 1, 1), merged.record(BoardSize.HUGE))
        // A tie keeps the current level, with the imported best and its wins.
        assertEquals(ZombieRecord(2, 5, 3, 2), merged.record(BoardSize.TINY))
        assertNull(ZombieProgress.merge(null, null))
        assertEquals(current, ZombieProgress.merge(current, null))
    }

    // ---------------------------------------------------------------- pace

    private fun won(size: BoardSize, millis: Long, at: Long = 1L) =
        GameRecord(at, GameMode.Free(size, 1L, 0, false), true, millis, 0, 0)

    @Test
    fun withoutGamesThePaceIsTheDefault() {
        assertEquals(2.0, ZombiePace.secondsPerCell(GameStats.EMPTY, BoardSize.MEDIUM), 0.0)
        // m(3) = 0.40 * 3^0.46 = 0.6630; m(3) / 2.0 units per second.
        assertEquals(0.3315, ZombiePace.unitsPerSecond(3, 2.0), 1e-4)
        assertEquals(ZombiePace.multiplier(3) / 2.0, ZombiePace.unitsPerSecond(3, 2.0), 1e-12)
    }

    @Test
    fun theMultiplierGrowsWithTheLevelInShrinkingSteps() {
        assertEquals(0.40, ZombiePace.multiplier(1), 1e-12)
        assertEquals(0.8387, ZombiePace.multiplier(5), 1e-4)
        assertEquals(1.1536, ZombiePace.multiplier(10), 1e-4)
        var step = Double.POSITIVE_INFINITY
        for (level in ZombieProgress.MIN_LEVEL until ZombieProgress.MAX_LEVEL) {
            val next = ZombiePace.multiplier(level + 1) - ZombiePace.multiplier(level)
            assertTrue("step after level $level", next > 0.0 && next < step)
            step = next
        }
        // Levels out of range count as the nearest one.
        assertEquals(ZombiePace.multiplier(1), ZombiePace.multiplier(0), 0.0)
        assertEquals(ZombiePace.multiplier(10), ZombiePace.multiplier(11), 0.0)
    }

    @Test
    fun thePaceIsTheMedianOfTheLastTenWins() {
        val size = BoardSize.SMALL
        val cells = ZombiePace.safeCells(size)
        assertEquals(75, cells)
        var stats = GameStats.EMPTY
        // Two old slow games drop out of the last ten.
        stats = stats.add(won(size, 600_000L)).add(won(size, 600_000L))
        for (k in 1..10) stats = stats.add(won(size, k * 75_000L / 2))
        stats = stats.add(GameRecord(2L, GameMode.Free(size, 2L, 0, false), false, 1L, 0, 0))
        stats = stats.add(won(BoardSize.TINY, 1_000L))
        // Seconds per cell 0.5, 1.0, ..., 5.0: the median of ten is (2.5 + 3.0) / 2.
        assertEquals(2.75, ZombiePace.secondsPerCell(stats, size), 1e-9)
    }

    @Test
    fun withoutRecentGamesTheAverageWinOrTheNearestSizeCounts() {
        // Totals only, no history: a parsed text with totals for MEDIUM.
        val stats = GameStats.parse("V,1;T,F,MEDIUM,4,2,100000,${130L * 3 * 1000 * 2},0,1")
        assertEquals(3.0, ZombiePace.secondsPerCell(stats, BoardSize.MEDIUM), 1e-9)
        // SMALL and LARGE have no games; MEDIUM is the nearest size with a pace.
        assertEquals(3.0, ZombiePace.secondsPerCell(stats, BoardSize.SMALL), 1e-9)
        assertEquals(3.0, ZombiePace.secondsPerCell(stats, BoardSize.GIANT), 1e-9)
    }

    @Test
    fun theNearestSizePrefersTheSmallerOneOnATie() {
        val stats = GameStats.EMPTY
            .add(won(BoardSize.SMALL, 75_000L))
            .add(won(BoardSize.LARGE, 199_000L * 4))
        assertEquals(1.0, ZombiePace.secondsPerCell(stats, BoardSize.MEDIUM), 1e-9)
    }

    @Test
    fun hardBoardsAndUntimedGamesLeaveThePaceAlone() {
        val size = BoardSize.SMALL
        val hard = GameMode.Free(size, 3L, 0, false, FreeGameSpec.GENERATOR_HARD, hardness = 3)
        val essence = GameMode.Free(size, 4L, 0, false, essence = true)
        // One plain win at 1.0 s per cell; slow hard wins and Essence wins (timed or not) do not count.
        val stats = GameStats.EMPTY
            .add(won(size, 75_000L))
            .add(GameRecord(2L, hard, true, 75_000L * 5, 0, 0))
            .add(GameRecord(3L, hard, true, 75_000L * 4, 0, 0))
            .add(GameRecord(4L, essence, true, 75_000L * 3, 0, 0))
            .add(GameRecord(5L, essence, true, null, 0, 0))
        assertEquals(1.0, ZombiePace.secondsPerCell(stats, size), 1e-9)
        // Hard wins alone give the size no pace of its own: the default counts.
        val hardOnly = GameStats.EMPTY.add(GameRecord(2L, hard, true, 75_000L * 5, 0, 0))
        assertEquals(ZombiePace.DEFAULT_SECONDS_PER_CELL, ZombiePace.secondsPerCell(hardOnly, size), 0.0)
    }

    @Test
    fun thePaceIsClamped() {
        val fast = GameStats.EMPTY.add(won(BoardSize.SMALL, 1_000L))
        assertEquals(0.3, ZombiePace.secondsPerCell(fast, BoardSize.SMALL), 0.0)
        val slow = GameStats.EMPTY.add(won(BoardSize.SMALL, 75_000L * 100))
        assertEquals(6.0, ZombiePace.secondsPerCell(slow, BoardSize.SMALL), 0.0)
    }

    // ---------------------------------------------------------------- backup

    @Test
    fun theBackupCarriesTheZombieProgress() {
        val text = ZombieProgress.EMPTY.record(BoardSize.SMALL, won = true).serialize()
        val backup = SaveBackup(zombieProgress = text)
        val decoded = SaveBackup.decode(backup.encode())
        assertEquals(text, decoded?.zombieProgress)
    }

    @Test
    fun anOldBackupWithoutZombieProgressStillReadsAndKeepsTheCurrentOne() {
        val old = SaveBackup.decode("sphere-sweeper-backup\nversion=1\nbest.SMALL=5000\n")
        assertNull(old?.zombieProgress)
        val current = SaveBackup(zombieProgress = "V,1;Z,SMALL,4,3,1,1")
        val merged = SaveBackup.merge(current, old!!)
        assertEquals("V,1;Z,SMALL,4,3,1,1", merged.zombieProgress)
        assertNull(SaveBackup.merge(SaveBackup(), SaveBackup()).zombieProgress)
    }

    @Test
    fun zombieGamesLeaveTheStatisticsAlone() {
        val stats = GameStats.EMPTY.add(won(BoardSize.SMALL, 5_000L))
        val text = stats.serialize()
        val backup = SaveBackup(gameStats = text, zombieProgress = ZombieProgress.EMPTY.record(BoardSize.SMALL, true).serialize())
        val decoded = SaveBackup.decode(backup.encode())!!
        assertEquals(text, decoded.gameStats)
        assertEquals(stats, GameStats.parse(decoded.gameStats))
    }
}
