package com.example.spheresweeper.logic

import java.util.concurrent.CancellationException
import kotlin.random.Random

/**
 * Everything that fixes one free game: its [size], the [seed] of the [StableRandom] that draws the
 * layout and the mines, the room count passed to [BoardLayout.generate] ([rooms], which may be 0 after
 * failed draws with the size's rooms), whether the board has walls ([walls]) and the share of the land
 * that holds a mine ([mineDensity]: the size's [BoardSize.mineDensity] for a single-player game,
 * [FreeGame.MATCH_MINE_DENSITY] for a match) and the version of the mine placement ([generator]).
 * [FreeGame.build] turns the same spec into the same board.
 * Without walls the board has no rooms either, since rooms are separated by walls.
 *
 * [generator] picks how [NoGuessGenerator.generate] places the mines: [GENERATOR_ORIGINAL] the way of
 * the versions before it existed, [GENERATOR_REGION_REPAIRS] with its `regionRepairs`. A seed stored
 * before the field existed carries no version and means [GENERATOR_ORIGINAL], the default here, so it
 * still rebuilds its board; [FreeGame.draw] gives new games [CURRENT_GENERATOR]. On a board without
 * rooms both versions place the same mines.
 *
 * [hardness] 0 is a plain board; 1..[BoardSize.HARD_LEVELS] is a hard board of that level, whose mines
 * are then moved by the search of [NoGuessGenerator.generate]. A hard board always has a hard version
 * ([isHardGenerator]: [GENERATOR_HARD] or [GENERATOR_HARD_V4], mines placed as with
 * [GENERATOR_REGION_REPAIRS], then the search) and only a hard board has one, so a stored version tells
 * whether the board is hard and plain boards keep [CURRENT_GENERATOR]. Only sizes with
 * [BoardSize.supportsHard] have hard boards.
 */
data class FreeGameSpec(
    val size: BoardSize,
    val seed: Long,
    val rooms: Int,
    val walls: Boolean,
    val mineDensity: Double = size.mineDensity,
    val generator: Int = GENERATOR_ORIGINAL,
    val hardness: Int = 0,
) {
    init {
        require(rooms >= 0) { "negative room count $rooms" }
        require(walls || rooms == 0) { "a board without walls has no rooms, got $rooms" }
        require(mineDensity > 0.0 && mineDensity < 1.0) { "mine density $mineDensity outside 0..1" }
        require(generator in GENERATOR_ORIGINAL..LATEST_GENERATOR) { "unknown generator version $generator" }
        require(hardness in 0..BoardSize.HARD_LEVELS) { "hardness $hardness outside 0..${BoardSize.HARD_LEVELS}" }
        require((hardness > 0) == isHardGenerator(generator)) {
            "hardness $hardness does not go with generator version $generator"
        }
        require(hardness == 0 || size.supportsHard) { "$size has no hard boards" }
    }

    companion object {
        /** True for the versions of hard boards: [GENERATOR_HARD] and [GENERATOR_HARD_V4]. */
        fun isHardGenerator(generator: Int): Boolean = generator == GENERATOR_HARD || generator == GENERATOR_HARD_V4

        /** Mines placed as before [generator] existed; repairs move mines anywhere on the board. */
        const val GENERATOR_ORIGINAL = 1

        /** Mines placed with `regionRepairs` of [NoGuessGenerator.generate]: moved mines stay in their room. */
        const val GENERATOR_REGION_REPAIRS = 2

        /**
         * Mines placed as with [GENERATOR_REGION_REPAIRS] and then moved towards a reasoning target
         * ([BoardSize.hardReasoning]); the version of the hard boards drawn before
         * [GENERATOR_HARD_V4], which their stored specs still rebuild.
         */
        const val GENERATOR_HARD = 3

        /**
         * Mines placed as with [GENERATOR_REGION_REPAIRS] and then moved by the search of
         * [NoGuessGenerator.generate] with `capOpening`: towards [BoardSize.hardReasoningFor] reasoning
         * steps per safe cell, fewer with rooms ([BoardSize.hardRoomShare]), with an opening never larger than that
         * of the plain board, and on the hardest level towards [BoardSize.hardDeep] deep steps, cleared
         * by [DeepSolver]. The version [FreeGame.draw] gives new hard games.
         */
        const val GENERATOR_HARD_V4 = 4

        /** Version [FreeGame.draw] gives new plain games; hard ones get [CURRENT_HARD_GENERATOR]. */
        const val CURRENT_GENERATOR = GENERATOR_REGION_REPAIRS

        /** Version [FreeGame.draw] gives new hard games. */
        const val CURRENT_HARD_GENERATOR = GENERATOR_HARD_V4

        /** Highest version a spec may have. */
        const val LATEST_GENERATOR = GENERATOR_HARD_V4
    }
}

/** A free game ready to play: [board] already has its mines and [start] revealed. */
class PreparedFreeGame(
    val spec: FreeGameSpec,
    val layout: BoardLayout,
    /** Cell revealed at the start. */
    val start: Int,
    /** Mine cells, sorted ascending. */
    val mines: IntArray,
    val board: MinesweeperBoard,
    /** [NoGuessLayout.reasoning] of the mines: reasoning steps the solver needs to clear the board. */
    val reasoning: Int = 0,
    /** [NoGuessLayout.deep] of the mines: deep steps [DeepSolver] needs to clear the board. */
    val deep: Int = 0,
)

/** Builds free games of a [BoardSize] from a seed, and draws new ones with fresh seeds. */
object FreeGame {

    /** Draws of a free game with its rooms, and then again without rooms, before [draw] gives up. */
    const val ATTEMPTS = 5

    /**
     * Share of the land that holds a mine on a match board, whatever its size; denser than every
     * [BoardSize.mineDensity], so a single first move rarely opens a large part of the board.
     */
    const val MATCH_MINE_DENSITY = 0.25

    /**
     * Builds the game of [spec] on [geometry] (which must have the size's frequency). The ocean, rooms,
     * walls, portals, far cells, line cells, locks, the mines and the start cell all come from one
     * [StableRandom] seeded with [FreeGameSpec.seed], the same way [Campaign.buildLevel] builds a level,
     * except that the ocean of a size with [BoardSize.islands] covers [BoardSize.OCEAN_SHARE] of the
     * sphere. No size has islands, so a free board is the whole sphere and gets exactly [BoardSize.mines]
     * at the size's own density.
     * [FreeGameSpec.walls] false leaves out the size's walls and its rooms; every other count of the
     * size stays, and its locks then count the whole board. The mine count is [FreeGameSpec.mineDensity]
     * of the land of the built layout ([minesOnLand] with the size's locks, the same as
     * [BoardSize.minesFor] at the size's own density). A spec without rooms places the mines with
     * `forbidEmptyLines` of [NoGuessGenerator.generate], so every line cell counts at least one mine in
     * its row. A spec with
     * rooms places them without it: there a line cell stands at a passage, and a row without mines tells
     * the player that the way into the next room is clear.
     *
     * The mines are placed with `regionRepairs` when [FreeGameSpec.generator] is
     * [FreeGameSpec.GENERATOR_REGION_REPAIRS] or later. A hard spec ([FreeGameSpec.hardness] above 0)
     * then gets the search of [NoGuessGenerator.generate] for its level. With
     * [FreeGameSpec.GENERATOR_HARD] that is the target [BoardSize.hardReasoning] (for a board with rooms
     * when the drawn layout has rooms) and the limit [BoardSize.hardProposals]. With
     * [FreeGameSpec.GENERATOR_HARD_V4] it is the search with `capOpening`, the target
     * [BoardSize.hardReasoningFor] of the layout's safe cells, the deep target [BoardSize.hardDeep] and
     * the limit [BoardSize.hardProposalsFor], rooms again as drawn.
     *
     * The returned board can already be [GameStatus.WON] when the start reveals every safe cell; [draw]
     * never hands out such a game.
     *
     * [cancelled] goes to [NoGuessGenerator.generate], which asks it while it places the mines.
     *
     * @throws IllegalStateException or [IllegalArgumentException] when a generator fails on this seed;
     *   [draw] then tries another one.
     * @throws CancellationException when [cancelled] returns true.
     */
    fun build(spec: FreeGameSpec, geometry: SphereGeometry, cancelled: () -> Boolean = { false }): PreparedFreeGame {
        val size = spec.size
        require(geometry.frequency == size.frequency) {
            "$size needs frequency ${size.frequency}, got ${geometry.frequency}"
        }
        val random = StableRandom(spec.seed)
        val drawn = BoardLayout.generate(
            geometry, if (spec.walls) size.walls else 0, size.wallMinLength, size.wallMaxLength, size.farCells,
            random, size.lineCells, size.islands, size.portals, spec.rooms, BoardSize.OCEAN_SHARE,
        )
        val mines = minesOnLand(spec.mineDensity, drawn, size.locks)
        val level = spec.hardness
        val rooms = drawn.hasRooms
        val regionRepairs = spec.generator >= FreeGameSpec.GENERATOR_REGION_REPAIRS
        val generated = when (spec.generator) {
            FreeGameSpec.GENERATOR_HARD_V4 -> NoGuessGenerator.generate(
                drawn, mines, random, size.locks, forbidEmptyLines = spec.rooms == 0, regionRepairs = regionRepairs,
                reasoningTarget = size.hardReasoningFor(rooms, drawn.presentCount - mines, level),
                maxProposals = size.hardProposalsFor(rooms, level), cancelled = cancelled, capOpening = true,
                deepTarget = size.hardDeep(rooms, level),
            )
            FreeGameSpec.GENERATOR_HARD -> NoGuessGenerator.generate(
                drawn, mines, random, size.locks, forbidEmptyLines = spec.rooms == 0, regionRepairs = regionRepairs,
                reasoningTarget = size.hardReasoning(rooms, level), maxProposals = size.hardProposals(level),
                cancelled = cancelled,
            )
            else -> NoGuessGenerator.generate(
                drawn, mines, random, size.locks, forbidEmptyLines = spec.rooms == 0, regionRepairs = regionRepairs,
                cancelled = cancelled,
            )
        }
        val board = MinesweeperBoard(
            drawn.scopes, mines, lives = size.lives,
            present = drawn.presentMask(), lockThresholds = generated.lockThresholds,
            lockRegions = generated.lockRegions,
        )
        board.startWith(generated.mines, generated.start)
        return PreparedFreeGame(spec, drawn, generated.start, generated.mines, board, generated.reasoning, generated.deep)
    }

    /**
     * A new free game of [size] on [geometry], with or without [walls], with [mineDensity] of its land
     * mined ([FreeGameSpec.mineDensity]; a match passes [MATCH_MINE_DENSITY]). Every attempt takes a new
     * seed from [seeds] and calls [build]. Both generators can fail on a rare seed: [BoardLayout.generate]
     * when an island cannot be split into the asked rooms or no portal fits, [NoGuessGenerator.generate]
     * when it runs out of layouts. An attempt also fails when its board is not [GameStatus.PLAYING]
     * after the start: on a small board with few mines the start can reveal every safe cell, and such
     * a board is already [GameStatus.WON]. It fails too when its ocean has more than [maxOceanCells]
     * cells: [BoardLayout.generate] aims at [BoardSize.OCEAN_SHARE], but its islands can stop growing
     * before they reach the land it drew, which leaves more ocean. The check lives here, not in the
     * layout, because campaign levels are drawn by the same layout code and must not change. A size
     * without islands, which is every size now, has no ocean and always passes this check. A new seed
     * almost always succeeds, so a failure is retried up to [ATTEMPTS] times. Rooms cause most of these
     * failures, so after that the game is drawn without rooms (the size's walls, ocean, portals and
     * locks stay), again with up to [ATTEMPTS] seeds. A game without [walls] has no rooms from the first
     * attempt. Only a size that fails every attempt, which points to a broken [BoardSize], passes the
     * last error on.
     *
     * The returned game is always [GameStatus.PLAYING] with at most [maxOceanCells] ocean cells, so it
     * can start a [MatchEngine]. Its [PreparedFreeGame.spec] holds the seed, the room count, the mine
     * density and the generator version ([FreeGameSpec.CURRENT_GENERATOR]) of the attempt that
     * succeeded, so [build] gives back the same game.
     *
     * [hardness] above 0 draws a hard game of that level ([FreeGameSpec.hardness], version
     * [FreeGameSpec.CURRENT_HARD_GENERATOR]); the seeds are taken from [seeds] in the same way.
     *
     * [cancelled] is asked before every attempt and passed to [build]. Once it returns true the draw
     * stops with a [CancellationException], without trying further seeds; asking it takes nothing from
     * [seeds].
     *
     * @throws IllegalStateException or [IllegalArgumentException] with the error of the last attempt
     *   when every attempt fails; a board that is not in play or has too much ocean fails with
     *   [IllegalStateException].
     * @throws IllegalArgumentException at once when [hardness] is outside 0..[BoardSize.HARD_LEVELS] or
     *   above 0 for a size without [BoardSize.supportsHard].
     * @throws CancellationException when [cancelled] returns true.
     */
    fun draw(
        geometry: SphereGeometry,
        size: BoardSize,
        walls: Boolean,
        seeds: Random = Random.Default,
        mineDensity: Double = size.mineDensity,
        cancelled: () -> Boolean = { false },
        hardness: Int = 0,
    ): PreparedFreeGame =
        draw(geometry, size, walls, seeds, mineDensity, cancelled, hardness) { spec, g -> build(spec, g, cancelled) }

    /** [draw] with [builder] in place of [build], so tests can make attempts fail. */
    internal fun draw(
        geometry: SphereGeometry,
        size: BoardSize,
        walls: Boolean,
        seeds: Random,
        mineDensity: Double = size.mineDensity,
        cancelled: () -> Boolean = { false },
        hardness: Int = 0,
        builder: (FreeGameSpec, SphereGeometry) -> PreparedFreeGame,
    ): PreparedFreeGame {
        require(hardness in 0..BoardSize.HARD_LEVELS) { "hardness $hardness outside 0..${BoardSize.HARD_LEVELS}" }
        require(hardness == 0 || size.supportsHard) { "$size has no hard boards" }
        val generator = if (hardness > 0) FreeGameSpec.CURRENT_HARD_GENERATOR else FreeGameSpec.CURRENT_GENERATOR
        var failure: RuntimeException? = null
        for (attempt in 0 until 2 * ATTEMPTS) {
            if (cancelled()) throw CancellationException("free game draw cancelled after $attempt attempts")
            val rooms = if (walls && attempt < ATTEMPTS) size.rooms else 0
            val spec = FreeGameSpec(size, seeds.nextLong(), rooms, walls, mineDensity, generator, hardness)
            try {
                val game = builder(spec, geometry)
                check(game.board.status == GameStatus.PLAYING) {
                    "the start of seed ${spec.seed} leaves the board ${game.board.status}"
                }
                val cells = game.layout.scopes.size
                val ocean = cells - game.layout.presentCount
                check(ocean <= maxOceanCells(cells)) {
                    "the ocean of seed ${spec.seed} covers $ocean of $cells cells, above ${BoardSize.OCEAN_SHARE.endInclusive}"
                }
                return game
            } catch (e: CancellationException) {
                throw e
            } catch (e: IllegalStateException) {
                failure = e
            } catch (e: IllegalArgumentException) {
                failure = e
            }
        }
        throw checkNotNull(failure)
    }

    /**
     * Most ocean cells a drawn free game may have on a sphere of [cellCount] cells: the share
     * [BoardSize.OCEAN_SHARE] ends at, rounded down to whole cells, so the share never goes above it.
     */
    internal fun maxOceanCells(cellCount: Int): Int = (cellCount * BoardSize.OCEAN_SHARE.endInclusive).toInt()
}
