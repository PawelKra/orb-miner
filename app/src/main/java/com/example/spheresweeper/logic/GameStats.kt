package com.example.spheresweeper.logic

/**
 * Which games the statistics add up together: free games of one [BoardSize] and hardness, free games of
 * one size and hardness in the "Esencja" mode, levels of one campaign [Branch] or frozen puzzles of one
 * [BoardSize]. The free rows come twice: once for every board ([FreeSize.walls] null) and once per
 * boards with and without walls.
 */
sealed class StatsKey {
    /**
     * Free games of [size] on boards of [hardness] ([FreeGameSpec.hardness]); each hardness is a row of
     * its own, so hard boards never set the records of plain ones. [walls] null is the row of every
     * board of the size and hardness, the row kept before boards with and without walls had rows of
     * their own; true and false are those rows.
     */
    data class FreeSize(val size: BoardSize, val hardness: Int = 0, val walls: Boolean? = null) : StatsKey() {
        init {
            require(hardness in 0..BoardSize.HARD_LEVELS) { "hardness $hardness outside 0..${BoardSize.HARD_LEVELS}" }
        }
    }

    /**
     * Free games of [size] and [hardness] played with the autopilot of the "Esencja" mode; kept apart
     * from [FreeSize]. [walls] as in [FreeSize].
     */
    data class EssenceSize(val size: BoardSize, val hardness: Int = 0, val walls: Boolean? = null) : StatsKey() {
        init {
            require(hardness in 0..BoardSize.HARD_LEVELS) { "hardness $hardness outside 0..${BoardSize.HARD_LEVELS}" }
        }
    }

    /** Levels of [branch]; [Branch.TRUNK] counts as a branch of its own. */
    data class CampaignBranch(val branch: Branch) : StatsKey()

    /**
     * Frozen puzzles ([FrozenPuzzle]) of [size]; kept apart from the free games of the same size. The
     * hard tier ([hard], [FrozenSpec.hard]) has a row of its own.
     */
    data class FrozenSize(val size: BoardSize, val hard: Boolean = false) : StatsKey()
}

/** What a finished game was played on. */
sealed class GameMode {
    /** Statistics row the game counts in; for a free game the row of every board of its size. */
    abstract val key: StatsKey

    /** Every statistics row the game counts in: [key], and for a free game the row of its walls. */
    open val keys: List<StatsKey> get() = listOf(key)

    /**
     * A free game of [size]. [seed] is the seed the board was built from, [rooms] the room count the
     * board was built with (0 for an open board) and [walls] whether walls were on. As in
     * [FreeGameSpec], a board without walls has no rooms. [generator] is [FreeGameSpec.generator];
     * games stored without it were built with [FreeGameSpec.GENERATOR_ORIGINAL]. [essence] marks a game
     * of the "Esencja" mode, which counts in its own statistics row ([StatsKey.EssenceSize]).
     * [hardness] is [FreeGameSpec.hardness], with the same rules: above 0 exactly when [generator] is
     * a hard version ([FreeGameSpec.isHardGenerator]), and only on a size with [BoardSize.supportsHard].
     * Each hardness counts in a row of its own.
     */
    data class Free(
        val size: BoardSize,
        val seed: Long,
        val rooms: Int,
        val walls: Boolean,
        val generator: Int = FreeGameSpec.GENERATOR_ORIGINAL,
        val essence: Boolean = false,
        val hardness: Int = 0,
    ) : GameMode() {
        init {
            require(rooms >= 0) { "negative room count $rooms" }
            require(walls || rooms == 0) { "a board without walls has no rooms, got $rooms" }
            require(generator in FreeGameSpec.GENERATOR_ORIGINAL..FreeGameSpec.LATEST_GENERATOR) {
                "unknown generator version $generator"
            }
            require(hardness in 0..BoardSize.HARD_LEVELS) { "hardness $hardness outside 0..${BoardSize.HARD_LEVELS}" }
            require((hardness > 0) == FreeGameSpec.isHardGenerator(generator)) {
                "hardness $hardness does not go with generator version $generator"
            }
            require(hardness == 0 || size.supportsHard) { "$size has no hard boards" }
        }

        override val key: StatsKey
            get() = if (essence) StatsKey.EssenceSize(size, hardness) else StatsKey.FreeSize(size, hardness)

        /** Row of the boards with or without walls, as [walls], of the same mode, size and hardness. */
        val wallsKey: StatsKey
            get() = if (essence) {
                StatsKey.EssenceSize(size, hardness, walls)
            } else {
                StatsKey.FreeSize(size, hardness, walls)
            }

        override val keys: List<StatsKey> get() = listOf(key, wallsKey)
    }

    /** A campaign level, by its [LevelSpec.id]; the id must name a level of [Campaign]. */
    data class Level(val levelId: String) : GameMode() {
        val level: LevelSpec = requireNotNull(Campaign.byId(levelId)) { "unknown level id $levelId" }

        override val key: StatsKey get() = StatsKey.CampaignBranch(level.branch)
    }

    /**
     * A frozen puzzle of [size]. [seed], [walls], [generation] and [hard] are those of its [FrozenSpec]
     * ([spec]), from which [FrozenPuzzle.build] builds the same puzzle again, with the same rules; games
     * stored without the generation were built with [FrozenSpec.GENERATION_ORIGINAL]. The hard tier
     * counts in a row of its own.
     */
    data class Frozen(
        val size: BoardSize,
        val seed: Long,
        val walls: Boolean,
        val generation: Int = FrozenSpec.GENERATION_ORIGINAL,
        val hard: Boolean = false,
    ) : GameMode() {
        /** The spec of the puzzle; checks [generation] and [hard] on construction. */
        val spec: FrozenSpec = FrozenSpec(size, seed, walls, generation, hard)

        override val key: StatsKey get() = StatsKey.FrozenSize(size, hard)

        companion object {
            /** The mode of a puzzle of [spec]. */
            fun of(spec: FrozenSpec): Frozen = Frozen(spec.size, spec.seed, spec.walls, spec.generation, spec.hard)
        }
    }
}

/**
 * One finished game, won or lost; a game left after the player's first move counts as lost
 * ([AbandonedGame]). [finishedAt] is the wall-clock time of the end in epoch milliseconds, [timeMillis]
 * the time the game took, [livesLost] the mines that went off ([MinesweeperBoard.detonatedCount]) and
 * [hintsUsed] the hints the player took. [timeMillis] is null for a game with no time of the player's
 * own: an Essence game the autopilot finished before the player made a move. Such a game counts as
 * played (and as won) but never in a best or average time.
 */
data class GameRecord(
    val finishedAt: Long,
    val mode: GameMode,
    val won: Boolean,
    val timeMillis: Long?,
    val livesLost: Int,
    val hintsUsed: Int,
) {
    init {
        require(finishedAt >= 0L) { "negative finish time $finishedAt" }
        require(timeMillis == null || timeMillis >= 0L) { "negative game time $timeMillis" }
        require(livesLost >= 0) { "negative lives lost $livesLost" }
        require(hintsUsed >= 0) { "negative hints used $hintsUsed" }
    }

    /**
     * True when the player took no hint and lost no life. A win that is not counts in
     * [HelpTotals.assistedWins]; for the best and average times it counts like any other win.
     */
    val unassisted: Boolean get() = livesLost == 0 && hintsUsed == 0
}

/**
 * A game the player leaves before it ends: a restart, another game or another screen. Once the player
 * has made a move, such a game counts as lost, so leaving never saves a record or a streak; before the
 * first move leaving costs nothing.
 */
object AbandonedGame {
    /**
     * True when leaving a game counts it as lost: it is still in play ([inPlay]), the player has moved
     * in it ([playerMoved]) and it is not recorded yet ([recorded]).
     */
    fun countsAsLoss(inPlay: Boolean, playerMoved: Boolean, recorded: Boolean): Boolean =
        inPlay && playerMoved && !recorded

    /** The lost game recorded for a game of [mode] left at [finishedAt] after [timeMillis]. */
    fun record(mode: GameMode, finishedAt: Long, timeMillis: Long?, livesLost: Int, hintsUsed: Int): GameRecord =
        GameRecord(finishedAt, mode, won = false, timeMillis = timeMillis, livesLost = livesLost, hintsUsed = hintsUsed)
}

/**
 * Running totals of one [StatsKey] over every game ever recorded for it.
 *
 * [played], [wins], [bestTimeMillis], [winTimeSumMillis], [currentStreak], [bestStreak] and
 * [untimedWins] are stored; [winRate] and [averageWinMillis] are computed from them. [currentStreak]
 * counts the wins since the last loss of this key (games of other keys do not break it), [bestStreak]
 * the longest such run. [add] saturates: the counters stop at [Int.MAX_VALUE] and [winTimeSumMillis] at
 * [Long.MAX_VALUE], so no total turns negative.
 */
data class StatsTotals(
    val played: Int = 0,
    val wins: Int = 0,
    /** Shortest timed won game in milliseconds, or null before the first timed win. */
    val bestTimeMillis: Long? = null,
    /** Sum of the times of all timed won games, for [averageWinMillis]. */
    val winTimeSumMillis: Long = 0L,
    val currentStreak: Int = 0,
    val bestStreak: Int = 0,
    /**
     * Wins without a time ([GameRecord.timeMillis] null), part of [wins]. They count for [winRate] and
     * the streaks, but not for [bestTimeMillis] or [averageWinMillis].
     */
    val untimedWins: Int = 0,
) {
    /** Share of won games in 0..1, or null before the first game. */
    val winRate: Double? get() = if (played > 0) wins.toDouble() / played else null

    /** Wins with a time, those [bestTimeMillis] and [averageWinMillis] are taken over; see [untimedWins]. */
    val timedWins: Int get() = wins - untimedWins

    /** Mean time of the timed won games in milliseconds, or null before the first timed win. */
    val averageWinMillis: Long? get() = if (timedWins > 0) winTimeSumMillis / timedWins else null

    /**
     * Totals after one more game. [timeMillis] null means a game without a time: a win then counts as
     * played, won and in the streaks, but leaves the best time and the time sum alone. A negative
     * [timeMillis] counts as 0.
     */
    fun add(won: Boolean, timeMillis: Long?): StatsTotals {
        if (!won) return copy(played = increment(played), currentStreak = 0)
        val streak = increment(currentStreak)
        if (timeMillis == null) {
            return copy(
                played = increment(played),
                wins = increment(wins),
                untimedWins = increment(untimedWins),
                currentStreak = streak,
                bestStreak = maxOf(bestStreak, streak),
            )
        }
        val time = timeMillis.coerceAtLeast(0L)
        return copy(
            played = increment(played),
            wins = increment(wins),
            bestTimeMillis = bestTimeMillis?.let { minOf(it, time) } ?: time,
            winTimeSumMillis = if (winTimeSumMillis > Long.MAX_VALUE - time) Long.MAX_VALUE else winTimeSumMillis + time,
            currentStreak = streak,
            bestStreak = maxOf(bestStreak, streak),
        )
    }

    /** True when some sequence of games gives these totals; [GameStats.parse] skips the others. */
    internal val isConsistent: Boolean
        get() = played >= 0 && wins in 0..played && untimedWins in 0..wins && winTimeSumMillis >= 0L &&
            (timedWins == 0) == (bestTimeMillis == null) && (bestTimeMillis ?: 0L) >= 0L &&
            bestStreak in 0..wins && currentStreak in 0..bestStreak

    companion object {
        val EMPTY = StatsTotals()

        private fun increment(count: Int): Int = if (count == Int.MAX_VALUE) count else count + 1
    }
}

/**
 * How much help the games of one [StatsKey] took: over [games] games, [assistedWins] wins with a hint
 * or a lost life (not [GameRecord.unassisted]), [hintsUsed] hints and [livesLost] lives in all.
 *
 * [games] can be fewer than [StatsTotals.played] of the same key: statistics written before these totals
 * were kept get them counted from [GameStats.history], which holds only the last games, so they cover
 * the last [games] games of the key ([GameStats.help]). [add] saturates: every field stops at
 * [Int.MAX_VALUE], so none turns negative.
 */
data class HelpTotals(
    val games: Int = 0,
    val assistedWins: Int = 0,
    val hintsUsed: Int = 0,
    val livesLost: Int = 0,
) {
    /** Totals after one more [game], won or lost. */
    fun add(game: GameRecord): HelpTotals = HelpTotals(
        games = plus(games, 1),
        assistedWins = if (game.won && !game.unassisted) plus(assistedWins, 1) else assistedWins,
        hintsUsed = plus(hintsUsed, game.hintsUsed),
        livesLost = plus(livesLost, game.livesLost),
    )

    /** True when some sequence of at least one game gives these totals; [GameStats.parse] skips the others. */
    internal val isConsistent: Boolean
        get() = games > 0 && assistedWins in 0..games && hintsUsed >= 0 && livesLost >= 0

    companion object {
        val EMPTY = HelpTotals()

        private fun plus(count: Int, more: Int): Int = if (count > Int.MAX_VALUE - more) Int.MAX_VALUE else count + more
    }
}

/**
 * The player's statistics. Immutable; [add] returns a new value.
 *
 * - [history]: the last [MAX_HISTORY] finished games, oldest first, for views of single games.
 * - totals per [StatsKey] ([totals]): every aggregate the statistics show. They are kept apart from
 *   [history] and only grow, so games played, wins, best time, average winning time and both streaks
 *   stay right after old games drop out of [history]. No aggregate is computed from [history], except
 *   the rows of boards with and without walls of statistics written before those rows existed, and
 *   the rows [parse] counts again under the rule of every timed win (below).
 * - help per [StatsKey] ([help]): the wins with a hint or a lost life and the hints and lives the games
 *   took ([HelpTotals]). They grow with every game like the totals. Statistics written before they were
 *   kept get them counted from [history], which may hold fewer games of the key than it has played;
 *   [HelpTotals.games] says how many.
 *
 * A free game counts twice: in the row of every board of its size, hardness and mode ([GameMode.key])
 * and in the row of its walls ([GameMode.Free.wallsKey]). The row of every board keeps the rules it
 * always had, so versions that know only it go on counting the same way. The rows of walls start
 * empty, but when the [history] still holds every game of a row of every board, they are counted from
 * those games (the first [add] stores them); otherwise the games before them stay counted only in the
 * row of every board ([earlierGames]).
 *
 * Every row counts every won game with a time ([GameRecord.timeMillis] not null) in its best and
 * average times, with a hint or a lost life or not. Version 0.8.1 counted the wins with a hint or a
 * lost life ([GameRecord.unassisted] false) in the rows of walls, of the campaign branches and of the
 * frozen puzzles as wins without a time. Text without the entry `R,1` (below) was written by such a
 * version or an earlier one, so [parse] counts each of those rows again from [history] when [history]
 * still holds every game of the row; a row with games beyond [history] stays as it was stored.
 *
 * [serialize] and [parse] turn the statistics into one String and back, for simple key-value storage.
 * Entries are separated by ";" and fields by ",". The first entry is the format version, `V,1`, and
 * the second `R,1`: the rows of these statistics count every timed win in their times. Then:
 * - totals: `T,F,<BoardSize>`, `T,E,<BoardSize>` (the "Esencja" mode), `T,C,<Branch>` or
 *   `T,Z,<BoardSize>` (frozen puzzles), followed by played, wins, best time ([NO_VALUE] before the first
 *   timed win), sum of winning times, current streak and best streak, and then the untimed wins
 *   ([StatsTotals.untimedWins]) only when there are any. The rows of hard boards
 *   ([StatsKey.FreeSize.hardness] above 0) are `T,FH,<BoardSize>,<hardness>` and
 *   `T,EH,<BoardSize>,<hardness>` followed by the same values. The rows of boards with and without
 *   walls ([StatsKey.FreeSize.walls] not null), of any hardness, are `T,FW,<BoardSize>,<hardness>,<walls 1/0>`
 *   and `T,EW,<BoardSize>,<hardness>,<walls 1/0>` followed by the same values;
 * - help: `H` and the same key fields as the totals of the key (for example `H,FW,<BoardSize>,<hardness>,<walls 1/0>`),
 *   followed by [HelpTotals.games], [HelpTotals.assistedWins], [HelpTotals.hintsUsed] and
 *   [HelpTotals.livesLost]; only for keys with stored totals;
 * - games, oldest first: `G,<finishedAt>,<won 1/0>,<timeMillis>,<livesLost>,<hintsUsed>`, followed by
 *   `F,<BoardSize>,<seed>,<rooms>,<walls 1/0>` for a free game, `E` and the same fields for a free game
 *   of the "Esencja" mode, `L,<level id>` for a campaign level or `Z,<BoardSize>,<seed>,<walls 1/0>` for
 *   a frozen puzzle. A free game (`F` or `E`) built with another [GameMode.Free.generator] than
 *   [FreeGameSpec.GENERATOR_ORIGINAL] has that version as one more field,
 *   `F,<BoardSize>,<seed>,<rooms>,<walls 1/0>,<generator>`, and a hard board ([GameMode.Free.hardness]
 *   above 0) its hardness after that, `F,<BoardSize>,<seed>,<rooms>,<walls 1/0>,<generator>,<hardness>`.
 * A version that does not know the tag `E` or `Z` skips those entries, so the modes never mix. Versions
 * from before hard boards skip their rows and games too: the totals have one field more and the games
 * one field more than such a version accepts. Versions from before the rows of walls skip those rows
 * (two fields more than a plain row) and keep counting the row of every board. A game without a time ([GameRecord.timeMillis] null) has
 * [NO_VALUE] as its time; versions from before such games skip it, and the totals row with untimed wins.
 * Every version skips entries of a tag it does not know, so earlier versions read text with `R` and `H`
 * entries as before and drop those entries when they write the statistics again: the next [parse] then
 * counts the rows again and the help from [history].
 */
class GameStats private constructor(
    val history: List<GameRecord>,
    private val totalsByKey: Map<StatsKey, StatsTotals>,
    private val helpByKey: Map<StatsKey, HelpTotals>,
) {
    /**
     * Rows of boards with and without walls counted from [history], for each row of every board that has
     * neither of them stored and whose games are all still in [history]; see [splitFromHistory].
     */
    private val historySplit: Map<StatsKey, StatsTotals> by lazy { splitFromHistory(history, totalsByKey) }

    /**
     * Help counted from [history] for each key with totals, stored or in [historySplit], but without
     * stored help; see [helpFromHistory].
     */
    private val historyHelp: Map<StatsKey, HelpTotals> by lazy {
        helpFromHistory(history, totalsByKey + historySplit, helpByKey.keys)
    }

    /** True before the first recorded game. */
    val isEmpty: Boolean get() = totalsByKey.values.none { it.played > 0 }

    /** Totals of [key]; [StatsTotals.EMPTY] when no game of it was recorded. */
    fun totals(key: StatsKey): StatsTotals = totalsByKey[key] ?: historySplit[key] ?: StatsTotals.EMPTY

    /**
     * Totals of the free games of [size] on boards of [hardness] ([FreeGameSpec.hardness]): of every
     * board when [walls] is null, otherwise of the boards with ([walls] true) or without walls.
     */
    fun totals(size: BoardSize, hardness: Int = 0, walls: Boolean? = null): StatsTotals =
        totals(StatsKey.FreeSize(size, hardness, walls))

    /** Totals of the "Esencja" games of [size] on boards of [hardness], [walls] as in [totals]. */
    fun essenceTotals(size: BoardSize, hardness: Int = 0, walls: Boolean? = null): StatsTotals =
        totals(StatsKey.EssenceSize(size, hardness, walls))

    /** [essenceTotals] when [essence], [totals] of the free games otherwise. */
    fun freeTotals(size: BoardSize, essence: Boolean, hardness: Int = 0, walls: Boolean? = null): StatsTotals =
        if (essence) essenceTotals(size, hardness, walls) else totals(size, hardness, walls)

    /**
     * Games of the row of every board of [size], [essence] and [hardness] that neither the row of boards
     * with walls nor the one without counts: games from before those rows, which the history no longer
     * holds. 0 when the rows of walls count every game.
     */
    fun earlierGames(size: BoardSize, essence: Boolean, hardness: Int = 0): Int {
        val all = freeTotals(size, essence, hardness).played.toLong()
        val split = freeTotals(size, essence, hardness, walls = true).played.toLong() +
            freeTotals(size, essence, hardness, walls = false).played
        return (all - split).coerceIn(0L, Int.MAX_VALUE.toLong()).toInt()
    }

    /**
     * Games played over every key, a free game once, for comparing two sets of statistics. The rows of
     * boards with and without walls repeat games of the rows of every board and are left out.
     */
    val gamesPlayed: Long get() = totalsByKey.filterKeys { !isWallsRow(it) }.values.sumOf { it.played.toLong() }

    fun totals(branch: Branch): StatsTotals = totals(StatsKey.CampaignBranch(branch))

    /** Totals of the frozen puzzles of [size], of the hard tier when [hard]. */
    fun frozenTotals(size: BoardSize, hard: Boolean = false): StatsTotals = totals(StatsKey.FrozenSize(size, hard))

    /**
     * Help the games of [key] took; [HelpTotals.EMPTY] when no game of it was recorded. Its
     * [HelpTotals.games] is below [StatsTotals.played] of [totals] when the help was counted from a
     * [history] that no longer holds every game of the key: it then covers the last [HelpTotals.games]
     * games.
     */
    fun help(key: StatsKey): HelpTotals = helpByKey[key] ?: historyHelp[key] ?: HelpTotals.EMPTY

    /** Help of the free games of [size], of the "Esencja" mode when [essence], [hardness] and [walls] as in [freeTotals]. */
    fun freeHelp(size: BoardSize, essence: Boolean, hardness: Int = 0, walls: Boolean? = null): HelpTotals =
        help(if (essence) StatsKey.EssenceSize(size, hardness, walls) else StatsKey.FreeSize(size, hardness, walls))

    /** Help of the levels of [branch]. */
    fun help(branch: Branch): HelpTotals = help(StatsKey.CampaignBranch(branch))

    /** Help of the frozen puzzles of [size], of the hard tier when [hard]. */
    fun frozenHelp(size: BoardSize, hard: Boolean = false): HelpTotals = help(StatsKey.FrozenSize(size, hard))

    /** The last [limit] games of [history], newest first; none for a [limit] below 1. */
    fun recentGames(limit: Int): List<GameRecord> = history.takeLast(limit.coerceAtLeast(0)).reversed()

    /**
     * Statistics with [game] added at the end: the totals and the help of its keys ([GameMode.keys])
     * grow, and the oldest game beyond [MAX_HISTORY] drops out. Rows of walls and help counted from the
     * history are stored first, before the history can drop the games they come from.
     */
    fun add(game: GameRecord): GameStats {
        val updated = HashMap(totalsByKey)
        updated.putAll(historySplit)
        val help = HashMap(helpByKey)
        help.putAll(historyHelp)
        for (key in game.mode.keys) {
            updated[key] = (updated[key] ?: StatsTotals.EMPTY).add(game.won, game.timeMillis)
            help[key] = (help[key] ?: HelpTotals.EMPTY).add(game)
        }
        val kept = if (history.size >= MAX_HISTORY) history.subList(history.size - MAX_HISTORY + 1, history.size) else history
        return GameStats(kept + game, updated, help)
    }

    /**
     * Statistics whose best time of each free-game size is at most its time in [bestTimes]. Only sizes
     * with a win (a best time) change, since a best time needs a won game; the history and every other
     * total stay. Returns this same instance when no best time drops. Only the rows of plain boards
     * (hardness 0) take part: [bestTimes] are the menu's per-size records, which hard boards never set.
     */
    fun withBestTimesAtMost(bestTimes: Map<BoardSize, Long>): GameStats {
        val updated = HashMap(totalsByKey)
        var changed = false
        for ((size, millis) in bestTimes) {
            val key = StatsKey.FreeSize(size)
            val t = totalsByKey[key] ?: continue
            val best = t.bestTimeMillis ?: continue
            if (millis < 0L || millis >= best) continue
            updated[key] = t.copy(bestTimeMillis = millis)
            changed = true
        }
        return if (changed) GameStats(history, updated, helpByKey) else this
    }

    /**
     * Best time per free-game size on plain boards (hardness 0) over both places a record is kept: the
     * best times of these statistics and [bestTimes], the per-size records the menu shows (wins from
     * before the statistics existed are only there). Where both have a time the shorter one counts; a
     * time that is not positive is no record and is left out. A size without any record has no entry.
     *
     * Together with [withBestTimesAtMost] this brings both places to the same records:
     * `merged = stats.bestTimesMergedWith(bestTimes)`, then `stats.withBestTimesAtMost(merged)` and
     * `merged` as the menu's best times. Doing it again changes nothing.
     */
    fun bestTimesMergedWith(bestTimes: Map<BoardSize, Long>): Map<BoardSize, Long> {
        val result = HashMap<BoardSize, Long>()
        for (size in BoardSize.values()) {
            val own = totals(size).bestTimeMillis?.takeIf { it > 0L }
            val other = bestTimes[size]?.takeIf { it > 0L }
            val best = if (own != null && other != null) minOf(own, other) else own ?: other
            if (best != null) result[size] = best
        }
        return result
    }

    fun serialize(): String {
        val entries = ArrayList<String>(2 + totalsByKey.size + helpByKey.size + history.size)
        entries.add(fields(VERSION_TAG, VERSION))
        entries.add(fields(TIMES_TAG, ALL_WINS_TIMED))
        for ((key, t) in totalsByKey.entries.sortedBy { keyOrder(it.key) }) {
            val values = listOf(
                t.played, t.wins, t.bestTimeMillis ?: NO_VALUE, t.winTimeSumMillis, t.currentStreak, t.bestStreak,
            ) + if (t.untimedWins > 0) listOf(t.untimedWins) else emptyList()
            entries.add((listOf(TOTALS_TAG) + keyFields(key) + values).joinToString(FIELD_SEPARATOR))
        }
        for ((key, h) in helpByKey.entries.sortedBy { keyOrder(it.key) }) {
            val values = listOf(h.games, h.assistedWins, h.hintsUsed, h.livesLost)
            entries.add((listOf(HELP_TAG) + keyFields(key) + values).joinToString(FIELD_SEPARATOR))
        }
        for (game in history) {
            val head = listOf(
                GAME_TAG, game.finishedAt, flag(game.won), game.timeMillis ?: NO_VALUE, game.livesLost, game.hintsUsed,
            )
            entries.add((head + modeFields(game.mode)).joinToString(FIELD_SEPARATOR))
        }
        return entries.joinToString(ENTRY_SEPARATOR)
    }

    override fun equals(other: Any?): Boolean =
        other is GameStats && other.history == history && other.totalsByKey == totalsByKey &&
            other.helpByKey == helpByKey

    override fun hashCode(): Int = 31 * (31 * history.hashCode() + totalsByKey.hashCode()) + helpByKey.hashCode()

    override fun toString(): String = "GameStats(${serialize()})"

    companion object {
        /** Finished games kept in [history]; older ones drop out, their totals stay. */
        const val MAX_HISTORY = 2000

        /** Format version [serialize] writes and [parse] reads. */
        const val VERSION = 1

        /**
         * Value of the `R` entry [serialize] writes: every row counts every timed win in its times. Text
         * without it gets those rows counted again from the history in [parse].
         */
        private const val ALL_WINS_TIMED = 1

        /** Field written for a missing best time. */
        const val NO_VALUE = "-"

        private const val ENTRY_SEPARATOR = ";"
        private const val FIELD_SEPARATOR = ","
        private const val VERSION_TAG = "V"
        private const val TIMES_TAG = "R"
        private const val TOTALS_TAG = "T"
        private const val HELP_TAG = "H"
        private const val GAME_TAG = "G"
        private const val FREE_TAG = "F"
        private const val ESSENCE_TAG = "E"
        private const val CAMPAIGN_TAG = "C"
        private const val LEVEL_TAG = "L"
        private const val FROZEN_TAG = "Z"
        private const val HARD_FROZEN_TAG = "ZH"
        private const val HARD_FREE_TAG = "FH"
        private const val HARD_ESSENCE_TAG = "EH"
        private const val WALLS_FREE_TAG = "FW"
        private const val WALLS_ESSENCE_TAG = "EW"

        val EMPTY = GameStats(emptyList(), emptyMap(), emptyMap())

        /**
         * Reads the output of [serialize]. Never throws.
         * - Null or blank text, or text whose first entry is not the version marker of [VERSION],
         *   gives [EMPTY]: a newer or unknown format is not guessed at.
         * - Entries with an unknown tag, board size, branch or level id, a wrong field count, a field
         *   that is not a number or out of its type's range, a negative value, a free game with rooms
         *   but no walls, a hardness [GameMode.Free] or [StatsKey.FreeSize] does not allow, totals of
         *   no games, or totals no sequence of games gives are skipped.
         * - When a key has totals or help twice, the last ones count.
         * - Without the entry `R,1` ([ALL_WINS_TIMED]), each stored row of walls, campaign branch or
         *   frozen size whose games the kept history holds all of ([StatsTotals.played] of them) is
         *   counted again from those games, so every timed win counts in its times; see [timedByAllWins].
         * - A key with games in the history but no usable totals gets totals counted from those games;
         *   the rows of boards with and without walls are counted from the history only as [totals]
         *   tells.
         * - Help of a key without totals, stored or counted from the history, is skipped, and so is
         *   help of more games than its totals have played or of more assisted wins than its totals
         *   have wins. A key with totals but no usable help gets it counted from the history ([help]).
         * - Beyond [MAX_HISTORY] games only the last ones are kept.
         */
        fun parse(text: String?): GameStats {
            if (text.isNullOrBlank()) return EMPTY
            val entries = text.split(ENTRY_SEPARATOR).map { entry -> entry.split(FIELD_SEPARATOR).map { it.trim() } }
            if (entries.first() != listOf(VERSION_TAG, VERSION.toString())) return EMPTY
            val totals = HashMap<StatsKey, StatsTotals>()
            val help = HashMap<StatsKey, HelpTotals>()
            val history = ArrayList<GameRecord>()
            var allWinsTimed = false
            for (fields in entries.drop(1)) {
                when (fields[0]) {
                    TIMES_TAG -> if (fields == listOf(TIMES_TAG, ALL_WINS_TIMED.toString())) allWinsTimed = true
                    TOTALS_TAG -> parseTotals(fields)?.let { (key, t) -> totals[key] = t }
                    HELP_TAG -> parseHelp(fields)?.let { (key, h) -> help[key] = h }
                    GAME_TAG -> parseGame(fields)?.let { history.add(it) }
                }
            }
            val kept = if (history.size > MAX_HISTORY) history.subList(history.size - MAX_HISTORY, history.size).toList() else history
            if (!allWinsTimed) totals.putAll(timedByAllWins(kept, totals))
            val keysWithoutTotals = history.map { it.mode.key }.filter { it !in totals }.toSet()
            for (key in keysWithoutTotals) {
                totals[key] = history.filter { it.mode.key == key }
                    .fold(StatsTotals.EMPTY) { t, game -> t.add(game.won, game.timeMillis) }
            }
            help.entries.removeAll { (key, h) ->
                val t = totals[key]
                t == null || h.games > t.played || h.assistedWins > t.wins
            }
            if (totals.isEmpty() && history.isEmpty()) return EMPTY
            return GameStats(kept, totals, help)
        }

        /**
         * Fields of [keyFields] a key of [kind] has: the kind and the name, for the rows of hard boards
         * their hardness, and for the rows of walls the hardness and the walls.
         */
        private fun keySize(kind: String): Int = when (kind) {
            HARD_FREE_TAG, HARD_ESSENCE_TAG -> 3
            WALLS_FREE_TAG, WALLS_ESSENCE_TAG -> 4
            else -> 2
        }

        private fun parseTotals(fields: List<String>): Pair<StatsKey, StatsTotals>? {
            if (fields.size < 2) return null
            val keySize = keySize(fields[1])
            // Six values, and a seventh, the untimed wins, only when there are any.
            if (fields.size != 1 + keySize + 6 && fields.size != 1 + keySize + 7) return null
            val key = parseKey(fields.subList(1, 1 + keySize)) ?: return null
            val v = fields.subList(1 + keySize, fields.size)
            val played = v[0].toIntOrNull() ?: return null
            val wins = v[1].toIntOrNull() ?: return null
            val best = if (v[2] == NO_VALUE) null else v[2].toLongOrNull() ?: return null
            val sum = v[3].toLongOrNull() ?: return null
            val current = v[4].toIntOrNull() ?: return null
            val bestStreak = v[5].toIntOrNull() ?: return null
            val untimed = if (v.size == 7) {
                v[6].toIntOrNull()?.takeIf { it > 0 } ?: return null
            } else {
                0
            }
            val totals = StatsTotals(played, wins, best, sum, current, bestStreak, untimed)
            return if (totals.played > 0 && totals.isConsistent) key to totals else null
        }

        /**
         * Reads an `H` entry: the key fields as in a totals entry, then games, assisted wins, hints used
         * and lives lost. Null for a wrong field count, a value that is not an Int, or help no sequence of
         * games gives ([HelpTotals.isConsistent]).
         */
        private fun parseHelp(fields: List<String>): Pair<StatsKey, HelpTotals>? {
            if (fields.size < 2) return null
            val keySize = keySize(fields[1])
            if (fields.size != 1 + keySize + 4) return null
            val key = parseKey(fields.subList(1, 1 + keySize)) ?: return null
            val v = fields.subList(1 + keySize, fields.size).map { it.toIntOrNull() ?: return null }
            val help = HelpTotals(games = v[0], assistedWins = v[1], hintsUsed = v[2], livesLost = v[3])
            return if (help.isConsistent) key to help else null
        }

        /** Reads the fields of [keyFields]; null for an unknown kind, name or a hardness not allowed. */
        private fun parseKey(fields: List<String>): StatsKey? {
            val name = fields[1]
            return when (fields[0]) {
                FREE_TAG -> sizeNamed(name)?.let { StatsKey.FreeSize(it) }
                ESSENCE_TAG -> sizeNamed(name)?.let { StatsKey.EssenceSize(it) }
                CAMPAIGN_TAG -> Branch.values().firstOrNull { it.name == name }?.let { StatsKey.CampaignBranch(it) }
                FROZEN_TAG -> sizeNamed(name)?.let { StatsKey.FrozenSize(it) }
                HARD_FROZEN_TAG -> sizeNamed(name)?.let { StatsKey.FrozenSize(it, hard = true) }
                HARD_FREE_TAG, HARD_ESSENCE_TAG -> {
                    val size = sizeNamed(name) ?: return null
                    val hardness = fields[2].toIntOrNull() ?: return null
                    if (!isHardness(size, hardness)) return null
                    if (fields[0] == HARD_FREE_TAG) {
                        StatsKey.FreeSize(size, hardness)
                    } else {
                        StatsKey.EssenceSize(size, hardness)
                    }
                }
                WALLS_FREE_TAG, WALLS_ESSENCE_TAG -> {
                    val size = sizeNamed(name) ?: return null
                    val hardness = fields[2].toIntOrNull() ?: return null
                    if (hardness != 0 && !isHardness(size, hardness)) return null
                    val walls = parseFlag(fields[3]) ?: return null
                    if (fields[0] == WALLS_FREE_TAG) {
                        StatsKey.FreeSize(size, hardness, walls)
                    } else {
                        StatsKey.EssenceSize(size, hardness, walls)
                    }
                }
                else -> null
            }
        }

        /** True for a row of boards with or without walls ([StatsKey.FreeSize.walls] not null). */
        private fun isWallsRow(key: StatsKey): Boolean = when (key) {
            is StatsKey.FreeSize -> key.walls != null
            is StatsKey.EssenceSize -> key.walls != null
            else -> false
        }

        /** Games of [history] per key they count in ([GameMode.keys]), oldest first. */
        private fun gamesByKey(history: List<GameRecord>): Map<StatsKey, List<GameRecord>> {
            val result = HashMap<StatsKey, MutableList<GameRecord>>()
            for (game in history) {
                for (key in game.mode.keys) result.getOrPut(key) { ArrayList() }.add(game)
            }
            return result
        }

        /**
         * Rows of [totals] that version 0.8.1 timed by other rules, counted again from [history] so every
         * timed win counts in their best and average times: each row of walls, of a campaign branch or of
         * a frozen size whose games [history] holds all of ([StatsTotals.played] of them). The history
         * keeps the real time of every game. Other rows, and rows with games beyond [history], are left
         * out.
         */
        private fun timedByAllWins(history: List<GameRecord>, totals: Map<StatsKey, StatsTotals>): Map<StatsKey, StatsTotals> {
            val result = HashMap<StatsKey, StatsTotals>()
            val gamesByKey = gamesByKey(history)
            for ((key, t) in totals) {
                if (!isWallsRow(key) && key !is StatsKey.CampaignBranch && key !is StatsKey.FrozenSize) continue
                val games = gamesByKey[key] ?: continue
                if (games.size != t.played) continue
                result[key] = games.fold(StatsTotals.EMPTY) { s, game -> s.add(game.won, game.timeMillis) }
            }
            return result
        }

        /**
         * Help of each key of [totals] not in [stored], counted from its last games in [history]: at most
         * [StatsTotals.played] of them, so the help never covers more games than the totals. Keys without
         * a game in [history] are left out.
         */
        private fun helpFromHistory(
            history: List<GameRecord>,
            totals: Map<StatsKey, StatsTotals>,
            stored: Set<StatsKey>,
        ): Map<StatsKey, HelpTotals> {
            val result = HashMap<StatsKey, HelpTotals>()
            val gamesByKey = gamesByKey(history)
            for ((key, t) in totals) {
                if (key in stored) continue
                val games = gamesByKey[key]?.takeLast(t.played)?.takeIf { it.isNotEmpty() } ?: continue
                result[key] = games.fold(HelpTotals.EMPTY) { h, game -> h.add(game) }
            }
            return result
        }

        /**
         * Rows of boards with and without walls counted from [history], for each row of every board in
         * [totals] that has neither row of walls there and whose games [history] holds all of
         * ([StatsTotals.played] of them). For statistics written before those rows existed, and
         * for those an older version wrote again without them.
         */
        private fun splitFromHistory(history: List<GameRecord>, totals: Map<StatsKey, StatsTotals>): Map<StatsKey, StatsTotals> {
            val result = HashMap<StatsKey, StatsTotals>()
            val gamesByKey = history.filter { it.mode is GameMode.Free }.groupBy { it.mode.key }
            for ((key, games) in gamesByKey) {
                val all = totals[key] ?: continue
                if (games.size != all.played) continue
                if (totals.keys.any { isWallsRow(it) && allBoardsKeyOf(it) == key }) continue
                for (game in games) {
                    val wallsKey = (game.mode as GameMode.Free).wallsKey
                    result[wallsKey] = (result[wallsKey] ?: StatsTotals.EMPTY).add(game.won, game.timeMillis)
                }
            }
            return result
        }

        /** Row of every board a row of walls belongs to; [key] itself for any other row. */
        private fun allBoardsKeyOf(key: StatsKey): StatsKey = when (key) {
            is StatsKey.FreeSize -> key.copy(walls = null)
            is StatsKey.EssenceSize -> key.copy(walls = null)
            else -> key
        }

        /** True when [hardness] is the level of a hard board ([FreeGameSpec.hardness]) [size] can have. */
        private fun isHardness(size: BoardSize, hardness: Int): Boolean =
            hardness in 1..BoardSize.HARD_LEVELS && size.supportsHard

        private fun parseGame(fields: List<String>): GameRecord? {
            if (fields.size < 8) return null
            val finishedAt = fields[1].toLongOrNull() ?: return null
            val won = parseFlag(fields[2]) ?: return null
            val time = if (fields[3] == NO_VALUE) null else fields[3].toLongOrNull() ?: return null
            val lives = fields[4].toIntOrNull() ?: return null
            val hints = fields[5].toIntOrNull() ?: return null
            if (finishedAt < 0L || (time != null && time < 0L) || lives < 0 || hints < 0) return null
            val mode = parseMode(fields.subList(6, fields.size)) ?: return null
            return GameRecord(finishedAt, mode, won, time, lives, hints)
        }

        /**
         * [mode] as the fields [serialize] writes for it: `F,<BoardSize>,<seed>,<rooms>,<walls 1/0>` for a
         * free game (`E` in place of `F` for a game of the "Esencja" mode), followed by `<generator>`
         * unless it is [FreeGameSpec.GENERATOR_ORIGINAL] and then by `<hardness>` for a hard board,
         * `L,<level id>` for a campaign level, `Z,<BoardSize>,<seed>,<walls 1/0>` for a frozen puzzle,
         * followed by `<generation>` unless it is [FrozenSpec.GENERATION_ORIGINAL] and then by `1` for
         * the hard tier. [GameSnapshot]
         * stores its board the same way.
         */
        internal fun modeFields(mode: GameMode): List<Any> = when (mode) {
            is GameMode.Free -> {
                val tag = if (mode.essence) ESSENCE_TAG else FREE_TAG
                val head = listOf(tag, mode.size.name, mode.seed, mode.rooms, flag(mode.walls))
                // The original generator writes no version field, so such games read as before it existed;
                // only hard boards write their hardness.
                when {
                    mode.generator == FreeGameSpec.GENERATOR_ORIGINAL -> head
                    mode.hardness == 0 -> head + mode.generator
                    else -> head + mode.generator + mode.hardness
                }
            }
            is GameMode.Level -> listOf(LEVEL_TAG, mode.levelId)
            is GameMode.Frozen -> {
                val head = listOf(FROZEN_TAG, mode.size.name, mode.seed, flag(mode.walls))
                // The original generation writes no version field, so such puzzles read as before it
                // existed; only the hard tier writes its flag.
                when {
                    mode.generation == FrozenSpec.GENERATION_ORIGINAL -> head
                    !mode.hard -> head + mode.generation
                    else -> head + mode.generation + flag(true)
                }
            }
        }

        /**
         * Reads the fields of [modeFields], trimmed, exactly as many as it writes. Null for an unknown tag,
         * board size or level id, a field that is not a number, a negative room count or rooms without
         * walls, an unknown generator version, or a hardness that does not go with the version and size
         * (see [GameMode.Free.hardness]). A free game without the version field gets
         * [FreeGameSpec.GENERATOR_ORIGINAL], one without the hardness field hardness 0. A frozen puzzle
         * without the generation field gets [FrozenSpec.GENERATION_ORIGINAL]; an unknown generation, a
         * tier flag other than 1 or a hard tier before [FrozenSpec.GENERATION_TIERS] gives null. Never
         * throws.
         */
        internal fun parseMode(fields: List<String>): GameMode? {
            return when (fields.firstOrNull()) {
                FREE_TAG, ESSENCE_TAG -> {
                    if (fields.size !in 5..7) return null
                    val size = sizeNamed(fields[1]) ?: return null
                    val seed = fields[2].toLongOrNull() ?: return null
                    val rooms = fields[3].toIntOrNull() ?: return null
                    val walls = parseFlag(fields[4]) ?: return null
                    if (rooms < 0 || (!walls && rooms > 0)) return null
                    val generator = if (fields.size >= 6) {
                        fields[5].toIntOrNull() ?: return null
                    } else {
                        FreeGameSpec.GENERATOR_ORIGINAL
                    }
                    if (generator !in FreeGameSpec.GENERATOR_ORIGINAL..FreeGameSpec.LATEST_GENERATOR) return null
                    val hardness = if (fields.size == 7) {
                        fields[6].toIntOrNull()?.takeIf { isHardness(size, it) } ?: return null
                    } else {
                        0
                    }
                    if ((hardness > 0) != FreeGameSpec.isHardGenerator(generator)) return null
                    val essence = fields[0] == ESSENCE_TAG
                    GameMode.Free(size, seed, rooms, walls, generator, essence = essence, hardness = hardness)
                }
                LEVEL_TAG -> {
                    if (fields.size != 2 || Campaign.byId(fields[1]) == null) return null
                    GameMode.Level(fields[1])
                }
                FROZEN_TAG -> {
                    if (fields.size !in 4..6) return null
                    val size = sizeNamed(fields[1]) ?: return null
                    val seed = fields[2].toLongOrNull() ?: return null
                    val walls = parseFlag(fields[3]) ?: return null
                    val generation = if (fields.size >= 5) {
                        fields[4].toIntOrNull() ?: return null
                    } else {
                        FrozenSpec.GENERATION_ORIGINAL
                    }
                    if (generation !in FrozenSpec.GENERATION_ORIGINAL..FrozenSpec.LATEST_GENERATION) return null
                    // Only the hard tier writes its flag, always as 1, and only from GENERATION_TIERS on.
                    val hard = fields.size == 6
                    if (hard && (parseFlag(fields[5]) != true || generation < FrozenSpec.GENERATION_TIERS)) return null
                    GameMode.Frozen(size, seed, walls, generation, hard)
                }
                else -> null
            }
        }

        private fun sizeNamed(name: String): BoardSize? = BoardSize.values().firstOrNull { it.name == name }

        private fun fields(vararg values: Any): String = values.joinToString(FIELD_SEPARATOR)

        private fun flag(value: Boolean): String = if (value) "1" else "0"

        private fun parseFlag(text: String): Boolean? = when (text) {
            "1" -> true
            "0" -> false
            else -> null
        }

        /**
         * Kind and name of [key] in a totals entry, the hardness for the row of hard boards, and the
         * hardness and walls for a row of walls.
         */
        private fun keyFields(key: StatsKey): List<Any> = when (key) {
            is StatsKey.FreeSize -> when {
                key.walls != null -> listOf(WALLS_FREE_TAG, key.size.name, key.hardness, flag(key.walls))
                key.hardness == 0 -> listOf(FREE_TAG, key.size.name)
                else -> listOf(HARD_FREE_TAG, key.size.name, key.hardness)
            }
            is StatsKey.EssenceSize -> when {
                key.walls != null -> listOf(WALLS_ESSENCE_TAG, key.size.name, key.hardness, flag(key.walls))
                key.hardness == 0 -> listOf(ESSENCE_TAG, key.size.name)
                else -> listOf(HARD_ESSENCE_TAG, key.size.name, key.hardness)
            }
            is StatsKey.CampaignBranch -> listOf(CAMPAIGN_TAG, key.branch.name)
            is StatsKey.FrozenSize -> listOf(if (key.hard) HARD_FROZEN_TAG else FROZEN_TAG, key.size.name)
        }

        /**
         * Free sizes first, then campaign branches, then frozen sizes, then the "Esencja" sizes, then
         * the hard free sizes and the hard "Esencja" sizes by hardness, then the rows of walls (free
         * before "Esencja", by hardness, with walls before without), each in enum order, so [serialize]
         * is stable.
         */
        private fun keyOrder(key: StatsKey): Int {
            val sizes = BoardSize.values().size
            val plain = 3 * sizes + Branch.values().size
            val levels = BoardSize.HARD_LEVELS + 1
            val wallsRows = plain + 2 * BoardSize.HARD_LEVELS * sizes
            fun wallsOrder(essence: Boolean, hardness: Int, walls: Boolean, size: BoardSize): Int =
                wallsRows + (((if (essence) levels else 0) + hardness) * 2 + (if (walls) 0 else 1)) * sizes + size.ordinal
            if (key is StatsKey.FreeSize && key.walls != null) return wallsOrder(false, key.hardness, key.walls, key.size)
            if (key is StatsKey.EssenceSize && key.walls != null) return wallsOrder(true, key.hardness, key.walls, key.size)
            // The hard frozen sizes come last, after every row of walls.
            if (key is StatsKey.FrozenSize && key.hard) return wallsRows + 4 * levels * sizes + key.size.ordinal
            return when (key) {
                is StatsKey.FreeSize ->
                    if (key.hardness == 0) key.size.ordinal else plain + (key.hardness - 1) * sizes + key.size.ordinal
                is StatsKey.CampaignBranch -> sizes + key.branch.ordinal
                is StatsKey.FrozenSize -> sizes + Branch.values().size + key.size.ordinal
                is StatsKey.EssenceSize -> if (key.hardness == 0) {
                    2 * sizes + Branch.values().size + key.size.ordinal
                } else {
                    plain + (BoardSize.HARD_LEVELS + key.hardness - 1) * sizes + key.size.ordinal
                }
            }
        }
    }
}
