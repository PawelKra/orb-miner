package com.example.spheresweeper.logic

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.random.Random

/** Free games: a [FreeGameSpec] rebuilds the same board, and the walls switch takes walls and rooms away. */
class FreeGameTest {

    private val geometries = HashMap<Int, SphereGeometry>()

    private fun geometry(size: BoardSize): SphereGeometry =
        geometries.getOrPut(size.frequency) { SphereGeometry.build(size.frequency) }

    private fun assertSameGame(label: String, a: PreparedFreeGame, b: PreparedFreeGame) {
        assertEquals("$label spec", a.spec, b.spec)
        assertEquals("$label start", a.start, b.start)
        assertArrayEquals("$label mines", a.mines, b.mines)
        assertEquals("$label walls", a.layout.walls.map { it.toList() }, b.layout.walls.map { it.toList() })
        assertEquals("$label rooms", a.layout.regionCount, b.layout.regionCount)
        assertEquals("$label present", a.layout.presentMask().toList(), b.layout.presentMask().toList())
        assertEquals("$label scope count", a.layout.scopes.size, b.layout.scopes.size)
        for (cell in a.layout.scopes.indices) {
            assertEquals("$label far $cell", a.layout.isFar(cell), b.layout.isFar(cell))
            assertArrayEquals("$label scope of $cell", a.layout.scopes[cell], b.layout.scopes[cell])
            assertArrayEquals("$label links of $cell", a.layout.links[cell], b.layout.links[cell])
        }
        assertEquals("$label lock count", a.board.lockCount, b.board.lockCount)
        assertEquals("$label mine count", a.board.mineCount, b.board.mineCount)
    }

    @Test
    fun aDrawnGameIsRebuiltFromItsSpec() {
        for (size in BoardSize.values()) {
            for (walls in listOf(true, false)) {
                val label = "$size walls=$walls"
                val drawn = FreeGame.draw(geometry(size), size, walls, Random(size.ordinal * 2L + if (walls) 1 else 0))
                assertEquals("$label size", size, drawn.spec.size)
                assertEquals("$label walls flag", walls, drawn.spec.walls)
                val rebuilt = FreeGame.build(drawn.spec, geometry(size))
                assertSameGame(label, drawn, rebuilt)
            }
        }
    }

    @Test
    fun theSameSpecGivesTheSameBoardEveryTime() {
        val size = BoardSize.LARGE
        val spec = FreeGameSpec(size, seed = 424242L, rooms = size.rooms, walls = true)
        val first = FreeGame.build(spec, geometry(size))
        val second = FreeGame.build(spec, geometry(size))
        assertSameGame("$spec", first, second)
    }

    @Test
    fun anotherSeedGivesAnotherBoard() {
        val size = BoardSize.MEDIUM
        val a = FreeGame.build(FreeGameSpec(size, 1L, size.rooms, true), geometry(size))
        val b = FreeGame.build(FreeGameSpec(size, 2L, size.rooms, true), geometry(size))
        assertFalse(a.mines.contentEquals(b.mines) && a.start == b.start)
    }

    @Test
    fun withoutWallsTheBoardHasNoWallsAndNoRooms() {
        for (size in BoardSize.values()) {
            for (seed in 0L until 5L) {
                val drawn = FreeGame.draw(geometry(size), size, walls = false, seeds = Random(seed))
                assertEquals("$size rooms", 0, drawn.spec.rooms)
                assertTrue("$size walls ${drawn.layout.walls.size}", drawn.layout.walls.isEmpty())
                assertFalse("$size has rooms", drawn.layout.hasRooms)
                assertTrue("$size line cells", drawn.layout.lineCount <= size.lineCells)
                assertTrue("$size locks", drawn.board.lockCount <= size.locks)
            }
        }
    }

    @Test
    fun withWallsTheFirstSuccessfulDrawKeepsTheSizeRooms() {
        val size = BoardSize.MEDIUM
        val drawn = FreeGame.draw(geometry(size), size, walls = true, seeds = Random(3))
        // A failed draw falls back to 0 rooms only after ATTEMPTS failures, which MEDIUM never reaches.
        assertEquals(size.rooms, drawn.spec.rooms)
        assertTrue(drawn.layout.hasRooms)
    }

    @Test
    fun drawFallsBackToNoRoomsAfterFailedAttemptsWithRooms() {
        val size = BoardSize.MEDIUM
        assertTrue(size.rooms > 0)
        val tried = ArrayList<FreeGameSpec>()
        val drawn = FreeGame.draw(geometry(size), size, walls = true, seeds = Random(5)) { spec, g ->
            tried.add(spec)
            check(spec.rooms == 0) { "every attempt with rooms fails here" }
            FreeGame.build(spec, g)
        }
        assertEquals("attempts with the size's rooms first", List(FreeGame.ATTEMPTS) { size.rooms }, tried.take(FreeGame.ATTEMPTS).map { it.rooms })
        assertTrue("then attempts without rooms", tried.size > FreeGame.ATTEMPTS && tried.drop(FreeGame.ATTEMPTS).all { it.rooms == 0 })
        assertEquals("spec records the fallback", 0, drawn.spec.rooms)
        assertTrue("walls stay on", drawn.spec.walls)
        assertEquals(tried.last(), drawn.spec)
        assertFalse(drawn.layout.hasRooms)
        assertSameGame("fallback", drawn, FreeGame.build(drawn.spec, geometry(size)))
    }

    @Test
    fun drawWithTheRealBuilderMatchesThePublicDraw() {
        val size = BoardSize.SMALL
        val a = FreeGame.draw(geometry(size), size, walls = true, seeds = Random(11))
        val b = FreeGame.draw(geometry(size), size, walls = true, seeds = Random(11), builder = FreeGame::build)
        assertSameGame("seam", a, b)
    }

    @Test
    fun drawPassesTheLastErrorOnWhenEveryAttemptFails() {
        val size = BoardSize.SMALL
        var calls = 0
        try {
            FreeGame.draw(geometry(size), size, walls = true, seeds = Random(1)) { _, _ ->
                calls++
                throw IllegalStateException("attempt $calls")
            }
            throw AssertionError("draw did not fail")
        } catch (e: IllegalStateException) {
            assertEquals("attempt ${2 * FreeGame.ATTEMPTS}", e.message)
        }
        assertEquals(2 * FreeGame.ATTEMPTS, calls)
    }

    /** [real] with a two-cell board in place of its board; the start reveals both cells, so it is WON. */
    private fun alreadyWon(real: PreparedFreeGame): PreparedFreeGame {
        val board = MinesweeperBoard(arrayOf(intArrayOf(1), intArrayOf(0)), 0)
        board.startWith(IntArray(0), 0)
        assertEquals(GameStatus.WON, board.status)
        return PreparedFreeGame(real.spec, real.layout, 0, IntArray(0), board)
    }

    @Test
    fun drawRetriesWhenTheStartAlreadyWinsTheBoard() {
        val size = BoardSize.TINY
        val tried = ArrayList<FreeGameSpec>()
        val wonAttempts = 3
        val drawn = FreeGame.draw(geometry(size), size, walls = true, seeds = Random(7)) { spec, g ->
            tried.add(spec)
            val real = FreeGame.build(spec, g)
            if (tried.size <= wonAttempts) alreadyWon(real) else real
        }
        assertEquals("won boards are retried", wonAttempts + 1, tried.size)
        assertEquals(GameStatus.PLAYING, drawn.board.status)
        assertEquals(tried.last(), drawn.spec)
        assertEquals("rooms stay within the first ATTEMPTS", size.rooms, drawn.spec.rooms)
        assertSameGame("after won boards", drawn, FreeGame.build(drawn.spec, geometry(size)))
        MatchEngine(drawn.board)
    }

    @Test
    fun drawFailsWhenEveryStartAlreadyWinsTheBoard() {
        val size = BoardSize.TINY
        var calls = 0
        try {
            FreeGame.draw(geometry(size), size, walls = true, seeds = Random(2)) { spec, g ->
                calls++
                alreadyWon(FreeGame.build(spec, g))
            }
            throw AssertionError("draw did not fail")
        } catch (e: IllegalStateException) {
            assertTrue(e.message ?: "", e.message?.contains("WON") == true)
        }
        assertEquals(2 * FreeGame.ATTEMPTS, calls)
    }

    /** [real] with a layout of the same sphere whose ocean covers 30 to 35 percent of the cells. */
    private fun tooMuchOcean(real: PreparedFreeGame, g: SphereGeometry): PreparedFreeGame {
        val size = real.spec.size
        val layout = BoardLayout.generate(
            g, 0, size.wallMinLength, size.wallMaxLength, 0, Random(real.spec.seed),
            islandCount = 1, oceanShare = 0.30..0.35,
        )
        val cells = layout.scopes.size
        assertTrue("the stand-in has too much ocean", cells - layout.presentCount > FreeGame.maxOceanCells(cells))
        return PreparedFreeGame(real.spec, layout, real.start, real.mines, real.board)
    }

    @Test
    fun drawRetriesWhenTheOceanIsAboveTheFreeShare() {
        val size = BoardSize.TINY
        val tried = ArrayList<FreeGameSpec>()
        val oceanAttempts = 2
        val drawn = FreeGame.draw(geometry(size), size, walls = true, seeds = Random(9)) { spec, g ->
            tried.add(spec)
            val real = FreeGame.build(spec, g)
            if (tried.size <= oceanAttempts) tooMuchOcean(real, g) else real
        }
        assertEquals("boards with too much ocean are retried", oceanAttempts + 1, tried.size)
        assertEquals(tried.last(), drawn.spec)
        val cells = drawn.layout.scopes.size
        assertTrue(cells - drawn.layout.presentCount <= FreeGame.maxOceanCells(cells))
        assertSameGame("after too much ocean", drawn, FreeGame.build(drawn.spec, geometry(size)))
    }

    @Test
    fun drawFailsWhenEveryLayoutHasTooMuchOcean() {
        val size = BoardSize.TINY
        var calls = 0
        try {
            FreeGame.draw(geometry(size), size, walls = true, seeds = Random(4)) { spec, g ->
                calls++
                tooMuchOcean(FreeGame.build(spec, g), g)
            }
            throw AssertionError("draw did not fail")
        } catch (e: IllegalStateException) {
            assertTrue(e.message ?: "", e.message?.contains("ocean") == true)
        }
        assertEquals(2 * FreeGame.ATTEMPTS, calls)
    }

    @Test
    fun drawnGamesAreInPlay() {
        for (size in listOf(BoardSize.TINY, BoardSize.SMALL)) {
            for (walls in listOf(true, false)) {
                for (seed in 0L until 40L) {
                    val drawn = FreeGame.draw(geometry(size), size, walls, Random(seed))
                    assertEquals("$size walls=$walls seed=$seed", GameStatus.PLAYING, drawn.board.status)
                }
            }
        }
    }

    /**
     * Free games and matches have no ocean: the whole sphere is one landmass, single-player games get
     * exactly the size's [BoardSize.mines] and matches [FreeGame.MATCH_MINE_DENSITY] of every cell.
     */
    @Test
    fun freeGamesAndMatchesHaveNoOcean() {
        for (size in BoardSize.values()) {
            assertEquals("$size islands", 0, size.islands)
            assertEquals("$size expected mines", size.mines, size.expectedMines)
            val geometry = geometry(size)
            for (walls in listOf(true, false)) {
                for (seed in 0L until 10L) {
                    val label = "$size walls=$walls seed=$seed"
                    val drawn = FreeGame.draw(geometry, size, walls, Random(seed))
                    val cells = drawn.layout.scopes.size
                    assertEquals("$label land", cells, drawn.layout.presentCount)
                    assertEquals("$label islands", 1, drawn.layout.islandCount)
                    assertEquals("$label portal pairs", size.portals, drawn.layout.portalPairCount)
                    assertEquals("$label mines", size.mines, drawn.board.mineCount)
                }
                val match = FreeGame.draw(
                    geometry, size, walls, Random(size.ordinal + 300L), mineDensity = FreeGame.MATCH_MINE_DENSITY,
                )
                val cells = match.layout.scopes.size
                assertEquals("$size walls=$walls match land", cells, match.layout.presentCount)
                assertEquals(
                    "$size walls=$walls match mines", size.expectedMinesAt(FreeGame.MATCH_MINE_DENSITY),
                    match.board.mineCount,
                )
            }
        }
    }

    /**
     * The largest spheres draw games in play that [FreeGame.build] makes the documented way (layout with
     * [BoardSize.OCEAN_SHARE], then [NoGuessGenerator.generate] on the same [StableRandom]) and that the
     * solver finishes without guessing.
     */
    @Test
    fun theLargestSizesDrawSolvableGames() {
        for (size in listOf(BoardSize.MEGA, BoardSize.GARGANTUAN)) {
            val geometry = geometry(size)
            for (walls in listOf(true, false)) {
                for (seed in 0L until 5L) {
                    val label = "$size walls=$walls seed=$seed"
                    val drawn = FreeGame.draw(geometry, size, walls, Random(seed))
                    val spec = drawn.spec
                    assertEquals("$label status", GameStatus.PLAYING, drawn.board.status)

                    val random = StableRandom(spec.seed)
                    val layout = BoardLayout.generate(
                        geometry, if (walls) size.walls else 0, size.wallMinLength, size.wallMaxLength, size.farCells,
                        random, size.lineCells, size.islands, size.portals, spec.rooms, BoardSize.OCEAN_SHARE,
                    )
                    val mines = size.minesFor(layout)
                    val generated = NoGuessGenerator.generate(
                        layout, mines, random, size.locks, forbidEmptyLines = spec.rooms == 0,
                        regionRepairs = spec.generator >= FreeGameSpec.GENERATOR_REGION_REPAIRS,
                    )
                    assertEquals("$label present", layout.presentMask().toList(), drawn.layout.presentMask().toList())
                    assertArrayEquals("$label mines", generated.mines, drawn.mines)
                    assertEquals("$label start", generated.start, drawn.start)
                    assertEquals("$label mine count", mines, drawn.board.mineCount)
                    assertEquals("$label far cells", size.farCells, layout.farCount)
                    assertTrue("$label locks", drawn.board.lockCount <= size.locks)

                    val mineMask = BooleanArray(layout.scopes.size)
                    for (cell in generated.mines) mineMask[cell] = true
                    val solver = LogicSolver(layout.scopes, layout.presentMask())
                    solver.load(mineMask, generated.lockThresholds, generated.lockRegions)
                    solver.reveal(generated.start)
                    assertTrue("$label solvable without guessing", solver.run())
                }
            }
        }
    }

    @Test
    fun aSpecWithoutADensityUsesTheSizeDensity() {
        for (size in BoardSize.values()) {
            val spec = FreeGameSpec(size, 7L, 0, walls = false)
            assertEquals("$size", size.mineDensity, spec.mineDensity, 0.0)
            assertEquals("$size", spec, FreeGameSpec(size, 7L, 0, walls = false, mineDensity = size.mineDensity))
            val drawn = FreeGame.draw(geometry(size), size, walls = true, seeds = Random(size.ordinal + 50L))
            assertEquals("$size drawn density", size.mineDensity, drawn.spec.mineDensity, 0.0)
            assertEquals("$size drawn mines", size.minesFor(drawn.layout), drawn.board.mineCount)
            assertEquals("$size expected mines", size.expectedMines, size.expectedMinesAt(size.mineDensity))
        }
    }

    /**
     * A match board puts [FreeGame.MATCH_MINE_DENSITY] (a quarter) of its land under mines on every size,
     * denser than the size's own density, and its spec rebuilds the same board.
     */
    @Test
    fun matchSpecsUseTheMatchDensityAndRebuildIdentically() {
        assertEquals(0.25, FreeGame.MATCH_MINE_DENSITY, 0.0)
        for (size in BoardSize.values()) {
            assertTrue("$size density below the match", size.mineDensity < FreeGame.MATCH_MINE_DENSITY)
            for (walls in listOf(true, false)) {
                val label = "$size walls=$walls"
                val drawn = FreeGame.draw(
                    geometry(size), size, walls, Random(size.ordinal * 5L + if (walls) 1 else 0),
                    mineDensity = FreeGame.MATCH_MINE_DENSITY,
                )
                assertEquals("$label spec density", FreeGame.MATCH_MINE_DENSITY, drawn.spec.mineDensity, 0.0)
                assertEquals("$label status", GameStatus.PLAYING, drawn.board.status)
                val land = drawn.layout.presentCount
                val mines = drawn.board.mineCount
                assertEquals("$label mines", minesOnLand(FreeGame.MATCH_MINE_DENSITY, drawn.layout, size.locks), mines)
                assertEquals("$label share of land", 0.25, mines.toDouble() / land, 0.5 / land + 1e-9)
                assertSameGame(label, drawn, FreeGame.build(drawn.spec, geometry(size)))
                assertSameGame("$label again", drawn, FreeGame.build(drawn.spec, geometry(size)))
                val single = FreeGame.build(drawn.spec.copy(mineDensity = size.mineDensity), geometry(size))
                assertEquals("$label same land", land, single.layout.presentCount)
                assertTrue("$label denser than a single-player game", mines > single.board.mineCount)
            }
        }
    }

    @Test(expected = IllegalArgumentException::class)
    fun aDensityOfAllTheLandIsRejected() {
        FreeGameSpec(BoardSize.SMALL, 1L, rooms = 0, walls = false, mineDensity = 1.0)
    }

    @Test(expected = IllegalArgumentException::class)
    fun roomsWithoutWallsAreRejected() {
        FreeGameSpec(BoardSize.SMALL, 1L, rooms = 3, walls = false)
    }
}
