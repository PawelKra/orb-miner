package com.example.spheresweeper.logic

/**
 * The player's results and settings in one value, written to a text file by [encode] and read back by
 * [decode], so they survive uninstalling the app. [merge] joins a read backup with the stored results.
 *
 * Every field is optional: null (or an empty [bestTimes]) means the backup does not carry it.
 * [campaignProgress] holds the text of [CampaignProgress.serialize] and [gameStats] the text of
 * [GameStats.serialize]; [themeId] is the identifier of a theme, unchecked here. [zombieProgress] holds
 * the text of [ZombieProgress.serialize]; backups written before the zombie pursuit have none.
 * [boardHardness] is the hardness chosen for free games ([FreeGameSpec.hardness]) and [essence] whether
 * free games start with the autopilot of the "Esencja" mode; backups written before these choices have
 * neither, and a restore then keeps the stored choices (the defaults on a new install).
 *
 * File format, version [VERSION]: UTF-8 text, one entry per line. The first line is [HEADER], then
 * `key=value` lines in any order:
 * - `version=1` (required);
 * - `best.<BoardSize name>=<milliseconds>` for each board size with a best time;
 * - `campaign=`, `stats=`, `theme=`, `flagByLongPress=`, `haptics=`, `randomWalls=`, `matchSize=`,
 *   `matchMovesPerTurn=`, `matchMode=`, `zombie=`, `boardHardness=`, `essence=`.
 *
 * A value runs from the first `=` to the end of the line. In it `%`, line breaks and other control
 * characters are written as `%XX` (two upper-case hex digits of the character code), so values of any
 * content, including the separators of the stats and campaign texts, fit on one line.
 */
data class SaveBackup(
    val bestTimes: Map<BoardSize, Long> = emptyMap(),
    val campaignProgress: String? = null,
    val gameStats: String? = null,
    val themeId: String? = null,
    val flagByLongPress: Boolean? = null,
    val hapticsEnabled: Boolean? = null,
    val randomWalls: Boolean? = null,
    val matchSize: BoardSize? = null,
    val matchMovesPerTurn: Int? = null,
    val matchMode: MatchMode? = null,
    val zombieProgress: String? = null,
    val boardHardness: Int? = null,
    val essence: Boolean? = null,
) {

    /** The backup as file text in the format described on [SaveBackup]; fields that are null are left out. */
    fun encode(): String {
        val lines = ArrayList<String>()
        lines.add(HEADER)
        lines.add("$KEY_VERSION=$VERSION")
        for (size in BoardSize.values()) {
            val best = bestTimes[size] ?: continue
            lines.add("$BEST_PREFIX${size.name}=$best")
        }
        fun put(key: String, value: Any?) {
            if (value != null) lines.add("$key=${escape(value.toString())}")
        }
        put(KEY_CAMPAIGN, campaignProgress)
        put(KEY_STATS, gameStats)
        put(KEY_THEME, themeId)
        put(KEY_FLAG_BY_LONG_PRESS, flagByLongPress)
        put(KEY_HAPTICS, hapticsEnabled)
        put(KEY_RANDOM_WALLS, randomWalls)
        put(KEY_MATCH_SIZE, matchSize?.name)
        put(KEY_MATCH_MOVES, matchMovesPerTurn)
        put(KEY_MATCH_MODE, matchMode?.name)
        put(KEY_ZOMBIE, zombieProgress)
        put(KEY_BOARD_HARDNESS, boardHardness)
        put(KEY_ESSENCE, essence)
        return lines.joinToString("\n", postfix = "\n")
    }

    companion object {
        /** Format version [encode] writes and [decode] reads. */
        const val VERSION = 1

        /** First line of every backup file. */
        const val HEADER = "sphere-sweeper-backup"

        private const val KEY_VERSION = "version"
        private const val BEST_PREFIX = "best."
        private const val KEY_CAMPAIGN = "campaign"
        private const val KEY_STATS = "stats"
        private const val KEY_THEME = "theme"
        private const val KEY_FLAG_BY_LONG_PRESS = "flagByLongPress"
        private const val KEY_HAPTICS = "haptics"
        private const val KEY_RANDOM_WALLS = "randomWalls"
        private const val KEY_MATCH_SIZE = "matchSize"
        private const val KEY_MATCH_MOVES = "matchMovesPerTurn"
        private const val KEY_MATCH_MODE = "matchMode"
        private const val KEY_ZOMBIE = "zombie"
        private const val KEY_BOARD_HARDNESS = "boardHardness"
        private const val KEY_ESSENCE = "essence"

        private const val HEX = "0123456789ABCDEF"

        /**
         * Reads the output of [encode]. Never throws.
         * - Returns null when the first non-blank line is not [HEADER], or the `version` line is missing
         *   or names another version: a newer or unknown format is not guessed at.
         * - Lines without `=`, unknown keys, best times of an unknown board size or not above 0, values
         *   with a broken `%` escape, flags other than `true`/`false`, numbers that do not parse, a board
         *   hardness outside 0..[BoardSize.HARD_LEVELS] and unknown board size or mode names are skipped;
         *   the field then stays null.
         * - A repeated key keeps its last value.
         * - Windows line ends and a leading byte order mark are accepted.
         */
        fun decode(text: String?): SaveBackup? {
            if (text == null) return null
            val lines = text.removePrefix("﻿").split('\n').map { it.removeSuffix("\r") }
            val start = lines.indexOfFirst { it.isNotBlank() }
            if (start < 0 || lines[start].trim() != HEADER) return null
            val values = HashMap<String, String>()
            val best = HashMap<BoardSize, Long>()
            for (line in lines.drop(start + 1)) {
                val at = line.indexOf('=')
                if (at <= 0) continue
                val key = line.substring(0, at).trim()
                val value = unescape(line.substring(at + 1)) ?: continue
                if (key.startsWith(BEST_PREFIX)) {
                    val name = key.removePrefix(BEST_PREFIX)
                    val size = BoardSize.values().firstOrNull { it.name == name } ?: continue
                    val millis = value.trim().toLongOrNull() ?: continue
                    if (millis > 0L) best[size] = millis
                } else {
                    values[key] = value
                }
            }
            if (values[KEY_VERSION]?.trim() != VERSION.toString()) return null
            return SaveBackup(
                bestTimes = best,
                campaignProgress = values[KEY_CAMPAIGN],
                gameStats = values[KEY_STATS],
                themeId = values[KEY_THEME]?.trim()?.takeIf { it.isNotEmpty() },
                flagByLongPress = values[KEY_FLAG_BY_LONG_PRESS]?.let(::parseFlag),
                hapticsEnabled = values[KEY_HAPTICS]?.let(::parseFlag),
                randomWalls = values[KEY_RANDOM_WALLS]?.let(::parseFlag),
                matchSize = values[KEY_MATCH_SIZE]?.trim()?.let { name -> BoardSize.values().firstOrNull { it.name == name } },
                matchMovesPerTurn = values[KEY_MATCH_MOVES]?.trim()?.toIntOrNull(),
                matchMode = values[KEY_MATCH_MODE]?.trim()?.let { name -> MatchMode.values().firstOrNull { it.name == name } },
                zombieProgress = values[KEY_ZOMBIE],
                boardHardness = values[KEY_BOARD_HARDNESS]?.trim()?.toIntOrNull()
                    ?.takeIf { it in 0..BoardSize.HARD_LEVELS },
                essence = values[KEY_ESSENCE]?.let(::parseFlag),
            )
        }

        /**
         * Joins [imported] into [current], the results stored on the device:
         * - best time per board size: the shorter of the two;
         * - campaign: the higher star count per level;
         * - statistics: the whole statistics of the side with more games played over all keys, the
         *   current ones on a tie; the game histories are not combined. A free-size best time in them
         *   drops to the merged best time of that size when that one is shorter, so the statistics and
         *   the menu show the same record;
         * - zombie pursuit: per size as in [ZombieProgress.merge];
         * - settings: the imported value, or the current one where the backup has none.
         */
        fun merge(current: SaveBackup, imported: SaveBackup): SaveBackup {
            val best = HashMap(current.bestTimes)
            for ((size, millis) in imported.bestTimes) {
                best[size] = best[size]?.let { minOf(it, millis) } ?: millis
            }
            val stats = if (gamesPlayed(imported.gameStats) > gamesPlayed(current.gameStats)) {
                imported.gameStats
            } else {
                current.gameStats ?: imported.gameStats
            }
            return SaveBackup(
                bestTimes = best,
                campaignProgress = mergeCampaign(current.campaignProgress, imported.campaignProgress),
                gameStats = statsWithBestTimes(stats, best),
                themeId = imported.themeId ?: current.themeId,
                flagByLongPress = imported.flagByLongPress ?: current.flagByLongPress,
                hapticsEnabled = imported.hapticsEnabled ?: current.hapticsEnabled,
                randomWalls = imported.randomWalls ?: current.randomWalls,
                matchSize = imported.matchSize ?: current.matchSize,
                matchMovesPerTurn = imported.matchMovesPerTurn ?: current.matchMovesPerTurn,
                matchMode = imported.matchMode ?: current.matchMode,
                zombieProgress = ZombieProgress.merge(current.zombieProgress, imported.zombieProgress),
                boardHardness = imported.boardHardness ?: current.boardHardness,
                essence = imported.essence ?: current.essence,
            )
        }

        /** Campaign progress with the best stars of both texts per level; null when both are null. */
        private fun mergeCampaign(current: String?, imported: String?): String? {
            if (current == null) return imported?.let { CampaignProgress.parse(it).serialize() }
            if (imported == null) return current
            var progress = CampaignProgress.parse(current)
            val other = CampaignProgress.parse(imported)
            for (level in Campaign.all) {
                val stars = other.stars(level)
                if (stars <= progress.stars(level)) continue
                // A win without a lost life adds the second star, without a hint the third.
                progress = progress.record(
                    level,
                    won = true,
                    livesLost = if (stars >= 2) 0 else 1,
                    hintsUsed = if (stars >= 3) 0 else 1,
                ).progress
            }
            return progress.serialize()
        }

        /**
         * Statistics [text] with each free-size best time lowered to its time in [bestTimes] where that
         * is shorter ([GameStats.withBestTimesAtMost]). Text that needs no change comes back as it is.
         */
        private fun statsWithBestTimes(text: String?, bestTimes: Map<BoardSize, Long>): String? {
            if (text == null) return null
            val stats = GameStats.parse(text)
            val lowered = stats.withBestTimesAtMost(bestTimes)
            return if (lowered === stats) text else lowered.serialize()
        }

        /** Games played over every statistics key of [text], 0 for null or unreadable text. */
        private fun gamesPlayed(text: String?): Long = GameStats.parse(text).gamesPlayed

        private fun parseFlag(text: String): Boolean? = when (text.trim()) {
            "true" -> true
            "false" -> false
            else -> null
        }

        /** [value] with `%` and control characters (line breaks among them) written as `%XX`. */
        internal fun escape(value: String): String {
            val out = StringBuilder(value.length)
            for (c in value) {
                if (c == '%' || c.code < 0x20 || c.code == 0x7F) {
                    out.append('%').append(HEX[(c.code shr 4) and 0xF]).append(HEX[c.code and 0xF])
                } else {
                    out.append(c)
                }
            }
            return out.toString()
        }

        /** Reverses [escape]; null when a `%` is not followed by two hex digits. */
        internal fun unescape(value: String): String? {
            if ('%' !in value) return value
            val out = StringBuilder(value.length)
            var i = 0
            while (i < value.length) {
                val c = value[i]
                if (c != '%') {
                    out.append(c)
                    i++
                    continue
                }
                if (i + 3 > value.length) return null
                val high = hexValue(value[i + 1])
                val low = hexValue(value[i + 2])
                if (high < 0 || low < 0) return null
                out.append(((high shl 4) or low).toChar())
                i += 3
            }
            return out.toString()
        }

        /** Value of an ASCII hex digit, or -1. */
        private fun hexValue(c: Char): Int = when (c) {
            in '0'..'9' -> c - '0'
            in 'A'..'F' -> c - 'A' + 10
            in 'a'..'f' -> c - 'a' + 10
            else -> -1
        }
    }
}
