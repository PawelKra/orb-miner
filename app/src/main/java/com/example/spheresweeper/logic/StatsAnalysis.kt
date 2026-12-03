package com.example.spheresweeper.logic

/** Modes with board sizes the statistics screen can filter: free games, "Esencja" games and frozen puzzles. */
enum class BoardGroup {
    FREE,
    ESSENCE,
    FROZEN;

    /** Sizes the mode is played on, in [BoardSize] order: every size, for "Esencja" those of [EssenceGame.supports]. */
    val sizes: List<BoardSize>
        get() = if (this == ESSENCE) BoardSize.values().filter { EssenceGame.supports(it) } else BoardSize.values().toList()
}

/** Rows of the "Tryby" card, in the order the card lists them. */
enum class StatsGroup { FREE, ESSENCE, CAMPAIGN, FROZEN, ZOMBIE }

/**
 * The filter chips of a [BoardGroup] screen. For [BoardGroup.FREE] and [BoardGroup.ESSENCE]: [hardness]
 * ([FreeGameSpec.hardness], 0..[BoardSize.HARD_LEVELS]) and [walls] (null: every board, true: boards with
 * walls, false: boards without). For [BoardGroup.FROZEN]: [hard], the tier ([FrozenSpec.hard]); the
 * other fields are ignored there.
 */
data class BoardFilter(val hardness: Int = 0, val walls: Boolean? = null, val hard: Boolean = false) {
    init {
        require(hardness in 0..BoardSize.HARD_LEVELS) { "hardness $hardness outside 0..${BoardSize.HARD_LEVELS}" }
    }

    /** The statistics row of [size] in [group] this filter selects. */
    fun key(group: BoardGroup, size: BoardSize): StatsKey = when (group) {
        BoardGroup.FREE -> StatsKey.FreeSize(size, hardness, walls)
        BoardGroup.ESSENCE -> StatsKey.EssenceSize(size, hardness, walls)
        BoardGroup.FROZEN -> StatsKey.FrozenSize(size, hard)
    }

    /**
     * True when a game of [mode] belongs to [group] under this filter, on [size] or, when [size] is null,
     * on any size: same mode, hardness and walls (unless [walls] is null), or for frozen puzzles the same tier.
     */
    fun matches(group: BoardGroup, size: BoardSize?, mode: GameMode): Boolean = when (group) {
        BoardGroup.FREE, BoardGroup.ESSENCE -> mode is GameMode.Free && mode.essence == (group == BoardGroup.ESSENCE) &&
            (size == null || mode.size == size) && mode.hardness == hardness && (walls == null || mode.walls == walls)
        BoardGroup.FROZEN -> mode is GameMode.Frozen && (size == null || mode.size == size) && mode.hard == hard
    }
}

/** Which history games a history-based section ([StatsAnalysis.rateAndSelf], [StatsAnalysis.lossTiming]) covers. */
sealed class StatsScope {
    /** Games of [group] under [filter], on [size] or on every size when [size] is null. */
    data class Boards(val group: BoardGroup, val filter: BoardFilter, val size: BoardSize? = null) : StatsScope()

    /** Campaign levels of [branch], or of every branch when [branch] is null. */
    data class Levels(val branch: Branch? = null) : StatsScope()
}

/**
 * Header of the overview ("Podsumowanie"). [games], [wins] and [winRate] are all-time, over the same rows
 * as [GameStats.gamesPlayed]: no rows of walls and no zombie games. The rest comes from the history:
 * - [gamesLast30Days]: history games finished in the last [StatsAnalysis.PACE_DAYS] days; [gamesLast30DaysAtLeast]
 *   when the history is full and its oldest game is inside those days, so the real count may be higher ("≥ ");
 * - [recentGames] / [recentWinRate]: the last [StatsAnalysis.KPI_N] history games (fewer when the history is shorter);
 * - [recentWins] / [unassistedShare]: share of [GameRecord.unassisted] among the last [StatsAnalysis.KPI_N] wins;
 * - [earlierUnassistedShare]: the same over the [StatsAnalysis.KPI_N] wins before those, null with fewer than
 *   [StatsAnalysis.MIN_EARLIER_WINS] of them (the caption then shows "[recentWins] ost. wygranych").
 */
data class OverviewSummary(
    val games: Long,
    val wins: Long,
    val winRate: Double?,
    val gamesLast30Days: Int,
    val gamesLast30DaysAtLeast: Boolean,
    val recentGames: Int,
    val recentWinRate: Double?,
    val recentWins: Int,
    val unassistedShare: Double?,
    val earlierWins: Int,
    val earlierUnassistedShare: Double?,
)

/** Direction of a pace change; [FASTER] means a shorter median time. */
enum class PaceTrend { FASTER, SLOWER, FLAT }

/** Pace of one free size (hardness 0, any walls): [change] = median(recent) / median(base) − 1. */
data class PaceDelta(val size: BoardSize, val change: Double) {
    val trend: PaceTrend
        get() = when {
            change <= -StatsAnalysis.PACE_FLAT -> PaceTrend.FASTER
            change >= StatsAnalysis.PACE_FLAT -> PaceTrend.SLOWER
            else -> PaceTrend.FLAT
        }
}

/**
 * The pace headline: one [PaceDelta] per size with enough wins, in size order. [compared] is N of the
 * headline, [faster] F. With no delta the headline is "Tempo: za mało danych".
 */
data class PaceHeadline(val deltas: List<PaceDelta>) {
    val compared: Int get() = deltas.size
    val faster: Int get() = deltas.count { it.trend == PaceTrend.FASTER }
}

/** The text after the game count in a row of the "Tryby" card. */
sealed class ModeHeadline {
    /** Median of the last [StatsAnalysis.MEDIAN_WINDOW] timed wins on [size], the most played plain size. */
    data class Median(val size: BoardSize, val millis: Long) : ModeHeadline()

    /** All-time best on [size] when the history has too few wins for [Median]. */
    data class Record(val size: BoardSize, val millis: Long) : ModeHeadline()

    /** Campaign levels completed ([CampaignProgress.completedCount]) of [total]. */
    data class CampaignDone(val completed: Int, val total: Int) : ModeHeadline()

    /** Highest [ZombieRecord.bestLevel] of [maxLevel], on [size]. */
    data class ZombieBest(val level: Int, val maxLevel: Int, val size: BoardSize) : ModeHeadline()
}

/** A rolling-share line, or why there is none. */
sealed class ShareTrend {
    /** The line, at least one point; [latest] is its end value. */
    data class Line(val points: List<SharePoint>) : ShareTrend() {
        val latest: Double get() = points.last().share
    }

    /** Too few items: [have] of the [need] the line needs. */
    data class TooFew(val have: Int, val need: Int) : ShareTrend()

    /** The mode keeps no list of games (zombie pursuit). */
    object NoHistory : ShareTrend()
}

/**
 * A row of the "Tryby" card. [played], [wins] and [winRate] are all-time ([played] 0: the muted
 * "brak gier" row). [headline] is null when there is nothing to show after the count. [trend] is the
 * sparkline: rolling win rate over [StatsAnalysis.RATE_WINDOW] games, y fixed to 0..1.
 */
data class ModeRow(
    val group: StatsGroup,
    val played: Long,
    val wins: Long,
    val headline: ModeHeadline?,
    val trend: ShareTrend,
) {
    val winRate: Double? get() = if (played > 0) wins.toDouble() / played else null
}

/**
 * A row of the "Plansze" table: all-time [played], [wins], [winRate] and [bestMillis] of [key];
 * [medianMillis] is the median of the last [StatsAnalysis.MEDIAN_WINDOW] timed wins in the history,
 * null with fewer than [StatsAnalysis.MIN_TABLE_MEDIAN].
 */
data class BoardRow(
    val size: BoardSize,
    val key: StatsKey,
    val played: Int,
    val wins: Int,
    val winRate: Double?,
    val medianMillis: Long?,
    val bestMillis: Long?,
)

/** The "Plansze" table: rows of sizes with games, in size order; [untimedWins] summed over the rows. */
data class BoardTable(val rows: List<BoardRow>, val untimedWins: Int)

/** A size and a count, for the "too few" notes. */
data class SizeCount(val size: BoardSize, val count: Int)

/**
 * One win-time chart of [size]: every timed win of the history as a dot ([wins]), the rolling median
 * over [StatsAnalysis.MEDIAN_WINDOW] wins ([median]) and the record steps ([records]). The y scale runs
 * from 0 to [maxMillis] × 1.04. The end labels are [latestMedianMillis] (upper) and
 * [RecordLine.currentMillis] (lower).
 */
data class WinTimeChart(
    val size: BoardSize,
    val wins: List<TimePoint>,
    val median: List<TimePoint>,
    val records: RecordLine,
    val maxMillis: Long,
) {
    val latestMedianMillis: Long? get() = median.lastOrNull()?.millis
}

/**
 * The "Czas wygranej" card of a group: [charts] for sizes with at least [StatsAnalysis.MIN_TIME_TREND]
 * timed wins, [tooFew] the other sizes of the table with their timed-win count in the history.
 */
data class WinTimeCharts(val charts: List<WinTimeChart>, val tooFew: List<SizeCount>)

/** The "Czas wygranej" card of one size: a big chart, or the "too few" note. */
sealed class SizeWinTime {
    data class Chart(val chart: WinTimeChart) : SizeWinTime()

    /**
     * [have] timed wins of the [need] a chart needs; [recentMedianMillis] the median of the last ones
     * (null with fewer than [StatsAnalysis.MIN_TABLE_MEDIAN]).
     */
    data class TooFew(val have: Int, val need: Int, val recentMedianMillis: Long?) : SizeWinTime()
}

/**
 * The all-time card of one size: [totals] and [help] of [key]. [unassistedWins] is
 * [StatsTotals.wins] − [HelpTotals.assistedWins]; [helpPartial] when [help] covers fewer games than were
 * played; [hasUntimedWins] when some wins have no time.
 */
data class SizeSummary(val key: StatsKey, val totals: StatsTotals, val help: HelpTotals) {
    val unassistedWins: Int get() = (totals.wins - help.assistedWins).coerceAtLeast(0)
    val helpPartial: Boolean get() = help.games < totals.played
    val hasUntimedWins: Boolean get() = totals.untimedWins > 0
}

/**
 * A row of the "Równość tempa" strip: the last [StatsAnalysis.STRIP_N] timed wins of [size] ([millis],
 * oldest first), their median and middle half ([lowerQuartile]..[upperQuartile]).
 */
data class SpreadRow(
    val size: BoardSize,
    val millis: List<Long>,
    val medianMillis: Long,
    val lowerQuartile: Double,
    val upperQuartile: Double,
)

/**
 * The log-scale strip of a group: [rows] in size order. The shared x scale is logarithmic over
 * [domainMin]..[domainMax] (fastest × 0.85 to slowest × 1.1); tick candidates are
 * [StatsAnalysis.SPREAD_TICKS_MILLIS] inside the domain.
 */
data class SpreadStrip(val rows: List<SpreadRow>) {
    val domainMin: Double get() = rows.minOf { r -> r.millis.min() } * 0.85
    val domainMax: Double get() = rows.maxOf { r -> r.millis.max() } * 1.1
}

/** Times of one strip of [SpreadPair]: [millis] oldest first, median and quartiles. */
data class SpreadBand(val millis: List<Long>, val medianMillis: Long, val lowerQuartile: Double, val upperQuartile: Double)

/**
 * Older vs recent strips of one size: the first and the last [count] timed wins of the history. Linear
 * x scale 0..[maxMillis] × 1.05.
 */
data class SpreadPair(val count: Int, val older: SpreadBand, val recent: SpreadBand) {
    val maxMillis: Long get() = maxOf(older.millis.max(), recent.millis.max())
}

/**
 * The "Skuteczność i samodzielność" card: [winRate] over [games] history games (window
 * [StatsAnalysis.RATE_WINDOW], needs [StatsAnalysis.MIN_RATE_TREND]) and [unassisted], the share of wins
 * without help over [wins] history wins (window [StatsAnalysis.SELF_WINDOW], needs
 * [StatsAnalysis.MIN_SELF_TREND]). Both lines share the x range of [StatsAnalysis.xStart]..[StatsAnalysis.xEnd].
 */
data class RateAndSelf(val games: Int, val wins: Int, val winRate: ShareTrend, val unassisted: ShareTrend)

/**
 * The "Kiedy przegrywasz" card. Shares are per bin of [StatsAnalysis.LOSS_BIN_EDGES] (five bins: do ¼,
 * ¼–½, ½–¾, ¾–1, dłużej) and sum to 1.
 */
sealed class LossTiming {
    /** Fewer than [need] losses with a time and a typical time: [have] of them. */
    data class TooFew(val have: Int, val need: Int) : LossTiming()

    /** One series of all [count] losses; the headline is shares[0]. */
    data class All(val count: Int, val shares: List<Double>) : LossTiming()

    /**
     * The older half ([olderCount], the first ⌊n/2⌋ losses) against the rest ([recentCount]); the headline
     * is recent[0] "(wcześniej older[0])".
     */
    data class Split(val olderCount: Int, val older: List<Double>, val recentCount: Int, val recent: List<Double>) : LossTiming()
}

/**
 * A row of a comparison table ("Trudność i ściany", "Zwykła i Trudna"). [key] tells the row: its
 * hardness, walls or tier. [played], [wins] and [winRate] are all-time, [medianMillis] from the history
 * (as [BoardRow.medianMillis]). [change] = median / median of the base row − 1 (plus = slower), only on
 * the compared rows and only when both medians exist.
 */
data class ComparisonRow(
    val key: StatsKey,
    val played: Int,
    val wins: Int,
    val winRate: Double?,
    val medianMillis: Long?,
    val change: Double?,
)

/** The comparison rows of one [size]. */
data class ComparisonGroup(val size: BoardSize, val rows: List<ComparisonRow>)

/**
 * A row of the "Gałęzie" table. [played], [wins], [winRate] all-time; [completed] of [levelCount]
 * levels from [CampaignProgress]. [unassistedShare] = (wins − assisted wins) / wins from [HelpTotals]
 * when they cover every game, otherwise from the branch's history wins ([unassistedFromHistory] true);
 * null without a win to count.
 */
data class BranchRow(
    val branch: Branch,
    val played: Int,
    val wins: Int,
    val winRate: Double?,
    val unassistedShare: Double?,
    val unassistedFromHistory: Boolean,
    val completed: Int,
    val levelCount: Int,
)

/** A row of the "Poziomy" table from the history. [mostTried]: the bold row (most tries, more than 2). */
data class LevelRow(val number: Int, val tries: Int, val wins: Int, val bestMillis: Long?, val mostTried: Boolean)

/** The branch screen: all-time [totals] and the [levels] table from the history, by level number. */
data class BranchDetail(val branch: Branch, val totals: StatsTotals, val levels: List<LevelRow>, val levelCount: Int)

/** A row of the zombie "Plansze" table: the [record] of [size]. */
data class ZombieRow(val size: BoardSize, val record: ZombieRecord) {
    val winRate: Double? get() = if (record.played > 0) record.wins.toDouble() / record.played else null
}

/**
 * Every number and series the statistics screen shows, computed from [stats], [zombie] and [campaign]
 * at [now] (epoch milliseconds). Pure; build one per screen state and read it.
 *
 * All-time numbers come from the totals ([StatsTotals], [HelpTotals], [ZombieRecord], [CampaignProgress]),
 * everything that needs single games from [GameStats.history], in its order. The best times of the plain
 * free rows ([StatsKey.FreeSize] of hardness 0, every board) are merged with [bestTimes], the menu's
 * per-size records, as [GameStats.bestTimesMergedWith] does. Untimed wins count as games and wins, never
 * in a time. Zombie games have totals only.
 */
class StatsAnalysis(
    stats: GameStats,
    val zombie: ZombieProgress,
    val campaign: CampaignProgress,
    val now: Long,
    bestTimes: Map<BoardSize, Long> = emptyMap(),
) {
    /** The statistics, with the plain free rows' best times merged with the menu's records. */
    val stats: GameStats = if (bestTimes.isEmpty()) stats else stats.withBestTimesAtMost(stats.bestTimesMergedWith(bestTimes))

    /** A history game and its chart position. */
    private class Entry(val game: GameRecord, val x: Long)

    private val entries: List<Entry> = run {
        var max = Long.MIN_VALUE
        this.stats.history.map { g ->
            max = maxOf(max, g.finishedAt)
            Entry(g, max)
        }
    }

    /** Games in the history (N of "ostatnie N gier"). */
    val historySize: Int get() = entries.size

    /**
     * Chart position of each history game, in history order: its [GameRecord.finishedAt], raised to the
     * latest finish before it, so a clock set back never makes a line go backwards.
     */
    val chartX: List<Long> get() = entries.map { it.x }

    /** Left edge of every time chart: the first history game, or a day before [now] without one. */
    val xStart: Long get() = entries.firstOrNull()?.x ?: (now - DAY_MILLIS)

    /** Right edge of every time chart: [now], or the last history game when the clock shows earlier. */
    val xEnd: Long get() = maxOf(now, entries.lastOrNull()?.x ?: now)

    /** Every row [GameStats.gamesPlayed] counts: the free rows of every board, the campaign branches and the frozen rows. */
    private val plainKeys: List<StatsKey> = buildList {
        for (size in BoardSize.values()) {
            for (h in 0..BoardSize.HARD_LEVELS) {
                add(StatsKey.FreeSize(size, h))
                add(StatsKey.EssenceSize(size, h))
            }
            add(StatsKey.FrozenSize(size, false))
            add(StatsKey.FrozenSize(size, true))
        }
        for (branch in Branch.values()) add(StatsKey.CampaignBranch(branch))
    }

    /** True when no game of [GameStats] was ever recorded; the overview then shows its empty state. */
    val isEmpty: Boolean get() = summary().games == 0L && zombie.totalPlayed == 0L

    // ---------------------------------------------------------------- overview

    /** The "Podsumowanie" numbers; see [OverviewSummary]. */
    fun summary(): OverviewSummary {
        var games = 0L
        var wins = 0L
        for (key in plainKeys) {
            val t = stats.totals(key)
            games += t.played
            wins += t.wins
        }
        val history = stats.history
        val cut = now - PACE_DAYS * DAY_MILLIS
        val in30 = history.count { it.finishedAt >= cut }
        val atLeast = history.size >= GameStats.MAX_HISTORY && history.first().finishedAt > cut
        val last = history.takeLast(KPI_N)
        val allWins = history.filter { it.won }
        val lastWins = allWins.takeLast(KPI_N)
        val earlierWins = allWins.dropLast(KPI_N).takeLast(KPI_N)
        return OverviewSummary(
            games = games,
            wins = wins,
            winRate = if (games > 0) wins.toDouble() / games else null,
            gamesLast30Days = in30,
            gamesLast30DaysAtLeast = atLeast,
            recentGames = last.size,
            recentWinRate = share(last) { it.won },
            recentWins = lastWins.size,
            unassistedShare = share(lastWins) { it.unassisted },
            earlierWins = earlierWins.size,
            earlierUnassistedShare = if (earlierWins.size >= MIN_EARLIER_WINS) share(earlierWins) { it.unassisted } else null,
        )
    }

    /**
     * The pace headline: per size, free games of hardness 0 with any walls, the median of the last
     * [PACE_N] timed wins finished in the last [PACE_DAYS] days against the median of the last [PACE_N]
     * before them. Sizes without [PACE_N] of both are left out.
     */
    fun pace(): PaceHeadline {
        val cut = now - PACE_DAYS * DAY_MILLIS
        val filter = BoardFilter()
        val deltas = BoardSize.values().mapNotNull { size ->
            val wins = timedWins(gamesOf(BoardGroup.FREE, filter, size)).map { it.game }
            val recent = wins.filter { it.finishedAt >= cut }.takeLast(PACE_N)
            val base = wins.filter { it.finishedAt < cut }.takeLast(PACE_N)
            if (recent.size < PACE_N || base.size < PACE_N) return@mapNotNull null
            val r = StatsMath.median(recent.map { it.timeMillis!! })!!
            val b = StatsMath.median(base.map { it.timeMillis!! })!!
            if (b <= 0L) null else PaceDelta(size, r.toDouble() / b - 1.0)
        }
        return PaceHeadline(deltas)
    }

    /** The rows of the "Tryby" card in [StatsGroup] order. */
    fun modes(): List<ModeRow> = StatsGroup.values().map { modeRow(it) }

    private fun modeRow(group: StatsGroup): ModeRow = when (group) {
        StatsGroup.FREE -> boardModeRow(group, BoardGroup.FREE)
        StatsGroup.ESSENCE -> boardModeRow(group, BoardGroup.ESSENCE)
        StatsGroup.FROZEN -> boardModeRow(group, BoardGroup.FROZEN)
        StatsGroup.CAMPAIGN -> {
            val totals = Branch.values().map { stats.totals(it) }
            ModeRow(
                group,
                played = totals.sumOf { it.played.toLong() },
                wins = totals.sumOf { it.wins.toLong() },
                headline = campaignHeadline(),
                trend = sparkline(entries.filter { it.game.mode is GameMode.Level }),
            )
        }
        StatsGroup.ZOMBIE -> {
            val records = BoardSize.values().map { zombie.record(it) }
            ModeRow(
                group,
                played = records.sumOf { it.played.toLong() },
                wins = records.sumOf { it.wins.toLong() },
                headline = zombieHeadline(),
                trend = ShareTrend.NoHistory,
            )
        }
    }

    private fun boardModeRow(group: StatsGroup, boards: BoardGroup): ModeRow {
        var played = 0L
        var wins = 0L
        for (size in boards.sizes) {
            val keys = if (boards == BoardGroup.FROZEN) {
                listOf(StatsKey.FrozenSize(size, false), StatsKey.FrozenSize(size, true))
            } else {
                (0..BoardSize.HARD_LEVELS).map { BoardFilter(hardness = it).key(boards, size) }
            }
            for (key in keys) {
                val t = stats.totals(key)
                played += t.played
                wins += t.wins
            }
        }
        val mode = entries.filter { e ->
            val m = e.game.mode
            when (boards) {
                BoardGroup.FREE -> m is GameMode.Free && !m.essence
                BoardGroup.ESSENCE -> m is GameMode.Free && m.essence
                BoardGroup.FROZEN -> m is GameMode.Frozen
            }
        }
        return ModeRow(group, played, wins, boardHeadline(boards), sparkline(mode))
    }

    /**
     * Median of the last [MEDIAN_WINDOW] timed wins on the plain row (hardness 0, every board; the
     * normal tier for frozen puzzles) with the most games, at least [MIN_TYPICAL] of them; otherwise
     * that row's all-time best; null without such a row or a best.
     */
    private fun boardHeadline(group: BoardGroup): ModeHeadline? {
        val filter = BoardFilter()
        var top: BoardSize? = null
        var topPlayed = 0
        for (size in group.sizes) {
            val played = stats.totals(filter.key(group, size)).played
            if (played > topPlayed) {
                top = size
                topPlayed = played
            }
        }
        val size = top ?: return null
        val median = StatsMath.recentMedian(timedMillis(gamesOf(group, filter, size)), MEDIAN_WINDOW, MIN_TYPICAL)
        if (median != null) return ModeHeadline.Median(size, median)
        val best = stats.totals(filter.key(group, size)).bestTimeMillis ?: return null
        return ModeHeadline.Record(size, best)
    }

    private fun campaignHeadline(): ModeHeadline =
        ModeHeadline.CampaignDone(Branch.values().sumOf { campaign.completedCount(it) }, Campaign.all.size)

    /** The size with the highest best level (the first in size order on a tie); null before the first win. */
    private fun zombieHeadline(): ModeHeadline? {
        var top: BoardSize? = null
        var best = 0
        for (size in BoardSize.values()) {
            val level = zombie.bestLevel(size)
            if (level > best) {
                top = size
                best = level
            }
        }
        return top?.let { ModeHeadline.ZombieBest(best, ZombieProgress.MAX_LEVEL, it) }
    }

    private fun sparkline(games: List<Entry>): ShareTrend = if (games.size < MIN_RATE_TREND) {
        ShareTrend.TooFew(games.size, MIN_RATE_TREND)
    } else {
        ShareTrend.Line(StatsMath.rollingShare(games, RATE_WINDOW, { it.x }, { it.game.won }))
    }

    /**
     * The last [limit] history games of [scope] (every game when null), newest first; for the "Ostatnie
     * gry" cards ([RECENT_SHORT] or [RECENT_GAMES]).
     */
    fun recentGames(limit: Int, scope: StatsScope? = null): List<GameRecord> {
        val games = if (scope == null) entries else scoped(scope)
        return games.takeLast(limit.coerceAtLeast(0)).map { it.game }.reversed()
    }

    // ---------------------------------------------------------------- board groups

    /**
     * Hardness levels (0..[BoardSize.HARD_LEVELS]) of [group] with games on [size], or on any size when
     * [size] is null; the other hardness chips are disabled. Walls do not matter here.
     */
    fun availableHardness(group: BoardGroup, size: BoardSize? = null): Set<Int> {
        val sizes = if (size == null) group.sizes else listOf(size)
        return (0..BoardSize.HARD_LEVELS).filter { h ->
            sizes.any { stats.totals(BoardFilter(hardness = h).key(group, it)).played > 0 }
        }.toSet()
    }

    /** Frozen tiers ([FrozenSpec.hard]) with games on [size], or on any size when [size] is null. */
    fun availableFrozenTiers(size: BoardSize? = null): Set<Boolean> {
        val sizes = if (size == null) BoardGroup.FROZEN.sizes else listOf(size)
        return listOf(false, true).filter { hard -> sizes.any { stats.frozenTotals(it, hard).played > 0 } }.toSet()
    }

    /** The "Plansze" table of [group] under [filter]: sizes whose row has games; empty means the empty state. */
    fun boardTable(group: BoardGroup, filter: BoardFilter): BoardTable {
        val rows = group.sizes.mapNotNull { size ->
            val key = filter.key(group, size)
            val t = stats.totals(key)
            if (t.played == 0) return@mapNotNull null
            BoardRow(
                size = size,
                key = key,
                played = t.played,
                wins = t.wins,
                winRate = t.winRate,
                medianMillis = StatsMath.recentMedian(timedMillis(gamesOf(group, filter, size))),
                bestMillis = t.bestTimeMillis,
            )
        }
        return BoardTable(rows, rows.sumOf { stats.totals(it.key).untimedWins })
    }

    /** The small multiples of the "Czas wygranej" card of [group] under [filter]; see [WinTimeCharts]. */
    fun winTimeCharts(group: BoardGroup, filter: BoardFilter): WinTimeCharts {
        val charts = ArrayList<WinTimeChart>()
        val tooFew = ArrayList<SizeCount>()
        for (row in boardTable(group, filter).rows) {
            val wins = timedWins(gamesOf(group, filter, row.size))
            if (wins.size >= MIN_TIME_TREND) {
                charts.add(winTimeChart(row.size, wins, row.bestMillis))
            } else {
                tooFew.add(SizeCount(row.size, wins.size))
            }
        }
        return WinTimeCharts(charts, tooFew)
    }

    /** The all-time card of [size] in [group] under [filter]. */
    fun sizeSummary(group: BoardGroup, filter: BoardFilter, size: BoardSize): SizeSummary {
        val key = filter.key(group, size)
        return SizeSummary(key, stats.totals(key), stats.help(key))
    }

    /** The big "Czas wygranej" chart of [size], or the note when it has fewer than [MIN_TIME_TREND] timed wins. */
    fun sizeWinTime(group: BoardGroup, filter: BoardFilter, size: BoardSize): SizeWinTime {
        val wins = timedWins(gamesOf(group, filter, size))
        if (wins.size < MIN_TIME_TREND) {
            return SizeWinTime.TooFew(wins.size, MIN_TIME_TREND, StatsMath.recentMedian(wins.map { it.game.timeMillis!! }))
        }
        return SizeWinTime.Chart(winTimeChart(size, wins, stats.totals(filter.key(group, size)).bestTimeMillis))
    }

    private fun winTimeChart(size: BoardSize, wins: List<Entry>, allTimeBest: Long?): WinTimeChart {
        val x: (Entry) -> Long = { it.x }
        val millis: (Entry) -> Long = { it.game.timeMillis!! }
        return WinTimeChart(
            size = size,
            wins = wins.map { TimePoint(it.x, millis(it)) },
            median = StatsMath.rollingMedian(wins, MEDIAN_WINDOW, x, millis),
            records = StatsMath.recordLine(wins, allTimeBest, x, millis),
            maxMillis = wins.maxOf(millis),
        )
    }

    /**
     * The log-scale "Równość tempa" strip of [group] under [filter]: one row per size of the table with
     * at least [MIN_STRIP] timed wins, over its last [STRIP_N]; null when no size has enough.
     */
    fun spread(group: BoardGroup, filter: BoardFilter): SpreadStrip? {
        val rows = boardTable(group, filter).rows.mapNotNull { row ->
            val millis = timedMillis(gamesOf(group, filter, row.size)).takeLast(STRIP_N)
            if (millis.size < MIN_STRIP) return@mapNotNull null
            SpreadRow(
                row.size,
                millis,
                StatsMath.median(millis)!!,
                StatsMath.quantile(millis, 0.25)!!,
                StatsMath.quantile(millis, 0.75)!!,
            )
        }
        return if (rows.isEmpty()) null else SpreadStrip(rows)
    }

    /**
     * Older vs recent strips of [size]: with n = min([STRIP_N], ⌊timed wins / 2⌋), the first n and the
     * last n timed wins of the history. Null with fewer than [MIN_PAIR] timed wins.
     */
    fun spreadPair(group: BoardGroup, filter: BoardFilter, size: BoardSize): SpreadPair? {
        val millis = timedMillis(gamesOf(group, filter, size))
        if (millis.size < MIN_PAIR) return null
        val n = minOf(STRIP_N, millis.size / 2)
        return SpreadPair(n, band(millis.take(n)), band(millis.takeLast(n)))
    }

    private fun band(millis: List<Long>) =
        SpreadBand(millis, StatsMath.median(millis)!!, StatsMath.quantile(millis, 0.25)!!, StatsMath.quantile(millis, 0.75)!!)

    /**
     * The hardness comparison of [group] ([BoardGroup.FREE] or [BoardGroup.ESSENCE]): per size with at
     * least two hardness rows (every board) played, one row per such hardness; [ComparisonRow.change]
     * against hardness 0 on the rows above it.
     */
    fun hardnessComparison(group: BoardGroup): List<ComparisonGroup> {
        require(group != BoardGroup.FROZEN) { "frozen puzzles have tiers, see tierComparison" }
        return group.sizes.mapNotNull { size ->
            val filters = (0..BoardSize.HARD_LEVELS).map { BoardFilter(hardness = it) }
            comparison(group, size, filters, base = BoardFilter())
        }
    }

    /**
     * The walls comparison of [group] at [hardness]: per size with both the row with walls and the row
     * without played, the walls row first; [ComparisonRow.change] of the walls row against the other.
     */
    fun wallsComparison(group: BoardGroup, hardness: Int): List<ComparisonGroup> {
        require(group != BoardGroup.FROZEN) { "frozen puzzles have no walls rows" }
        val withWalls = BoardFilter(hardness, walls = true)
        val without = BoardFilter(hardness, walls = false)
        return group.sizes.mapNotNull { size -> comparison(group, size, listOf(withWalls, without), base = without) }
    }

    /** "Zwykła i Trudna": per size with both tiers played, normal first; the hard row's change against normal. */
    fun tierComparison(): List<ComparisonGroup> {
        val normal = BoardFilter(hard = false)
        return BoardGroup.FROZEN.sizes.mapNotNull { size ->
            comparison(BoardGroup.FROZEN, size, listOf(normal, BoardFilter(hard = true)), base = normal)
        }
    }

    /** Rows of [filters] played on [size], or null with fewer than two; changes against [base]. */
    private fun comparison(group: BoardGroup, size: BoardSize, filters: List<BoardFilter>, base: BoardFilter): ComparisonGroup? {
        val played = filters.filter { stats.totals(it.key(group, size)).played > 0 }
        if (played.size < 2) return null
        val baseMedian = StatsMath.recentMedian(timedMillis(gamesOf(group, base, size)))
        val rows = played.map { f ->
            val t = stats.totals(f.key(group, size))
            val median = StatsMath.recentMedian(timedMillis(gamesOf(group, f, size)))
            val change = if (f != base && median != null && baseMedian != null && baseMedian > 0L) {
                median.toDouble() / baseMedian - 1.0
            } else {
                null
            }
            ComparisonRow(f.key(group, size), t.played, t.wins, t.winRate, median, change)
        }
        return ComparisonGroup(size, rows)
    }

    // ---------------------------------------------------------------- shared history cards

    /** The "Skuteczność i samodzielność" card over the history games of [scope]. */
    fun rateAndSelf(scope: StatsScope): RateAndSelf {
        val games = scoped(scope)
        val wins = games.filter { it.game.won }
        val rate = if (games.size < MIN_RATE_TREND) {
            ShareTrend.TooFew(games.size, MIN_RATE_TREND)
        } else {
            ShareTrend.Line(StatsMath.rollingShare(games, RATE_WINDOW, { it.x }, { it.game.won }))
        }
        val self = if (wins.size < MIN_SELF_TREND) {
            ShareTrend.TooFew(wins.size, MIN_SELF_TREND)
        } else {
            ShareTrend.Line(StatsMath.rollingShare(wins, SELF_WINDOW, { it.x }, { it.game.unassisted }))
        }
        return RateAndSelf(games.size, wins.size, rate, self)
    }

    /**
     * Loss timing over the lost games of [scope]: each loss with a time, divided by the typical win time
     * of its mode, size and hardness (walls ignored; tier for frozen puzzles; level for the campaign),
     * the median of every timed win of that kind in the history, which needs [MIN_TYPICAL] of them.
     * Below [MIN_LOSSES] such losses [LossTiming.TooFew]; from [MIN_LOSS_SPLIT] on older vs recent.
     */
    fun lossTiming(scope: StatsScope): LossTiming {
        val ratios = lossRatios(scope)
        if (ratios.size < MIN_LOSSES) return LossTiming.TooFew(ratios.size, MIN_LOSSES)
        if (ratios.size < MIN_LOSS_SPLIT) return LossTiming.All(ratios.size, StatsMath.lossBinShares(ratios))
        val half = ratios.size / 2
        return LossTiming.Split(
            half, StatsMath.lossBinShares(ratios.subList(0, half)),
            ratios.size - half, StatsMath.lossBinShares(ratios.subList(half, ratios.size)),
        )
    }

    /** Typical win time per [typicalKey]: the median of every timed win of it in the history, from [MIN_TYPICAL] wins. */
    private val typicalTimes: Map<Any, Long> by lazy {
        timedWins(entries).groupBy({ typicalKey(it.game.mode) }, { it.game.timeMillis!! })
            .filterValues { it.size >= MIN_TYPICAL }
            .mapValues { StatsMath.median(it.value)!! }
    }

    /** The losses of [scope] as shares of their typical win time, in history order. */
    internal fun lossRatios(scope: StatsScope): List<Double> = scoped(scope).mapNotNull { e ->
        val time = e.game.timeMillis
        if (e.game.won || time == null) return@mapNotNull null
        val typical = typicalTimes[typicalKey(e.game.mode)] ?: return@mapNotNull null
        if (typical <= 0L) null else time.toDouble() / typical
    }

    /** Mode, size and hardness of a free game ([GameMode.key], every board), size and tier of a frozen puzzle, the level id of a level. */
    private fun typicalKey(mode: GameMode): Any = if (mode is GameMode.Level) mode.levelId else mode.key

    // ---------------------------------------------------------------- campaign

    /** The "Gałęzie" table: branches with games, in [Branch] order. */
    fun branches(): List<BranchRow> = Branch.values().mapNotNull { branch ->
        val t = stats.totals(branch)
        if (t.played == 0) return@mapNotNull null
        val help = stats.help(branch)
        val fromHistory = help.games != t.played
        val share = if (!fromHistory) {
            if (t.wins > 0) (t.wins - help.assistedWins).toDouble() / t.wins else null
        } else {
            share(scoped(StatsScope.Levels(branch)).map { it.game }.filter { it.won }) { it.unassisted }
        }
        BranchRow(
            branch = branch,
            played = t.played,
            wins = t.wins,
            winRate = t.winRate,
            unassistedShare = share,
            unassistedFromHistory = fromHistory,
            completed = campaign.completedCount(branch),
            levelCount = Campaign.levels(branch).size,
        )
    }

    /**
     * The branch screen of [branch]: all-time totals and, from the history, one row per level number
     * played: tries, wins and the best timed win.
     */
    fun branchDetail(branch: Branch): BranchDetail {
        val byLevel = scoped(StatsScope.Levels(branch)).map { it.game }
            .groupBy { (it.mode as GameMode.Level).level.number }
        val maxTries = byLevel.values.maxOfOrNull { it.size } ?: 0
        val rows = byLevel.entries.sortedBy { it.key }.map { (number, games) ->
            LevelRow(
                number = number,
                tries = games.size,
                wins = games.count { it.won },
                bestMillis = games.filter { it.won }.mapNotNull { it.timeMillis }.minOrNull(),
                mostTried = games.size == maxTries && maxTries > MOST_TRIED_MIN,
            )
        }
        return BranchDetail(branch, stats.totals(branch), rows, Campaign.levels(branch).size)
    }

    // ---------------------------------------------------------------- zombie

    /** The zombie "Plansze" table: sizes with a game, in size order. */
    fun zombieRows(): List<ZombieRow> =
        BoardSize.values().map { ZombieRow(it, zombie.record(it)) }.filter { it.record.played > 0 }

    // ---------------------------------------------------------------- history access

    private fun gamesOf(group: BoardGroup, filter: BoardFilter, size: BoardSize?): List<Entry> =
        entries.filter { filter.matches(group, size, it.game.mode) }

    private fun scoped(scope: StatsScope): List<Entry> = when (scope) {
        is StatsScope.Boards -> gamesOf(scope.group, scope.filter, scope.size)
        is StatsScope.Levels -> entries.filter { e ->
            val mode = e.game.mode
            mode is GameMode.Level && (scope.branch == null || mode.level.branch == scope.branch)
        }
    }

    private fun timedWins(games: List<Entry>): List<Entry> = games.filter { it.game.won && it.game.timeMillis != null }

    private fun timedMillis(games: List<Entry>): List<Long> = timedWins(games).map { it.game.timeMillis!! }

    private fun share(games: List<GameRecord>, test: (GameRecord) -> Boolean): Double? =
        if (games.isEmpty()) null else games.count(test).toDouble() / games.size

    companion object {
        const val DAY_MILLIS = 86_400_000L

        /** Rolling median of win times, and the "mediana" cells: the last 10 timed wins. */
        const val MEDIAN_WINDOW = 10

        /** Rolling win rate and sparklines: the last 20 games. */
        const val RATE_WINDOW = 20

        /** Rolling share of wins without help: the last 20 wins. */
        const val SELF_WINDOW = 20

        /** Timed wins a win-time chart needs. */
        const val MIN_TIME_TREND = 15

        /** Games a win-rate line or sparkline needs. */
        const val MIN_RATE_TREND = 30

        /** Wins the line of wins without help needs. */
        const val MIN_SELF_TREND = 30

        /** Timed wins a median cell of a table needs. */
        const val MIN_TABLE_MEDIAN = 3

        /** Timed wins a typical time (loss timing) and the median of a mode headline need. */
        const val MIN_TYPICAL = 5

        /** Dots per row of the log strip. */
        const val STRIP_N = 30

        /** Timed wins a row of the log strip needs. */
        const val MIN_STRIP = 5

        /** Timed wins the older-vs-recent strips need. */
        const val MIN_PAIR = 20

        /** Timed losses the loss chart needs. */
        const val MIN_LOSSES = 10

        /** Timed losses from which the loss chart compares the older and the recent half. */
        const val MIN_LOSS_SPLIT = 40

        /** Pace headline: recent means the last 30 days. */
        const val PACE_DAYS = 30

        /** Pace headline: wins per side. */
        const val PACE_N = 10

        /** Pace headline: a change under 3 % either way counts as no change. */
        const val PACE_FLAT = 0.03

        /** Overview captions: the last 100 games / wins. */
        const val KPI_N = 100

        /** Earlier wins the "wcześniej" caption of [OverviewSummary.earlierUnassistedShare] needs. */
        const val MIN_EARLIER_WINS = 20

        /** Rows of the short "Ostatnie gry" card. */
        const val RECENT_SHORT = 5

        /** Rows of the long "Ostatnie gry" card. */
        const val RECENT_GAMES = 20

        /** A level row is bold ([LevelRow.mostTried]) only with more tries than this. */
        const val MOST_TRIED_MIN = 2

        /** Lower edges of the loss-timing bins, as shares of the typical time; the last bin is open. */
        val LOSS_BIN_EDGES: List<Double> = listOf(0.0, 0.25, 0.5, 0.75, 1.0)

        /** Tick candidates of the log strip: 0:15, 0:30, 1, 2, 5, 10, 20, 30 and 60 minutes. */
        val SPREAD_TICKS_MILLIS: List<Long> =
            listOf(15L, 30L, 60L, 120L, 300L, 600L, 1200L, 1800L, 3600L).map { it * 1000L }
    }
}
