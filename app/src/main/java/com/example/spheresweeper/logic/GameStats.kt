package com.example.spheresweeper.logic

/**
 * Which games the statistics add up together: free games of one [BoardSize] and hardness, free games of
 * one size and hardness in the "Esencja" mode, levels of one campaign [Branch] or frozen puzzles of one
 * [BoardSize].
 */
sealed class StatsKey {
    /**
     * Free games of [size] on boards of [hardness] ([FreeGameSpec.hardness]); each hardness is a row of
     * its own, so hard boards never set the records of plain ones.
     */
    data class FreeSize(val size: BoardSize, val hardness: Int = 0) : StatsKey() {
        init {
            require(hardness in 0..BoardSize.HARD_LEVELS) { "hardness $hardness outside 0..${BoardSize.HARD_LEVELS}" }
        }
    }

    /**
     * Free games of [size] and [hardness] played with the autopilot of the "Esencja" mode; kept apart
     * from [FreeSize].
     */
    data class EssenceSize(val size: BoardSize, val hardness: Int = 0) : StatsKey() {
        init {
            require(hardness in 0..BoardSize.HARD_LEVELS) { "hardness $hardness outside 0..${BoardSize.HARD_LEVELS}" }
        }
    }

    /** Levels of [branch]; [Branch.TRUNK] counts as a branch of its own. */
    data class CampaignBranch(val branch: Branch) : StatsKey()

    /** Frozen puzzles ([FrozenPuzzle]) of [size]; kept apart from the free games of the same size. */
    data class FrozenSize(val size: BoardSize) : StatsKey()
}

/** What a finished game was played on. */
sealed class GameMode {
    /** Statistics row the game counts in. */
    abstract val key: StatsKey

    /**
     * A free game of [size]. [seed] is the seed the board was built from, [rooms] the room count the
     * board was built with (0 for an open board) and [walls] whether walls were on. As in
     * [FreeGameSpec], a board without walls has no rooms. [generator] is [FreeGameSpec.generator];
     * games stored without it were built with [FreeGameSpec.GENERATOR_ORIGINAL]. [essence] marks a game
     * of the "Esencja" mode, which counts in its own statistics row ([StatsKey.EssenceSize]).
     * [hardness] is [FreeGameSpec.hardness], with the same rules: above 0 exactly when [generator] is
     * [FreeGameSpec.GENERATOR_HARD], and only on a size with [BoardSize.supportsHard]. Each hardness
     * counts in a row of its own.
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
            require((hardness > 0) == (generator == FreeGameSpec.GENERATOR_HARD)) {
                "hardness $hardness does not go with generator version $generator"
            }
            require(hardness == 0 || size.supportsHard) { "$size has no hard boards" }
        }

        override val key: StatsKey
            get() = if (essence) StatsKey.EssenceSize(size, hardness) else StatsKey.FreeSize(size, hardness)
    }

    /** A campaign level, by its [LevelSpec.id]; the id must name a level of [Campaign]. */
    data class Level(val levelId: String) : GameMode() {
        val level: LevelSpec = requireNotNull(Campaign.byId(levelId)) { "unknown level id $levelId" }

        override val key: StatsKey get() = StatsKey.CampaignBranch(level.branch)
    }

    /**
     * A frozen puzzle of [size]. [seed] and [walls] are those of its [FrozenSpec], from which
     * [FrozenPuzzle.build] builds the same puzzle again.
     */
    data class Frozen(val size: BoardSize, val seed: Long, val walls: Boolean) : GameMode() {
        override val key: StatsKey get() = StatsKey.FrozenSize(size)
    }
}

/**
 * One finished game, won or lost; an abandoned game is not recorded. [finishedAt] is the wall-clock
 * time of the end in epoch milliseconds, [timeMillis] the time the game took, [livesLost] the mines
 * that went off ([MinesweeperBoard.detonatedCount]) and [hintsUsed] the hints the player took.
 * [timeMillis] is null for a game with no time of the player's own: an Essence game the autopilot
 * finished before the player made a move. Such a game counts as played (and as won) but never in a
 * best or average time.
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

    /** Wins with a time, those [bestTimeMillis] and [averageWinMillis] are taken over. */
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
 * The player's statistics. Immutable; [add] returns a new value.
 *
 * - [history]: the last [MAX_HISTORY] finished games, oldest first, for views of single games.
 * - totals per [StatsKey] ([totals]): every aggregate the statistics show. They are kept apart from
 *   [history] and only grow, so games played, wins, best time, average winning time and both streaks
 *   stay right after old games drop out of [history]. No aggregate is computed from [history].
 *
 * [serialize] and [parse] turn the statistics into one String and back, for simple key-value storage.
 * Entries are separated by ";" and fields by ",". The first entry is the format version, `V,1`. Then:
 * - totals: `T,F,<BoardSize>`, `T,E,<BoardSize>` (the "Esencja" mode), `T,C,<Branch>` or
 *   `T,Z,<BoardSize>` (frozen puzzles), followed by played, wins, best time ([NO_VALUE] before the first
 *   timed win), sum of winning times, current streak and best streak, and then the untimed wins
 *   ([StatsTotals.untimedWins]) only when there are any. The rows of hard boards
 *   ([StatsKey.FreeSize.hardness] above 0) are `T,FH,<BoardSize>,<hardness>` and
 *   `T,EH,<BoardSize>,<hardness>` followed by the same values;
 * - games, oldest first: `G,<finishedAt>,<won 1/0>,<timeMillis>,<livesLost>,<hintsUsed>`, followed by
 *   `F,<BoardSize>,<seed>,<rooms>,<walls 1/0>` for a free game, `E` and the same fields for a free game
 *   of the "Esencja" mode, `L,<level id>` for a campaign level or `Z,<BoardSize>,<seed>,<walls 1/0>` for
 *   a frozen puzzle. A free game (`F` or `E`) built with another [GameMode.Free.generator] than
 *   [FreeGameSpec.GENERATOR_ORIGINAL] has that version as one more field,
 *   `F,<BoardSize>,<seed>,<rooms>,<walls 1/0>,<generator>`, and a hard board ([GameMode.Free.hardness]
 *   above 0) its hardness after that, `F,<BoardSize>,<seed>,<rooms>,<walls 1/0>,<generator>,<hardness>`.
 * A version that does not know the tag `E` or `Z` skips those entries, so the modes never mix. Versions
 * from before hard boards skip their rows and games too: the totals have one field more and the games
 * one field more than such a version accepts. A game without a time ([GameRecord.timeMillis] null) has
 * [NO_VALUE] as its time; versions from before such games skip it, and the totals row with untimed wins.
 */
class GameStats private constructor(
    val history: List<GameRecord>,
    private val totalsByKey: Map<StatsKey, StatsTotals>,
) {
    /** True before the first recorded game. */
    val isEmpty: Boolean get() = totalsByKey.values.none { it.played > 0 }

    /** Totals of [key]; [StatsTotals.EMPTY] when no game of it was recorded. */
    fun totals(key: StatsKey): StatsTotals = totalsByKey[key] ?: StatsTotals.EMPTY

    /** Totals of the free games of [size] on boards of [hardness] ([FreeGameSpec.hardness]). */
    fun totals(size: BoardSize, hardness: Int = 0): StatsTotals = totals(StatsKey.FreeSize(size, hardness))

    /** Totals of the "Esencja" games of [size] on boards of [hardness]. */
    fun essenceTotals(size: BoardSize, hardness: Int = 0): StatsTotals = totals(StatsKey.EssenceSize(size, hardness))

    /** [essenceTotals] when [essence], [totals] of the free games otherwise. */
    fun freeTotals(size: BoardSize, essence: Boolean, hardness: Int = 0): StatsTotals =
        if (essence) essenceTotals(size, hardness) else totals(size, hardness)

    /** Games played over every key, for comparing two sets of statistics. */
    val gamesPlayed: Long get() = totalsByKey.values.sumOf { it.played.toLong() }

    fun totals(branch: Branch): StatsTotals = totals(StatsKey.CampaignBranch(branch))

    /** Totals of the frozen puzzles of [size]. */
    fun frozenTotals(size: BoardSize): StatsTotals = totals(StatsKey.FrozenSize(size))

    /** Statistics with [game] added at the end: its key's totals grow, and the oldest game beyond [MAX_HISTORY] drops out. */
    fun add(game: GameRecord): GameStats {
        val key = game.mode.key
        val updated = HashMap(totalsByKey)
        updated[key] = totals(key).add(game.won, game.timeMillis)
        val kept = if (history.size >= MAX_HISTORY) history.subList(history.size - MAX_HISTORY + 1, history.size) else history
        return GameStats(kept + game, updated)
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
        return if (changed) GameStats(history, updated) else this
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
        val entries = ArrayList<String>(1 + totalsByKey.size + history.size)
        entries.add(fields(VERSION_TAG, VERSION))
        for ((key, t) in totalsByKey.entries.sortedBy { keyOrder(it.key) }) {
            val values = listOf(
                t.played, t.wins, t.bestTimeMillis ?: NO_VALUE, t.winTimeSumMillis, t.currentStreak, t.bestStreak,
            ) + if (t.untimedWins > 0) listOf(t.untimedWins) else emptyList()
            entries.add((listOf(TOTALS_TAG) + keyFields(key) + values).joinToString(FIELD_SEPARATOR))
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
        other is GameStats && other.history == history && other.totalsByKey == totalsByKey

    override fun hashCode(): Int = 31 * history.hashCode() + totalsByKey.hashCode()

    override fun toString(): String = "GameStats(${serialize()})"

    companion object {
        /** Finished games kept in [history]; older ones drop out, their totals stay. */
        const val MAX_HISTORY = 500

        /** Format version [serialize] writes and [parse] reads. */
        const val VERSION = 1

        /** Field written for a missing best time. */
        const val NO_VALUE = "-"

        private const val ENTRY_SEPARATOR = ";"
        private const val FIELD_SEPARATOR = ","
        private const val VERSION_TAG = "V"
        private const val TOTALS_TAG = "T"
        private const val GAME_TAG = "G"
        private const val FREE_TAG = "F"
        private const val ESSENCE_TAG = "E"
        private const val CAMPAIGN_TAG = "C"
        private const val LEVEL_TAG = "L"
        private const val FROZEN_TAG = "Z"
        private const val HARD_FREE_TAG = "FH"
        private const val HARD_ESSENCE_TAG = "EH"

        val EMPTY = GameStats(emptyList(), emptyMap())

        /**
         * Reads the output of [serialize]. Never throws.
         * - Null or blank text, or text whose first entry is not the version marker of [VERSION],
         *   gives [EMPTY]: a newer or unknown format is not guessed at.
         * - Entries with an unknown tag, board size, branch or level id, a wrong field count, a field
         *   that is not a number or out of its type's range, a negative value, a free game with rooms
         *   but no walls, a hardness [GameMode.Free] or [StatsKey.FreeSize] does not allow, totals of
         *   no games, or totals no sequence of games gives are skipped.
         * - When a key has totals twice, the last ones count.
         * - A key with games in the history but no usable totals gets totals counted from those games.
         * - Beyond [MAX_HISTORY] games only the last ones are kept.
         */
        fun parse(text: String?): GameStats {
            if (text.isNullOrBlank()) return EMPTY
            val entries = text.split(ENTRY_SEPARATOR).map { entry -> entry.split(FIELD_SEPARATOR).map { it.trim() } }
            if (entries.first() != listOf(VERSION_TAG, VERSION.toString())) return EMPTY
            val totals = HashMap<StatsKey, StatsTotals>()
            val history = ArrayList<GameRecord>()
            for (fields in entries.drop(1)) {
                when (fields[0]) {
                    TOTALS_TAG -> parseTotals(fields)?.let { (key, t) -> totals[key] = t }
                    GAME_TAG -> parseGame(fields)?.let { history.add(it) }
                }
            }
            val keysWithoutTotals = history.map { it.mode.key }.filter { it !in totals }.toSet()
            for (key in keysWithoutTotals) {
                totals[key] = history.filter { it.mode.key == key }
                    .fold(StatsTotals.EMPTY) { t, game -> t.add(game.won, game.timeMillis) }
            }
            if (totals.isEmpty() && history.isEmpty()) return EMPTY
            val kept = if (history.size > MAX_HISTORY) history.subList(history.size - MAX_HISTORY, history.size).toList() else history
            return GameStats(kept, totals)
        }

        private fun parseTotals(fields: List<String>): Pair<StatsKey, StatsTotals>? {
            if (fields.size < 2) return null
            // The kind and the name, and for the rows of hard boards their hardness.
            val keySize = if (fields[1] == HARD_FREE_TAG || fields[1] == HARD_ESSENCE_TAG) 3 else 2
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

        /** Reads the fields of [keyFields]; null for an unknown kind, name or a hardness not allowed. */
        private fun parseKey(fields: List<String>): StatsKey? {
            val name = fields[1]
            return when (fields[0]) {
                FREE_TAG -> sizeNamed(name)?.let { StatsKey.FreeSize(it) }
                ESSENCE_TAG -> sizeNamed(name)?.let { StatsKey.EssenceSize(it) }
                CAMPAIGN_TAG -> Branch.values().firstOrNull { it.name == name }?.let { StatsKey.CampaignBranch(it) }
                FROZEN_TAG -> sizeNamed(name)?.let { StatsKey.FrozenSize(it) }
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
                else -> null
            }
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
         * `L,<level id>` for a campaign level, `Z,<BoardSize>,<seed>,<walls 1/0>` for a frozen puzzle. [GameSnapshot]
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
            is GameMode.Frozen -> listOf(FROZEN_TAG, mode.size.name, mode.seed, flag(mode.walls))
        }

        /**
         * Reads the fields of [modeFields], trimmed, exactly as many as it writes. Null for an unknown tag,
         * board size or level id, a field that is not a number, a negative room count or rooms without
         * walls, an unknown generator version, or a hardness that does not go with the version and size
         * (see [GameMode.Free.hardness]). A free game without the version field gets
         * [FreeGameSpec.GENERATOR_ORIGINAL], one without the hardness field hardness 0. Never throws.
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
                    if ((hardness > 0) != (generator == FreeGameSpec.GENERATOR_HARD)) return null
                    val essence = fields[0] == ESSENCE_TAG
                    GameMode.Free(size, seed, rooms, walls, generator, essence = essence, hardness = hardness)
                }
                LEVEL_TAG -> {
                    if (fields.size != 2 || Campaign.byId(fields[1]) == null) return null
                    GameMode.Level(fields[1])
                }
                FROZEN_TAG -> {
                    if (fields.size != 4) return null
                    val size = sizeNamed(fields[1]) ?: return null
                    val seed = fields[2].toLongOrNull() ?: return null
                    val walls = parseFlag(fields[3]) ?: return null
                    GameMode.Frozen(size, seed, walls)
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

        /** Kind and name of [key] in a totals entry, and the hardness for the row of hard boards. */
        private fun keyFields(key: StatsKey): List<Any> = when (key) {
            is StatsKey.FreeSize -> if (key.hardness == 0) {
                listOf(FREE_TAG, key.size.name)
            } else {
                listOf(HARD_FREE_TAG, key.size.name, key.hardness)
            }
            is StatsKey.EssenceSize -> if (key.hardness == 0) {
                listOf(ESSENCE_TAG, key.size.name)
            } else {
                listOf(HARD_ESSENCE_TAG, key.size.name, key.hardness)
            }
            is StatsKey.CampaignBranch -> listOf(CAMPAIGN_TAG, key.branch.name)
            is StatsKey.FrozenSize -> listOf(FROZEN_TAG, key.size.name)
        }

        /**
         * Free sizes first, then campaign branches, then frozen sizes, then the "Esencja" sizes, then
         * the hard free sizes and the hard "Esencja" sizes by hardness, each in enum order, so
         * [serialize] is stable.
         */
        private fun keyOrder(key: StatsKey): Int {
            val sizes = BoardSize.values().size
            val plain = 3 * sizes + Branch.values().size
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
