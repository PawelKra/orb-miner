package com.example.spheresweeper.logic

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** The computations of the statistics screen ([StatsAnalysis], [StatsMath]). */
class StatsAnalysisTest {

    private val day = StatsAnalysis.DAY_MILLIS
    private val now = 400L * day

    private fun free(
        size: BoardSize,
        won: Boolean,
        time: Long? = 60_000L,
        at: Long = now - day,
        walls: Boolean = true,
        hardness: Int = 0,
        essence: Boolean = false,
        lives: Int = 0,
        hints: Int = 0,
    ): GameRecord {
        val generator = if (hardness > 0) FreeGameSpec.GENERATOR_HARD else FreeGameSpec.GENERATOR_REGION_REPAIRS
        val mode = GameMode.Free(size, 7L, if (walls) size.rooms else 0, walls, generator, essence, hardness)
        return GameRecord(at, mode, won, time, lives, hints)
    }

    private fun level(spec: LevelSpec, won: Boolean, time: Long? = 30_000L, at: Long = now - day, lives: Int = 0, hints: Int = 0) =
        GameRecord(at, GameMode.Level(spec.id), won, time, lives, hints)

    private fun frozen(size: BoardSize, won: Boolean, hard: Boolean = false, time: Long = 90_000L, at: Long = now - day) =
        GameRecord(
            at,
            GameMode.Frozen(size, 3L, true, if (hard) FrozenSpec.GENERATION_TIERS else FrozenSpec.GENERATION_ORIGINAL, hard),
            won, time, 0, 0,
        )

    private fun statsOf(games: List<GameRecord>): GameStats = games.fold(GameStats.EMPTY) { s, g -> s.add(g) }

    private fun analysis(
        games: List<GameRecord>,
        zombie: ZombieProgress = ZombieProgress.EMPTY,
        campaign: CampaignProgress = CampaignProgress.EMPTY,
        bestTimes: Map<BoardSize, Long> = emptyMap(),
    ) = StatsAnalysis(statsOf(games), zombie, campaign, now, bestTimes)

    private fun eps(expected: Double, actual: Double?) = assertEquals(expected, actual!!, 1e-9)

    // ------------------------------------------------------------ StatsMath

    @Test
    fun medianTakesTheMiddleAndRoundsAnEvenMeanDown() {
        assertNull(StatsMath.median(emptyList()))
        assertEquals(5L, StatsMath.median(listOf(9L, 5L, 1L)))
        assertEquals(2L, StatsMath.median(listOf(4L, 1L, 2L, 3L)))
        assertEquals(1500L, StatsMath.median(listOf(1000L, 2001L)))
    }

    @Test
    fun quantileInterpolatesBetweenClosestRanks() {
        assertNull(StatsMath.quantile(emptyList(), 0.5))
        eps(1.75, StatsMath.quantile(listOf(4L, 3L, 2L, 1L), 0.25))
        eps(3.25, StatsMath.quantile(listOf(1L, 2L, 3L, 4L), 0.75))
        eps(7.0, StatsMath.quantile(listOf(7L), 0.25))
    }

    @Test
    fun rollingShareStartsAtTheWindowAndSlides() {
        val items = listOf(true, true, false, false, true).mapIndexed { i, w -> i.toLong() to w }
        val points = StatsMath.rollingShare(items, 3, { it.first }, { it.second })
        assertEquals(listOf(2L, 3L, 4L), points.map { it.x })
        assertEquals(listOf(2.0 / 3, 1.0 / 3, 1.0 / 3), points.map { it.share })
        assertTrue(StatsMath.rollingShare(items.take(2), 3, { it.first }, { it.second }).isEmpty())
    }

    @Test
    fun rollingMedianUsesTheLastWindow() {
        val items = listOf(10L, 30L, 20L, 50L).mapIndexed { i, t -> i.toLong() to t }
        val points = StatsMath.rollingMedian(items, 3, { it.first }, { it.second })
        assertEquals(listOf(TimePoint(2L, 20L), TimePoint(3L, 30L)), points)
    }

    @Test
    fun recordLineStepsAtEveryNewBestAndStartsFromAnEarlierRecord() {
        val items = listOf(50L, 60L, 40L, 45L, 30L).mapIndexed { i, t -> i.toLong() to t }
        val own = StatsMath.recordLine(items, 30L, { it.first }, { it.second })
        assertEquals(listOf(TimePoint(0L, 50L), TimePoint(2L, 40L), TimePoint(4L, 30L)), own.steps)
        assertFalse("a record equal to the fastest win is in the history", own.predatesHistory)
        assertEquals(30L, own.currentMillis)

        val earlier = StatsMath.recordLine(items, 20L, { it.first }, { it.second })
        assertTrue(earlier.predatesHistory)
        assertEquals(20L, earlier.startMillis)
        assertTrue(earlier.steps.isEmpty())
        assertEquals(20L, earlier.currentMillis)

        val none = StatsMath.recordLine(emptyList<Pair<Long, Long>>(), 20L, { it.first }, { it.second })
        assertFalse(none.predatesHistory)
        assertNull(none.currentMillis)
    }

    @Test
    fun lossBinsCloseOnTheLeft() {
        val shares = StatsMath.lossBinShares(listOf(0.0, 0.24, 0.25, 0.5, 0.75, 0.99, 1.0, 7.0))
        assertEquals(listOf(2.0 / 8, 1.0 / 8, 1.0 / 8, 2.0 / 8, 2.0 / 8), shares)
        assertEquals(listOf(0.0, 0.0, 0.0, 0.0, 0.0), StatsMath.lossBinShares(emptyList()))
    }

    @Test
    fun niceTimeStepGivesAtMostAboutThreeSteps() {
        assertEquals(5_000L, StatsMath.niceTimeStep(16_000.0))
        assertEquals(60_000L, StatsMath.niceTimeStep(150_000.0))
        assertEquals(3_600_000L, StatsMath.niceTimeStep(10_000_000.0))
        assertEquals(7_200_000L, StatsMath.niceTimeStep(20_000_000.0))
    }

    // ------------------------------------------------------------ history size

    @Test
    fun historyKeepsTwoThousandGames() {
        assertEquals(2000, GameStats.MAX_HISTORY)
        val text = "V,1;R,1;" + (0 until 2100).joinToString(";") { "G,$it,1,1000,0,0,F,SMALL,7,0,0" }
        val stats = GameStats.parse(text)
        assertEquals(2000, stats.history.size)
        assertEquals(100L, stats.history.first().finishedAt)
        assertEquals(2000, StatsAnalysis(stats, ZombieProgress.EMPTY, CampaignProgress.EMPTY, now).historySize)
    }

    // ------------------------------------------------------------ empty and tiny statistics

    @Test
    fun emptyStatisticsGiveEmptyStatesEverywhere() {
        val a = analysis(emptyList())
        assertTrue(a.isEmpty)
        val s = a.summary()
        assertEquals(0L, s.games)
        assertNull(s.winRate)
        assertEquals(0, s.gamesLast30Days)
        assertFalse(s.gamesLast30DaysAtLeast)
        assertNull(s.recentWinRate)
        assertNull(s.unassistedShare)
        assertNull(s.earlierUnassistedShare)
        assertTrue(a.pace().deltas.isEmpty())
        val modes = a.modes()
        assertEquals(StatsGroup.values().toList(), modes.map { it.group })
        assertTrue(modes.all { it.played == 0L && it.winRate == null })
        assertEquals(ShareTrend.TooFew(0, 30), modes[0].trend)
        assertEquals(ShareTrend.NoHistory, modes.last().trend)
        assertEquals(ModeHeadline.CampaignDone(0, Campaign.all.size), modes.first { it.group == StatsGroup.CAMPAIGN }.headline)
        assertNull(modes.first { it.group == StatsGroup.FREE }.headline)
        assertNull(modes.first { it.group == StatsGroup.ZOMBIE }.headline)
        val f = BoardFilter()
        assertTrue(a.boardTable(BoardGroup.FREE, f).rows.isEmpty())
        assertTrue(a.winTimeCharts(BoardGroup.FREE, f).charts.isEmpty())
        assertNull(a.spread(BoardGroup.FREE, f))
        assertNull(a.spreadPair(BoardGroup.FREE, f, BoardSize.SMALL))
        assertEquals(SizeWinTime.TooFew(0, 15, null), a.sizeWinTime(BoardGroup.FREE, f, BoardSize.SMALL))
        val scope = StatsScope.Boards(BoardGroup.FREE, f)
        assertEquals(RateAndSelf(0, 0, ShareTrend.TooFew(0, 30), ShareTrend.TooFew(0, 30)), a.rateAndSelf(scope))
        assertEquals(LossTiming.TooFew(0, 10), a.lossTiming(scope))
        assertTrue(a.hardnessComparison(BoardGroup.FREE).isEmpty())
        assertTrue(a.tierComparison().isEmpty())
        assertTrue(a.branches().isEmpty())
        assertTrue(a.branchDetail(Branch.TRUNK).levels.isEmpty())
        assertTrue(a.zombieRows().isEmpty())
        assertTrue(a.recentGames(5).isEmpty())
        assertTrue(a.availableHardness(BoardGroup.FREE).isEmpty())
        assertEquals(now - day, a.xStart)
        assertEquals(now, a.xEnd)
    }

    @Test
    fun oneGameShowsTotalsButNoTrends() {
        val game = free(BoardSize.SMALL, won = true, time = 42_000L)
        val a = analysis(listOf(game))
        assertFalse(a.isEmpty)
        val s = a.summary()
        assertEquals(1L, s.games)
        eps(1.0, s.winRate)
        assertEquals(1, s.gamesLast30Days)
        assertEquals(1, s.recentGames)
        eps(1.0, s.unassistedShare)
        val row = a.boardTable(BoardGroup.FREE, BoardFilter()).rows.single()
        assertEquals(BoardSize.SMALL, row.size)
        assertEquals(42_000L, row.bestMillis)
        assertNull("a median needs 3 wins", row.medianMillis)
        assertEquals(listOf(SizeCount(BoardSize.SMALL, 1)), a.winTimeCharts(BoardGroup.FREE, BoardFilter()).tooFew)
        assertEquals(ModeHeadline.Record(BoardSize.SMALL, 42_000L), a.modes()[0].headline)
        assertEquals(ShareTrend.TooFew(1, 30), a.modes()[0].trend)
        assertEquals(listOf(game), a.recentGames(5))
        assertEquals(game.finishedAt, a.xStart)
    }

    @Test
    fun onlyZombieGamesAreNotEmpty() {
        val zombie = ZombieProgress.EMPTY.record(BoardSize.SMALL, true)
        val a = StatsAnalysis(GameStats.EMPTY, zombie, CampaignProgress.EMPTY, now)
        assertFalse(a.isEmpty)
        assertEquals(0L, a.summary().games)
    }

    // ------------------------------------------------------------ overview

    @Test
    fun summaryCountsEveryRowOnceWithoutZombie() {
        val trunk = Campaign.levels(Branch.TRUNK)[0]
        val games = listOf(
            free(BoardSize.SMALL, won = true, walls = true),
            free(BoardSize.SMALL, won = false, walls = false),
            free(BoardSize.MEDIUM, won = true, hardness = 2),
            free(BoardSize.MEDIUM, won = true, essence = true, time = null),
            level(trunk, won = true),
            frozen(BoardSize.SMALL, won = false, hard = true),
        )
        val zombie = ZombieProgress.EMPTY.record(BoardSize.SMALL, true).record(BoardSize.SMALL, true)
        val a = analysis(games, zombie = zombie)
        val s = a.summary()
        assertEquals(a.stats.gamesPlayed, s.games)
        assertEquals(6L, s.games)
        assertEquals(4L, s.wins)
        eps(4.0 / 6, s.winRate)
    }

    @Test
    fun summaryCaptionsComeFromTheHistory() {
        val games = ArrayList<GameRecord>()
        // 150 old games (40 days ago): wins with a hint, then 120 recent games: 90 won without help.
        repeat(150) { games.add(free(BoardSize.SMALL, won = true, at = now - 40 * day + it, hints = 1)) }
        repeat(120) { games.add(free(BoardSize.SMALL, won = it % 4 != 0, at = now - 5 * day + it)) }
        val s = analysis(games).summary()
        assertEquals(270L, s.games)
        assertEquals(120, s.gamesLast30Days)
        assertFalse(s.gamesLast30DaysAtLeast)
        assertEquals(100, s.recentGames)
        eps((100 - 25).toDouble() / 100, s.recentWinRate)
        assertEquals(100, s.recentWins)
        eps(0.9, s.unassistedShare)
        assertEquals(100, s.earlierWins)
        eps(0.0, s.earlierUnassistedShare)
    }

    @Test
    fun earlierShareNeedsTwentyWins() {
        val games = (0 until 119).map { free(BoardSize.SMALL, won = true, at = now - day + it) }
        val s = analysis(games).summary()
        assertEquals(19, s.earlierWins)
        assertNull(s.earlierUnassistedShare)
        val more = analysis(games + free(BoardSize.SMALL, won = true)).summary()
        assertEquals(20, more.earlierWins)
        eps(1.0, more.earlierUnassistedShare)
    }

    @Test
    fun aFullHistoryInsideThirtyDaysIsALowerBound() {
        val text = "V,1;R,1;" + (0 until 2000).joinToString(";") { "G,${now - day + it},0,1000,0,0,F,SMALL,7,0,0" }
        val a = StatsAnalysis(GameStats.parse(text), ZombieProgress.EMPTY, CampaignProgress.EMPTY, now)
        val s = a.summary()
        assertEquals(2000, s.gamesLast30Days)
        assertTrue(s.gamesLast30DaysAtLeast)
    }

    @Test
    fun paceComparesTheLastWinsWithThoseBeforeThirtyDays() {
        val cut = now - 30 * day
        val games = ArrayList<GameRecord>()
        repeat(10) { games.add(free(BoardSize.MEDIUM, won = true, time = 100_000L, at = cut - day + it, walls = it % 2 == 0)) }
        repeat(10) { games.add(free(BoardSize.MEDIUM, won = true, time = 80_000L, at = cut + it)) }
        repeat(10) { games.add(free(BoardSize.SMALL, won = true, time = 50_000L, at = cut - day + it)) }
        repeat(10) { games.add(free(BoardSize.SMALL, won = true, time = 51_000L, at = cut + it)) }
        repeat(10) { games.add(free(BoardSize.TINY, won = true, time = 10_000L, at = cut - day + it)) }
        repeat(10) { games.add(free(BoardSize.TINY, won = true, time = 12_000L, at = cut + it)) }
        // Not enough recent plain wins on LARGE; hard boards, Essence games and losses do not count.
        repeat(10) { games.add(free(BoardSize.LARGE, won = true, time = 300_000L, at = cut - day + it)) }
        repeat(9) { games.add(free(BoardSize.LARGE, won = true, time = 200_000L, at = cut + it)) }
        games.add(free(BoardSize.LARGE, won = true, time = 1_000L, at = cut + 20, hardness = 1))
        games.add(free(BoardSize.LARGE, won = true, time = 1_000L, at = cut + 21, essence = true))
        games.add(free(BoardSize.LARGE, won = false, time = 1_000L, at = cut + 22))
        val pace = analysis(games).pace()
        assertEquals(listOf(BoardSize.TINY, BoardSize.SMALL, BoardSize.MEDIUM), pace.deltas.map { it.size })
        assertEquals(listOf(PaceTrend.SLOWER, PaceTrend.FLAT, PaceTrend.FASTER), pace.deltas.map { it.trend })
        assertEquals(-0.2, pace.deltas[2].change, 1e-9)
        assertEquals(3, pace.compared)
        assertEquals(1, pace.faster)
    }

    @Test
    fun modeRowsUseTotalsHistoryAndProgress() {
        val trunk = Campaign.levels(Branch.TRUNK)
        val games = ArrayList<GameRecord>()
        repeat(6) { games.add(free(BoardSize.MEDIUM, won = true, time = 100_000L + it * 1000, at = now - day + it)) }
        repeat(30) { games.add(free(BoardSize.SMALL, won = it % 3 != 0, time = 40_000L, at = now - day + 10 + it, hardness = 1)) }
        repeat(3) { games.add(level(trunk[it], won = true, at = now - day + 100 + it)) }
        var campaign = CampaignProgress.EMPTY
        repeat(3) { campaign = campaign.record(trunk[it], true, 0, 0).progress }
        val zombie = ZombieProgress.EMPTY.record(BoardSize.SMALL, true).record(BoardSize.LARGE, true).record(BoardSize.LARGE, true)
        val rows = analysis(games, zombie, campaign).modes()
        val freeRow = rows[0]
        assertEquals(36L, freeRow.played)
        assertEquals(26L, freeRow.wins)
        // The most played plain row is MEDIUM (the SMALL games are hard), with 6 timed wins.
        assertEquals(ModeHeadline.Median(BoardSize.MEDIUM, 102_500L), freeRow.headline)
        val trend = freeRow.trend as ShareTrend.Line
        assertEquals(36 - 20 + 1, trend.points.size)
        eps(0.7, trend.latest)
        assertEquals(ModeHeadline.CampaignDone(3, 150), rows.first { it.group == StatsGroup.CAMPAIGN }.headline)
        assertEquals(3L, rows.first { it.group == StatsGroup.CAMPAIGN }.played)
        val zombieRow = rows.first { it.group == StatsGroup.ZOMBIE }
        assertEquals(3L, zombieRow.played)
        assertEquals(ModeHeadline.ZombieBest(4, 10, BoardSize.LARGE), zombieRow.headline)
        assertEquals(ShareTrend.NoHistory, zombieRow.trend)
        assertEquals(0L, rows.first { it.group == StatsGroup.ESSENCE }.played)
    }

    @Test
    fun modeHeadlineFallsBackToTheRecordWhenTheHistoryHoldsTooFewWins() {
        // 40 games in the totals but only 4 wins in the history.
        val text = "V,1;R,1;T,F,LARGE,40,30,90000,3000000,2,9;" +
            (0 until 4).joinToString(";") { "G,${now - day + it},1,${120_000 + it},0,0,F,LARGE,7,0,0" }
        val a = StatsAnalysis(GameStats.parse(text), ZombieProgress.EMPTY, CampaignProgress.EMPTY, now)
        assertEquals(ModeHeadline.Record(BoardSize.LARGE, 90_000L), a.modes()[0].headline)
        val row = a.boardTable(BoardGroup.FREE, BoardFilter()).rows.single()
        assertEquals(40, row.played)
        assertEquals(120_001L, row.medianMillis)
        assertEquals(listOf(SizeCount(BoardSize.LARGE, 4)), a.winTimeCharts(BoardGroup.FREE, BoardFilter()).tooFew)
    }

    @Test
    fun recentGamesAreNewestFirstAndFollowTheScope() {
        val games = (0 until 8).map { free(BoardSize.SMALL, won = true, at = now - day + it, walls = it % 2 == 0) }
        val a = analysis(games)
        assertEquals(games.takeLast(5).reversed(), a.recentGames(5))
        val noWalls = a.recentGames(5, StatsScope.Boards(BoardGroup.FREE, BoardFilter(walls = false)))
        assertEquals(listOf(7L, 5L, 3L, 1L).map { now - day + it }, noWalls.map { it.finishedAt })
    }

    // ------------------------------------------------------------ board groups

    @Test
    fun boardTableListsPlayedSizesOfTheFilter() {
        val games = listOf(
            free(BoardSize.MEDIUM, won = true, time = 90_000L, walls = true),
            free(BoardSize.MEDIUM, won = true, time = 70_000L, walls = false),
            free(BoardSize.MEDIUM, won = true, time = 80_000L, walls = true),
            free(BoardSize.SMALL, won = false, walls = false),
            free(BoardSize.LARGE, won = true, hardness = 1),
        )
        val a = analysis(games)
        val all = a.boardTable(BoardGroup.FREE, BoardFilter())
        assertEquals(listOf(BoardSize.SMALL, BoardSize.MEDIUM), all.rows.map { it.size })
        assertEquals(80_000L, all.rows[1].medianMillis)
        assertEquals(70_000L, all.rows[1].bestMillis)
        eps(0.0, all.rows[0].winRate)
        val walls = a.boardTable(BoardGroup.FREE, BoardFilter(walls = true))
        assertEquals(listOf(BoardSize.MEDIUM), walls.rows.map { it.size })
        assertEquals(StatsKey.FreeSize(BoardSize.MEDIUM, 0, true), walls.rows[0].key)
        assertNull("2 timed wins are too few", walls.rows[0].medianMillis)
        assertEquals(listOf(BoardSize.LARGE), a.boardTable(BoardGroup.FREE, BoardFilter(hardness = 1)).rows.map { it.size })
        assertEquals(setOf(0, 1), a.availableHardness(BoardGroup.FREE))
        assertEquals(setOf(0), a.availableHardness(BoardGroup.FREE, BoardSize.MEDIUM))
    }

    @Test
    fun menuRecordsMergeIntoThePlainFreeRowsOnly() {
        val games = listOf(
            free(BoardSize.SMALL, won = true, time = 50_000L),
            free(BoardSize.SMALL, won = true, time = 50_000L, essence = true),
        )
        val a = analysis(games, bestTimes = mapOf(BoardSize.SMALL to 30_000L))
        assertEquals(30_000L, a.boardTable(BoardGroup.FREE, BoardFilter()).rows.single().bestMillis)
        assertEquals(50_000L, a.boardTable(BoardGroup.FREE, BoardFilter(walls = true)).rows.single().bestMillis)
        assertEquals(50_000L, a.boardTable(BoardGroup.ESSENCE, BoardFilter()).rows.single().bestMillis)
        val few = a.sizeWinTime(BoardGroup.FREE, BoardFilter(), BoardSize.SMALL) as SizeWinTime.TooFew
        assertEquals(1, few.have)
    }

    @Test
    fun untimedEssenceWinsCountAsWinsButNeverInTimes() {
        val games = ArrayList<GameRecord>()
        repeat(14) { games.add(free(BoardSize.MEDIUM, won = true, time = 60_000L + it, essence = true, at = now - day + it)) }
        repeat(5) { games.add(free(BoardSize.MEDIUM, won = true, time = null, essence = true, at = now - day + 20 + it)) }
        val a = analysis(games)
        val table = a.boardTable(BoardGroup.ESSENCE, BoardFilter())
        assertEquals(19, table.rows.single().wins)
        assertEquals(5, table.untimedWins)
        assertEquals(60_000L, table.rows.single().bestMillis)
        val charts = a.winTimeCharts(BoardGroup.ESSENCE, BoardFilter())
        assertTrue("14 timed wins are below 15", charts.charts.isEmpty())
        assertEquals(listOf(SizeCount(BoardSize.MEDIUM, 14)), charts.tooFew)
        val scope = StatsScope.Boards(BoardGroup.ESSENCE, BoardFilter())
        assertEquals(19, a.rateAndSelf(scope).wins)
        val summary = a.sizeSummary(BoardGroup.ESSENCE, BoardFilter(), BoardSize.MEDIUM)
        assertTrue(summary.hasUntimedWins)
        assertEquals(19, summary.unassistedWins)
        assertFalse(summary.helpPartial)
        assertEquals(setOf(0), a.availableHardness(BoardGroup.ESSENCE))
        assertFalse(BoardSize.TINY in BoardGroup.ESSENCE.sizes)
    }

    @Test
    fun winTimeChartHasMedianRecordsAndAClampedX() {
        val games = ArrayList<GameRecord>()
        val base = now - 10 * day
        repeat(15) { games.add(free(BoardSize.LARGE, won = true, time = 200_000L - it * 1000L, at = base + it * 1000L)) }
        // A clock set back: this game finished "before" the one before it.
        games.add(free(BoardSize.LARGE, won = true, time = 150_000L, at = base - day))
        games.add(free(BoardSize.LARGE, won = false, time = 10_000L, at = base + 20_000L))
        val a = analysis(games)
        val charts = a.winTimeCharts(BoardGroup.FREE, BoardFilter())
        val chart = charts.charts.single()
        assertTrue(charts.tooFew.isEmpty())
        assertEquals(16, chart.wins.size)
        assertEquals(base + 14_000L, chart.wins.last().x)
        assertTrue(chart.wins.zipWithNext().all { (p, q) -> q.x >= p.x })
        assertEquals(16 - 10 + 1, chart.median.size)
        assertEquals(200_000L, chart.maxMillis)
        assertEquals(150_000L, chart.records.currentMillis)
        assertEquals(16, chart.records.steps.size)
        assertFalse(chart.records.predatesHistory)
        assertEquals(a.chartX.first(), a.xStart)
        assertEquals(now, a.xEnd)
        val big = a.sizeWinTime(BoardGroup.FREE, BoardFilter(), BoardSize.LARGE) as SizeWinTime.Chart
        assertEquals(chart, big.chart)
    }

    @Test
    fun recordBeforeTheHistoryStartsTheRecordLine() {
        val text = "V,1;R,1;T,F,LARGE,100,100,50000,10000000,100,100;" +
            (0 until 20).joinToString(";") { "G,${now - day + it},1,${100_000 + it},0,0,F,LARGE,7,0,0" }
        val a = StatsAnalysis(GameStats.parse(text), ZombieProgress.EMPTY, CampaignProgress.EMPTY, now)
        val chart = (a.sizeWinTime(BoardGroup.FREE, BoardFilter(), BoardSize.LARGE) as SizeWinTime.Chart).chart
        assertTrue(chart.records.predatesHistory)
        assertEquals(50_000L, chart.records.startMillis)
        assertTrue(chart.records.steps.isEmpty())
        assertEquals(100_014L, chart.latestMedianMillis)
    }

    @Test
    fun sizeWinTimeNoteHasTheRecentMedian() {
        val games = (0 until 4).map { free(BoardSize.HUGE, won = true, time = 300_000L + it * 10_000L, at = now - day + it) }
        val few = analysis(games).sizeWinTime(BoardGroup.FREE, BoardFilter(), BoardSize.HUGE)
        assertEquals(SizeWinTime.TooFew(4, 15, 315_000L), few)
    }

    @Test
    fun spreadUsesTheLastThirtyWinsOfSizesWithFive() {
        val games = ArrayList<GameRecord>()
        repeat(40) { games.add(free(BoardSize.MEDIUM, won = true, time = 1_000L * (it + 1), at = now - day + it)) }
        repeat(4) { games.add(free(BoardSize.SMALL, won = true, time = 5_000L, at = now - day + 100 + it)) }
        repeat(5) { games.add(free(BoardSize.LARGE, won = true, time = 100_000L, at = now - day + 200 + it)) }
        val strip = analysis(games).spread(BoardGroup.FREE, BoardFilter())!!
        assertEquals(listOf(BoardSize.MEDIUM, BoardSize.LARGE), strip.rows.map { it.size })
        val medium = strip.rows[0]
        assertEquals((11..40).map { it * 1_000L }, medium.millis)
        assertEquals(25_500L, medium.medianMillis)
        assertEquals(18_250.0, medium.lowerQuartile, 1e-9)
        assertEquals(32_750.0, medium.upperQuartile, 1e-9)
        assertEquals(11_000 * 0.85, strip.domainMin, 1e-9)
        assertEquals(100_000 * 1.1, strip.domainMax, 1e-9)
    }

    @Test
    fun spreadPairNeedsTwentyWinsAndTakesHalvesUpToThirty() {
        val wins = { n: Int -> (0 until n).map { free(BoardSize.MEDIUM, won = true, time = 1_000L * (it + 1), at = now - day + it) } }
        assertNull(analysis(wins(19)).spreadPair(BoardGroup.FREE, BoardFilter(), BoardSize.MEDIUM))
        val twenty = analysis(wins(20)).spreadPair(BoardGroup.FREE, BoardFilter(), BoardSize.MEDIUM)!!
        assertEquals(10, twenty.count)
        assertEquals((1..10).map { it * 1_000L }, twenty.older.millis)
        assertEquals((11..20).map { it * 1_000L }, twenty.recent.millis)
        assertEquals(20_000L, twenty.maxMillis)
        val many = analysis(wins(70)).spreadPair(BoardGroup.FREE, BoardFilter(), BoardSize.MEDIUM)!!
        assertEquals(30, many.count)
        assertEquals((41..70).map { it * 1_000L }, many.recent.millis)
    }

    @Test
    fun rateAndSelfNeedThirtyGamesAndThirtyWins() {
        val games = (0 until 40).map { i ->
            free(BoardSize.SMALL, won = i % 4 != 0, hints = if (i % 2 == 1) 1 else 0, at = now - day + i)
        }
        val a = analysis(games)
        val scope = StatsScope.Boards(BoardGroup.FREE, BoardFilter())
        val full = a.rateAndSelf(scope)
        assertEquals(40, full.games)
        assertEquals(30, full.wins)
        val rate = full.winRate as ShareTrend.Line
        assertEquals(21, rate.points.size)
        eps(0.75, rate.latest)
        val self = full.unassisted as ShareTrend.Line
        assertEquals(11, self.points.size)
        // Of every 4 games 3 are won and 1 of those has no hint; the last 20 wins hold 7 without help.
        eps(0.35, self.latest)
        val few = analysis(games.take(29)).rateAndSelf(scope)
        assertEquals(ShareTrend.TooFew(29, 30), few.winRate)
        assertTrue(few.unassisted is ShareTrend.TooFew)
    }

    @Test
    fun lossTimingDividesByTheTypicalWinTime() {
        val games = ArrayList<GameRecord>()
        var t = now - 20 * day
        // Typical time of MEDIUM, hardness 0: median of 5 wins with and without walls = 100 s.
        listOf(80_000L, 90_000L, 100_000L, 110_000L, 120_000L).forEachIndexed { i, ms ->
            games.add(free(BoardSize.MEDIUM, won = true, time = ms, walls = i % 2 == 0, at = t++))
        }
        // SMALL has only 4 wins: no typical time, its losses are left out.
        repeat(4) { games.add(free(BoardSize.SMALL, won = true, at = t++)) }
        repeat(3) { games.add(free(BoardSize.SMALL, won = false, time = 1_000L, at = t++)) }
        // A loss without a time is left out too.
        games.add(free(BoardSize.MEDIUM, won = false, time = null, at = t++))
        val times = listOf(10_000L, 20_000L, 30_000L, 60_000L, 80_000L, 99_000L, 100_000L, 150_000L, 5_000L)
        times.forEach { games.add(free(BoardSize.MEDIUM, won = false, time = it, at = t++)) }
        val scope = StatsScope.Boards(BoardGroup.FREE, BoardFilter())
        val nine = analysis(games)
        assertEquals(times.map { it / 100_000.0 }, nine.lossRatios(scope))
        assertEquals(LossTiming.TooFew(9, 10), nine.lossTiming(scope))

        games.add(free(BoardSize.MEDIUM, won = false, time = 40_000L, at = t++))
        val all = analysis(games).lossTiming(scope) as LossTiming.All
        assertEquals(10, all.count)
        assertEquals(listOf(0.3, 0.2, 0.1, 0.2, 0.2), all.shares.map { Math.round(it * 10) / 10.0 })

        repeat(30) { games.add(free(BoardSize.MEDIUM, won = false, time = 10_000L, at = t++)) }
        val split = analysis(games).lossTiming(scope) as LossTiming.Split
        assertEquals(20, split.olderCount)
        assertEquals(20, split.recentCount)
        eps(1.0, split.recent[0])
        eps(13.0 / 20, split.older[0])

        // The walls filter narrows the losses, not the typical time.
        val walled = analysis(games).lossRatios(StatsScope.Boards(BoardGroup.FREE, BoardFilter(walls = true)))
        assertEquals(40, walled.size)
    }

    @Test
    fun hardnessAndWallsComparisons() {
        val games = ArrayList<GameRecord>()
        var t = now - 5 * day
        repeat(3) { games.add(free(BoardSize.MEDIUM, won = true, time = 100_000L, walls = true, at = t++)) }
        repeat(3) { games.add(free(BoardSize.MEDIUM, won = true, time = 80_000L, walls = false, at = t++)) }
        repeat(3) { games.add(free(BoardSize.MEDIUM, won = true, time = 135_000L, hardness = 2, at = t++)) }
        games.add(free(BoardSize.MEDIUM, won = false, hardness = 2, at = t++))
        repeat(2) { games.add(free(BoardSize.LARGE, won = true, time = 300_000L, at = t++)) }
        val a = analysis(games)
        val hard = a.hardnessComparison(BoardGroup.FREE).single()
        assertEquals(BoardSize.MEDIUM, hard.size)
        assertEquals(listOf(StatsKey.FreeSize(BoardSize.MEDIUM, 0), StatsKey.FreeSize(BoardSize.MEDIUM, 2)), hard.rows.map { it.key })
        assertEquals(90_000L, hard.rows[0].medianMillis)
        assertNull(hard.rows[0].change)
        assertEquals(135_000L, hard.rows[1].medianMillis)
        assertEquals(0.5, hard.rows[1].change!!, 1e-9)
        assertEquals(4, hard.rows[1].played)
        eps(0.75, hard.rows[1].winRate)

        val walls = a.wallsComparison(BoardGroup.FREE, 0).single()
        assertEquals(listOf(true, false), walls.rows.map { (it.key as StatsKey.FreeSize).walls })
        assertEquals(0.25, walls.rows[0].change!!, 1e-9)
        assertNull(walls.rows[1].change)
        assertTrue("hardness 2 has only boards with walls", a.wallsComparison(BoardGroup.FREE, 2).isEmpty())
    }

    @Test
    fun tierComparisonOfFrozenPuzzles() {
        val games = ArrayList<GameRecord>()
        var t = now - 5 * day
        repeat(3) { games.add(frozen(BoardSize.MEDIUM, won = true, time = 100_000L, at = t++)) }
        repeat(2) { games.add(frozen(BoardSize.MEDIUM, won = true, hard = true, time = 150_000L, at = t++)) }
        games.add(frozen(BoardSize.SMALL, won = true, hard = true, at = t++))
        val a = analysis(games)
        val tiers = a.tierComparison().single()
        assertEquals(listOf(false, true), tiers.rows.map { (it.key as StatsKey.FrozenSize).hard })
        assertNull("2 hard wins are too few for a median", tiers.rows[1].medianMillis)
        assertNull(tiers.rows[1].change)
        assertEquals(setOf(false, true), a.availableFrozenTiers())
        assertEquals(setOf(true), a.availableFrozenTiers(BoardSize.SMALL))
        assertEquals(listOf(BoardSize.SMALL, BoardSize.MEDIUM), a.boardTable(BoardGroup.FROZEN, BoardFilter(hard = true)).rows.map { it.size })
        val modes = a.modes().first { it.group == StatsGroup.FROZEN }
        assertEquals(6L, modes.played)
        assertEquals(ModeHeadline.Record(BoardSize.MEDIUM, 100_000L), modes.headline)
    }

    // ------------------------------------------------------------ campaign and zombie

    @Test
    fun branchesTakeSelfRelianceFromHelpOrFromTheHistory() {
        val trunk = Campaign.levels(Branch.TRUNK)
        val walls = Campaign.levels(Branch.WALLS)
        val games = listOf(
            level(trunk[0], won = true),
            level(trunk[0], won = true, hints = 1),
            level(trunk[1], won = false),
            level(walls[0], won = true),
        )
        var campaign = CampaignProgress.EMPTY
        campaign = campaign.record(trunk[0], true, 0, 0).progress
        val rows = analysis(games, campaign = campaign).branches()
        assertEquals(listOf(Branch.TRUNK, Branch.WALLS), rows.map { it.branch })
        val t = rows[0]
        assertEquals(3, t.played)
        eps(0.5, t.unassistedShare)
        assertFalse(t.unassistedFromHistory)
        assertEquals(1, t.completed)
        assertEquals(10, t.levelCount)
        assertEquals(20, rows[1].levelCount)

        // 6 games in the totals, help counted from the 2 games of the history.
        val text = "V,1;R,1;T,C,TRUNK,6,5,30000,150000,1,4;" +
            "G,${now - day},1,30000,0,1,L,${trunk[0].id};G,${now - day + 1},1,30000,0,0,L,${trunk[0].id}"
        val partial = StatsAnalysis(GameStats.parse(text), ZombieProgress.EMPTY, CampaignProgress.EMPTY, now).branches().single()
        assertTrue(partial.unassistedFromHistory)
        eps(0.5, partial.unassistedShare)
    }

    @Test
    fun branchDetailCountsTriesPerLevel() {
        val trunk = Campaign.levels(Branch.TRUNK)
        val games = listOf(
            level(trunk[2], won = false),
            level(trunk[0], won = true, time = 40_000L),
            level(trunk[2], won = false),
            level(trunk[2], won = true, time = 70_000L),
            level(trunk[0], won = true, time = 35_000L),
            level(trunk[2], won = true, time = null),
            level(Campaign.levels(Branch.FAR)[2], won = true),
        )
        val d = analysis(games).branchDetail(Branch.TRUNK)
        assertEquals(10, d.levelCount)
        assertEquals(6, d.totals.played)
        assertEquals(
            listOf(LevelRow(1, 2, 2, 35_000L, false), LevelRow(3, 4, 2, 70_000L, true)),
            d.levels,
        )
        val few = analysis(games.take(3)).branchDetail(Branch.TRUNK)
        assertFalse("two tries are not bold", few.levels.any { it.mostTried })
        val campaignScope = analysis(games).rateAndSelf(StatsScope.Levels())
        assertEquals(7, campaignScope.games)
        assertEquals(6, analysis(games).rateAndSelf(StatsScope.Levels(Branch.TRUNK)).games)
    }

    @Test
    fun zombieRowsListPlayedSizes() {
        var zombie = ZombieProgress.EMPTY
        zombie = zombie.record(BoardSize.LARGE, true).record(BoardSize.LARGE, false).record(BoardSize.SMALL, false)
        val rows = StatsAnalysis(GameStats.EMPTY, zombie, CampaignProgress.EMPTY, now).zombieRows()
        assertEquals(listOf(BoardSize.SMALL, BoardSize.LARGE), rows.map { it.size })
        eps(0.5, rows[1].winRate)
        assertEquals(3, rows[1].record.level)
        assertEquals(3, rows[1].record.bestLevel)
    }
}
