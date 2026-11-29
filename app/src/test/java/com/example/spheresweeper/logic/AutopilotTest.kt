package com.example.spheresweeper.logic

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test
import kotlin.random.Random

/**
 * The autopilot of the "Esencja" mode: it makes only the moves one number decides, only within
 * [Autopilot.ESSENCE_RADIUS] steps of the player's last move, never reveals a mine, stops at a fixed point
 * of its range and gains nothing from a player flag the shown numbers do not prove.
 */
class AutopilotTest {

    private val radius = Autopilot.ESSENCE_RADIUS

    private val geometries = HashMap<Int, SphereGeometry>()

    private fun geometry(size: BoardSize): SphereGeometry =
        geometries.getOrPut(size.frequency) { SphereGeometry.build(size.frequency) }

    /** Board on [neighbors] with mines at [mines], the cells [revealed] opened one by one. */
    private fun board(neighbors: Array<IntArray>, mines: IntArray, vararg revealed: Int, lives: Int = 1): MinesweeperBoard {
        val board = MinesweeperBoard(neighbors, 0, lives = lives)
        board.placeMinesAt(mines)
        for (cell in revealed) assertEquals("reveal $cell", MoveResult.REVEALED, board.reveal(cell))
        return board
    }

    /** Steps from [anchor] to every cell over [links], Int.MAX_VALUE for cells it does not reach. */
    private fun distances(links: Array<IntArray>, anchor: Int): IntArray {
        val distance = IntArray(links.size) { Int.MAX_VALUE }
        val queue = ArrayDeque<Int>()
        distance[anchor] = 0
        queue.addLast(anchor)
        while (queue.isNotEmpty()) {
            val cell = queue.removeFirst()
            for (nb in links[cell]) {
                if (distance[nb] != Int.MAX_VALUE) continue
                distance[nb] = distance[cell] + 1
                queue.addLast(nb)
            }
        }
        return distance
    }

    /**
     * Checks the fixed point within [inRange]: no revealed open number has a move of one number left on a
     * cell in range with the mines the autopilot knows, apart from safe cells covered by a player flag.
     */
    private fun assertFixedPoint(label: String, board: MinesweeperBoard, autopilot: Autopilot, inRange: (Int) -> Boolean) {
        if (board.status != GameStatus.PLAYING) return
        for (cell in 0 until board.cellCount) {
            if (!board.isRevealed(cell) || !board.isLockOpen(cell)) continue
            val covered = board.neighbors[cell].filter { !board.isRevealed(it) }
            val unknown = covered.filter { !autopilot.isKnownMine(it) }
            if (unknown.isEmpty()) continue
            val left = board.adjacentMines(cell) - (covered.size - unknown.size)
            val near = unknown.filter(inRange)
            if (left == unknown.size) assertTrue("$label: cell $cell proves mines in range $near", near.isEmpty())
            if (left == 0) assertTrue("$label: cell $cell proves safe cells in range $near", near.all { board.isFlagged(it) })
        }
    }

    /**
     * Checks one run anchored at [anchor] over [links]: no mine went off, every flag of the run is on a
     * mine and in range, every cell it revealed is safe and in range or opened by a revealed zero, nothing
     * is left to do in range, and a second run from the same cell does nothing.
     */
    private fun checkLocalRun(
        label: String,
        board: MinesweeperBoard,
        autopilot: Autopilot,
        links: Array<IntArray>,
        anchor: Int,
        run: AutopilotRun,
    ) {
        val distance = distances(links, anchor)
        val inRange = { cell: Int -> distance[cell] <= radius }
        checkCells(label, board, run)
        for (cell in run.cells) {
            if (board.isFlagged(cell)) assertTrue("$label: flag on $cell out of range", inRange(cell))
            if (board.isRevealed(cell) && !inRange(cell)) {
                val spread = (0 until board.cellCount).any { z ->
                    board.isRevealed(z) && board.isLockOpen(z) && board.adjacentMines(z) == 0 && cell in board.neighbors[z]
                }
                assertTrue("$label: $cell revealed out of range without a zero next to it", spread)
            }
        }
        assertFixedPoint(label, board, autopilot, inRange)
        assertSame("$label: second run", AutopilotRun.NOTHING, autopilot.run(anchor))
    }

    /** Checks one run on the whole board, as [checkLocalRun] does for a range. */
    private fun checkFullRun(label: String, board: MinesweeperBoard, autopilot: Autopilot, run: AutopilotRun) {
        checkCells(label, board, run)
        assertFixedPoint(label, board, autopilot) { true }
        assertSame("$label: second run", AutopilotRun.NOTHING, autopilot.runEverywhere())
    }

    private fun checkCells(label: String, board: MinesweeperBoard, run: AutopilotRun) {
        assertEquals("$label: mines that went off", 0, board.detonatedCount)
        assertNotEquals("$label: lost", GameStatus.LOST, board.status)
        for (cell in run.cells) {
            if (board.isFlagged(cell)) assertTrue("$label: flag on safe cell $cell", board.isMine(cell))
            if (board.isRevealed(cell)) assertFalse("$label: revealed mine $cell", board.isMine(cell))
        }
        assertEquals("$label: entries and waves", run.cells.size, run.waves.size)
    }

    /**
     * The player's next move: a covered cell without a flag that the shown numbers prove safe, revealed,
     * or else a proven mine without a flag, flagged. Returns the cell, or -1 when neither exists.
     */
    private fun playerMove(board: MinesweeperBoard, autopilot: Autopilot, deduction: PublicDeduction): Int {
        val known = BooleanArray(board.cellCount) { autopilot.isKnownMine(it) }
        val state = deduction.solve(known)
        val safe = (0 until board.cellCount).firstOrNull { state[it] == PublicDeduction.SAFE && !board.isFlagged(it) }
        if (safe != null) {
            val result = board.reveal(safe)
            assertTrue("player reveal of $safe gave $result", result == MoveResult.REVEALED || result == MoveResult.WON)
            return safe
        }
        val mine = (0 until board.cellCount).firstOrNull { state[it] == PublicDeduction.MINE && !board.isFlagged(it) }
        if (mine != null) {
            assertTrue("player flag on $mine", board.isMine(mine))
            board.toggleFlag(mine)
            return mine
        }
        return -1
    }

    @Test
    fun freeGamesPlayToTheEndWithoutRevealingAMine() {
        val sizes = listOf(BoardSize.TINY, BoardSize.SMALL, BoardSize.MEDIUM, BoardSize.LARGE, BoardSize.HUGE)
        for (size in sizes) {
            for (seed in 0 until 6) {
                val walls = seed % 3 != 2
                val game = FreeGame.draw(geometry(size), size, walls, Random(1000L * size.ordinal + seed))
                val board = game.board
                val links = game.layout.links
                val autopilot = Autopilot(board, links)
                val deduction = PublicDeduction(board)
                val label = "$size seed=$seed"
                checkLocalRun("$label start", board, autopilot, links, game.start, autopilot.run(game.start))
                var moves = 0
                while (board.status == GameStatus.PLAYING) {
                    val cell = playerMove(board, autopilot, deduction)
                    assertTrue("$label: player stuck after $moves moves", cell >= 0)
                    moves++
                    checkLocalRun("$label move $moves", board, autopilot, links, cell, autopilot.run(cell))
                }
                assertEquals("$label: end", GameStatus.WON, board.status)
            }
        }
    }

    @Test
    fun theWholeBoardRunPlaysFreeGamesToTheEndToo() {
        for (size in listOf(BoardSize.SMALL, BoardSize.MEDIUM, BoardSize.LARGE)) {
            for (seed in 0 until 4) {
                val game = FreeGame.draw(geometry(size), size, walls = seed % 2 == 0, seeds = Random(500L * size.ordinal + seed))
                val board = game.board
                val autopilot = Autopilot(board, game.layout.links)
                val deduction = PublicDeduction(board)
                val label = "$size seed=$seed"
                checkFullRun("$label start", board, autopilot, autopilot.runEverywhere())
                while (board.status == GameStatus.PLAYING) {
                    assertTrue("$label: player stuck", playerMove(board, autopilot, deduction) >= 0)
                    checkFullRun("$label move", board, autopilot, autopilot.runEverywhere())
                }
                assertEquals("$label: end", GameStatus.WON, board.status)
            }
        }
    }

    @Test
    fun settleLeavesTheBoardOfAWholeBoardRun() {
        // Two builds of one game, the same player move on both: settle on one, runEverywhere on the other.
        for (size in listOf(BoardSize.SMALL, BoardSize.LARGE, BoardSize.GIANT)) {
            for (seed in 0 until 6) {
                val label = "$size seed=$seed"
                val game = FreeGame.draw(geometry(size), size, walls = seed % 2 == 0, seeds = Random(700L * size.ordinal + seed))
                val settled = game.board
                val played = FreeGame.build(game.spec, geometry(size)).board
                val quick = Autopilot(settled, settled.neighbors)
                val full = Autopilot(played, played.neighbors)
                val deduction = PublicDeduction(played)
                quick.settle()
                full.runEverywhere()
                var moves = 0
                while (true) {
                    assertEquals("$label move $moves status", played.status, settled.status)
                    for (cell in 0 until played.cellCount) {
                        assertEquals("$label move $moves revealed $cell", played.isRevealed(cell), settled.isRevealed(cell))
                        // Both stop at the winning reveal, so the flags of the last mines may differ then.
                        if (played.status != GameStatus.PLAYING) continue
                        assertEquals("$label move $moves known $cell", full.isKnownMine(cell), quick.isKnownMine(cell))
                        assertEquals("$label move $moves flag $cell", played.isFlagged(cell), settled.isFlagged(cell))
                    }
                    if (played.status != GameStatus.PLAYING) break
                    val cell = playerMove(played, full, deduction)
                    assertTrue("$label: player stuck after $moves moves", cell >= 0)
                    if (played.isFlagged(cell)) settled.toggleFlag(cell) else settled.reveal(cell)
                    moves++
                    quick.settle()
                    full.runEverywhere()
                }
                assertEquals("$label end", GameStatus.WON, settled.status)
            }
        }
    }

    @Test
    fun aLocalRunLeavesTheObviousMovesFarAwayToThePlayer() {
        // On large boards a run from the start area cannot reach the whole board.
        var leftOver = 0
        for (seed in 0 until 4) {
            val size = BoardSize.HUGE
            val game = FreeGame.draw(geometry(size), size, walls = true, seeds = Random(900L + seed))
            val local = Autopilot(game.board, game.layout.links)
            local.run(game.start)
            val copy = FreeGame.build(game.spec, geometry(size))
            Autopilot(copy.board, copy.layout.links).runEverywhere()
            if (copy.board.revealedCount > game.board.revealedCount) leftOver++
            assertTrue("seed=$seed", copy.board.revealedCount >= game.board.revealedCount)
        }
        assertTrue("local runs that left moves: $leftOver", leftOver > 0)
    }

    @Test
    fun wrongPlayerFlagsNeverLeadToAMine() {
        for (seed in 0 until 8) {
            val size = if (seed % 2 == 0) BoardSize.MEDIUM else BoardSize.LARGE
            val game = FreeGame.draw(geometry(size), size, walls = true, seeds = Random(77L + seed))
            val board = game.board
            val links = game.layout.links
            val random = Random(seed)
            // Wrong flags on safe covered cells, some next to the start area, before the autopilot moves.
            val safeCovered = (0 until board.cellCount).filter {
                board.isPresent(it) && !board.isRevealed(it) && !board.isMine(it)
            }
            val nearStart = safeCovered.filter { c -> board.neighbors[c].any { board.isRevealed(it) } }
            val wrong = (nearStart.shuffled(random).take(3) + safeCovered.shuffled(random).take(3)).distinct()
            for (cell in wrong) assertTrue(board.toggleFlag(cell))
            val autopilot = Autopilot(board, links)
            val deduction = PublicDeduction(board)
            val label = "seed=$seed"
            checkLocalRun("$label start", board, autopilot, links, game.start, autopilot.run(game.start))
            var moves = 0
            while (board.status == GameStatus.PLAYING) {
                val cell = playerMove(board, autopilot, deduction)
                if (cell < 0) break
                moves++
                checkLocalRun("$label move $moves", board, autopilot, links, cell, autopilot.run(cell))
            }
            for (cell in wrong) {
                assertTrue("$label: wrong flag $cell kept", board.isFlagged(cell))
                assertFalse("$label: wrong flag $cell revealed", board.isRevealed(cell))
                assertFalse("$label: wrong flag $cell known as mine", autopilot.isKnownMine(cell))
            }
            // Once the player takes the wrong flags off, the game goes on to the end.
            for (cell in wrong) board.toggleFlag(cell)
            checkLocalRun("$label unflagged", board, autopilot, links, wrong.last(), autopilot.run(wrong.last()))
            while (board.status == GameStatus.PLAYING) {
                val cell = playerMove(board, autopilot, deduction)
                assertTrue("$label: player stuck", cell >= 0)
                checkLocalRun("$label late move", board, autopilot, links, cell, autopilot.run(cell))
            }
            assertEquals("$label: end", GameStatus.WON, board.status)
        }
    }

    /**
     * A comb of nine teeth: a(i) = i is safe and counts its mine b(i) = 9 + i and the next tooth a(i + 1);
     * q(i) = 18 + i is revealed and counts b(i) alone, so it proves b(i). Each chord of a(i) reveals
     * a(i + 1), which brings the next number. The links run along the a cells, from a(i) to b(i) and from
     * b(i) to q(i), so a(i) is i steps from a(0) and b(i) is i + 1. Cell 27 is safe and out of reach, so
     * the game never ends.
     */
    private val combNeighbors = Array(28) { cell ->
        when {
            cell < 8 -> intArrayOf(9 + cell, cell + 1)
            cell == 8 -> intArrayOf(17)
            cell < 18 -> intArrayOf(cell - 9)
            cell < 27 -> intArrayOf(cell - 9)
            else -> IntArray(0)
        }
    }

    private val combLinks = Array(28) { cell ->
        when {
            cell < 9 -> listOfNotNull(if (cell > 0) cell - 1 else null, if (cell < 8) cell + 1 else null, 9 + cell).toIntArray()
            cell < 18 -> intArrayOf(cell - 9, cell + 9)
            cell < 27 -> intArrayOf(cell - 9)
            else -> IntArray(0)
        }
    }

    private fun combBoard(): MinesweeperBoard =
        board(combNeighbors, IntArray(9) { 9 + it }, *(IntArray(9) { 18 + it } + intArrayOf(0)))

    @Test
    fun aCascadeStaysWithinTheRangeOfTheAnchor() {
        val board = combBoard()
        val autopilot = Autopilot(board, combLinks)
        val run = autopilot.run(0)
        // b(0), b(1), b(2) are 1 to 3 steps away; a(1) to a(3) follow one after another, a wave each.
        for (i in 0..2) assertTrue("b($i) flagged", board.isFlagged(9 + i))
        for (i in 1..3) assertTrue("a($i) revealed", board.isRevealed(i))
        assertFalse("b(3) is 4 steps away", board.isFlagged(12))
        assertFalse("a(4) is 4 steps away", board.isRevealed(4))
        assertFalse(autopilot.isKnownMine(12))
        assertEquals(3, run.flags)
        assertEquals(3, run.reveals)
        assertEquals(4, run.waveCount)
        assertEquals(MoveResult.REVEALED, run.result)
        checkLocalRun("comb", board, autopilot, combLinks, 0, run)
    }

    @Test
    fun theNextRunGoesOnFromTheNewAnchor() {
        val board = combBoard()
        val autopilot = Autopilot(board, combLinks)
        autopilot.run(0)
        // The player's move on a(3): the range moves with it.
        val run = autopilot.run(3)
        for (i in 3..5) assertTrue("b($i) flagged", board.isFlagged(9 + i))
        for (i in 4..6) assertTrue("a($i) revealed", board.isRevealed(i))
        assertFalse(board.isRevealed(7))
        assertFalse(board.isFlagged(15))
        checkLocalRun("comb from a(3)", board, autopilot, combLinks, 3, run)
        // The whole board run finishes what is left.
        autopilot.runEverywhere()
        for (i in 0..8) assertTrue("a($i)", board.isRevealed(i))
        for (i in 0..8) assertTrue("b($i)", board.isFlagged(9 + i))
    }

    @Test
    fun theRangeFollowsTheLinksNotTheScopes() {
        // 0 counts cell 1 alone, a mine, but the links reach 1 from 0 only through 2, 3, 4 and 5.
        val neighbors = arrayOf(intArrayOf(1), intArrayOf(0), IntArray(0), IntArray(0), IntArray(0), IntArray(0))
        val links = arrayOf(intArrayOf(2), intArrayOf(5), intArrayOf(0, 3), intArrayOf(2, 4), intArrayOf(3, 5), intArrayOf(4, 1))
        val board = board(neighbors, intArrayOf(1), 0)
        val autopilot = Autopilot(board, links)
        assertSame(AutopilotRun.NOTHING, autopilot.run(0))
        assertFalse(board.isFlagged(1))
        // From cell 4 the mine is two steps away; the number that proves it may lie out of range.
        val run = autopilot.run(4)
        assertTrue(board.isFlagged(1))
        assertArrayEquals(intArrayOf(1), run.cells)
    }

    /**
     * Cells: a = 0 (number 1 over x, y), b = 1 (number 2 over x, y, z), c = 2 (number 1 over z, w), and
     * x = 3, y = 4, z = 5, w = 6; mines at x and z. Only the two numbers a and b together prove z.
     */
    private val pairNeighbors = arrayOf(
        intArrayOf(3, 4), intArrayOf(3, 4, 5), intArrayOf(5, 6),
        intArrayOf(0, 1), intArrayOf(0, 1), intArrayOf(1, 2), intArrayOf(5),
    )

    private fun pairBoard(): MinesweeperBoard = board(pairNeighbors, intArrayOf(3, 5), 0, 1, 2)

    @Test
    fun nothingFollowsFromOneNumberOnThePairBoard() {
        val board = pairBoard()
        assertSame(AutopilotRun.NOTHING, Autopilot(board, pairNeighbors).runEverywhere())
        assertEquals(3, board.revealedCount)
        assertEquals(0, board.flagCount)
    }

    @Test
    fun aPlayerFlagTheNumbersProveLetsTheAutopilotGoOn() {
        val board = pairBoard()
        val autopilot = Autopilot(board, pairNeighbors)
        autopilot.run(1)
        board.toggleFlag(5)
        val run = autopilot.run(5)
        assertEquals(MoveResult.REVEALED, run.result)
        assertTrue(autopilot.isKnownMine(5))
        assertArrayEquals(intArrayOf(6), run.cells)
        // x and y still need the player: no single number tells them apart.
        assertFalse(board.isRevealed(3))
        assertFalse(board.isRevealed(4))
    }

    @Test
    fun aWrongPlayerFlagIsIgnored() {
        val board = pairBoard()
        val autopilot = Autopilot(board, pairNeighbors)
        // w is safe: a flag there must not make c look complete, and nothing may open.
        board.toggleFlag(6)
        assertSame(AutopilotRun.NOTHING, autopilot.run(6))
        assertSame(AutopilotRun.NOTHING, autopilot.runEverywhere())
        assertFalse(autopilot.isKnownMine(6))
        assertEquals(3, board.revealedCount)
    }

    @Test
    fun settleTakesAProvenPlayerFlagAndIgnoresAWrongOne() {
        val proven = pairBoard()
        val withProven = Autopilot(proven, pairNeighbors)
        proven.toggleFlag(5)
        withProven.settle()
        assertTrue(withProven.isKnownMine(5))
        assertTrue(proven.isRevealed(6))
        assertFalse(proven.isRevealed(3))
        assertFalse(proven.isRevealed(4))

        val wrong = pairBoard()
        val withWrong = Autopilot(wrong, pairNeighbors)
        wrong.toggleFlag(6)
        withWrong.settle()
        assertFalse(withWrong.isKnownMine(6))
        assertEquals(3, wrong.revealedCount)
    }

    @Test
    fun settleFinishesTheCombLikeTheWholeBoardRun() {
        val board = combBoard()
        Autopilot(board, combLinks).settle()
        for (i in 0..8) assertTrue("a($i)", board.isRevealed(i))
        for (i in 0..8) assertTrue("b($i)", board.isFlagged(9 + i))
    }

    @Test
    fun aRightFlagTheNumbersDoNotProveIsIgnoredToo() {
        val board = pairBoard()
        val autopilot = Autopilot(board, pairNeighbors)
        // x is a mine, but nothing the player sees tells x from y: the autopilot must not act on it.
        board.toggleFlag(3)
        assertSame(AutopilotRun.NOTHING, autopilot.run(3))
        assertFalse(autopilot.isKnownMine(3))
        assertFalse(board.isRevealed(4))
    }

    @Test
    fun aNumberWithAsManyCoveredCellsGetsItsFlagsAndChordsFollow() {
        // 2: number 1 over cell 1 alone; 0: number 1 over 1 and 3. Mine at 1, so 3 is safe; 3 and 4 are zeros.
        val neighbors = arrayOf(intArrayOf(1, 3), intArrayOf(0, 2), intArrayOf(1), intArrayOf(0, 4), intArrayOf(3))
        val board = board(neighbors, intArrayOf(1), 0, 2)
        val autopilot = Autopilot(board, neighbors)
        val run = autopilot.run(2)
        assertTrue(board.isFlagged(1))
        assertTrue(board.isRevealed(3))
        assertEquals(1, run.flags)
        assertEquals(1, run.reveals)
        assertEquals(MoveResult.WON, run.result)
        assertArrayEquals(intArrayOf(1, 3, 4), run.cells.sortedArray())
        // The flag comes in the first wave, the reveal it allows (and the zero it spreads to) in the second.
        assertEquals(0, run.waves[run.cells.indexOf(1)])
        assertEquals(1, run.waves[run.cells.indexOf(3)])
        assertEquals(1, run.waves[run.cells.indexOf(4)])
        assertEquals(2, run.waveCount)
    }

    @Test
    fun aFlagThePlayerTakesOffStaysOff() {
        // 0: number 1 over 1 and 2 (both covered); 3: number 1 over 1 alone. Mine at 1; 2 stays covered.
        val neighbors = arrayOf(intArrayOf(1, 2), intArrayOf(0), intArrayOf(0, 4), intArrayOf(1), intArrayOf(2))
        val board = board(neighbors, intArrayOf(1), 3)
        val autopilot = Autopilot(board, neighbors)
        autopilot.run(3)
        assertTrue(board.isFlagged(1))
        board.toggleFlag(1)
        assertSame(AutopilotRun.NOTHING, autopilot.run(1))
        assertFalse(board.isFlagged(1))
        assertTrue(autopilot.isKnownMine(1))
    }

    @Test
    fun aRestoredAutopilotKeepsOffAFlagThePlayerTookOff() {
        val neighbors = arrayOf(intArrayOf(1, 2), intArrayOf(0), intArrayOf(0, 4), intArrayOf(1), intArrayOf(2))
        val played = board(neighbors, intArrayOf(1), 3)
        val run = Autopilot(played, neighbors).run(3)
        assertEquals(listOf(SnapshotMove(SnapshotAction.AUTOPILOT_FLAG, 1)), run.moves)
        // The stored game: the autopilot's flag, then the player takes it off.
        val moves = run.moves + SnapshotMove(SnapshotAction.FLAG, 1)

        fun rebuilt(): MinesweeperBoard {
            val board = board(neighbors, intArrayOf(1), 3)
            for (move in moves) assertTrue("replay $move", board.toggleFlag(move.cell))
            assertFalse(board.isFlagged(1))
            return board
        }

        val restoredBoard = rebuilt()
        val restored = Autopilot(restoredBoard, neighbors)
        restored.restoreFlags(moves)
        assertSame(AutopilotRun.NOTHING, restored.run(1))
        assertFalse(restoredBoard.isFlagged(1))

        // Without the stored flags a new autopilot would flag the cell again.
        val freshBoard = rebuilt()
        Autopilot(freshBoard, neighbors).run(1)
        assertTrue(freshBoard.isFlagged(1))
    }

    @Test
    fun aMineThatWentOffCountsAsKnown() {
        // 0: number 1 over 1 and 2; mine at 1. The player hits it with a spare life, then 2 is safe.
        val neighbors = arrayOf(intArrayOf(1, 2), intArrayOf(0), intArrayOf(0, 3), intArrayOf(2), intArrayOf(3))
        val board = board(neighbors, intArrayOf(1), 0, lives = 2)
        val autopilot = Autopilot(board, neighbors)
        assertSame(AutopilotRun.NOTHING, autopilot.run(0))
        assertEquals(MoveResult.MINE_HIT, board.reveal(1))
        val run = autopilot.run(1)
        assertTrue(board.isRevealed(2))
        assertEquals(0, run.flags)
        assertFalse(board.isFlagged(1))
    }

    @Test
    fun aClosedLockHidesItsNumberFromTheAutopilot() {
        // 0 has a lock that needs 3 revealed cells; its number 1 over 1 alone would flag 1. Cell 5 is a
        // safe cell nothing reaches, so the game goes on.
        val neighbors = arrayOf(intArrayOf(1), intArrayOf(0), intArrayOf(3), intArrayOf(2), intArrayOf(3), IntArray(0))
        val board = MinesweeperBoard(neighbors, 0, lockThresholds = intArrayOf(3, 0, 0, 0, 0, 0))
        board.placeMinesAt(intArrayOf(1))
        board.reveal(0)
        assertFalse(board.isLockOpen(0))
        val autopilot = Autopilot(board, neighbors)
        assertSame(AutopilotRun.NOTHING, autopilot.run(0))
        assertFalse(board.isFlagged(1))
        // 4 is a zero: it spreads to 3 and 2, which opens the lock.
        board.reveal(4)
        assertTrue(board.isLockOpen(0))
        autopilot.run(0)
        assertTrue(board.isFlagged(1))
    }

    @Test
    fun aFinishedGameIsLeftAlone() {
        val neighbors = arrayOf(intArrayOf(1), intArrayOf(0))
        val board = board(neighbors, intArrayOf(1))
        board.reveal(0)
        assertEquals(GameStatus.WON, board.status)
        val autopilot = Autopilot(board, neighbors)
        assertSame(AutopilotRun.NOTHING, autopilot.run(0))
        assertSame(AutopilotRun.NOTHING, autopilot.runEverywhere())
        autopilot.settle()
        if (board.isFlagged(1)) fail("flag after the end")
    }
}
