package com.example.spheresweeper.logic

/**
 * Settings of the last game started from the menu or the campaign map, so the home screen can start
 * one more game of the same kind with one tap ("Zagraj ponownie"): a new board of the same size and
 * settings, or the same campaign level. Matches for two players count too.
 *
 * [serialize] and [parse] turn it into one String and back. Fields are separated by ",":
 * - `free,<BoardSize>,<hardness>,<walls 0/1>,<essence 0/1>`
 * - `frozen,<BoardSize>,<hard 0/1>,<walls 0/1>`
 * - `zombie,<BoardSize>,<walls 0/1>`
 * - `match,<BoardSize>,<MatchMode>,<moves per turn>,<walls 0/1>`
 * - `level,<level id>`
 *
 * [parse] gives null for text this version cannot read or would never write: an unknown kind, size,
 * mode or level, a hardness or essence the size does not have, moves per turn out of range.
 */
sealed class LastGame {

    /**
     * Free game on [size] with boards of [hardness] (0 for plain ones), with or without [walls], and
     * with the autopilot of the "Esencja" mode on at the start when [essence].
     */
    data class Free(val size: BoardSize, val hardness: Int, val walls: Boolean, val essence: Boolean) : LastGame()

    /** Frozen puzzle of [size], of the hard tier when [hard], with or without [walls]. */
    data class Frozen(val size: BoardSize, val hard: Boolean, val walls: Boolean) : LastGame()

    /** Zombie pursuit on [size], with or without [walls]; its level comes from [ZombieProgress]. */
    data class Zombie(val size: BoardSize, val walls: Boolean) : LastGame()

    /**
     * Match of [mode] on [size] with or without [walls]; [movesPerTurn] counts for a territory match
     * only, a war always has its fixed moves.
     */
    data class Match(val size: BoardSize, val mode: MatchMode, val movesPerTurn: Int, val walls: Boolean) : LastGame()

    /** Campaign level [spec]. */
    data class Level(val spec: LevelSpec) : LastGame()

    fun serialize(): String = when (this) {
        is Free -> "$FREE,${size.name},$hardness,${flag(walls)},${flag(essence)}"
        is Frozen -> "$FROZEN,${size.name},${flag(hard)},${flag(walls)}"
        is Zombie -> "$ZOMBIE,${size.name},${flag(walls)}"
        is Match -> "$MATCH,${size.name},${mode.name},$movesPerTurn,${flag(walls)}"
        is Level -> "$LEVEL,${spec.id}"
    }

    /**
     * Parts of the one-line description the home screen shows, in order; [zombie] gives the level a
     * zombie pursuit would be played at now. A free game shows only its settings, the other modes start
     * with their name. Plain boards leave the hardness out, and a war leaves out the moves per turn.
     */
    fun summary(zombie: ZombieProgress): List<SummaryPart> = when (this) {
        is Free -> listOfNotNull(
            SummaryPart.Size(size),
            if (hardness > 0) SummaryPart.Hardness(hardness) else null,
            SummaryPart.Walls(walls),
            if (essence) SummaryPart.Essence else null,
        )
        is Frozen -> listOf(
            SummaryPart.Mode(GameKind.FROZEN),
            SummaryPart.Size(size),
            SummaryPart.FrozenTier(hard),
            SummaryPart.Walls(walls),
        )
        is Zombie -> listOf(
            SummaryPart.Mode(GameKind.ZOMBIE),
            SummaryPart.Size(size),
            SummaryPart.ZombieLevel(zombie.level(size)),
            SummaryPart.Walls(walls),
        )
        is Match -> listOfNotNull(
            SummaryPart.Mode(GameKind.MATCH),
            SummaryPart.MatchKind(mode),
            SummaryPart.Size(size),
            if (mode == MatchMode.TERRITORY) SummaryPart.Moves(movesPerTurn) else null,
            SummaryPart.Walls(walls),
        )
        is Level -> listOf(
            SummaryPart.Mode(GameKind.CAMPAIGN),
            SummaryPart.CampaignLevel(spec.branch, spec.number, Campaign.levels(spec.branch).size),
        )
    }

    companion object {
        private const val FREE = "free"
        private const val FROZEN = "frozen"
        private const val ZOMBIE = "zombie"
        private const val MATCH = "match"
        private const val LEVEL = "level"

        private fun flag(value: Boolean): String = if (value) "1" else "0"

        private fun flagOf(text: String): Boolean? = when (text) {
            "1" -> true
            "0" -> false
            else -> null
        }

        private fun sizeOf(name: String): BoardSize? = BoardSize.values().firstOrNull { it.name == name }

        /**
         * A free game on [size] as the game itself is drawn: the hardness only on sizes with hard boards
         * ([BoardSize.supportsHard]), the autopilot only on sizes with the "Esencja" mode
         * ([EssenceGame.supports]); [hardness] outside 0..[BoardSize.HARD_LEVELS] counts as 0.
         */
        fun free(size: BoardSize, hardness: Int, walls: Boolean, essence: Boolean): Free = Free(
            size = size,
            hardness = if (size.supportsHard && hardness in 0..BoardSize.HARD_LEVELS) hardness else 0,
            walls = walls,
            essence = essence && EssenceGame.supports(size),
        )

        /** The last game stored as [text] by [serialize], or null; see the class description. */
        fun parse(text: String?): LastGame? {
            if (text.isNullOrEmpty()) return null
            val parts = text.split(",")
            return when (parts[0]) {
                FREE -> {
                    if (parts.size != 5) return null
                    val size = sizeOf(parts[1]) ?: return null
                    val hardness = parts[2].toIntOrNull() ?: return null
                    val walls = flagOf(parts[3]) ?: return null
                    val essence = flagOf(parts[4]) ?: return null
                    val game = free(size, hardness, walls, essence)
                    if (game.hardness != hardness || game.essence != essence) null else game
                }
                FROZEN -> {
                    if (parts.size != 4) return null
                    val size = sizeOf(parts[1]) ?: return null
                    val hard = flagOf(parts[2]) ?: return null
                    val walls = flagOf(parts[3]) ?: return null
                    Frozen(size, hard, walls)
                }
                ZOMBIE -> {
                    if (parts.size != 3) return null
                    val size = sizeOf(parts[1]) ?: return null
                    val walls = flagOf(parts[2]) ?: return null
                    Zombie(size, walls)
                }
                MATCH -> {
                    if (parts.size != 5) return null
                    val size = sizeOf(parts[1]) ?: return null
                    val mode = MatchMode.values().firstOrNull { it.name == parts[2] } ?: return null
                    val moves = parts[3].toIntOrNull() ?: return null
                    if (moves !in MatchEngine.MIN_MOVES_PER_TURN..MatchEngine.MAX_MOVES_PER_TURN) return null
                    val walls = flagOf(parts[4]) ?: return null
                    Match(size, mode, moves, walls)
                }
                LEVEL -> {
                    // A level id may hold any character, so everything after the kind is the id.
                    val id = text.substringAfter(",", missingDelimiterValue = "")
                    Campaign.byId(id)?.let { Level(it) }
                }
                else -> null
            }
        }
    }
}

/** Game modes a [SummaryPart.Mode] names. */
enum class GameKind { FROZEN, ZOMBIE, MATCH, CAMPAIGN }

/** One part of the description of a [LastGame] ([LastGame.summary]); the screen turns each into text. */
sealed class SummaryPart {
    /** Name of the mode. */
    data class Mode(val kind: GameKind) : SummaryPart()

    /** Board size. */
    data class Size(val size: BoardSize) : SummaryPart()

    /** Hardness of a free game's boards, 1..[BoardSize.HARD_LEVELS]. */
    data class Hardness(val level: Int) : SummaryPart()

    /** Walls on or off. */
    data class Walls(val on: Boolean) : SummaryPart()

    /** The autopilot of the "Esencja" mode. */
    object Essence : SummaryPart()

    /** Tier of a frozen puzzle: hard or normal. */
    data class FrozenTier(val hard: Boolean) : SummaryPart()

    /** Level a zombie pursuit is played at. */
    data class ZombieLevel(val level: Int) : SummaryPart()

    /** Rules of a match. */
    data class MatchKind(val mode: MatchMode) : SummaryPart()

    /** Moves per turn of a territory match. */
    data class Moves(val count: Int) : SummaryPart()

    /** Campaign level: its [branch], its [number] in the branch and the [count] of the branch's levels. */
    data class CampaignLevel(val branch: Branch, val number: Int, val count: Int) : SummaryPart()
}
