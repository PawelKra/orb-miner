package com.example.spheresweeper.logic

/**
 * Which games the statistics add up together: free games of one [BoardSize], free games of one size in
 * the "Esencja" mode, levels of one campaign [Branch] or frozen puzzles of one [BoardSize].
 */
sealed class StatsKey {
    data class FreeSize(val size: BoardSize) : StatsKey()

    /** Free games of [size] played with the autopilot of the "Esencja" mode; kept apart from [FreeSize]. */
    data class EssenceSize(val size: BoardSize) : StatsKey()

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
     */
    data class Free(
        val size: BoardSize,
        val seed: Long,
        val rooms: Int,
        val walls: Boolean,
        val generator: Int = FreeGameSpec.GENERATOR_ORIGINAL,
        val essence: Boolean = false,
    ) : GameMode() {
        init {
            require(rooms >= 0) { "negative room count $rooms" }
            require(walls || rooms == 0) { "a board without walls has no rooms, got $rooms" }
            require(generator in FreeGameSpec.GENERATOR_ORIGINAL..FreeGameSpec.CURRENT_GENERATOR) {
                "unknown generator version $generator"
            }
        }

        override val key: StatsKey get() = if (essence) StatsKey.EssenceSize(size) else StatsKey.FreeSize(size)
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
 */
data class GameRecord(
    val finishedAt: Long,
    val mode: GameMode,
    val won: Boolean,
    val timeMillis: Long,
    val livesLost: Int,
    val hintsUsed: Int,
) {
    init {
        require(finishedAt >= 0L) { "negative finish time $finishedAt" }
        require(timeMillis >= 0L) { "negative game time $timeMillis" }
        require(livesLost >= 0) { "negative lives lost $livesLost" }
        require(hintsUsed >= 0) { "negative hints used $hintsUsed" }
    }
}

/**
 * Running totals of one [StatsKey] over every game ever recorded for it.
 *
 * [played], [wins], [bestTimeMillis], [winTimeSumMillis], [currentStreak] and [bestStreak] are stored;
 * [winRate] and [averageWinMillis] are computed from them. [currentStreak] counts the wins since the
 * last loss of this key (games of other keys do not break it), [bestStreak] the longest such run.
 * [add] saturates: the counters stop at [Int.MAX_VALUE] and [winTimeSumMillis] at [Long.MAX_VALUE],
 * so no total turns negative.
 */
data class StatsTotals(
    val played: Int = 0,
    val wins: Int = 0,
    /** Shortest won game in milliseconds, or null before the first win. */
    val bestTimeMillis: Long? = null,
    /** Sum of the times of all won games, for [averageWinMillis]. */
    val winTimeSumMillis: Long = 0L,
    val currentStreak: Int = 0,
    val bestStreak: Int = 0,
) {
    /** Share of won games in 0..1, or null before the first game. */
    val winRate: Double? get() = if (played > 0) wins.toDouble() / played else null

    /** Mean time of the won games in milliseconds, or null before the first win. */
    val averageWinMillis: Long? get() = if (wins > 0) winTimeSumMillis / wins else null

    /** Totals after one more game; a negative [timeMillis] counts as 0. */
    fun add(won: Boolean, timeMillis: Long): StatsTotals {
        if (!won) return copy(played = increment(played), currentStreak = 0)
        val time = timeMillis.coerceAtLeast(0L)
        val streak = increment(currentStreak)
        return StatsTotals(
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
        get() = played >= 0 && wins in 0..played && winTimeSumMillis >= 0L &&
            (wins == 0) == (bestTimeMillis == null) && (bestTimeMillis ?: 0L) >= 0L &&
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
 *   win), sum of winning times, current streak and best streak;
 * - games, oldest first: `G,<finishedAt>,<won 1/0>,<timeMillis>,<livesLost>,<hintsUsed>`, followed by
 *   `F,<BoardSize>,<seed>,<rooms>,<walls 1/0>` for a free game, `E` and the same fields for a free game
 *   of the "Esencja" mode, `L,<level id>` for a campaign level or `Z,<BoardSize>,<seed>,<walls 1/0>` for
 *   a frozen puzzle. A free game (`F` or `E`) built with another [GameMode.Free.generator] than
 *   [FreeGameSpec.GENERATOR_ORIGINAL] has that version as one more field,
 *   `F,<BoardSize>,<seed>,<rooms>,<walls 1/0>,<generator>`.
 * A version that does not know the tag `E` or `Z` skips those entries, so the modes never mix.
 */
class GameStats private constructor(
    val history: List<GameRecord>,
    private val totalsByKey: Map<StatsKey, StatsTotals>,
) {
    /** True before the first recorded game. */
    val isEmpty: Boolean get() = totalsByKey.values.none { it.played > 0 }

    /** Totals of [key]; [StatsTotals.EMPTY] when no game of it was recorded. */
    fun totals(key: StatsKey): StatsTotals = totalsByKey[key] ?: StatsTotals.EMPTY

    fun totals(size: BoardSize): StatsTotals = totals(StatsKey.FreeSize(size))

    /** Totals of the "Esencja" games of [size]. */
    fun essenceTotals(size: BoardSize): StatsTotals = totals(StatsKey.EssenceSize(size))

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
     * total stay. Returns this same instance when no best time drops.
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
     * Best time per free-game size over both places a record is kept: the best times of these
     * statistics and [bestTimes], the per-size records the menu shows (wins from before the statistics
     * existed are only there). Where both have a time the shorter one counts; a time that is not
     * positive is no record and is left out. A size without any record has no entry.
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
            entries.add(
                fields(
                    TOTALS_TAG, keyKind(key), keyName(key), t.played, t.wins, t.bestTimeMillis ?: NO_VALUE,
                    t.winTimeSumMillis, t.currentStreak, t.bestStreak,
                ),
            )
        }
        for (game in history) {
            val head = listOf(GAME_TAG, game.finishedAt, flag(game.won), game.timeMillis, game.livesLost, game.hintsUsed)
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

        val EMPTY = GameStats(emptyList(), emptyMap())

        /**
         * Reads the output of [serialize]. Never throws.
         * - Null or blank text, or text whose first entry is not the version marker of [VERSION],
         *   gives [EMPTY]: a newer or unknown format is not guessed at.
         * - Entries with an unknown tag, board size, branch or level id, a wrong field count, a field
         *   that is not a number or out of its type's range, a negative value, a free game with rooms
         *   but no walls, totals of no games, or totals no sequence of games gives are skipped.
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
            if (fields.size != 9) return null
            val key = parseKey(fields[1], fields[2]) ?: return null
            val played = fields[3].toIntOrNull() ?: return null
            val wins = fields[4].toIntOrNull() ?: return null
            val best = if (fields[5] == NO_VALUE) null else fields[5].toLongOrNull() ?: return null
            val sum = fields[6].toLongOrNull() ?: return null
            val current = fields[7].toIntOrNull() ?: return null
            val bestStreak = fields[8].toIntOrNull() ?: return null
            val totals = StatsTotals(played, wins, best, sum, current, bestStreak)
            return if (totals.played > 0 && totals.isConsistent) key to totals else null
        }

        private fun parseKey(kind: String, name: String): StatsKey? = when (kind) {
            FREE_TAG -> sizeNamed(name)?.let { StatsKey.FreeSize(it) }
            ESSENCE_TAG -> sizeNamed(name)?.let { StatsKey.EssenceSize(it) }
            CAMPAIGN_TAG -> Branch.values().firstOrNull { it.name == name }?.let { StatsKey.CampaignBranch(it) }
            FROZEN_TAG -> sizeNamed(name)?.let { StatsKey.FrozenSize(it) }
            else -> null
        }

        private fun parseGame(fields: List<String>): GameRecord? {
            if (fields.size < 8) return null
            val finishedAt = fields[1].toLongOrNull() ?: return null
            val won = parseFlag(fields[2]) ?: return null
            val time = fields[3].toLongOrNull() ?: return null
            val lives = fields[4].toIntOrNull() ?: return null
            val hints = fields[5].toIntOrNull() ?: return null
            if (finishedAt < 0L || time < 0L || lives < 0 || hints < 0) return null
            val mode = parseMode(fields.subList(6, fields.size)) ?: return null
            return GameRecord(finishedAt, mode, won, time, lives, hints)
        }

        /**
         * [mode] as the fields [serialize] writes for it: `F,<BoardSize>,<seed>,<rooms>,<walls 1/0>` for a
         * free game (`E` in place of `F` for a game of the "Esencja" mode), followed by `<generator>` unless it is [FreeGameSpec.GENERATOR_ORIGINAL], `L,<level id>`
         * for a campaign level, `Z,<BoardSize>,<seed>,<walls 1/0>` for a frozen puzzle. [GameSnapshot]
         * stores its board the same way.
         */
        internal fun modeFields(mode: GameMode): List<Any> = when (mode) {
            is GameMode.Free -> {
                val tag = if (mode.essence) ESSENCE_TAG else FREE_TAG
                val head = listOf(tag, mode.size.name, mode.seed, mode.rooms, flag(mode.walls))
                // The original generator writes no version field, so such games read as before it existed.
                if (mode.generator == FreeGameSpec.GENERATOR_ORIGINAL) head else head + mode.generator
            }
            is GameMode.Level -> listOf(LEVEL_TAG, mode.levelId)
            is GameMode.Frozen -> listOf(FROZEN_TAG, mode.size.name, mode.seed, flag(mode.walls))
        }

        /**
         * Reads the fields of [modeFields], trimmed, exactly as many as it writes. Null for an unknown tag,
         * board size or level id, a field that is not a number, a negative room count or rooms without
         * walls, or an unknown generator version. A free game without the version field gets
         * [FreeGameSpec.GENERATOR_ORIGINAL]. Never throws.
         */
        internal fun parseMode(fields: List<String>): GameMode? {
            return when (fields.firstOrNull()) {
                FREE_TAG, ESSENCE_TAG -> {
                    if (fields.size != 5 && fields.size != 6) return null
                    val size = sizeNamed(fields[1]) ?: return null
                    val seed = fields[2].toLongOrNull() ?: return null
                    val rooms = fields[3].toIntOrNull() ?: return null
                    val walls = parseFlag(fields[4]) ?: return null
                    if (rooms < 0 || (!walls && rooms > 0)) return null
                    val generator = if (fields.size == 6) {
                        fields[5].toIntOrNull() ?: return null
                    } else {
                        FreeGameSpec.GENERATOR_ORIGINAL
                    }
                    if (generator !in FreeGameSpec.GENERATOR_ORIGINAL..FreeGameSpec.CURRENT_GENERATOR) return null
                    GameMode.Free(size, seed, rooms, walls, generator, essence = fields[0] == ESSENCE_TAG)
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

        private fun keyKind(key: StatsKey): String = when (key) {
            is StatsKey.FreeSize -> FREE_TAG
            is StatsKey.EssenceSize -> ESSENCE_TAG
            is StatsKey.CampaignBranch -> CAMPAIGN_TAG
            is StatsKey.FrozenSize -> FROZEN_TAG
        }

        private fun keyName(key: StatsKey): String = when (key) {
            is StatsKey.FreeSize -> key.size.name
            is StatsKey.EssenceSize -> key.size.name
            is StatsKey.CampaignBranch -> key.branch.name
            is StatsKey.FrozenSize -> key.size.name
        }

        /**
         * Free sizes first, then campaign branches, then frozen sizes, then the "Esencja" sizes, each in
         * enum order, so [serialize] is stable.
         */
        private fun keyOrder(key: StatsKey): Int = when (key) {
            is StatsKey.FreeSize -> key.size.ordinal
            is StatsKey.CampaignBranch -> BoardSize.values().size + key.branch.ordinal
            is StatsKey.FrozenSize -> BoardSize.values().size + Branch.values().size + key.size.ordinal
            is StatsKey.EssenceSize -> 2 * BoardSize.values().size + Branch.values().size + key.size.ordinal
        }
    }
}
