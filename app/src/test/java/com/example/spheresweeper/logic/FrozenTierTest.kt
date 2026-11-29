package com.example.spheresweeper.logic

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.random.Random

/**
 * The generations and tiers of frozen puzzles: new normal puzzles need a pair step, hard ones need their
 * deep steps, original specs still build the original puzzles, and the generation and tier survive the
 * statistics and the game snapshots.
 */
class FrozenTierTest {

    private val geometries = HashMap<Int, SphereGeometry>()

    private fun geometry(size: BoardSize): SphereGeometry =
        geometries.getOrPut(size.frequency) { SphereGeometry.build(size.frequency) }

    private fun mineMask(puzzle: PreparedFrozenPuzzle): BooleanArray {
        val mask = BooleanArray(puzzle.layout.scopes.size)
        for (cell in puzzle.mines) mask[cell] = true
        return mask
    }

    private fun clueMask(puzzle: PreparedFrozenPuzzle): BooleanArray {
        val mask = BooleanArray(puzzle.layout.scopes.size)
        for (cell in puzzle.clues) mask[cell] = true
        return mask
    }

    private fun needsPair(puzzle: PreparedFrozenPuzzle): Boolean =
        FrozenPuzzle.needsPair(puzzle.layout.scopes, puzzle.layout.presentMask(), mineMask(puzzle), clueMask(puzzle))

    // ---------------------------------------------------------------- generation

    @Test
    fun drawnNormalPuzzlesNeedAPairStep() {
        for (size in BoardSize.values()) {
            val draws = if (size == BoardSize.TINY) 40 else if (size.ordinal <= BoardSize.MEDIUM.ordinal) 6 else 1
            val seeds = Random(300L + size.ordinal)
            for (k in 0 until draws) {
                val puzzle = FrozenPuzzle.draw(geometry(size), size, walls = k % 2 == 0, seeds = seeds)
                val label = "$size seed ${puzzle.spec.seed}"
                assertEquals(label, FrozenSpec.CURRENT_GENERATION, puzzle.spec.generation)
                assertFalse(label, puzzle.spec.hard)
                assertTrue("$label needs a pair step", needsPair(puzzle))
                val layout = puzzle.layout
                assertTrue(
                    "$label is solved from its clues",
                    FrozenPuzzle.solvesFromClues(layout.scopes, layout.presentMask(), mineMask(puzzle), clueMask(puzzle)),
                )
            }
        }
    }

    @Test
    fun theOriginalGenerationOftenNeedsNoPairStepOnTheSmallestBoard() {
        // The reason for the new generation: these original puzzles single numbers and the counter clear.
        for (seed in FrozenGoldenTest.TINY_WITHOUT_PAIR) {
            val original = FrozenPuzzle.build(FrozenSpec(BoardSize.TINY, seed, walls = false), geometry(BoardSize.TINY))
            assertFalse("seed $seed", needsPair(original))
            val tiered = FrozenPuzzle.build(
                FrozenSpec(BoardSize.TINY, seed, walls = false, generation = FrozenSpec.GENERATION_TIERS),
                geometry(BoardSize.TINY),
            )
            assertTrue("seed $seed", needsPair(tiered))
            assertArrayEquals("same mines", original.mines, tiered.mines)
        }
    }

    @Test
    fun theNewGenerationKeepsTheOriginalPuzzleWhenItNeedsAPairStep() {
        var compared = 0
        for (size in listOf(BoardSize.TINY, BoardSize.SMALL, BoardSize.MEDIUM)) {
            for (seed in 40L until 52L) {
                val original = FrozenPuzzle.build(FrozenSpec(size, seed, walls = true), geometry(size))
                if (!needsPair(original)) continue
                val tiered = FrozenPuzzle.build(
                    FrozenSpec(size, seed, walls = true, generation = FrozenSpec.GENERATION_TIERS),
                    geometry(size),
                )
                assertArrayEquals("$size seed $seed mines", original.mines, tiered.mines)
                assertArrayEquals("$size seed $seed clues", original.clues, tiered.clues)
                compared++
            }
        }
        assertTrue("some puzzles compared", compared > 20)
    }

    @Test
    fun hardPuzzlesNeedTheirDeepSteps() {
        for (size in BoardSize.values()) {
            val draws = if (size.ordinal <= BoardSize.SMALL.ordinal) 4 else 1
            val seeds = Random(900L + size.ordinal)
            for (k in 0 until draws) {
                val puzzle = FrozenPuzzle.draw(geometry(size), size, walls = k % 2 == 1, seeds = seeds, hard = true)
                val label = "$size seed ${puzzle.spec.seed}"
                assertTrue(label, puzzle.spec.hard)
                assertEquals(label, FrozenSpec.CURRENT_GENERATION, puzzle.spec.generation)
                val layout = puzzle.layout
                val present = layout.presentMask()
                val mines = mineMask(puzzle)
                val clues = clueMask(puzzle)
                val deep = FrozenPuzzle.deepStepsFromClues(layout.scopes, present, mines, clues)
                assertTrue("$label: $deep deep steps", deep >= FrozenPuzzle.hardDeepSteps(size))
                assertTrue(label, FrozenPuzzle.solvesFromClues(layout.scopes, present, mines, clues, deep = true))
                assertFalse("$label: pairs alone are not enough", FrozenPuzzle.solvesFromClues(layout.scopes, present, mines, clues))
                assertEquals(GameStatus.PLAYING, puzzle.board.status)
            }
        }
    }

    @Test
    fun everyVisibleClueOfAHardPuzzleIsNeeded() {
        for (size in listOf(BoardSize.TINY, BoardSize.SMALL, BoardSize.MEDIUM)) {
            val puzzle = FrozenPuzzle.draw(geometry(size), size, walls = true, seeds = Random(77L + size.ordinal), hard = true)
            val layout = puzzle.layout
            val mines = mineMask(puzzle)
            val clues = clueMask(puzzle)
            for (cell in puzzle.clues) {
                clues[cell] = false
                assertFalse(
                    "$size seed ${puzzle.spec.seed}: clue $cell could be hidden",
                    FrozenPuzzle.solvesFromClues(layout.scopes, layout.presentMask(), mines, clues, deep = true),
                )
                clues[cell] = true
            }
        }
    }

    @Test
    fun aHardPuzzleIsRebuiltFromItsSpec() {
        val size = BoardSize.SMALL
        val drawn = FrozenPuzzle.draw(geometry(size), size, walls = true, seeds = Random(12L), hard = true)
        val rebuilt = FrozenPuzzle.build(drawn.spec, geometry(size))
        assertArrayEquals(drawn.mines, rebuilt.mines)
        assertArrayEquals(drawn.clues, rebuilt.clues)
        assertEquals(GameSnapshot.fingerprint(drawn.board), GameSnapshot.fingerprint(rebuilt.board))
    }

    @Test
    fun aSpecChecksItsGenerationAndTier() {
        for (make in listOf(
            { FrozenSpec(BoardSize.SMALL, 1L, true, generation = FrozenSpec.GENERATION_ORIGINAL, hard = true) },
            { FrozenSpec(BoardSize.SMALL, 1L, true, generation = FrozenSpec.LATEST_GENERATION + 1) },
            { FrozenSpec(BoardSize.SMALL, 1L, true, generation = 0) },
        )) {
            try {
                make()
                throw AssertionError("expected IllegalArgumentException")
            } catch (e: IllegalArgumentException) {
                // expected
            }
        }
        assertEquals(FrozenSpec.GENERATION_ORIGINAL, FrozenSpec(BoardSize.SMALL, 1L, true).generation)
        assertFalse(FrozenSpec(BoardSize.SMALL, 1L, true).hard)
    }

    @Test
    fun needsPairTellsSingleNumbersFromPairs() {
        // Chain 0-1-2 with the mine on 2: the 1 on cell 1 sees cells 0 and 2, cell 0 shows 0 and clears 1.
        val chain = arrayOf(intArrayOf(1), intArrayOf(0, 2), intArrayOf(1))
        val mines = booleanArrayOf(false, false, true)
        assertFalse(FrozenPuzzle.needsPair(chain, null, mines, booleanArrayOf(true, false, false)))
        // Cells 0 and 1 each see the unknown pair {2, 3}, which holds one mine; cell 0 also sees 4, cell 1
        // does not. Single numbers are stuck (1 of 2, 1 of 3), the pair proves 4 safe, and with 2 mines
        // on the board the counter cannot help before that.
        val neighbors = arrayOf(
            intArrayOf(2, 3, 4), intArrayOf(2, 3), intArrayOf(), intArrayOf(), intArrayOf(), intArrayOf(5), intArrayOf(),
        )
        val layout = booleanArrayOf(false, false, true, false, false, false, true)
        assertTrue(FrozenPuzzle.needsPair(neighbors, null, layout, booleanArrayOf(true, true, false, false, false, false, false)))
    }

    // ---------------------------------------------------------------- statistics and snapshots

    private fun record(mode: GameMode, time: Long) =
        GameRecord(1_000L, mode, won = true, timeMillis = time, livesLost = 0, hintsUsed = 0)

    @Test
    fun hardPuzzlesCountInTheirOwnRow() {
        val normal = GameMode.Frozen(BoardSize.SMALL, 5L, true, FrozenSpec.GENERATION_TIERS)
        val hard = GameMode.Frozen(BoardSize.SMALL, 6L, true, FrozenSpec.GENERATION_TIERS, hard = true)
        assertEquals(StatsKey.FrozenSize(BoardSize.SMALL), normal.key)
        assertEquals(StatsKey.FrozenSize(BoardSize.SMALL, hard = true), hard.key)
        val stats = GameStats.EMPTY.add(record(normal, 9_000L)).add(record(hard, 30_000L))
        assertEquals(1, stats.frozenTotals(BoardSize.SMALL).played)
        assertEquals(9_000L, stats.frozenTotals(BoardSize.SMALL).bestTimeMillis)
        assertEquals(1, stats.frozenTotals(BoardSize.SMALL, hard = true).played)
        assertEquals(30_000L, stats.frozenTotals(BoardSize.SMALL, hard = true).bestTimeMillis)

        val text = stats.serialize()
        assertTrue(text, text.contains(",Z,SMALL,5,1,2;") || text.endsWith(",Z,SMALL,5,1,2"))
        assertTrue(text, text.contains(",Z,SMALL,6,1,2,1"))
        assertTrue(text, text.contains("T,ZH,SMALL,"))
        val parsed = GameStats.parse(text)
        assertEquals(stats, parsed)
        assertEquals(text, parsed.serialize())
        assertEquals(listOf<GameMode>(normal, hard), parsed.history.map { it.mode })
    }

    @Test
    fun theFrozenModeTextReadsEveryGenerationAndRejectsWrongFields() {
        assertEquals(GameMode.Frozen(BoardSize.SMALL, 5L, true), GameStats.parseMode(listOf("Z", "SMALL", "5", "1")))
        assertEquals(
            GameMode.Frozen(BoardSize.SMALL, 5L, true, FrozenSpec.GENERATION_TIERS),
            GameStats.parseMode(listOf("Z", "SMALL", "5", "1", "2")),
        )
        assertEquals(
            GameMode.Frozen(BoardSize.SMALL, 5L, false, FrozenSpec.GENERATION_TIERS, hard = true),
            GameStats.parseMode(listOf("Z", "SMALL", "5", "0", "2", "1")),
        )
        assertEquals(listOf<Any>("Z", "SMALL", 5L, "1"), GameStats.modeFields(GameMode.Frozen(BoardSize.SMALL, 5L, true)))
        for (bad in listOf(
            listOf("Z", "SMALL", "5", "1", "3"),
            listOf("Z", "SMALL", "5", "1", "0"),
            listOf("Z", "SMALL", "5", "1", "x"),
            listOf("Z", "SMALL", "5", "1", "1", "1"),
            listOf("Z", "SMALL", "5", "1", "2", "0"),
            listOf("Z", "SMALL", "5", "1", "2", "1", "1"),
        )) {
            assertNull(bad.toString(), GameStats.parseMode(bad))
        }
    }

    @Test
    fun aHardFrozenSnapshotSurvivesTheTextFormAndRebuildsItsPuzzle() {
        val size = BoardSize.TINY
        val puzzle = FrozenPuzzle.draw(geometry(size), size, walls = false, seeds = Random(3L), hard = true)
        val board = puzzle.board
        val safe = (0 until board.cellCount).first { board.isPresent(it) && !board.isRevealed(it) && !board.isMine(it) }
        assertEquals(MoveResult.REVEALED, board.reveal(safe))
        val mode = GameMode.Frozen.of(puzzle.spec)
        assertEquals(puzzle.spec, mode.spec)
        val snapshot = GameSnapshot(
            mode, null, GameSnapshot.fingerprint(board), listOf(SnapshotMove(SnapshotAction.REVEAL, safe)),
            hintsLeft = 0, playerMoved = true, elapsedMillis = 1_000L, view = SnapshotView(1f, 0f, 0f, 0f, 1f),
        )
        val parsed = assertNotNullAndGet(GameSnapshot.parse(snapshot.serialize()))
        assertEquals(snapshot, parsed)
        val rebuilt = FrozenPuzzle.build((parsed.mode as GameMode.Frozen).spec, geometry(size))
        assertTrue(parsed.replayOn(rebuilt.board))
        assertEquals(GameSnapshot.fingerprint(board), GameSnapshot.fingerprint(rebuilt.board))
    }

    @Test
    fun anOriginalFrozenSnapshotStillRebuildsTheOriginalPuzzle() {
        // An original puzzle keeps the board entry of the snapshots written before the generation field.
        val spec = FrozenSpec(BoardSize.SMALL, 5L, true)
        val puzzle = FrozenPuzzle.build(spec, geometry(BoardSize.SMALL))
        val snapshot = GameSnapshot(
            GameMode.Frozen(BoardSize.SMALL, 5L, true), null, GameSnapshot.fingerprint(puzzle.board), emptyList(),
            hintsLeft = 1, playerMoved = false, elapsedMillis = 0L, view = SnapshotView(1f, 0f, 0f, 0f, 1f),
        )
        val text = snapshot.serialize()
        assertTrue(text, text.contains(";B,Z,SMALL,5,1;"))
        val parsed = assertNotNullAndGet(GameSnapshot.parse(text))
        val mode = parsed.mode as GameMode.Frozen
        assertEquals(FrozenSpec.GENERATION_ORIGINAL, mode.generation)
        assertFalse(mode.hard)
        val rebuilt = FrozenPuzzle.build(mode.spec, geometry(BoardSize.SMALL))
        assertEquals(parsed.fingerprint, GameSnapshot.fingerprint(rebuilt.board))
        assertArrayEquals(puzzle.clues, rebuilt.clues)
    }

    private fun <T> assertNotNullAndGet(value: T?): T {
        assertNotNull(value)
        return value!!
    }
}
