package com.example.spheresweeper.logic

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test
import kotlin.random.Random

/**
 * Hard boards of the generator version [FreeGameSpec.GENERATOR_HARD_V4]: the search of
 * [NoGuessGenerator.generate] with `capOpening` and `deepTarget`, the tuning of [BoardSize] for it and
 * the specs, records and snapshots of such boards next to those of [FreeGameSpec.GENERATOR_HARD].
 */
class HardBoardV4Test {

    private val geometries = HashMap<Int, SphereGeometry>()

    private fun geometry(size: BoardSize): SphereGeometry =
        geometries.getOrPut(size.frequency) { SphereGeometry.build(size.frequency) }

    /** A hard spec of version 4 built, and the plain board of the same seed. */
    private fun buildPair(size: BoardSize, seed: Long, walls: Boolean, level: Int): Pair<PreparedFreeGame, PreparedFreeGame>? {
        val rooms = if (walls) size.rooms else 0
        val spec = FreeGameSpec(size, seed, rooms, walls, generator = FreeGameSpec.GENERATOR_HARD_V4, hardness = level)
        return try {
            val hard = FreeGame.build(spec, geometry(size))
            val plain = FreeGame.build(spec.copy(generator = FreeGameSpec.GENERATOR_REGION_REPAIRS, hardness = 0), geometry(size))
            hard to plain
        } catch (e: IllegalStateException) {
            null
        } catch (e: IllegalArgumentException) {
            null
        }
    }

    private fun mask(game: PreparedFreeGame): BooleanArray =
        BooleanArray(game.layout.scopes.size).also { m -> for (cell in game.mines) m[cell] = true }

    /** Cells the start of [game] reveals before any deduction. */
    private fun opening(game: PreparedFreeGame): Int {
        val solver = LogicSolver(game.layout.scopes, game.layout.presentMask())
        solver.load(mask(game), lockThresholds(game), regions(game))
        solver.reveal(game.start)
        return solver.revealedCount
    }

    private fun lockThresholds(game: PreparedFreeGame): IntArray =
        IntArray(game.layout.scopes.size) { game.board.lockThreshold(it) }

    private fun regions(game: PreparedFreeGame): IntArray? {
        if (game.board.lockCount == 0 || !game.layout.hasRooms) return null
        val layout = game.layout
        val locked = HashSet<Int>()
        for (cell in layout.scopes.indices) if (game.board.lockThreshold(cell) > 0) locked.add(layout.regionOf(cell))
        return IntArray(layout.scopes.size) { if (layout.regionOf(it) in locked) layout.regionOf(it) else -1 }
    }

    /**
     * Every version 4 board keeps the plain board's start, mine count and locks, opens no more cells at
     * the start than the plain board and at least [NoGuessGenerator.OPENING_FLOOR_SHARE] of them, and is
     * cleared with the reported steps: below the hardest level by [LogicSolver], on it by [DeepSolver].
     */
    @Test
    fun aVersion4BoardKeepsItsGuarantees() {
        var checked = 0
        for (size in listOf(BoardSize.SMALL, BoardSize.MEDIUM, BoardSize.LARGE, BoardSize.HUGE)) {
            for (walls in listOf(true, false)) {
                for (level in 1..BoardSize.HARD_LEVELS) {
                    for (seed in 0L until 3L) {
                        val (hard, plain) = buildPair(size, seed * 37L + level, walls, level) ?: continue
                        val label = "$size walls=$walls level $level seed $seed"
                        checked++
                        assertEquals("$label start", plain.start, hard.start)
                        assertEquals("$label mine count", plain.mines.size, hard.mines.size)
                        for (cell in hard.layout.scopes.indices) {
                            assertEquals("$label lock $cell", plain.board.lockThreshold(cell), hard.board.lockThreshold(cell))
                        }
                        val open = opening(hard)
                        val plainOpen = opening(plain)
                        assertTrue("$label opening $open above plain $plainOpen", open <= plainOpen)
                        assertTrue(
                            "$label opening $open below the floor of $plainOpen",
                            open >= (plainOpen * NoGuessGenerator.OPENING_FLOOR_SHARE).toInt(),
                        )
                        val present = hard.layout.presentMask()
                        val deep = DeepSolver(hard.layout.scopes, present)
                        deep.load(mask(hard), lockThresholds(hard), regions(hard))
                        deep.reveal(hard.start)
                        assertTrue("$label cleared by DeepSolver", deep.run())
                        assertEquals("$label reasoning", hard.reasoning, deep.reasoningSteps)
                        assertEquals("$label deep", hard.deep, deep.deepSteps)
                        if (level < BoardSize.HARD_LEVELS) {
                            assertEquals("$label no deep step below the hardest level", 0, hard.deep)
                            val logic = LogicSolver(hard.layout.scopes, present)
                            logic.load(mask(hard), lockThresholds(hard), regions(hard))
                            logic.reveal(hard.start)
                            assertTrue("$label cleared by LogicSolver", logic.run())
                            assertEquals("$label reasoning", hard.reasoning, logic.reasoningSteps)
                        }
                        assertEquals("$label in play", GameStatus.PLAYING, hard.board.status)
                    }
                }
            }
        }
        assertTrue("too few boards: $checked", checked >= 60)
    }

    /**
     * The hardest level mostly reaches its deep steps, so it needs three or more numbers together at
     * least once on nearly every board, and boards without walls and boards with rooms mostly reach
     * their reasoning targets too.
     */
    @Test
    fun theHardestLevelMostlyReachesItsTargets() {
        var boards = 0
        var deepOnTarget = 0
        var withDeep = 0
        var open = 0
        var openOnTarget = 0
        var withRooms = 0
        var roomsOnTarget = 0
        for (size in listOf(BoardSize.MEDIUM, BoardSize.LARGE, BoardSize.HUGE)) {
            for (walls in listOf(true, false)) {
                for (seed in 0L until 4L) {
                    val (hard, _) = buildPair(size, 500L + seed, walls, BoardSize.HARD_LEVELS) ?: continue
                    boards++
                    val rooms = hard.layout.hasRooms
                    if (hard.deep >= size.hardDeep(rooms, BoardSize.HARD_LEVELS)) deepOnTarget++
                    if (hard.deep > 0) withDeep++
                    val safe = hard.layout.presentCount - hard.mines.size
                    val onTarget = hard.reasoning >= size.hardReasoningFor(rooms, safe, BoardSize.HARD_LEVELS)
                    if (!walls) {
                        open++
                        if (onTarget) openOnTarget++
                    }
                    if (rooms) {
                        withRooms++
                        if (onTarget) roomsOnTarget++
                    }
                }
            }
        }
        val summary = "$boards boards, $deepOnTarget on the deep target, $withDeep with a deep step, " +
            "$openOnTarget of $open open boards and $roomsOnTarget of $withRooms with rooms on the reasoning target"
        assertTrue(summary, deepOnTarget * 10 >= boards * 6)
        assertTrue(summary, withDeep * 10 >= boards * 8)
        assertTrue(summary, openOnTarget * 4 >= open * 3)
        assertTrue(summary, withRooms > 0 && roomsOnTarget * 4 >= withRooms * 3)
    }

    @Test
    fun withoutCapOpeningTheSearchIsThatOfVersion3() {
        val size = BoardSize.LARGE
        val layout = BoardLayout.generate(
            geometry(size), 0, size.wallMinLength, size.wallMaxLength, size.farCells, StableRandom(4L),
            size.lineCells, size.islands, size.portals, 0, BoardSize.OCEAN_SHARE,
        )
        val mines = size.minesFor(layout)
        val target = size.hardReasoning(false, 2)
        val v3 = NoGuessGenerator.generate(
            layout, mines, StableRandom(9L), size.locks, forbidEmptyLines = true, regionRepairs = true,
            reasoningTarget = target, maxProposals = size.hardProposals(2),
        )
        val same = NoGuessGenerator.generate(
            layout, mines, StableRandom(9L), size.locks, forbidEmptyLines = true, regionRepairs = true,
            reasoningTarget = target, maxProposals = size.hardProposals(2), capOpening = false, deepTarget = 0,
        )
        assertArrayEquals(v3.mines, same.mines)
        assertEquals(0, same.deep)
        try {
            NoGuessGenerator.generate(layout, mines, StableRandom(9L), deepTarget = 1)
            fail("a deep target without capOpening was accepted")
        } catch (e: IllegalArgumentException) {
            // expected
        }
    }

    @Test
    fun theTuningOfVersion4() {
        for (size in BoardSize.values()) {
            if (!size.supportsHard) continue
            val openSafe = size.cellCount - size.mines
            for (level in 1..BoardSize.HARD_LEVELS) {
                // A board without ocean has the open board's safe cells, with or without rooms.
                val open = size.hardReasoningFor(false, openSafe, level)
                assertEquals("$size $level", size.hardReasoning(false, level), open)
                assertTrue("$size $level more cells", size.hardReasoningFor(false, 2 * openSafe, level) >= 2 * open - 1)
                // With rooms: the open target on the lowest level, below it above that, never below the level
                // under it, and at least the rooms target of version 3 (on the hardest level: of the level
                // under it, whose boards needed no deep step).
                val rooms = size.hardReasoningFor(true, openSafe, level)
                if (level == 1) {
                    assertEquals("$size rooms 1", open, rooms)
                } else {
                    assertTrue("$size rooms $level", rooms < open)
                    assertTrue("$size rooms $level rising", rooms >= size.hardReasoningFor(true, openSafe, level - 1))
                }
                val version3 = size.hardReasoning(true, minOf(level, BoardSize.HARD_LEVELS - 1))
                assertTrue("$size rooms $level against version 3", rooms >= version3)
                for (rooms in listOf(true, false)) {
                    val deep = size.hardDeep(rooms, level)
                    if (level < BoardSize.HARD_LEVELS) assertEquals("$size $level deep", 0, deep) else assertTrue("$size deep", deep > 0)
                    assertTrue("$size $level proposals", size.hardProposalsFor(rooms, level) >= size.hardProposals(level))
                }
            }
            assertTrue("$size rooms deep", size.hardRoomDeep <= size.hardOpenDeep)
            assertTrue("$size rooms share", size.hardRoomShare in 1..99)
            assertTrue(
                "$size rooms: hardest above lowest",
                size.hardReasoningFor(true, openSafe, BoardSize.HARD_LEVELS) > size.hardReasoningFor(true, openSafe, 1),
            )
        }
    }

    @Test
    fun specsRecordsAndSnapshotsTakeBothHardVersions() {
        val size = BoardSize.MEDIUM
        for (generator in listOf(FreeGameSpec.GENERATOR_HARD, FreeGameSpec.GENERATOR_HARD_V4)) {
            assertTrue(FreeGameSpec.isHardGenerator(generator))
            for (level in 1..BoardSize.HARD_LEVELS) {
                FreeGameSpec(size, 1L, size.rooms, true, generator = generator, hardness = level)
                val mode = GameMode.Free(size, 1L, size.rooms, true, generator, hardness = level)
                val fields = GameStats.modeFields(mode).map { it.toString() }
                assertEquals("$generator $level", mode, GameStats.parseMode(fields))
            }
            for (bad in listOf(
                { FreeGameSpec(size, 1L, 0, false, generator = generator) },
                { GameMode.Free(size, 1L, 0, false, generator) },
                { FreeGameSpec(BoardSize.TINY, 1L, 0, false, generator = generator, hardness = 1) },
            )) {
                try {
                    bad()
                    fail("version $generator without a hardness was accepted")
                } catch (e: IllegalArgumentException) {
                    // expected
                }
            }
            assertEquals(null, GameStats.parseMode(listOf("F", "MEDIUM", "1", "0", "0", "$generator")))
        }
        for (plain in listOf(FreeGameSpec.GENERATOR_ORIGINAL, FreeGameSpec.GENERATOR_REGION_REPAIRS)) {
            assertFalse(FreeGameSpec.isHardGenerator(plain))
        }
        assertEquals(FreeGameSpec.GENERATOR_HARD_V4, FreeGameSpec.LATEST_GENERATOR)
        assertEquals(FreeGameSpec.GENERATOR_HARD_V4, FreeGameSpec.CURRENT_HARD_GENERATOR)
        assertEquals(FreeGameSpec.GENERATOR_REGION_REPAIRS, FreeGameSpec.CURRENT_GENERATOR)
    }

    /** A saved game on a version 3 board still loads and rebuilds the board it was played on. */
    @Test
    fun aStoredVersion3GameStillRebuildsItsBoard() {
        val size = BoardSize.SMALL
        val geometry = geometry(size)
        for (generator in listOf(FreeGameSpec.GENERATOR_HARD, FreeGameSpec.GENERATOR_HARD_V4)) {
            val spec = FreeGameSpec(size, 11L, 0, false, generator = generator, hardness = 3)
            val game = FreeGame.build(spec, geometry)
            val snapshot = GameSnapshot(
                mode = GameSnapshot.modeOf(spec),
                match = null,
                fingerprint = GameSnapshot.fingerprint(game.board),
                moves = emptyList(),
                hintsLeft = 1,
                playerMoved = false,
                elapsedMillis = 0L,
                view = SnapshotView(1f, 0f, 0f, 0f, 1f),
            )
            val parsed = GameSnapshot.parse(snapshot.serialize())
            assertNotNull("version $generator", parsed)
            assertEquals(spec, parsed!!.freeGameSpec())
            val rebuilt = FreeGame.build(parsed.freeGameSpec()!!, geometry)
            assertEquals("version $generator", snapshot.fingerprint, GameSnapshot.fingerprint(rebuilt.board))
        }
    }

    /** New hard draws, also in the "Esencja" mode, get version 4 and rebuild from their spec. */
    @Test
    fun newHardDrawsGetVersion4() {
        for (size in listOf(BoardSize.SMALL, BoardSize.LARGE)) {
            for (level in 1..BoardSize.HARD_LEVELS) {
                val game = FreeGame.draw(geometry(size), size, walls = true, seeds = Random(level * 3L), hardness = level)
                assertEquals(FreeGameSpec.GENERATOR_HARD_V4, game.spec.generator)
                val rebuilt = FreeGame.build(game.spec, geometry(size))
                assertArrayEquals(game.mines, rebuilt.mines)
                assertEquals(game.deep, rebuilt.deep)
            }
        }
    }
}
