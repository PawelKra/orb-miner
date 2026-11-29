package com.example.spheresweeper.logic

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test
import java.util.concurrent.CancellationException
import kotlin.random.Random

/**
 * `regionRepairs` of [NoGuessGenerator.generate], the generator version of [FreeGameSpec] that turns it
 * on, and stopping a generation through `cancelled`.
 */
class RegionRepairTest {

    private val geometries = HashMap<Int, SphereGeometry>()

    private fun geometry(size: BoardSize): SphereGeometry =
        geometries.getOrPut(size.frequency) { SphereGeometry.build(size.frequency) }

    /** The layout [FreeGame.build] draws from [random] for [size] with walls and rooms, or null when it fails. */
    private fun roomsLayout(size: BoardSize, random: Random): BoardLayout? = try {
        BoardLayout.generate(
            geometry(size), size.walls, size.wallMinLength, size.wallMaxLength, size.farCells,
            random, size.lineCells, size.islands, size.portals, size.rooms, BoardSize.OCEAN_SHARE,
        )
    } catch (e: IllegalStateException) {
        null
    } catch (e: IllegalArgumentException) {
        null
    }

    /** Regions of [layout] with at least four fifths of their cells mined. */
    private fun denseRegions(layout: BoardLayout, mines: IntArray): Int {
        val cells = IntArray(layout.regionCount)
        val mined = IntArray(layout.regionCount)
        val present = layout.presentMask()
        for (cell in layout.scopes.indices) if (present[cell]) cells[layout.regionOf(cell)]++
        for (cell in mines) mined[layout.regionOf(cell)]++
        return cells.indices.count { cells[it] > 0 && mined[it] * 5 >= cells[it] * 4 }
    }

    /**
     * Bounds the work of placing mines on free boards with rooms, at the single-player and the match
     * density, over a fixed set of seeds. Without `regionRepairs` repairs fill room entrances with mines
     * and most drawn layouts use up every repair step: these 120 boards then take about 3000 repair steps
     * and 14 redraws each, one of them over 200 redraws, and 29 rooms end up with at least four fifths of
     * their cells mined. With the flag they take about 150 steps and a third of a redraw each, at most 10
     * redraws, with 1 such room. The limits sit at about twice that, far below the work without the flag.
     */
    @Test
    fun regionRepairsBoundTheWorkOnBoardsWithRooms() {
        val sizes = listOf(BoardSize.LARGE, BoardSize.HUGE, BoardSize.GIANT, BoardSize.MEGA, BoardSize.GARGANTUAN)
        var boards = 0
        var repairs = 0L
        var redraws = 0L
        var worstRedraws = 0
        var dense = 0
        for (size in sizes) {
            for (density in listOf(size.mineDensity, FreeGame.MATCH_MINE_DENSITY)) {
                for (seed in 0L until SEEDS) {
                    val random = StableRandom(seed * 7919L + size.ordinal)
                    val layout = roomsLayout(size, random) ?: continue
                    assertTrue("$size seed $seed has rooms", layout.hasRooms)
                    val mines = minesOnLand(density, layout, size.locks)
                    val generated = NoGuessGenerator.generate(layout, mines, random, size.locks, regionRepairs = true)
                    boards++
                    repairs += generated.repairs
                    redraws += generated.redraws
                    worstRedraws = maxOf(worstRedraws, generated.redraws)
                    dense += denseRegions(layout, generated.mines)
                }
            }
        }
        val summary = "$boards boards: $repairs repairs, $redraws redraws, worst $worstRedraws, $dense dense rooms"
        assertTrue("too few boards: $summary", boards >= sizes.size * 2 * SEEDS * 9 / 10)
        assertTrue("repairs: $summary", repairs <= MAX_REPAIRS_PER_BOARD * boards)
        assertTrue("redraws: $summary", redraws <= MAX_REDRAWS_PER_BOARD_PERCENT * boards / 100)
        assertTrue("worst redraws: $summary", worstRedraws <= MAX_REDRAWS)
        assertTrue("rooms full of mines: $summary", dense <= MAX_DENSE_ROOMS)
    }

    /** With `regionRepairs` a board with rooms is still cleared from its start without guessing. */
    @Test
    fun regionRepairsKeepBoardsSolvable() {
        for (size in listOf(BoardSize.SMALL, BoardSize.MEDIUM, BoardSize.LARGE, BoardSize.HUGE, BoardSize.GIANT)) {
            for (seed in 0L until 6L) {
                val label = "$size seed $seed"
                val random = StableRandom(seed + 500L)
                val layout = roomsLayout(size, random) ?: continue
                val mines = minesOnLand(FreeGame.MATCH_MINE_DENSITY, layout, size.locks)
                val generated = NoGuessGenerator.generate(layout, mines, random, size.locks, regionRepairs = true)
                assertEquals("$label mine count", mines, generated.mines.size)
                val mask = BooleanArray(layout.scopes.size)
                for (cell in generated.mines) mask[cell] = true
                assertFalse("$label start mined", mask[generated.start])
                val portals = layout.portalMask()
                for (cell in layout.scopes.indices) {
                    if (mask[cell]) assertTrue("$label mine $cell on land", layout.isPresent(cell))
                    if (mask[cell]) assertFalse("$label mine on lock $cell", generated.lockThresholds[cell] > 0)
                    if (mask[cell]) assertFalse("$label mine on portal $cell", portals[cell])
                }
                val solver = LogicSolver(layout.scopes, layout.presentMask())
                solver.load(mask, generated.lockThresholds, generated.lockRegions)
                solver.reveal(generated.start)
                assertTrue("$label solvable without guessing", solver.run())
            }
        }
    }

    /** On boards without rooms, open or with ocean, the flag places exactly the same mines. */
    @Test
    fun regionRepairsChangeNothingWithoutRooms() {
        for (size in listOf(BoardSize.MEDIUM, BoardSize.HUGE, BoardSize.GIANT)) {
            for (islands in listOf(0, 3)) {
                for (seed in 0L until 4L) {
                    val label = "$size islands=$islands seed $seed"
                    fun place(flag: Boolean): Pair<BoardLayout, NoGuessLayout> {
                        val random = StableRandom(seed + 40L)
                        val layout = BoardLayout.generate(
                            geometry(size), size.walls, size.wallMinLength, size.wallMaxLength, size.farCells,
                            random, size.lineCells, islands, size.portals, 0, BoardSize.OCEAN_SHARE,
                        )
                        return layout to NoGuessGenerator.generate(
                            layout, size.minesFor(layout), random, size.locks, forbidEmptyLines = true,
                            regionRepairs = flag,
                        )
                    }
                    val (layout, plain) = place(false)
                    val (_, flagged) = place(true)
                    assertFalse("$label has no rooms", layout.hasRooms)
                    assertEquals("$label start", plain.start, flagged.start)
                    assertArrayEquals("$label mines", plain.mines, flagged.mines)
                    assertArrayEquals("$label locks", plain.lockThresholds, flagged.lockThresholds)
                    assertEquals("$label repairs", plain.repairs, flagged.repairs)
                }
            }
        }
    }

    /**
     * A spec without a version uses the original generator, the one seeds stored before the version had,
     * and rebuilds the very boards with rooms that the app built before the version existed: their
     * fingerprints ([freeFingerprint]) in [ORIGINAL_BOARDS] were recorded with the app's code of that
     * time (release 0.7.2), single-player and match densities alike.
     */
    @Test
    fun aSpecWithoutAVersionRebuildsTheOriginalBoard() {
        for ((key, expected) in ORIGINAL_BOARDS) {
            val (size, seed, match) = key
            val density = if (match) FreeGame.MATCH_MINE_DENSITY else size.mineDensity
            val spec = FreeGameSpec(size, seed, size.rooms, walls = true, mineDensity = density)
            assertEquals("$spec version", FreeGameSpec.GENERATOR_ORIGINAL, spec.generator)
            val game = FreeGame.build(spec, geometry(size))
            assertTrue("$spec has rooms", game.layout.hasRooms)
            assertEquals("$spec fingerprint", expected, freeFingerprint(game))
        }
    }

    /**
     * 64-bit FNV-1a, in hex, over a canonical text of [game], the free-game counterpart of
     * [CampaignGoldenTest.describe]: the spec's size, seed, rooms and walls, the start cell, the sorted
     * mines, every wall as its corner indices in generator order, the far cells, every line cell with
     * its side and row, the ocean cells, the portal pairs and the lock thresholds.
     */
    private fun freeFingerprint(game: PreparedFreeGame): String {
        val layout = game.layout
        val spec = game.spec
        val cells = 0 until layout.scopes.size
        val text = buildString {
            append("size=").append(spec.size.name)
            append(";seed=").append(spec.seed)
            append(";rooms=").append(spec.rooms)
            append(";walls=").append(spec.walls)
            append(";start=").append(game.start)
            append(";mines=").append(game.mines.sorted().joinToString(","))
            append(";walls=")
            for (wall in layout.walls) append(wall.joinToString(",", "[", "]"))
            append(";far=").append(cells.filter { layout.isFar(it) }.joinToString(","))
            append(";lines=")
            append(
                cells.filter { layout.isLine(it) }.joinToString("|") {
                    "$it:${layout.lineSide(it)}:${layout.linePath(it).joinToString(",")}"
                },
            )
            append(";ocean=").append(cells.filter { !layout.isPresent(it) }.joinToString(","))
            append(";portals=")
            append(
                (0 until layout.portalPairCount).joinToString("|") { pair ->
                    val pairCells = cells.filter { layout.portalPair(it) == pair }
                    "${pairCells[0]}-${pairCells[1]}"
                },
            )
            append(";locks=")
            append(cells.filter { game.board.lockThreshold(it) > 0 }.joinToString("|") { "$it:${game.board.lockThreshold(it)}" })
        }
        var hash = 0xcbf29ce484222325uL.toLong()
        for (b in text.toByteArray(Charsets.UTF_8)) {
            hash = hash xor (b.toLong() and 0xFF)
            hash *= 0x100000001b3L
        }
        return hash.toULong().toString(16).padStart(16, '0')
    }

    /**
     * New games get the current version, which places the mines with `regionRepairs`; the same seed with
     * the original version gives another board on sizes with rooms, and both specs rebuild their own.
     */
    @Test
    fun drawnGamesUseTheCurrentGenerator() {
        assertEquals(FreeGameSpec.GENERATOR_REGION_REPAIRS, FreeGameSpec.CURRENT_GENERATOR)
        var differing = 0
        for (size in listOf(BoardSize.HUGE, BoardSize.GIANT, BoardSize.MEGA)) {
            for (walls in listOf(true, false)) {
                val label = "$size walls=$walls"
                val drawn = FreeGame.draw(geometry(size), size, walls, Random(size.ordinal * 3L + if (walls) 1 else 0))
                assertEquals("$label version", FreeGameSpec.CURRENT_GENERATOR, drawn.spec.generator)
                val rebuilt = FreeGame.build(drawn.spec, geometry(size))
                assertArrayEquals("$label rebuilt mines", drawn.mines, rebuilt.mines)
                assertEquals("$label rebuilt start", drawn.start, rebuilt.start)
                val originalSpec = drawn.spec.copy(generator = FreeGameSpec.GENERATOR_ORIGINAL)
                val original = FreeGame.build(originalSpec, geometry(size))
                if (drawn.spec.rooms == 0) {
                    assertArrayEquals("$label same mines without rooms", drawn.mines, original.mines)
                } else if (!drawn.mines.contentEquals(original.mines)) {
                    differing++
                }
            }
        }
        assertTrue("the version never changed a board with rooms", differing > 0)
    }

    @Test(expected = IllegalArgumentException::class)
    fun anUnknownGeneratorVersionIsRejected() {
        FreeGameSpec(BoardSize.SMALL, 1L, rooms = 0, walls = false, generator = FreeGameSpec.CURRENT_GENERATOR + 1)
    }

    /** A Random that fails on any draw, to show that a step draws nothing. */
    private object NoDraws : Random() {
        override fun nextBits(bitCount: Int): Int = throw AssertionError("drew from the random source")
    }

    @Test
    fun aCancelledGenerationStopsBeforeDrawing() {
        val size = BoardSize.GIANT
        val layout = roomsLayout(size, StableRandom(3L))!!
        try {
            NoGuessGenerator.generate(layout, size.minesFor(layout), NoDraws, size.locks, regionRepairs = true) { true }
            fail("not cancelled")
        } catch (e: CancellationException) {
            // expected
        }
        try {
            NoGuessGenerator.generate(layout.scopes, size.mines, NoDraws) { true }
            fail("not cancelled")
        } catch (e: CancellationException) {
            // expected
        }
    }

    /** Cancelling part way stops the generation; a check that never cancels changes no draw. */
    @Test
    fun cancellingPartWayStopsAndAskingChangesNothing() {
        val size = BoardSize.GARGANTUAN
        val layout = roomsLayout(size, StableRandom(5L))!!
        val mines = minesOnLand(FreeGame.MATCH_MINE_DENSITY, layout, size.locks)
        var asked = 0
        val plain = NoGuessGenerator.generate(layout, mines, StableRandom(8L), size.locks, regionRepairs = true)
        val watched = NoGuessGenerator.generate(layout, mines, StableRandom(8L), size.locks, regionRepairs = true) {
            asked++
            false
        }
        assertTrue("never asked", asked > 1)
        assertEquals(plain.start, watched.start)
        assertArrayEquals(plain.mines, watched.mines)
        assertEquals(plain.repairs, watched.repairs)
        var left = asked / 2
        try {
            NoGuessGenerator.generate(layout, mines, StableRandom(8L), size.locks, regionRepairs = true) { --left < 0 }
            fail("not cancelled")
        } catch (e: CancellationException) {
            assertEquals(-1, left)
        }
    }

    /**
     * A cancelled draw stops at once with [CancellationException], which is an [IllegalStateException]
     * but is not taken for a failed seed, and a draw that is never cancelled gives the usual game.
     */
    @Test
    fun aCancelledDrawIsNotRetried() {
        val size = BoardSize.HUGE
        try {
            FreeGame.draw(geometry(size), size, walls = true, seeds = NoDraws, cancelled = { true })
            fail("not cancelled")
        } catch (e: CancellationException) {
            // expected
        }
        var asked = 0
        try {
            FreeGame.draw(geometry(size), size, walls = true, seeds = Random(1), cancelled = { ++asked > 3 })
            fail("not cancelled")
        } catch (e: CancellationException) {
            assertEquals("asked again after cancelling", 4, asked)
        }
        val plain = FreeGame.draw(geometry(size), size, walls = true, seeds = Random(2))
        val watched = FreeGame.draw(geometry(size), size, walls = true, seeds = Random(2), cancelled = { false })
        assertEquals(plain.spec, watched.spec)
        assertArrayEquals(plain.mines, watched.mines)
    }

    /** Statistics keep the generator version of a free game and read entries written without it as the original. */
    @Test
    fun statisticsKeepTheGeneratorVersion() {
        val current = GameMode.Free(BoardSize.GIANT, 77L, 11, true, FreeGameSpec.CURRENT_GENERATOR)
        val original = GameMode.Free(BoardSize.GIANT, 78L, 11, true)
        assertEquals(FreeGameSpec.GENERATOR_ORIGINAL, original.generator)
        val stats = GameStats.EMPTY
            .add(GameRecord(1_000L, current, won = true, timeMillis = 5_000L, livesLost = 0, hintsUsed = 1))
            .add(GameRecord(2_000L, original, won = false, timeMillis = 3_000L, livesLost = 2, hintsUsed = 0))
        val text = stats.serialize()
        assertTrue(text, text.contains("F,GIANT,77,11,1,${FreeGameSpec.CURRENT_GENERATOR}"))
        assertTrue(text, text.endsWith("F,GIANT,78,11,1"))
        val parsed = GameStats.parse(text)
        assertEquals(stats, parsed)
        assertEquals(listOf(current, original), parsed.history.map { it.mode })
        assertEquals(
            listOf<GameMode>(original),
            GameStats.parse("V,1;G,2000,0,3000,2,0,F,GIANT,78,11,1").history.map { it.mode },
        )
        val unknown = FreeGameSpec.CURRENT_GENERATOR + 1
        assertTrue("unknown version kept", GameStats.parse("V,1;G,2000,0,3000,2,0,F,GIANT,78,11,1,$unknown").history.isEmpty())
    }

    private companion object {
        /** Seeds per size and density in [regionRepairsBoundTheWorkOnBoardsWithRooms]. */
        const val SEEDS = 12L
        const val MAX_REPAIRS_PER_BOARD = 300L
        const val MAX_REDRAWS_PER_BOARD_PERCENT = 70L
        const val MAX_REDRAWS = 20
        const val MAX_DENSE_ROOMS = 3

        /**
         * Fingerprints of free boards with the size's rooms and walls, by size, seed and whether the
         * board has the match density ([FreeGame.MATCH_MINE_DENSITY]) instead of the size's own,
         * recorded with the app's code before [FreeGameSpec.generator] existed.
         */
        val ORIGINAL_BOARDS: Map<Triple<BoardSize, Long, Boolean>, String> = mapOf(
            Triple(BoardSize.LARGE, 900L, false) to "8d06ce45acc67a21",
            Triple(BoardSize.LARGE, 901L, true) to "d82a9ab20f3882e5",
            Triple(BoardSize.HUGE, 900L, false) to "cd72d480d8287e1e",
            Triple(BoardSize.HUGE, 902L, true) to "f297441b7f8c1c17",
            Triple(BoardSize.GIANT, 900L, false) to "2ecab71d8a1b248e",
            Triple(BoardSize.GIANT, 903L, true) to "7922d2d2d1a548c7",
            Triple(BoardSize.MEGA, 901L, false) to "49417dd899720dac",
            Triple(BoardSize.GARGANTUAN, 902L, false) to "1e76d72ed3d77bf6",
        )
    }
}
