package com.example.spheresweeper.logic

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test

/** Text form of [GameSnapshot], its replay of moves and its board fingerprint. */
class GameSnapshotTest {

    /**
     * Cells 0..11 in a row, each the neighbour of the next, with mines on [mines], opened at 0. With the
     * default mines the start reveals 0..3; 5..7 and 9..11 are safe.
     */
    private fun rowBoard(
        mines: IntArray = intArrayOf(4, 8),
        lives: Int = 1,
        silentCells: BooleanArray? = null,
    ): MinesweeperBoard {
        val neighbors = Array(ROW) { cell -> listOf(cell - 1, cell + 1).filter { it in 0 until ROW }.toIntArray() }
        val board = MinesweeperBoard(neighbors, mines.size, lives = lives, silentCells = silentCells)
        board.startWith(mines, 0)
        return board
    }

    private val view = SnapshotView(0.5f, -0.5f, 0.5f, 0.5f, 1.25f)

    private fun freeSnapshot(
        moves: List<SnapshotMove> = listOf(SnapshotMove(SnapshotAction.FLAG, 4), SnapshotMove(SnapshotAction.REVEAL, 6)),
        fingerprint: Int = 12345,
    ) = GameSnapshot(
        mode = GameMode.Free(BoardSize.MEDIUM, -42L, 3, true),
        match = null,
        fingerprint = fingerprint,
        moves = moves,
        hintsLeft = 1,
        playerMoved = true,
        elapsedMillis = 61_234L,
        view = view,
    )

    private fun matchSnapshot(moves: List<SnapshotMove>, fingerprint: Int = -7) = GameSnapshot(
        mode = GameMode.Free(BoardSize.SMALL, Long.MAX_VALUE, 0, false),
        match = SnapshotMatch(
            mode = MatchMode.WAR,
            movesPerTurn = WarRules.MOVES_PER_TURN,
            handoffPending = true,
            playerViews = listOf(SnapshotView(1f, 0f, 0f, 0f, 1f), SnapshotView(0f, 1f, 0f, 0f, 2.5f)),
        ),
        fingerprint = fingerprint,
        moves = moves,
        hintsLeft = 0,
        playerMoved = true,
        elapsedMillis = 0L,
        view = view,
    )

    // ---------------------------------------------------------------- text form

    @Test
    fun aFreeGameSurvivesTheTextForm() {
        val snapshot = freeSnapshot()
        assertEquals(snapshot, GameSnapshot.parse(snapshot.serialize()))
    }

    @Test
    fun aMatchSurvivesTheTextForm() {
        val moves = listOf(
            SnapshotMove(SnapshotAction.REVEAL, 6),
            SnapshotMove(SnapshotAction.CLAIM, 4),
            SnapshotMove(SnapshotAction.CHORD, 3),
            SnapshotMove(SnapshotAction.AUTO_CLAIM, 7),
        )
        val snapshot = matchSnapshot(moves)
        assertEquals(snapshot, GameSnapshot.parse(snapshot.serialize()))
    }

    @Test
    fun aLevelWithoutMovesSurvivesTheTextForm() {
        val level = Campaign.all.first()
        val snapshot = GameSnapshot(
            mode = GameMode.Level(level.id),
            match = null,
            fingerprint = 0,
            moves = emptyList(),
            hintsLeft = 0,
            playerMoved = false,
            elapsedMillis = 0L,
            view = SnapshotView(1f, 0f, 0f, 0f, 1f),
        )
        val parsed = GameSnapshot.parse(snapshot.serialize())
        assertEquals(snapshot, parsed)
        assertNull(parsed?.freeGameSpec())
    }

    @Test
    fun theBoardIsStoredInTheFormOfTheStatistics() {
        val text = freeSnapshot().serialize()
        val board = text.split(";").first { it.startsWith("B,") }
        assertEquals("B," + GameStats.modeFields(GameMode.Free(BoardSize.MEDIUM, -42L, 3, true)).joinToString(","), board)
    }

    @Test
    fun theSpecOfAFreeGameUsesTheDensityOfItsSize() {
        val spec = freeSnapshot().freeGameSpec()
        assertEquals(FreeGameSpec(BoardSize.MEDIUM, -42L, 3, true), spec)
        assertEquals(GameSnapshot.modeOf(spec!!), freeSnapshot().mode)
    }

    @Test
    fun theGeneratorVersionOfASpecSurvivesTheTextForm() {
        val spec = FreeGameSpec(BoardSize.LARGE, 99L, 6, true, generator = FreeGameSpec.CURRENT_GENERATOR)
        val snapshot = freeSnapshot().copy(mode = GameSnapshot.modeOf(spec))
        val parsed = GameSnapshot.parse(snapshot.serialize())
        assertEquals(snapshot, parsed)
        assertEquals(spec, parsed?.freeGameSpec())
    }

    @Test
    fun theSpecOfAMatchUsesTheMatchDensity() {
        val spec = matchSnapshot(emptyList()).freeGameSpec()
        assertEquals(FreeGameSpec(BoardSize.SMALL, Long.MAX_VALUE, 0, false, FreeGame.MATCH_MINE_DENSITY), spec)
    }

    @Test
    fun anotherVersionIsIgnored() {
        val text = freeSnapshot().serialize()
        assertTrue(text.startsWith("V,${GameSnapshot.VERSION};"))
        assertNull(GameSnapshot.parse(text.replaceFirst("V,${GameSnapshot.VERSION}", "V,${GameSnapshot.VERSION + 1}")))
        assertNull(GameSnapshot.parse(text.replaceFirst("V,${GameSnapshot.VERSION}", "V,0")))
        assertNull(GameSnapshot.parse(text.substringAfter(";")))
    }

    @Test
    fun aVersionOneSnapshotOfABoardWithoutSilentCellsIsContinued() {
        // Version 1 differs only in the autopilot flags and the silent cells, which a plain free game,
        // a match and a campaign level do not have.
        val v1 = "V,${GameSnapshot.OLD_VERSION}"
        val free = freeSnapshot()
        val parsed = GameSnapshot.parse(free.serialize().replaceFirst("V,${GameSnapshot.VERSION}", v1))
        assertEquals(free, parsed)
        assertTrue(parsed!!.serialize().startsWith("V,${GameSnapshot.VERSION};"))
        val match = matchSnapshot(listOf(SnapshotMove(SnapshotAction.REVEAL, 6), SnapshotMove(SnapshotAction.CLAIM, 4)))
        assertEquals(match, GameSnapshot.parse(match.serialize().replaceFirst("V,${GameSnapshot.VERSION}", v1)))
        val level = freeSnapshot().copy(mode = GameMode.Level(Campaign.all.first().id))
        assertEquals(level, GameSnapshot.parse(level.serialize().replaceFirst("V,${GameSnapshot.VERSION}", v1)))
    }

    @Test
    fun aVersionOneSnapshotIsReplayedOnTheRebuiltBoard() {
        // A game stored by version 1: its fingerprint, without silent cells, is that of the board now.
        val played = rowBoard()
        assertTrue(played.toggleFlag(4))
        assertTrue(played.reveal(6) != MoveResult.NOTHING)
        val text = freeSnapshot(fingerprint = GameSnapshot.fingerprint(played)).serialize()
            .replaceFirst("V,${GameSnapshot.VERSION}", "V,${GameSnapshot.OLD_VERSION}")
        val restored = GameSnapshot.parse(text)!!
        val rebuilt = rowBoard()
        assertEquals(restored.fingerprint, GameSnapshot.fingerprint(rebuilt))
        assertTrue(restored.replayOn(rebuilt))
        for (cell in 0 until ROW) assertEquals("revealed $cell", played.isRevealed(cell), rebuilt.isRevealed(cell))
    }

    @Test
    fun aVersionOneSnapshotWithSilentCellsOrTheAutopilotIsDropped() {
        // Version 1 stored the autopilot's flags as the player's, and its fingerprint left out silent cells.
        fun asV1(snapshot: GameSnapshot) =
            snapshot.serialize().replaceFirst("V,${GameSnapshot.VERSION}", "V,${GameSnapshot.OLD_VERSION}")
        // Frozen puzzles are the boards with silent cells.
        val frozen = freeSnapshot().copy(mode = GameMode.Frozen(BoardSize.SMALL, 5L, true))
        assertEquals(frozen, GameSnapshot.parse(frozen.serialize()))
        assertNull(GameSnapshot.parse(asV1(frozen)))
        // An Essence game may hold autopilot flags stored as the player's.
        val essence = freeSnapshot().copy(mode = GameMode.Free(BoardSize.MEDIUM, -42L, 3, true, essence = true))
        assertEquals(essence, GameSnapshot.parse(essence.serialize()))
        assertNull(GameSnapshot.parse(asV1(essence)))
        // The autopilot flag tag did not exist in version 1.
        val autopilot = freeSnapshot(listOf(SnapshotMove(SnapshotAction.AUTOPILOT_FLAG, 4)))
        assertEquals(autopilot, GameSnapshot.parse(autopilot.serialize()))
        assertNull(GameSnapshot.parse(asV1(autopilot)))
    }

    @Test
    fun autopilotFlagsKeepTheirTagAndReplayLikeFlags() {
        val played = rowBoard()
        assertTrue(played.toggleFlag(4))
        assertTrue(played.toggleFlag(8))
        assertTrue(played.toggleFlag(8))
        val moves = listOf(
            SnapshotMove(SnapshotAction.AUTOPILOT_FLAG, 4),
            SnapshotMove(SnapshotAction.AUTOPILOT_FLAG, 8),
            SnapshotMove(SnapshotAction.FLAG, 8),
        )
        val snapshot = freeSnapshot(moves, GameSnapshot.fingerprint(played))
        val text = snapshot.serialize()
        assertTrue(text, text.endsWith(";M,G4,G8,F8"))
        val restored = GameSnapshot.parse(text)!!
        assertEquals(snapshot, restored)
        val rebuilt = rowBoard()
        assertTrue(restored.replayOn(rebuilt))
        for (cell in 0 until ROW) assertEquals("flagged $cell", played.isFlagged(cell), rebuilt.isFlagged(cell))
        // A match has no flags, the autopilot's included.
        val matchText = matchSnapshot(listOf(SnapshotMove(SnapshotAction.CLAIM, 4))).serialize()
        assertNull(GameSnapshot.parse(matchText.replace("M,M4", "M,G4")))
        assertFalse(matchSnapshot(listOf(SnapshotMove(SnapshotAction.AUTOPILOT_FLAG, 4))).replayOn(MatchEngine(rowBoard())))
    }

    @Test
    fun emptyTextIsNoSnapshot() {
        assertNull(GameSnapshot.parse(null))
        assertNull(GameSnapshot.parse(""))
        assertNull(GameSnapshot.parse("   "))
    }

    @Test
    fun damagedTextIsIgnored() {
        val text = freeSnapshot().serialize()
        val damaged = listOf(
            "garbage",
            "V,1",
            text.substring(0, text.length / 2),
            text.replace("B,F,MEDIUM", "B,F,COLOSSAL"),
            text.replace("B,F,MEDIUM,-42", "B,F,MEDIUM,x"),
            text.replace("B,F,MEDIUM,-42,3,1", "B,F,MEDIUM,-42,3,0"),
            text.replace("K,12345", "K,1.5"),
            text.replace("K,12345", "K,12345;K,12345"),
            text.replace("S,1,1,61234", "S,-1,1,61234"),
            text.replace("S,1,1,61234", "S,1,2,61234"),
            text.replace("S,1,1,61234", "S,1,1,-5"),
            text.replace("S,1,1,61234", "S,1,1"),
            text.replace("M,F4,R6", "M,F4,Q6"),
            text.replace("M,F4,R6", "M,F4,R"),
            text.replace("M,F4,R6", "M,F4,R-6"),
            text.replace("M,F4,R6", "M,F4,R99999999999"),
            text.replace("M,F4,R6", "M,F4,M6"),
            text.replace("W,0.5", "W,NaN"),
            text.replace("W,0.5,-0.5,0.5,0.5,1.25", "W,0.0,0.0,0.0,0.0,1.0"),
            text.replace("W,0.5,-0.5,0.5,0.5,1.25", "W,0.5,-0.5,0.5,0.5,0.0"),
            "$text;Z,1",
            "$text;P,1.0,0.0,0.0,0.0,1.0",
            text.substringBefore(";M,"),
        )
        for (bad in damaged) assertNull(bad, GameSnapshot.parse(bad))
    }

    @Test
    fun damagedMatchTextIsIgnored() {
        val text = matchSnapshot(listOf(SnapshotMove(SnapshotAction.CLAIM, 4))).serialize()
        val damaged = listOf(
            text.replace("X,WAR", "X,PEACE"),
            text.replace("X,WAR,5", "X,WAR,9"),
            text.replace("X,WAR,5,1", "X,WAR,5,7"),
            text.replace("M,M4", "M,F4"),
            text.replace(";P,1.0,0.0,0.0,0.0,1.0", ""),
            text.replace("B,F,SMALL,${Long.MAX_VALUE},0,0", "B,L,${Campaign.all.first().id}"),
        )
        for (bad in damaged) assertNull(bad, GameSnapshot.parse(bad))
    }

    @Test
    fun anUnknownLevelIsIgnored() {
        val text = GameSnapshot(
            mode = GameMode.Level(Campaign.all.first().id),
            match = null,
            fingerprint = 0,
            moves = emptyList(),
            hintsLeft = 0,
            playerMoved = false,
            elapsedMillis = 0L,
            view = view,
        ).serialize()
        assertNull(GameSnapshot.parse(text.replace("B,L,${Campaign.all.first().id}", "B,L,no-such-level")))
    }

    // ---------------------------------------------------------------- zombie pursuit

    private val zombiePart = SnapshotZombie(
        level = 4,
        unitsPerSecond = 0.1 + 0.2,
        clockMillis = 61_000L,
        trail = ZombieTrail.State(
            clockMillis = 60_750L,
            units = 1.0 / 3.0,
            eaten = listOf(5, 2, 9),
            queued = listOf(11),
            waiting = emptyList(),
            crossed = listOf(40, 7),
        ),
    )

    private fun zombieSnapshot() = freeSnapshot().copy(zombie = zombiePart)

    @Test
    fun aZombiePursuitSurvivesTheTextForm() {
        val snapshot = zombieSnapshot()
        val text = snapshot.serialize()
        assertTrue(text, text.endsWith(";ZE,5,2,9;ZQ,11;ZW;ZC,40,7"))
        val parsed = GameSnapshot.parse(text)
        assertEquals(snapshot, parsed)
        // Units and speed come back to the last bit, so the horde goes on exactly.
        assertEquals(zombiePart.unitsPerSecond.toRawBits(), parsed!!.zombie!!.unitsPerSecond.toRawBits())
        assertEquals(zombiePart.trail.units.toRawBits(), parsed.zombie!!.trail.units.toRawBits())
        assertEquals(snapshot.freeGameSpec(), parsed.freeGameSpec())
    }

    @Test
    fun aVersionTwoSnapshotReadsAsBefore() {
        val v2 = "V,${GameSnapshot.PREVIOUS_VERSION}"
        val free = freeSnapshot()
        assertEquals(free, GameSnapshot.parse(free.serialize().replaceFirst("V,${GameSnapshot.VERSION}", v2)))
        val essence = freeSnapshot(listOf(SnapshotMove(SnapshotAction.AUTOPILOT_FLAG, 4)))
            .copy(mode = GameMode.Free(BoardSize.MEDIUM, -42L, 3, true, essence = true))
        assertEquals(essence, GameSnapshot.parse(essence.serialize().replaceFirst("V,${GameSnapshot.VERSION}", v2)))
        val frozen = freeSnapshot().copy(mode = GameMode.Frozen(BoardSize.SMALL, 5L, true))
        assertEquals(frozen, GameSnapshot.parse(frozen.serialize().replaceFirst("V,${GameSnapshot.VERSION}", v2)))
        val match = matchSnapshot(listOf(SnapshotMove(SnapshotAction.CLAIM, 4)))
        assertEquals(match, GameSnapshot.parse(match.serialize().replaceFirst("V,${GameSnapshot.VERSION}", v2)))
        // Version 2 and version 1 had no zombie pursuit.
        val zombie = zombieSnapshot().serialize()
        assertNull(GameSnapshot.parse(zombie.replaceFirst("V,${GameSnapshot.VERSION}", v2)))
        assertNull(GameSnapshot.parse(zombie.replaceFirst("V,${GameSnapshot.VERSION}", "V,${GameSnapshot.OLD_VERSION}")))
    }

    @Test
    fun damagedZombieTextIsIgnored() {
        val text = zombieSnapshot().serialize()
        val head = "Z,4,${0.1 + 0.2},61000,60750,${1.0 / 3.0}"
        assertTrue(text, text.contains(";$head;"))
        val essenceBoard = freeSnapshot().copy(mode = GameMode.Free(BoardSize.MEDIUM, -42L, 3, true, essence = true))
            .serialize().split(";").first { it.startsWith("B,") }
        val hardBoard = freeSnapshot()
            .copy(mode = GameMode.Free(BoardSize.MEDIUM, -42L, 3, true, FreeGameSpec.GENERATOR_HARD, hardness = 1))
            .serialize().split(";").first { it.startsWith("B,") }
        val plainBoard = text.split(";").first { it.startsWith("B,") }
        val zombieEntries = text.substringAfter(";M,F4,R6")
        val damaged = listOf(
            text.replace(";ZE,5,2,9", ""),
            text.replace(";ZW", ";ZW;ZW"),
            text.replace(head, ""),
            text.replace(head, "Z,4"),
            text.replace(head, "$head,1"),
            text.replace(head, "Z,11,${0.1 + 0.2},61000,60750,${1.0 / 3.0}"),
            text.replace(head, "Z,4,0.0,61000,60750,0.5"),
            text.replace(head, "Z,4,NaN,61000,60750,0.5"),
            text.replace(head, "Z,4,0.3,-1,60750,0.5"),
            text.replace(head, "Z,4,0.3,61000,-1,0.5"),
            text.replace(head, "Z,4,0.3,61000,60750,-0.5"),
            text.replace(head, "Z,4,0.3,61000,60750,Infinity"),
            text.replace(head, "Z,4,x,61000,60750,0.5"),
            text.replace("ZE,5,2,9", "ZE,5,x,9"),
            text.replace("ZE,5,2,9", "ZE,5,-2,9"),
            text.replace("ZE,5,2,9", "ZE,5,,9"),
            text.replace("ZC,40,7", "ZC,40,7.5"),
            text.replace(plainBoard, essenceBoard),
            text.replace(plainBoard, hardBoard),
            matchSnapshot(listOf(SnapshotMove(SnapshotAction.CLAIM, 4))).serialize() + zombieEntries,
        )
        for (bad in damaged) assertNull(bad, GameSnapshot.parse(bad))
    }

    @Test
    fun aZombiePursuitNeedsAPlainFreeGameBoardPlayedAlone() {
        val notAllowed = listOf(
            { freeSnapshot().copy(mode = GameMode.Free(BoardSize.MEDIUM, -42L, 3, true, essence = true), zombie = zombiePart) },
            { freeSnapshot().copy(mode = GameMode.Frozen(BoardSize.SMALL, 5L, true), zombie = zombiePart) },
            { freeSnapshot().copy(mode = GameMode.Level(Campaign.all.first().id), zombie = zombiePart) },
            { matchSnapshot(emptyList()).copy(zombie = zombiePart) },
            { zombiePart.copy(level = 0) },
            { zombiePart.copy(unitsPerSecond = Double.POSITIVE_INFINITY) },
        )
        for (make in notAllowed) {
            try {
                make()
                fail("accepted")
            } catch (e: IllegalArgumentException) {
                // Rejected, as it should be.
            }
        }
    }

    /**
     * One step of a pursuit on [board] chased by [trail], the same for the same board and step [k]: every
     * third step reveals the lowest safe cell next to the revealed area, or takes the wrong flag off the
     * lowest one when all of them are flagged; every seventh puts a wrong flag on the highest one, every
     * 23rd from the fifth on a hint boosts the horde, and then 700 ms pass. Moves go to [log].
     */
    private fun pursuitStep(board: MinesweeperBoard, trail: ZombieTrail, k: Int, log: MutableList<SnapshotMove>) {
        if (board.status != GameStatus.PLAYING || trail.isOverrun) return
        fun safeNextToRevealed(cell: Int) = board.isPresent(cell) && !board.isRevealed(cell) && !board.isMine(cell) &&
            board.neighbors[cell].any { board.isRevealed(it) }
        fun nextToRevealed(cell: Int) = safeNextToRevealed(cell) && !board.isFlagged(cell)
        if (k % 3 == 0) {
            val cell = (0 until board.cellCount).firstOrNull { nextToRevealed(it) }
            if (cell != null) {
                assertNotEquals(MoveResult.NOTHING, board.reveal(cell))
                log.add(SnapshotMove(SnapshotAction.REVEAL, cell))
            } else {
                val flagged = (0 until board.cellCount).firstOrNull { safeNextToRevealed(it) }
                if (flagged != null) {
                    assertTrue(board.toggleFlag(flagged))
                    log.add(SnapshotMove(SnapshotAction.FLAG, flagged))
                }
            }
        }
        if (k % 7 == 0 && board.status == GameStatus.PLAYING) {
            val cell = (0 until board.cellCount).lastOrNull { nextToRevealed(it) }
            if (cell != null) {
                assertTrue(board.toggleFlag(cell))
                log.add(SnapshotMove(SnapshotAction.FLAG, cell))
            }
        }
        if (k % 23 == 5) trail.boost(ZombieTrail.HINT_UNITS)
        trail.advance(700L)
    }

    @Test
    fun aZombiePursuitStoredMidGameGoesOnAsIfNeverStored() {
        val size = BoardSize.MEDIUM
        val geometry = SphereGeometry.build(size.frequency)
        val game = FreeGame.draw(geometry, size, walls = true, seeds = StableRandom(4L))
        val board = game.board
        val speed = ZombiePace.unitsPerSecond(3, 2.0)
        val trail = ZombieTrail(board, game.layout.links, game.start, speed)
        val moves = ArrayList<SnapshotMove>()
        for (k in 0 until 50) pursuitStep(board, trail, k, moves)
        assertEquals(GameStatus.PLAYING, board.status)
        assertFalse(trail.isOverrun)
        assertTrue("the horde has started", trail.eatenCount > 0)

        val snapshot = GameSnapshot(
            mode = GameSnapshot.modeOf(game.spec),
            match = null,
            fingerprint = GameSnapshot.fingerprint(board),
            moves = moves.toList(),
            hintsLeft = 0,
            playerMoved = true,
            elapsedMillis = 35_000L,
            view = view,
            zombie = SnapshotZombie(level = 3, unitsPerSecond = speed, clockMillis = 35_000L, trail = trail.state()),
        )
        val parsed = GameSnapshot.parse(snapshot.serialize())!!
        assertEquals(snapshot, parsed)
        assertEquals(game.spec, parsed.freeGameSpec())

        // The board rebuilt from its spec, the moves replayed and a new horde brought to the stored one.
        val rebuilt = FreeGame.build(parsed.freeGameSpec()!!, geometry)
        assertEquals(parsed.fingerprint, GameSnapshot.fingerprint(rebuilt.board))
        assertTrue(parsed.replayOn(rebuilt.board))
        val saved = parsed.zombie!!
        val restored = ZombieTrail(rebuilt.board, rebuilt.layout.links, rebuilt.start, saved.unitsPerSecond)
        restored.restore(saved.trail)
        assertEquals(trail.state(), restored.state())
        assertEquals(trail.unitsToOverrun(), restored.unitsToOverrun(), 0.0)
        assertEquals(trail.uneatenFrontierCount(), restored.uneatenFrontierCount())
        assertArrayEquals(trail.crossedCells(), restored.crossedCells())

        // The same inputs from here on give the same pursuit.
        val movesAfter = ArrayList<SnapshotMove>()
        val restoredMovesAfter = ArrayList<SnapshotMove>()
        for (k in 50 until 400) {
            pursuitStep(board, trail, k, movesAfter)
            pursuitStep(rebuilt.board, restored, k, restoredMovesAfter)
            assertEquals("step $k", trail.state(), restored.state())
            assertEquals("step $k", trail.isOverrun, restored.isOverrun)
            assertEquals("step $k", board.status, rebuilt.board.status)
        }
        assertEquals(movesAfter, restoredMovesAfter)
    }

    // ---------------------------------------------------------------- replay

    @Test
    fun replayedMovesGiveBackTheSingleGame() {
        val played = rowBoard(lives = 2)
        val moves = ArrayList<SnapshotMove>()
        assertEquals(MoveResult.MINE_HIT, played.reveal(8))
        moves.add(SnapshotMove(SnapshotAction.REVEAL, 8))
        assertTrue(played.toggleFlag(4))
        moves.add(SnapshotMove(SnapshotAction.FLAG, 4))
        assertEquals(MoveResult.REVEALED, played.reveal(5))
        moves.add(SnapshotMove(SnapshotAction.REVEAL, 5))
        // The flag on 4 matches the 1 on cell 5, so the chord opens the zero on 6 and with it 7.
        assertEquals(MoveResult.REVEALED, played.chord(5))
        moves.add(SnapshotMove(SnapshotAction.CHORD, 5))
        val snapshot = freeSnapshot(moves, GameSnapshot.fingerprint(played))

        val restored = GameSnapshot.parse(snapshot.serialize())!!
        val rebuilt = rowBoard(lives = 2)
        assertEquals(snapshot.fingerprint, GameSnapshot.fingerprint(rebuilt))
        assertTrue(restored.replayOn(rebuilt))
        for (cell in 0 until ROW) {
            assertEquals("revealed $cell", played.isRevealed(cell), rebuilt.isRevealed(cell))
            assertEquals("flagged $cell", played.isFlagged(cell), rebuilt.isFlagged(cell))
            assertEquals("detonated $cell", played.isDetonated(cell), rebuilt.isDetonated(cell))
        }
        assertEquals(played.livesLeft, rebuilt.livesLeft)
        assertEquals(played.revealedCount, rebuilt.revealedCount)
        assertEquals(played.lastDetonatedCell, rebuilt.lastDetonatedCell)
        assertEquals(GameStatus.PLAYING, rebuilt.status)
    }

    @Test
    fun aMoveThatChangesNothingFailsTheReplay() {
        // Cell 2 is part of the revealed start area, so revealing it again changes nothing.
        assertFalse(freeSnapshot(listOf(SnapshotMove(SnapshotAction.REVEAL, 2))).replayOn(rowBoard()))
        assertFalse(freeSnapshot(listOf(SnapshotMove(SnapshotAction.CHORD, 6))).replayOn(rowBoard()))
        assertFalse(freeSnapshot(listOf(SnapshotMove(SnapshotAction.FLAG, ROW))).replayOn(rowBoard()))
    }

    @Test
    fun aReplayThatEndsTheGameFails() {
        assertFalse(freeSnapshot(listOf(SnapshotMove(SnapshotAction.REVEAL, 4))).replayOn(rowBoard()))
        val win = listOf(5, 6, 9, 10).map { SnapshotMove(SnapshotAction.REVEAL, it) }
        val board = rowBoard()
        assertFalse(freeSnapshot(win).replayOn(board))
        assertEquals(GameStatus.WON, board.status)
    }

    @Test
    fun aSingleGameSnapshotDoesNotReplayAMatch() {
        assertFalse(freeSnapshot(emptyList()).replayOn(MatchEngine(rowBoard())))
        assertFalse(matchSnapshot(emptyList()).replayOn(rowBoard()))
    }

    @Test
    fun replayedMovesGiveBackTheMatch() {
        val played = MatchEngine(rowBoard(), TerritoryRules(2))
        val moves = ArrayList<SnapshotMove>()
        fun move(action: MatchAction, cell: Int) {
            val result = when (action) {
                MatchAction.REVEAL -> played.reveal(cell)
                MatchAction.CLAIM -> played.claim(cell)
                MatchAction.CHORD -> played.chord(cell)
                MatchAction.AUTO_CLAIM -> played.autoClaim(cell)
            }
            assertNotEquals(MatchMoveKind.IGNORED, result.kind)
            moves.add(SnapshotMove(SnapshotAction.of(action), cell))
        }
        move(MatchAction.CLAIM, 4)
        move(MatchAction.REVEAL, 6)
        move(MatchAction.REVEAL, 8)
        val snapshot = GameSnapshot(
            mode = GameMode.Free(BoardSize.SMALL, 1L, 0, false),
            match = SnapshotMatch(MatchMode.TERRITORY, 2, handoffPending = false, playerViews = listOf(view, view)),
            fingerprint = GameSnapshot.fingerprint(played.board),
            moves = moves,
            hintsLeft = 0,
            playerMoved = true,
            elapsedMillis = 0L,
            view = view,
        )

        val restored = GameSnapshot.parse(snapshot.serialize())!!
        val rebuilt = MatchEngine(rowBoard(), TerritoryRules(2))
        assertTrue(restored.replayOn(rebuilt))
        assertEquals(played.currentPlayer, rebuilt.currentPlayer)
        assertEquals(played.movesLeft, rebuilt.movesLeft)
        assertEquals(played.round, rebuilt.round)
        assertEquals(played.hiddenCount, rebuilt.hiddenCount)
        for (player in 0 until MatchEngine.PLAYERS) assertEquals(played.score(player), rebuilt.score(player))
        val owners = IntArray(ROW) { played.owner(it) }
        assertArrayEquals(owners, IntArray(ROW) { rebuilt.owner(it) })
        for (cell in 0 until ROW) assertEquals("found $cell", played.isFound(cell), rebuilt.isFound(cell))
        assertFalse(rebuilt.isOver)
    }

    @Test
    fun anIgnoredOrFinishingMatchMoveFailsTheReplay() {
        val ignored = matchSnapshot(listOf(SnapshotMove(SnapshotAction.REVEAL, 1)))
        assertFalse(ignored.replayOn(MatchEngine(rowBoard(), WarRules)))
        val finishing = matchSnapshot(listOf(5, 6, 9, 10).map { SnapshotMove(SnapshotAction.REVEAL, it) })
        assertFalse(finishing.replayOn(MatchEngine(rowBoard(), WarRules)))
    }

    // ---------------------------------------------------------------- fingerprint

    @Test
    fun theFingerprintTellsBoardsApart() {
        val a = GameSnapshot.fingerprint(rowBoard())
        assertEquals(a, GameSnapshot.fingerprint(rowBoard()))
        assertNotEquals(a, GameSnapshot.fingerprint(rowBoard(intArrayOf(4, 9))))
        assertNotEquals(a, GameSnapshot.fingerprint(rowBoard(intArrayOf(4))))
    }

    @Test
    fun theFingerprintTellsSilentCellsApart() {
        val plain = GameSnapshot.fingerprint(rowBoard())
        val none = BooleanArray(ROW)
        assertEquals("no silent cell at all", plain, GameSnapshot.fingerprint(rowBoard(silentCells = none)))
        val silent6 = BooleanArray(ROW).also { it[6] = true }
        val silent7 = BooleanArray(ROW).also { it[7] = true }
        val a = GameSnapshot.fingerprint(rowBoard(silentCells = silent6))
        assertNotEquals(plain, a)
        assertEquals(a, GameSnapshot.fingerprint(rowBoard(silentCells = silent6.copyOf())))
        assertNotEquals(a, GameSnapshot.fingerprint(rowBoard(silentCells = silent7)))
    }

    @Test
    fun movesDoNotChangeTheFingerprint() {
        val board = rowBoard()
        val before = GameSnapshot.fingerprint(board)
        board.toggleFlag(4)
        board.reveal(6)
        assertEquals(before, GameSnapshot.fingerprint(board))
    }

    private companion object {
        const val ROW = 12
    }
}
