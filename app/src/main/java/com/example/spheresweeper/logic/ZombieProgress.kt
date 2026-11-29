package com.example.spheresweeper.logic

import kotlin.math.pow

/**
 * Results of the zombie pursuit on one board size: the [level] the next game is played at, the highest
 * level the player has survived ([bestLevel], 0 before the first win) and the games [played] and [wins].
 */
data class ZombieRecord(
    val level: Int = ZombieProgress.START_LEVEL,
    val bestLevel: Int = 0,
    val played: Int = 0,
    val wins: Int = 0,
) {
    /** True when the values fit together; [ZombieProgress.parse] skips the others. */
    internal val isConsistent: Boolean
        get() = level in ZombieProgress.MIN_LEVEL..ZombieProgress.MAX_LEVEL &&
            bestLevel in 0..ZombieProgress.MAX_LEVEL && played >= 0 && wins in 0..played && (wins > 0 || bestLevel == 0)
}

/**
 * Levels of the zombie pursuit per [BoardSize], kept apart from [GameStats]: zombie games never count in
 * the statistics or the best times. Immutable; [record] returns a new value.
 *
 * Every size starts at [START_LEVEL]. A won game raises its level by one, a lost game lowers it by one,
 * within [MIN_LEVEL]..[MAX_LEVEL].
 *
 * [serialize] and [parse] turn the progress into one String and back. Entries are separated by ";" and
 * fields by ",". The first entry is the format version, `V,1`; then one entry per size that has been
 * played: `Z,<BoardSize>,<level>,<best level>,<played>,<wins>`.
 */
class ZombieProgress private constructor(private val records: Map<BoardSize, ZombieRecord>) {

    fun record(size: BoardSize): ZombieRecord = records[size] ?: ZombieRecord()

    /** Level the next game on [size] is played at. */
    fun level(size: BoardSize): Int = record(size).level

    /** Highest level won on [size], 0 before the first win. */
    fun bestLevel(size: BoardSize): Int = record(size).bestLevel

    /** Progress after a game on [size] at its current level: a win moves the level up, a loss down. */
    fun record(size: BoardSize, won: Boolean): ZombieProgress {
        val old = record(size)
        val updated = if (won) {
            ZombieRecord(
                level = (old.level + 1).coerceAtMost(MAX_LEVEL),
                bestLevel = maxOf(old.bestLevel, old.level),
                played = increment(old.played),
                wins = increment(old.wins),
            )
        } else {
            old.copy(level = (old.level - 1).coerceAtLeast(MIN_LEVEL), played = increment(old.played))
        }
        return ZombieProgress(records + (size to updated))
    }

    /** Zombie games played over all sizes. */
    val totalPlayed: Long get() = records.values.sumOf { it.played.toLong() }

    fun serialize(): String {
        val entries = ArrayList<String>(1 + records.size)
        entries.add("$VERSION_TAG,$VERSION")
        for (size in BoardSize.values()) {
            val r = records[size] ?: continue
            entries.add(listOf(ENTRY_TAG, size.name, r.level, r.bestLevel, r.played, r.wins).joinToString(","))
        }
        return entries.joinToString(";")
    }

    override fun equals(other: Any?): Boolean = other is ZombieProgress && other.records == records

    override fun hashCode(): Int = records.hashCode()

    override fun toString(): String = "ZombieProgress(${serialize()})"

    companion object {
        const val MIN_LEVEL = 1
        const val MAX_LEVEL = 10
        const val START_LEVEL = 3

        /** Format version [serialize] writes and [parse] reads. */
        const val VERSION = 1

        private const val VERSION_TAG = "V"
        private const val ENTRY_TAG = "Z"

        val EMPTY = ZombieProgress(emptyMap())

        /**
         * Reads the output of [serialize]. Never throws. Null or blank text, or text whose first entry
         * is not the version marker of [VERSION], gives [EMPTY]. Entries with an unknown tag or board
         * size, a wrong field count, a field that is not a number or values that do not fit together
         * are skipped; a size listed twice keeps its last entry.
         */
        fun parse(text: String?): ZombieProgress {
            if (text.isNullOrBlank()) return EMPTY
            val entries = text.split(";").map { entry -> entry.split(",").map { it.trim() } }
            if (entries.first() != listOf(VERSION_TAG, VERSION.toString())) return EMPTY
            val records = HashMap<BoardSize, ZombieRecord>()
            for (fields in entries.drop(1)) {
                if (fields.size != 6 || fields[0] != ENTRY_TAG) continue
                val size = BoardSize.values().firstOrNull { it.name == fields[1] } ?: continue
                val record = ZombieRecord(
                    level = fields[2].toIntOrNull() ?: continue,
                    bestLevel = fields[3].toIntOrNull() ?: continue,
                    played = fields[4].toIntOrNull() ?: continue,
                    wins = fields[5].toIntOrNull() ?: continue,
                )
                if (record.isConsistent) records[size] = record
            }
            return if (records.isEmpty()) EMPTY else ZombieProgress(records)
        }

        /**
         * Joins two progress texts, for a backup import: per size the level of the record with more games
         * played ([current] on a tie), the higher best level and the higher win count of the two (games
         * played at least the wins). Without [imported] the [current] text comes back as it is; null
         * when both are null.
         */
        fun merge(current: String?, imported: String?): String? {
            if (imported == null) return current
            val a = parse(current)
            val b = parse(imported)
            val merged = HashMap<BoardSize, ZombieRecord>()
            for (size in BoardSize.values()) {
                val ra = a.records[size]
                val rb = b.records[size]
                val chosen = when {
                    ra == null -> rb
                    rb == null -> ra
                    else -> {
                        val base = if (rb.played > ra.played) rb else ra
                        // A best level needs a win, so the wins follow the record that brings it.
                        val wins = maxOf(ra.wins, rb.wins)
                        base.copy(
                            bestLevel = maxOf(ra.bestLevel, rb.bestLevel),
                            wins = wins,
                            played = maxOf(base.played, wins),
                        )
                    }
                } ?: continue
                merged[size] = chosen
            }
            return ZombieProgress(merged).serialize()
        }

        private fun increment(count: Int): Int = if (count == Int.MAX_VALUE) count else count + 1
    }
}

/**
 * Speed of the horde, fitted to the player's pace in free games.
 *
 * Pace P is seconds per safe cell (the cells of a size less its mines): the median over the last
 * [SAMPLE_GAMES] won free games of the size in [GameStats.history], Essence games and hard boards
 * ([GameMode.Free.hardness] above 0) left out. Without such games it is the mean winning time of the
 * plain boards of the size ([StatsTotals.averageWinMillis]) per safe cell, then the
 * pace of the nearest size that has one (the smaller one first on a tie), and finally
 * [DEFAULT_SECONDS_PER_CELL]. It is kept within [MIN_SECONDS_PER_CELL]..[MAX_SECONDS_PER_CELL].
 *
 * The horde earns m(L) / P units per second, with m(L) = [BASE_MULTIPLIER] * L ^ [LEVEL_EXPONENT]: from
 * 0.40 at level 1 to about 1.15 at level 10, in steps that shrink as the level grows. The steps are
 * fitted so that the share of games won falls about evenly from level 1 to level 10 for a player who
 * flags the mines the numbers prove, while one who never flags still wins about half the games at level 5.
 */
object ZombiePace {
    /** Pace used when the player has won no free game yet; a tuning value. */
    const val DEFAULT_SECONDS_PER_CELL = 2.0

    /**
     * Fastest pace the horde follows. On the smallest boards a game takes a few seconds, so a single
     * pause to think costs more than the whole lead, and a faster pace would make even level 1 a gamble.
     */
    const val MIN_SECONDS_PER_CELL = 0.3
    const val MAX_SECONDS_PER_CELL = 6.0

    /** Won free games of a size the median pace is taken over. */
    const val SAMPLE_GAMES = 10

    /** m(1). */
    const val BASE_MULTIPLIER = 0.40

    /** Power of the level in m(L); below 1, so the later levels add less speed than the first ones. */
    const val LEVEL_EXPONENT = 0.46

    /** Cells of [size] without a mine. */
    fun safeCells(size: BoardSize): Int = size.cellCount - size.mines

    /** The player's pace on [size] in seconds per safe cell; see [ZombiePace]. */
    fun secondsPerCell(stats: GameStats, size: BoardSize): Double {
        val sizes = BoardSize.values()
        val own = paceOf(stats, size)
        val pace = own ?: run {
            var found: Double? = null
            for (distance in 1 until sizes.size) {
                val smaller = sizes.getOrNull(size.ordinal - distance)?.let { paceOf(stats, it) }
                val larger = sizes.getOrNull(size.ordinal + distance)?.let { paceOf(stats, it) }
                found = smaller ?: larger
                if (found != null) break
            }
            found
        } ?: DEFAULT_SECONDS_PER_CELL
        return pace.coerceIn(MIN_SECONDS_PER_CELL, MAX_SECONDS_PER_CELL)
    }

    /** m(L) for [level] in [ZombieProgress.MIN_LEVEL]..[ZombieProgress.MAX_LEVEL]. */
    fun multiplier(level: Int): Double {
        val l = level.coerceIn(ZombieProgress.MIN_LEVEL, ZombieProgress.MAX_LEVEL)
        return BASE_MULTIPLIER * l.toDouble().pow(LEVEL_EXPONENT)
    }

    /** Units per second of the horde at [level] against a player of [secondsPerCell]. */
    fun unitsPerSecond(level: Int, secondsPerCell: Double): Double =
        multiplier(level) / secondsPerCell.coerceIn(MIN_SECONDS_PER_CELL, MAX_SECONDS_PER_CELL)

    /** Pace on [size] from its own games, or null without a won free game of it. */
    private fun paceOf(stats: GameStats, size: BoardSize): Double? {
        val cells = safeCells(size).toDouble()
        val times = stats.history
            // Essence games are played partly by the autopilot, so they do not show the player's own pace,
            // and hard boards take longer per cell than the plain boards of the pursuit.
            .filter { game ->
                val mode = game.mode as? GameMode.Free
                game.won && game.timeMillis != null && mode != null && !mode.essence && mode.hardness == 0 &&
                    mode.size == size
            }
            .takeLast(SAMPLE_GAMES)
            .map { (it.timeMillis ?: 0L) / 1000.0 / cells }
        if (times.isNotEmpty()) return median(times)
        val average = stats.totals(size).averageWinMillis ?: return null
        return average / 1000.0 / cells
    }

    private fun median(values: List<Double>): Double {
        val sorted = values.sorted()
        val mid = sorted.size / 2
        return if (sorted.size % 2 == 1) sorted[mid] else (sorted[mid - 1] + sorted[mid]) / 2.0
    }
}
