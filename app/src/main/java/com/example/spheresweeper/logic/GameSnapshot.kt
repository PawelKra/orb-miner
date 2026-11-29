package com.example.spheresweeper.logic

/** What one stored move of a game did; see [SnapshotMove]. */
enum class SnapshotAction(val tag: String) {
    /** [MinesweeperBoard.reveal] in a single-player game, [MatchEngine.reveal] in a match. */
    REVEAL("R"),

    /** [MinesweeperBoard.toggleFlag] by the player; single-player games only. */
    FLAG("F"),

    /**
     * A flag the autopilot of the "Esencja" mode placed: [MinesweeperBoard.toggleFlag], replayed like
     * [FLAG]. Kept apart so a restored [Autopilot] knows which cells it has flagged once
     * ([Autopilot.restoreFlags]); single-player games only.
     */
    AUTOPILOT_FLAG("G"),

    /** [MinesweeperBoard.chord] in a single-player game, [MatchEngine.chord] in a match. */
    CHORD("C"),

    /** [MatchEngine.claim]; matches only. */
    CLAIM("M"),

    /** [MatchEngine.autoClaim]; matches only. */
    AUTO_CLAIM("A"),
    ;

    companion object {
        /** The stored form of the match move [action]. */
        fun of(action: MatchAction): SnapshotAction = when (action) {
            MatchAction.REVEAL -> REVEAL
            MatchAction.CLAIM -> CLAIM
            MatchAction.CHORD -> CHORD
            MatchAction.AUTO_CLAIM -> AUTO_CLAIM
        }

        internal fun byTag(tag: String): SnapshotAction? = values().firstOrNull { it.tag == tag }
    }
}

/** One move of a game: [action] on [cell]. */
data class SnapshotMove(val action: SnapshotAction, val cell: Int)

/** A view of the ball: the orientation quaternion ([w], [x], [y], [z]) and the [zoom]. */
data class SnapshotView(val w: Float, val x: Float, val y: Float, val z: Float, val zoom: Float) {
    internal val isValid: Boolean
        get() = w.isFinite() && x.isFinite() && y.isFinite() && z.isFinite() && zoom.isFinite() && zoom > 0f &&
            (w * w + x * x + y * y + z * z) > 1e-6f
}

/**
 * Match part of a [GameSnapshot]: the [mode] and [movesPerTurn] of the match, whether the board waits
 * behind the handoff panel for the next player ([handoffPending]), the last view of each player
 * ([playerViews], one per [MatchEngine.PLAYERS]) and the player who started ([firstPlayer],
 * [MatchEngine.firstPlayer]). Any other number of views or a first player who is not a player throws
 * IllegalArgumentException, so a malformed snapshot fails where it is made.
 */
data class SnapshotMatch(
    val mode: MatchMode,
    val movesPerTurn: Int,
    val handoffPending: Boolean,
    val playerViews: List<SnapshotView>,
    val firstPlayer: Int = 0,
) {
    init {
        require(playerViews.size == MatchEngine.PLAYERS) {
            "a match snapshot needs ${MatchEngine.PLAYERS} player views, got ${playerViews.size}"
        }
        require(firstPlayer in 0 until MatchEngine.PLAYERS) { "first player $firstPlayer" }
    }
}

/**
 * Zombie part of a [GameSnapshot]: the [level] the pursuit is played at, the speed of its horde
 * ([unitsPerSecond], fixed when the pursuit started), the game-clock time the horde had been moved to
 * ([clockMillis]) and the horde itself ([trail], [ZombieTrail.state]). Values out of range throw
 * IllegalArgumentException, so a malformed snapshot fails where it is made.
 */
data class SnapshotZombie(
    val level: Int,
    val unitsPerSecond: Double,
    val clockMillis: Long,
    val trail: ZombieTrail.State,
) {
    init {
        require(level in ZombieProgress.MIN_LEVEL..ZombieProgress.MAX_LEVEL) { "zombie level $level" }
        require(unitsPerSecond > 0.0 && unitsPerSecond.isFinite()) { "units per second $unitsPerSecond" }
        require(clockMillis >= 0L && trail.clockMillis >= 0L) { "negative zombie clock" }
        require(trail.units >= 0.0 && trail.units.isFinite()) { "zombie units ${trail.units}" }
    }
}

/**
 * A game in progress, compact enough for app-private key-value storage, so the game survives the end
 * of the app's process.
 *
 * The board itself is not stored: boards are rebuilt from what fixes them, [mode], in the form of
 * [GameStats.modeFields]. A free game and a match keep the seed, rooms, walls, generator version and
 * hardness of their [FreeGameSpec] ([freeGameSpec]), a free game also whether it is an Essence game
 * ([GameMode.Free.essence]); a frozen puzzle keeps its [FrozenSpec] and a campaign level its id. The moves
 * of the Essence autopilot are stored like the player's, its flags under their own tag
 * ([SnapshotAction.AUTOPILOT_FLAG]). [fingerprint] ([fingerprint] of the
 * board) tells whether the rebuilt board is the one played, so a board that a later app version builds
 * differently is never continued. The player's state comes back by replaying [moves] on the rebuilt
 * board, in order ([replayOn]): every reveal, flag, autopilot flag, chord, claim and auto claim, which also gives back
 * the lives lost and, in a match, the scores, the owners and the turn.
 *
 * [hintsLeft], [playerMoved] and [elapsedMillis] (the time the timer showed) restore what the moves do
 * not; [view] is the view of the ball. [match] is set for a match only. [zombie] is set for a zombie
 * pursuit only, played on a plain free-game board ([mode] a [GameMode.Free] without the autopilot and of
 * hardness 0); it brings back the horde, which the moves alone do not, since it moves on a clock.
 *
 * Text form ([serialize]), version [VERSION]: entries separated by ";", fields by ",":
 * - `V,<version>`, always first;
 * - `B,<fields of GameStats.modeFields>`: the board;
 * - `X,<MatchMode>,<moves per turn>,<handoff 1/0>,<first player>`: a match only, followed by one
 *   `P,<view>` per player; a snapshot written before the first player was stored lacks the last field,
 *   and its match was started by player 0;
 * - `K,<fingerprint>`;
 * - `S,<hints left>,<player moved 1/0>,<elapsed milliseconds>`;
 * - `W,<view>`, a view being `<w>,<x>,<y>,<z>,<zoom>`;
 * - `M` followed by one field per move, the tag of its [SnapshotAction] and the cell, e.g. `M,R12,F40`;
 * - a zombie pursuit only: `Z,<level>,<units per second>,<clock milliseconds>,<horde clock
 *   milliseconds>,<units>`, then `ZE`, `ZQ`, `ZW` and `ZC`, each followed by one field per cell: the
 *   eaten, lined-up, waiting and crossed cells of [ZombieTrail.State], in order.
 *
 * [parse] reads this version, version 2 ([PREVIOUS_VERSION]) and, where it is safe, version 1
 * ([OLD_VERSION]); it gives null for anything else, so a snapshot of another version or a damaged one is
 * dropped, never guessed at.
 */
data class GameSnapshot(
    val mode: GameMode,
    val match: SnapshotMatch?,
    val fingerprint: Int,
    val moves: List<SnapshotMove>,
    val hintsLeft: Int,
    val playerMoved: Boolean,
    val elapsedMillis: Long,
    val view: SnapshotView,
    val zombie: SnapshotZombie? = null,
) {
    init {
        require(match == null || (mode is GameMode.Free && !mode.essence)) { "a match is played on a free-game board" }
        require(zombie == null || (match == null && mode is GameMode.Free && !mode.essence && mode.hardness == 0)) {
            "a zombie pursuit is played alone on a plain free-game board"
        }
        require(hintsLeft >= 0) { "negative hints left $hintsLeft" }
        require(elapsedMillis >= 0L) { "negative elapsed time $elapsedMillis" }
    }

    /**
     * Spec to rebuild the board of a free game or a match with [FreeGame.build]; null for a campaign
     * level. A match board has [FreeGame.MATCH_MINE_DENSITY], a free game its size's own density.
     */
    fun freeGameSpec(): FreeGameSpec? {
        val free = mode as? GameMode.Free ?: return null
        val density = if (match != null) FreeGame.MATCH_MINE_DENSITY else free.size.mineDensity
        return FreeGameSpec(
            size = free.size,
            seed = free.seed,
            rooms = free.rooms,
            walls = free.walls,
            mineDensity = density,
            generator = free.generator,
            hardness = free.hardness,
        )
    }

    /**
     * Replays [moves] on [board], a single-player board just rebuilt from [mode]. True when every move
     * changed the board, as it did when it was played, and the game is still in progress afterwards;
     * false otherwise, and then the board must be dropped. Always false for a match.
     */
    fun replayOn(board: MinesweeperBoard): Boolean {
        if (match != null || board.status != GameStatus.PLAYING) return false
        for (move in moves) {
            if (move.cell !in 0 until board.cellCount) return false
            val applied = when (move.action) {
                SnapshotAction.REVEAL -> board.reveal(move.cell) != MoveResult.NOTHING
                SnapshotAction.FLAG, SnapshotAction.AUTOPILOT_FLAG -> board.toggleFlag(move.cell)
                SnapshotAction.CHORD -> board.chord(move.cell) != MoveResult.NOTHING
                SnapshotAction.CLAIM, SnapshotAction.AUTO_CLAIM -> false
            }
            if (!applied) return false
        }
        return board.status == GameStatus.PLAYING
    }

    /**
     * Replays [moves] through [engine], a new match on a board just rebuilt from [mode] and started by
     * [SnapshotMatch.firstPlayer]. True when no move was ignored and the match is still under way
     * afterwards; false otherwise, and then the engine and its board must be dropped. Always false for a
     * single-player game, and for an engine started by another player.
     */
    fun replayOn(engine: MatchEngine): Boolean {
        if (match == null || engine.firstPlayer != match.firstPlayer) return false
        for (move in moves) {
            val result = when (move.action) {
                SnapshotAction.REVEAL -> engine.reveal(move.cell)
                SnapshotAction.CLAIM -> engine.claim(move.cell)
                SnapshotAction.CHORD -> engine.chord(move.cell)
                SnapshotAction.AUTO_CLAIM -> engine.autoClaim(move.cell)
                SnapshotAction.FLAG, SnapshotAction.AUTOPILOT_FLAG -> return false
            }
            if (result.kind == MatchMoveKind.IGNORED) return false
        }
        return !engine.isOver
    }

    fun serialize(): String {
        val entries = ArrayList<String>()
        entries.add(fields(VERSION_TAG, VERSION))
        entries.add((listOf<Any>(BOARD_TAG) + GameStats.modeFields(mode)).joinToString(FIELD_SEPARATOR))
        if (match != null) {
            entries.add(
                fields(MATCH_TAG, match.mode.name, match.movesPerTurn, flag(match.handoffPending), match.firstPlayer),
            )
            for (playerView in match.playerViews) entries.add(viewEntry(PLAYER_VIEW_TAG, playerView))
        }
        entries.add(fields(FINGERPRINT_TAG, fingerprint))
        entries.add(fields(STATE_TAG, hintsLeft, flag(playerMoved), elapsedMillis))
        entries.add(viewEntry(VIEW_TAG, view))
        entries.add((listOf(MOVES_TAG) + moves.map { it.action.tag + it.cell }).joinToString(FIELD_SEPARATOR))
        if (zombie != null) {
            val trail = zombie.trail
            entries.add(
                fields(
                    ZOMBIE_TAG, zombie.level, zombie.unitsPerSecond, zombie.clockMillis, trail.clockMillis,
                    trail.units,
                ),
            )
            entries.add(cellsEntry(ZOMBIE_EATEN_TAG, trail.eaten))
            entries.add(cellsEntry(ZOMBIE_QUEUED_TAG, trail.queued))
            entries.add(cellsEntry(ZOMBIE_WAITING_TAG, trail.waiting))
            entries.add(cellsEntry(ZOMBIE_CROSSED_TAG, trail.crossed))
        }
        return entries.joinToString(ENTRY_SEPARATOR)
    }

    companion object {
        /**
         * Format version [serialize] writes and [parse] reads. Version 2 added
         * [SnapshotAction.AUTOPILOT_FLAG] and the silent cells to [fingerprint]; version 3 added the
         * zombie pursuit ([zombie]).
         */
        const val VERSION = 3

        /**
         * Version before [VERSION], which [parse] reads as it is: it differs only in having no zombie
         * pursuit, so such a snapshot reads as one of [VERSION] without [zombie].
         */
        const val PREVIOUS_VERSION = 2

        /**
         * Oldest format version [parse] still reads, the one of games interrupted before
         * [PREVIOUS_VERSION]. It differs only where [PREVIOUS_VERSION] added something (it has no
         * zombie pursuit either), so [parse] keeps such a snapshot when neither addition can matter: a
         * plain free game, a match or a campaign level, which have no silent cells (only frozen puzzles
         * have them), and no Essence game, whose autopilot flags version 1 stored as the player's. Its
         * moves must not use [SnapshotAction.AUTOPILOT_FLAG], unknown to it.
         */
        const val OLD_VERSION = 1

        /** Most moves [parse] accepts; a game has at most one move per cell and flag, far below it. */
        const val MAX_MOVES = 100_000

        private const val ENTRY_SEPARATOR = ";"
        private const val FIELD_SEPARATOR = ","
        private const val VERSION_TAG = "V"
        private const val BOARD_TAG = "B"
        private const val MATCH_TAG = "X"
        private const val PLAYER_VIEW_TAG = "P"
        private const val FINGERPRINT_TAG = "K"
        private const val STATE_TAG = "S"
        private const val VIEW_TAG = "W"
        private const val MOVES_TAG = "M"
        private const val ZOMBIE_TAG = "Z"
        private const val ZOMBIE_EATEN_TAG = "ZE"
        private const val ZOMBIE_QUEUED_TAG = "ZQ"
        private const val ZOMBIE_WAITING_TAG = "ZW"
        private const val ZOMBIE_CROSSED_TAG = "ZC"
        private val ZOMBIE_TAGS =
            setOf(ZOMBIE_TAG, ZOMBIE_EATEN_TAG, ZOMBIE_QUEUED_TAG, ZOMBIE_WAITING_TAG, ZOMBIE_CROSSED_TAG)

        /** Moves a single-player game can store, and those a match can. */
        private val SINGLE_ACTIONS =
            setOf(SnapshotAction.REVEAL, SnapshotAction.FLAG, SnapshotAction.AUTOPILOT_FLAG, SnapshotAction.CHORD)
        private val MATCH_ACTIONS =
            setOf(SnapshotAction.REVEAL, SnapshotAction.CLAIM, SnapshotAction.CHORD, SnapshotAction.AUTO_CLAIM)

        /** The [GameMode.Free] that stores [spec]: its size, seed, rooms, walls, generator version and hardness. */
        fun modeOf(spec: FreeGameSpec): GameMode.Free =
            GameMode.Free(spec.size, spec.seed, spec.rooms, spec.walls, spec.generator, hardness = spec.hardness)

        /**
         * Hash of what a board is built of and what its play never changes: the cells, which of them
         * are in play, the mines, the lock thresholds and the silent cells. Two boards with different
         * mines almost never share it. Valid once the mines are placed.
         */
        fun fingerprint(board: MinesweeperBoard): Int {
            var hash = FNV_OFFSET
            fun mix(value: Int) {
                hash = (hash xor value) * FNV_PRIME
            }
            mix(board.cellCount)
            for (cell in 0 until board.cellCount) {
                if (!board.isPresent(cell)) mix(-1 - cell)
                if (board.isMine(cell)) mix(cell)
                val lock = board.lockThreshold(cell)
                if (lock > 0) {
                    mix(cell)
                    mix(lock)
                }
                if (board.isSilent(cell)) {
                    mix(cell)
                    mix(SILENT_MARK)
                }
            }
            return hash
        }

        /** FNV-1a offset basis 0x811C9DC5, as a signed Int. */
        private const val FNV_OFFSET = -0x7ee3623b
        private const val FNV_PRIME = 0x01000193

        /** Mixed after a silent cell; no lock threshold is negative, so it never reads as one. */
        private const val SILENT_MARK = Int.MIN_VALUE

        /**
         * Reads the output of [serialize], of version [PREVIOUS_VERSION], and of version [OLD_VERSION]
         * where that one is safe to continue. Never throws. Null for null or blank text, another version,
         * a version [OLD_VERSION] snapshot of a frozen puzzle, an Essence game or with an autopilot flag,
         * a zombie pursuit in an older version, and any damage: a missing, repeated or unknown entry, a
         * wrong field count, a field that is not a number or out of range, an unknown board size, level
         * id, match mode or move tag, a move that does not belong to the kind of game, more than
         * [MAX_MOVES] moves or cells in a list, a view that is not finite or has no length, a match on
         * anything but a plain free-game board (a campaign level, a frozen puzzle or an Essence game), a
         * zombie pursuit with only some of its entries, in a match or on anything but a plain free-game
         * board of hardness 0.
         */
        fun parse(text: String?): GameSnapshot? {
            if (text.isNullOrBlank()) return null
            return try {
                read(text)
            } catch (e: RuntimeException) {
                null
            }
        }

        /**
         * True when [text] has an entry of a zombie pursuit, whether [parse] can read it or not, so a
         * stored pursuit that cannot be continued is still told apart from other games.
         */
        fun mentionsZombie(text: String?): Boolean {
            if (text.isNullOrBlank()) return false
            return text.split(ENTRY_SEPARATOR).any { it.substringBefore(FIELD_SEPARATOR).trim() in ZOMBIE_TAGS }
        }

        private fun read(text: String): GameSnapshot? {
            val entries = text.split(ENTRY_SEPARATOR).map { entry -> entry.split(FIELD_SEPARATOR).map { it.trim() } }
            val version = when (entries.first()) {
                listOf(VERSION_TAG, VERSION.toString()) -> VERSION
                listOf(VERSION_TAG, PREVIOUS_VERSION.toString()) -> PREVIOUS_VERSION
                listOf(VERSION_TAG, OLD_VERSION.toString()) -> OLD_VERSION
                else -> return null
            }
            val old = version == OLD_VERSION
            var mode: GameMode? = null
            var matchHead: List<String>? = null
            val playerViews = ArrayList<SnapshotView>()
            var fingerprint: Int? = null
            var state: List<String>? = null
            var view: SnapshotView? = null
            var moves: List<SnapshotMove>? = null
            val zombieEntries = HashMap<String, List<String>>()
            for (fields in entries.drop(1)) {
                when (fields[0]) {
                    BOARD_TAG -> {
                        if (mode != null) return null
                        mode = GameStats.parseMode(fields.drop(1)) ?: return null
                    }
                    MATCH_TAG -> {
                        // Without the first player (5th field) the match was started by player 0.
                        if (matchHead != null || fields.size !in 4..5) return null
                        matchHead = fields
                    }
                    PLAYER_VIEW_TAG -> playerViews.add(parseView(fields) ?: return null)
                    FINGERPRINT_TAG -> {
                        if (fingerprint != null || fields.size != 2) return null
                        fingerprint = fields[1].toIntOrNull() ?: return null
                    }
                    STATE_TAG -> {
                        if (state != null || fields.size != 4) return null
                        state = fields
                    }
                    VIEW_TAG -> {
                        if (view != null) return null
                        view = parseView(fields) ?: return null
                    }
                    MOVES_TAG -> {
                        if (moves != null || fields.size - 1 > MAX_MOVES) return null
                        // "M" alone is a game without moves; split gives it one field.
                        moves = fields.drop(1).map { parseMove(it) ?: return null }
                    }
                    in ZOMBIE_TAGS -> {
                        // Older versions had no zombie pursuit.
                        if (version != VERSION || zombieEntries.containsKey(fields[0])) return null
                        zombieEntries[fields[0]] = fields
                    }
                    else -> return null
                }
            }
            if (mode == null || fingerprint == null || state == null || view == null || moves == null) return null
            val match = matchHead?.let { head ->
                val matchMode = MatchMode.values().firstOrNull { it.name == head[1] } ?: return null
                val perTurn = head[2].toIntOrNull() ?: return null
                if (perTurn !in MatchEngine.MIN_MOVES_PER_TURN..MatchEngine.MAX_MOVES_PER_TURN) return null
                val handoff = parseFlag(head[3]) ?: return null
                if (playerViews.size != MatchEngine.PLAYERS) return null
                val first = if (head.size > 4) head[4].toIntOrNull() ?: return null else 0
                if (first !in 0 until MatchEngine.PLAYERS) return null
                SnapshotMatch(matchMode, perTurn, handoff, playerViews.toList(), first)
            }
            if (match == null && playerViews.isNotEmpty()) return null
            if (match != null && (mode !is GameMode.Free || mode.essence)) return null
            val allowed = if (match != null) MATCH_ACTIONS else SINGLE_ACTIONS
            if (moves.any { it.action !in allowed }) return null
            if (old && !continuesFromOldVersion(mode, moves)) return null
            val hintsLeft = state[1].toIntOrNull() ?: return null
            val moved = parseFlag(state[2]) ?: return null
            val elapsed = state[3].toLongOrNull() ?: return null
            if (hintsLeft < 0 || elapsed < 0L) return null
            val zombie = if (zombieEntries.isEmpty()) null else parseZombie(zombieEntries) ?: return null
            if (zombie != null && (match != null || mode !is GameMode.Free || mode.essence || mode.hardness != 0)) {
                return null
            }
            return GameSnapshot(mode, match, fingerprint, moves, hintsLeft, moved, elapsed, view, zombie)
        }

        /** The zombie part from its entries by tag; null unless all five are there and read. */
        private fun parseZombie(entries: Map<String, List<String>>): SnapshotZombie? {
            val head = entries[ZOMBIE_TAG] ?: return null
            if (head.size != 6) return null
            val level = head[1].toIntOrNull() ?: return null
            val unitsPerSecond = head[2].toDoubleOrNull() ?: return null
            val clock = head[3].toLongOrNull() ?: return null
            val trailClock = head[4].toLongOrNull() ?: return null
            val units = head[5].toDoubleOrNull() ?: return null
            val trail = ZombieTrail.State(
                clockMillis = trailClock,
                units = units,
                eaten = parseCells(entries[ZOMBIE_EATEN_TAG] ?: return null) ?: return null,
                queued = parseCells(entries[ZOMBIE_QUEUED_TAG] ?: return null) ?: return null,
                waiting = parseCells(entries[ZOMBIE_WAITING_TAG] ?: return null) ?: return null,
                crossed = parseCells(entries[ZOMBIE_CROSSED_TAG] ?: return null) ?: return null,
            )
            // Values out of range throw here, and parse turns that into null.
            return SnapshotZombie(level, unitsPerSecond, clock, trail)
        }

        /** The cells of a list entry, the tag first; null for a field that is not a cell number. */
        private fun parseCells(fields: List<String>): List<Int>? {
            if (fields.size - 1 > MAX_MOVES) return null
            // A tag alone is an empty list; split gives it one field.
            return fields.drop(1).map { field ->
                if (field.isEmpty() || !field.all { it in '0'..'9' }) return null
                field.toIntOrNull() ?: return null
            }
        }

        /**
         * True when a version [OLD_VERSION] snapshot of [mode] with [moves] reads the same as in
         * [VERSION]: no silent cells on the board, which only frozen puzzles have, so [fingerprint] is
         * unchanged, and no autopilot, so every flag is the player's.
         */
        private fun continuesFromOldVersion(mode: GameMode, moves: List<SnapshotMove>): Boolean {
            if (moves.any { it.action == SnapshotAction.AUTOPILOT_FLAG }) return false
            return when (mode) {
                is GameMode.Frozen -> false
                is GameMode.Free -> !mode.essence
                is GameMode.Level -> true
            }
        }

        private fun parseView(fields: List<String>): SnapshotView? {
            if (fields.size != 6) return null
            val numbers = fields.drop(1).map { it.toFloatOrNull() ?: return null }
            val view = SnapshotView(numbers[0], numbers[1], numbers[2], numbers[3], numbers[4])
            return if (view.isValid) view else null
        }

        private fun parseMove(field: String): SnapshotMove? {
            if (field.length < 2) return null
            val action = SnapshotAction.byTag(field.substring(0, 1)) ?: return null
            val digits = field.substring(1)
            if (!digits.all { it in '0'..'9' }) return null
            val cell = digits.toIntOrNull() ?: return null
            return SnapshotMove(action, cell)
        }

        private fun cellsEntry(tag: String, cells: List<Int>): String =
            (listOf<Any>(tag) + cells).joinToString(FIELD_SEPARATOR)

        private fun viewEntry(tag: String, view: SnapshotView): String =
            fields(tag, view.w, view.x, view.y, view.z, view.zoom)

        private fun fields(vararg values: Any): String = values.joinToString(FIELD_SEPARATOR)

        private fun flag(value: Boolean): String = if (value) "1" else "0"

        private fun parseFlag(text: String): Boolean? = when (text) {
            "1" -> true
            "0" -> false
            else -> null
        }
    }
}
