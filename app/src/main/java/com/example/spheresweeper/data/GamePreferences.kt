package com.example.spheresweeper.data

import android.content.Context
import android.content.SharedPreferences
import androidx.core.content.edit
import com.example.spheresweeper.logic.BoardSize
import com.example.spheresweeper.logic.GameStats
import com.example.spheresweeper.logic.LastGame
import com.example.spheresweeper.logic.MatchMode
import com.example.spheresweeper.logic.SaveBackup
import com.example.spheresweeper.logic.ZombieProgress

/** Settings, best times and campaign progress stored locally in SharedPreferences. */
class GamePreferences(context: Context) {

    private val prefs: SharedPreferences =
        context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    init {
        syncBestTimes()
    }

    var flagByLongPress: Boolean
        get() = prefs.getBoolean(KEY_FLAG_BY_LONG_PRESS, false)
        set(value) = prefs.edit { putBoolean(KEY_FLAG_BY_LONG_PRESS, value) }

    var hapticsEnabled: Boolean
        get() = prefs.getBoolean(KEY_HAPTICS, true)
        set(value) = prefs.edit { putBoolean(KEY_HAPTICS, value) }

    /** Identifier of the chosen theme, or null before the first choice. */
    var themeId: String?
        get() = prefs.getString(KEY_THEME, null)
        set(value) = prefs.edit { putString(KEY_THEME, value) }

    /** Campaign progress in the text form of [com.example.spheresweeper.logic.CampaignProgress.serialize]. */
    var campaignProgress: String?
        get() = prefs.getString(KEY_CAMPAIGN_PROGRESS, null)
        set(value) = prefs.edit { putString(KEY_CAMPAIGN_PROGRESS, value) }

    /** Whether free games are drawn with the walls and rooms of their board size. */
    var randomWalls: Boolean
        get() = prefs.getBoolean(KEY_RANDOM_WALLS, true)
        set(value) = prefs.edit { putBoolean(KEY_RANDOM_WALLS, value) }

    /** Whether free games started from the menu are played in the "Esencja" mode. */
    var essence: Boolean
        get() = prefs.getBoolean(KEY_ESSENCE, false)
        set(value) = prefs.edit { putBoolean(KEY_ESSENCE, value) }

    /**
     * Hardness of the boards of free games started from the menu
     * ([com.example.spheresweeper.logic.FreeGameSpec.hardness]), 0 for plain boards and before the first
     * choice; a stored value outside 0..[BoardSize.HARD_LEVELS] reads as 0.
     */
    var boardHardness: Int
        get() = prefs.getInt(KEY_BOARD_HARDNESS, 0).takeIf { it in 0..BoardSize.HARD_LEVELS } ?: 0
        set(value) = prefs.edit { putInt(KEY_BOARD_HARDNESS, value) }

    /**
     * Board size last chosen for a two-player match, stored by its name, or null before the first choice
     * and for a name this version does not know.
     */
    var matchSize: BoardSize?
        get() {
            val name = prefs.getString(KEY_MATCH_SIZE, null) ?: return null
            return BoardSize.values().firstOrNull { it.name == name }
        }
        set(value) = prefs.edit { putString(KEY_MATCH_SIZE, value?.name) }

    /**
     * Two-player mode last chosen, stored by its name, or null before the first choice and for a name
     * this version does not know.
     */
    var matchMode: MatchMode?
        get() {
            val name = prefs.getString(KEY_MATCH_MODE, null) ?: return null
            return MatchMode.values().firstOrNull { it.name == name }
        }
        set(value) = prefs.edit { putString(KEY_MATCH_MODE, value?.name) }

    /**
     * Board size last chosen for a frozen puzzle, stored by its name, or null before the first choice and
     * for a name this version does not know.
     */
    var frozenSize: BoardSize?
        get() {
            val name = prefs.getString(KEY_FROZEN_SIZE, null) ?: return null
            return BoardSize.values().firstOrNull { it.name == name }
        }
        set(value) = prefs.edit { putString(KEY_FROZEN_SIZE, value?.name) }

    /** True when the hard tier was last chosen for a frozen puzzle; false before the first choice. */
    var frozenHard: Boolean
        get() = prefs.getBoolean(KEY_FROZEN_HARD, false)
        set(value) = prefs.edit { putBoolean(KEY_FROZEN_HARD, value) }

    /**
     * Last game started, for the home screen's "play again" ([LastGame]), stored in the text form of
     * [LastGame.serialize]; null before the first game and for text this version cannot read. It is no
     * result or setting, so the backup file leaves it out.
     */
    var lastGame: LastGame?
        get() = LastGame.parse(prefs.getString(KEY_LAST_GAME, null))
        set(value) = prefs.edit { if (value == null) remove(KEY_LAST_GAME) else putString(KEY_LAST_GAME, value.serialize()) }

    /** Moves per turn last chosen for a two-player match, or null before the first choice. */
    var matchMovesPerTurn: Int?
        get() = if (prefs.contains(KEY_MATCH_MOVES)) prefs.getInt(KEY_MATCH_MOVES, 0) else null
        set(value) = prefs.edit { if (value == null) remove(KEY_MATCH_MOVES) else putInt(KEY_MATCH_MOVES, value) }

    /** Statistics of finished games, stored in the text form of [GameStats.serialize]. */
    var gameStats: GameStats
        get() = GameStats.parse(prefs.getString(KEY_GAME_STATS, null))
        set(value) = prefs.edit { putString(KEY_GAME_STATS, value.serialize()) }

    /**
     * Game in progress in the text form of [com.example.spheresweeper.logic.GameSnapshot.serialize], or
     * null when none is stored. It lets a game survive the end of the app's process; it is no result or
     * setting, so [snapshot] and [apply] leave it out of the backup file.
     */
    var savedGame: String?
        get() = prefs.getString(KEY_SAVED_GAME, null)
        set(value) = prefs.edit { if (value == null) remove(KEY_SAVED_GAME) else putString(KEY_SAVED_GAME, value) }

    /** Removes the stored game in progress; writes nothing when none is stored. */
    fun clearSavedGame() {
        if (prefs.contains(KEY_SAVED_GAME)) prefs.edit { remove(KEY_SAVED_GAME) }
    }

    /** Levels of the zombie pursuit, stored in the text form of [ZombieProgress.serialize]. */
    var zombieProgress: ZombieProgress
        get() = ZombieProgress.parse(prefs.getString(KEY_ZOMBIE_PROGRESS, null))
        set(value) = prefs.edit { putString(KEY_ZOMBIE_PROGRESS, value.serialize()) }

    /**
     * Board size last chosen for the zombie pursuit, stored by its name, or null before the first choice
     * and for a name this version does not know.
     */
    var zombieSize: BoardSize?
        get() {
            val name = prefs.getString(KEY_ZOMBIE_SIZE, null) ?: return null
            return BoardSize.values().firstOrNull { it.name == name }
        }
        set(value) = prefs.edit { putString(KEY_ZOMBIE_SIZE, value?.name) }

    /**
     * Zombie pursuit in progress since the player's first move and not recorded yet, or null. Stored as
     * `<BoardSize>,<game id>`; text this version cannot read gives null. It is no result or setting, so
     * the backup file leaves it out.
     */
    val zombiePursuit: ZombiePursuit?
        get() {
            val parts = prefs.getString(KEY_ZOMBIE_PURSUIT, null)?.split(",") ?: return null
            if (parts.size != 2) return null
            val size = BoardSize.values().firstOrNull { it.name == parts[0] } ?: return null
            val gameId = parts[1].toIntOrNull() ?: return null
            return ZombiePursuit(size, gameId)
        }

    /** Stores a zombie pursuit on [size], game [gameId] of the view model, as in progress ([zombiePursuit]). */
    fun markZombiePursuit(size: BoardSize, gameId: Int) {
        prefs.edit { putString(KEY_ZOMBIE_PURSUIT, "${size.name},$gameId") }
    }

    /**
     * Removes the stored zombie pursuit, any one when [gameId] is null, otherwise only that game's;
     * writes nothing when there is nothing to remove.
     */
    fun clearZombiePursuit(gameId: Int? = null) {
        if (!prefs.contains(KEY_ZOMBIE_PURSUIT)) return
        if (gameId != null && zombiePursuit?.gameId != gameId) return
        prefs.edit { remove(KEY_ZOMBIE_PURSUIT) }
    }

    /** Best time in milliseconds for [size], or null when the board was never won. */
    fun bestTimeMillis(size: BoardSize): Long? {
        val value = prefs.getLong(bestKey(size), NO_TIME)
        return if (value > 0L) value else null
    }

    fun saveBestTime(size: BoardSize, millis: Long) {
        prefs.edit { putLong(bestKey(size), millis) }
    }

    /** All stored best times, keyed by board size. */
    fun loadBestTimes(): Map<BoardSize, Long> {
        val result = HashMap<BoardSize, Long>()
        for (size in BoardSize.values()) {
            val best = bestTimeMillis(size)
            if (best != null) result[size] = best
        }
        return result
    }

    /** Every stored result and setting, for an export file; settings never chosen give their defaults. */
    fun snapshot(): SaveBackup = SaveBackup(
        bestTimes = loadBestTimes(),
        campaignProgress = campaignProgress,
        gameStats = prefs.getString(KEY_GAME_STATS, null),
        themeId = themeId,
        flagByLongPress = flagByLongPress,
        hapticsEnabled = hapticsEnabled,
        randomWalls = randomWalls,
        matchSize = matchSize,
        matchMovesPerTurn = matchMovesPerTurn,
        matchMode = matchMode,
        zombieProgress = prefs.getString(KEY_ZOMBIE_PROGRESS, null),
        boardHardness = boardHardness,
        essence = essence,
    )

    /**
     * Stores every field [backup] carries, in one edit, overwriting the stored value; fields it does not
     * carry stay as they are. Best times are written as given, so merge them first ([SaveBackup.merge]).
     * The per-size best times and those of the statistics are then brought together ([syncBestTimes]),
     * so the menu and the statistics show the same records right after an import.
     */
    fun apply(backup: SaveBackup) {
        prefs.edit {
            for ((size, millis) in backup.bestTimes) {
                if (millis > 0L) putLong(bestKey(size), millis)
            }
            backup.campaignProgress?.let { putString(KEY_CAMPAIGN_PROGRESS, it) }
            backup.gameStats?.let { putString(KEY_GAME_STATS, GameStats.parse(it).serialize()) }
            backup.themeId?.let { putString(KEY_THEME, it) }
            backup.flagByLongPress?.let { putBoolean(KEY_FLAG_BY_LONG_PRESS, it) }
            backup.hapticsEnabled?.let { putBoolean(KEY_HAPTICS, it) }
            backup.randomWalls?.let { putBoolean(KEY_RANDOM_WALLS, it) }
            backup.matchSize?.let { putString(KEY_MATCH_SIZE, it.name) }
            backup.matchMovesPerTurn?.let { putInt(KEY_MATCH_MOVES, it) }
            backup.matchMode?.let { putString(KEY_MATCH_MODE, it.name) }
            backup.zombieProgress?.let { putString(KEY_ZOMBIE_PROGRESS, ZombieProgress.parse(it).serialize()) }
            backup.boardHardness?.takeIf { it in 0..BoardSize.HARD_LEVELS }?.let { putInt(KEY_BOARD_HARDNESS, it) }
            backup.essence?.let { putBoolean(KEY_ESSENCE, it) }
        }
        syncBestTimes()
    }

    /**
     * Brings the per-size best times and the best times of [gameStats] to the same records
     * ([GameStats.bestTimesMergedWith]): each size keeps the shorter of the two, so no record is lost.
     * Wins from before the statistics existed are only in the per-size best times, and so are free wins
     * the statistics could not record. Writes only what differs, in one edit, and nothing when both
     * already agree, so running it at every start is safe. Statistics text this version cannot read is
     * left as it is.
     */
    private fun syncBestTimes() {
        val stats = GameStats.parse(prefs.getString(KEY_GAME_STATS, null))
        val stored = loadBestTimes()
        val merged = stats.bestTimesMergedWith(stored)
        val lowered = stats.withBestTimesAtMost(merged)
        if (merged == stored && lowered === stats) return
        prefs.edit {
            for ((size, millis) in merged) {
                if (stored[size] != millis) putLong(bestKey(size), millis)
            }
            if (lowered !== stats) putString(KEY_GAME_STATS, lowered.serialize())
        }
    }

    private fun bestKey(size: BoardSize): String = KEY_BEST_PREFIX + size.name

    /**
     * App language chosen in the settings, stored as a language tag; no value means the app follows the
     * system. It is read before the activity has resources (`attachBaseContext`), so it works on a bare
     * [Context] and skips the start-up work of [GamePreferences]. Android 13 and newer keep the choice in
     * the system instead ([com.example.spheresweeper.ui.AppLocale]); there this holds a value only until
     * it is handed over. It is a property of the device, so the backup file leaves it out.
     */
    object Language {
        fun read(context: Context): String? = prefsOf(context).getString(KEY_APP_LANGUAGE, null)

        fun write(context: Context, tag: String?) = prefsOf(context).edit {
            if (tag == null) remove(KEY_APP_LANGUAGE) else putString(KEY_APP_LANGUAGE, tag)
        }

        private fun prefsOf(context: Context): SharedPreferences {
            // In attachBaseContext the application context can still be missing; the base context then
            // opens the same file.
            val app = context.applicationContext ?: context
            return app.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        }
    }

    private companion object {
        const val PREFS_NAME = "sphere_sweeper"
        const val KEY_FLAG_BY_LONG_PRESS = "flag_by_long_press"
        const val KEY_HAPTICS = "haptics_enabled"
        const val KEY_BEST_PREFIX = "best_time_"
        const val KEY_CAMPAIGN_PROGRESS = "campaign_progress"
        const val KEY_THEME = "theme"
        const val KEY_MATCH_SIZE = "match_size"
        const val KEY_MATCH_MOVES = "match_moves_per_turn"
        const val KEY_MATCH_MODE = "match_mode"
        const val KEY_FROZEN_SIZE = "frozen_size"
        const val KEY_FROZEN_HARD = "frozen_hard"
        const val KEY_LAST_GAME = "last_game"
        const val KEY_RANDOM_WALLS = "random_walls"
        const val KEY_ESSENCE = "essence_mode"
        const val KEY_BOARD_HARDNESS = "board_hardness"
        const val KEY_GAME_STATS = "game_stats"
        const val KEY_SAVED_GAME = "saved_game"
        const val KEY_ZOMBIE_PROGRESS = "zombie_progress"
        const val KEY_ZOMBIE_SIZE = "zombie_size"
        const val KEY_ZOMBIE_PURSUIT = "zombie_pursuit"
        const val KEY_APP_LANGUAGE = "app_language"
        const val NO_TIME = -1L
    }
}

/** A zombie pursuit in progress: its board [size] and the [gameId] it had in the view model. */
data class ZombiePursuit(val size: BoardSize, val gameId: Int)
