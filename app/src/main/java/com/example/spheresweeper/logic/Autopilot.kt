package com.example.spheresweeper.logic

/**
 * What one [Autopilot.run] did to the board.
 *
 * [cells] lists every cell the run revealed (zeros that spread included) or flagged, and [waves] gives
 * for each entry the wave it belongs to: wave 0 holds the moves that followed from the board as the run
 * found it, wave 1 the moves that wave 0 made possible, and so on. [waveCount] is the number of waves,
 * 0 when nothing changed. [reveals] counts the cells the autopilot opened itself, without the cells
 * their zeros spread to, and [flags] the flags it placed. [result] is [MoveResult.WON] when the run
 * finished the board, [MoveResult.REVEALED] when it changed something and [MoveResult.NOTHING] otherwise.
 * [moves] lists the reveals and flags the run made, each of which changed the board, in the order it
 * made them; played again in that order on the board as the run found it, they give the same board.
 * Its flags carry [SnapshotAction.AUTOPILOT_FLAG], so a stored game tells them from the player's.
 */
class AutopilotRun(
    val cells: IntArray,
    val waves: IntArray,
    val waveCount: Int,
    val reveals: Int,
    val flags: Int,
    val result: MoveResult,
    val moves: List<SnapshotMove> = emptyList(),
) {
    companion object {
        val NOTHING = AutopilotRun(IntArray(0), IntArray(0), 0, 0, 0, MoveResult.NOTHING)
    }
}

/**
 * Makes the obvious moves of a game, the ones a single number decides, for the "Esencja" mode, but only
 * near the player's last move. The player is left with the moves that need two or more numbers or the
 * mine counter, and with the obvious moves farther away.
 *
 * The autopilot keeps its own set of cells known to hold a mine. A cell joins it when
 * - the number of a revealed cell proves it: the covered cells of the number's scope that are not known
 *   mines are exactly as many as the mines the number still misses, so all of them are mines;
 * - it is a mine that went off ([MinesweeperBoard.isDetonated]);
 * - the player flagged it and the shown numbers and the mine counter prove it ([PublicDeduction]).
 *
 * With that set, [run] repeats two moves on every revealed number whose lock is open until neither
 * applies: it flags the cells a number proves to be mines, and it reveals the covered cells of a number
 * whose mines are all known. It never removes a flag and never reveals a flagged cell. Each cell gets at
 * most one flag from the autopilot: a flag the player takes off again stays off, while the cell stays a
 * known mine.
 *
 * [run] acts only on cells within [radius] steps of the cell it is given: the player's last move, or
 * the start cell before the first move. A step goes over [links]. On a real board these are
 * [BoardLayout.links], the neighbourhood the player sees on the ball: a wall blocks a step, a portal
 * pair is one step, and the ocean is no way at all. For an ordinary cell they are also the cells its
 * number counts. The numbers that decide a move may lie anywhere, and a revealed zero may spread past
 * the range as on any reveal. But the autopilot flags and reveals only cells in range, and only those
 * join the known set through a number. Moves of a run can make further moves possible; these follow in
 * the same run while they stay in the same range. [runEverywhere] plays the whole board instead.
 *
 * Every member of the known set is a mine, since each one follows from true numbers, so the autopilot
 * never reveals a mine. A player flag counts only when the board as the player sees it proves it; a
 * wrong flag, or a right one that was a guess, never lets the autopilot reveal anything. The decision
 * does not depend on where the mines are, so the autopilot's moves tell the player nothing the shown
 * numbers do not.
 *
 * One autopilot belongs to one board, from the start of the game to its end. A game rebuilt from a
 * stored one gets a new autopilot, which learns the cells it has flagged once from the stored moves
 * ([restoreFlags]).
 */
class Autopilot(
    private val board: MinesweeperBoard,
    private val links: Array<IntArray>,
    private val radius: Int = ESSENCE_RADIUS,
) {

    private val cellCount = board.cellCount
    private val neighbors = board.neighbors

    init {
        require(links.size == cellCount) { "links for ${links.size} cells, the board has $cellCount" }
        require(radius >= 0) { "radius $radius" }
    }

    /** Cells known to hold a mine; see the class description. */
    private val knownMine = BooleanArray(cellCount)

    /** Cells the autopilot has flagged once; it does not flag them again. */
    private val autoFlagged = BooleanArray(cellCount)

    /** Revealed or flagged when last looked at, to list the cells each wave changed. */
    private val seen = BooleanArray(cellCount)

    private val deduction by lazy { PublicDeduction(board) }

    /** Cells proven safe by one number in the current wave, each once ([queued]). */
    private val toReveal = IntArray(cellCount)
    private val queued = BooleanArray(cellCount)
    private var revealTop = 0

    /** Range of the current run: the cells whose rangeMark equals rangeStamp, unless not [limited]. */
    private val rangeMark = IntArray(cellCount)
    private var rangeStamp = 0
    private var limited = false
    private val rangeQueue = IntArray(cellCount)
    private val rangeDistance = IntArray(cellCount)

    /** Numbers [settle] still has to look at, each once ([isPending]). */
    private val pending = IntArray(cellCount)
    private val isPending = BooleanArray(cellCount)
    private var pendingTop = 0

    /** Revealed cells [settle] has already queued; [found] is the work stack of [discover]. */
    private val settled = BooleanArray(cellCount)
    private val found = IntArray(cellCount)

    /** Cells whose lists contain c are watchers[watchStart[c] until watchStart[c + 1]]; for [settle]. */
    private val watchStart = IntArray(cellCount + 1)
    private val watchers: IntArray

    init {
        for (list in neighbors) {
            for (cell in list) watchStart[cell + 1]++
        }
        for (cell in 0 until cellCount) watchStart[cell + 1] += watchStart[cell]
        watchers = IntArray(watchStart[cellCount])
        val fill = watchStart.copyOf(cellCount)
        for (owner in 0 until cellCount) {
            for (cell in neighbors[owner]) watchers[fill[cell]++] = owner
        }
    }

    /** True when the autopilot knows that [cell] holds a mine. */
    fun isKnownMine(cell: Int): Boolean = knownMine[cell]

    /**
     * Marks the cells of the [SnapshotAction.AUTOPILOT_FLAG] moves in [moves] as flagged once by the
     * autopilot, for a game rebuilt from a stored one, so it never flags again a cell whose flag the
     * player took off. Other moves and cells out of range are ignored. Known mines are not restored;
     * they follow again from the numbers.
     */
    fun restoreFlags(moves: List<SnapshotMove>) {
        for (move in moves) {
            if (move.action == SnapshotAction.AUTOPILOT_FLAG && move.cell in 0 until cellCount) {
                autoFlagged[move.cell] = true
            }
        }
    }

    /**
     * Makes every obvious move within [radius] steps of [anchor] until none is left there, and reports
     * them. [anchor] is the cell of the player's last move, or the start cell before the first one.
     * Does nothing unless the game is [GameStatus.PLAYING].
     */
    fun run(anchor: Int): AutopilotRun {
        require(anchor in 0 until cellCount) { "anchor $anchor" }
        if (board.status != GameStatus.PLAYING) return AutopilotRun.NOTHING
        markRange(anchor)
        limited = true
        return play()
    }

    /** Makes every obvious move on the whole board until none is left, and reports them. */
    fun runEverywhere(): AutopilotRun {
        if (board.status != GameStatus.PLAYING) return AutopilotRun.NOTHING
        limited = false
        return play()
    }

    /**
     * Makes every obvious move on the whole board until none is left, like [runEverywhere], but without
     * a report and without going over the whole board once per wave: only the numbers next to a cell that
     * changed are looked at again, and one pass over the whole board confirms that no move is left.
     * Once a move of one number applies it stays true, whatever else is revealed or known first, so the
     * order of the moves does not change where they end: a game still in play is left as [runEverywhere]
     * leaves it, with the same reveals, flags and known mines. A won game has the same reveals too; only
     * the flags on its last mines can differ, since both stop at the winning reveal. For counting moves
     * over a whole game ([EssenceGame.playerMoves]), where the waves are not needed.
     */
    internal fun settle() {
        if (board.status != GameStatus.PLAYING) return
        limited = false
        for (cell in 0 until cellCount) {
            settled[cell] = board.isRevealed(cell)
            if (board.isDetonated(cell)) knownMine[cell] = true
        }
        while (board.status == GameStatus.PLAYING) {
            // The pass also finds the numbers whose lock has opened and the cells a lock's zero spread to.
            for (cell in 0 until cellCount) {
                if (knownMine[cell]) flagOnce(cell)
                if (hasMove(cell)) push(cell)
            }
            if (pendingTop == 0) {
                if (acceptPlayerFlags()) continue
                return
            }
            drain()
        }
    }

    /** True when the number of [cell] decides a mine the autopilot does not know yet or a cell it may reveal. */
    private fun hasMove(cell: Int): Boolean {
        if (!board.isRevealed(cell) || !board.showsNumber(cell)) return false
        var known = 0
        var unknown = 0
        var revealable = 0
        for (nb in neighbors[cell]) {
            if (board.isRevealed(nb)) continue
            if (knownMine[nb]) {
                known++
            } else {
                unknown++
                if (!board.isFlagged(nb)) revealable++
            }
        }
        if (unknown == 0) return false
        val left = board.adjacentMines(cell) - known
        return left == unknown || (left == 0 && revealable > 0)
    }

    /** Applies the rule of one number to the cells on the [pending] stack and to those their moves affect. */
    private fun drain() {
        while (pendingTop > 0) {
            val cell = pending[--pendingTop]
            isPending[cell] = false
            if (!board.isRevealed(cell) || !board.showsNumber(cell)) continue
            var known = 0
            var unknown = 0
            for (nb in neighbors[cell]) {
                if (board.isRevealed(nb)) continue
                if (knownMine[nb]) known++ else unknown++
            }
            if (unknown == 0) continue
            val left = board.adjacentMines(cell) - known
            if (left == unknown) {
                for (nb in neighbors[cell]) {
                    if (board.isRevealed(nb) || knownMine[nb]) continue
                    knownMine[nb] = true
                    flagOnce(nb)
                    pushWatchers(nb)
                }
            } else if (left == 0) {
                for (nb in neighbors[cell]) {
                    if (board.isRevealed(nb) || knownMine[nb] || board.isFlagged(nb)) continue
                    if (board.reveal(nb) == MoveResult.NOTHING) continue
                    if (board.status != GameStatus.PLAYING) {
                        pendingTop = 0
                        return
                    }
                    discover(nb)
                }
            }
        }
    }

    /** Flags [cell], a known mine, unless the autopilot has flagged it once, as the sweep of [play] does. */
    private fun flagOnce(cell: Int) {
        if (autoFlagged[cell] || board.isRevealed(cell)) return
        autoFlagged[cell] = true
        if (!board.isFlagged(cell)) board.toggleFlag(cell)
    }

    /**
     * Queues the cells a reveal of [start] has just opened, found through the zeros around it, and the
     * numbers that count them. Cells a lock's zero opened farther away are left to the next full pass.
     */
    private fun discover(start: Int) {
        if (settled[start]) return
        settled[start] = true
        var top = 0
        found[top++] = start
        while (top > 0) {
            val cell = found[--top]
            push(cell)
            pushWatchers(cell)
            if (board.adjacentMines(cell) != 0) continue
            for (nb in neighbors[cell]) {
                if (settled[nb] || !board.isRevealed(nb)) continue
                settled[nb] = true
                found[top++] = nb
            }
        }
    }

    private fun push(cell: Int) {
        if (isPending[cell]) return
        isPending[cell] = true
        pending[pendingTop++] = cell
    }

    /** Queues the revealed cells whose number counts [cell]. */
    private fun pushWatchers(cell: Int) {
        for (k in watchStart[cell] until watchStart[cell + 1]) {
            val owner = watchers[k]
            if (board.isRevealed(owner)) push(owner)
        }
    }

    /** True when the current run may flag or reveal [cell]. */
    private fun inRange(cell: Int): Boolean = !limited || rangeMark[cell] == rangeStamp

    /** Marks the cells within [radius] steps of [anchor] over [links], by a breadth-first search. */
    private fun markRange(anchor: Int) {
        if (rangeStamp == Int.MAX_VALUE) {
            rangeMark.fill(0)
            rangeStamp = 0
        }
        val stamp = ++rangeStamp
        var head = 0
        var tail = 0
        rangeMark[anchor] = stamp
        rangeDistance[anchor] = 0
        rangeQueue[tail++] = anchor
        while (head < tail) {
            val cell = rangeQueue[head++]
            val next = rangeDistance[cell] + 1
            if (next > radius) continue
            for (nb in links[cell]) {
                if (rangeMark[nb] == stamp) continue
                rangeMark[nb] = stamp
                rangeDistance[nb] = next
                rangeQueue[tail++] = nb
            }
        }
    }

    private fun play(): AutopilotRun {
        for (cell in 0 until cellCount) {
            seen[cell] = board.isRevealed(cell) || board.isFlagged(cell)
            if (board.isDetonated(cell)) knownMine[cell] = true
        }
        val cells = ArrayList<Int>()
        val waves = ArrayList<Int>()
        var wave = 0
        var reveals = 0
        var flags = 0
        val moves = ArrayList<SnapshotMove>()
        var won = false
        while (board.status == GameStatus.PLAYING) {
            val newMines = collect()
            if (newMines == 0 && revealTop == 0) {
                if (acceptPlayerFlags()) continue
                break
            }
            for (cell in 0 until cellCount) {
                if (!knownMine[cell] || autoFlagged[cell] || board.isRevealed(cell)) continue
                autoFlagged[cell] = true
                if (!board.isFlagged(cell) && board.toggleFlag(cell)) {
                    flags++
                    moves.add(SnapshotMove(SnapshotAction.AUTOPILOT_FLAG, cell))
                }
            }
            for (i in 0 until revealTop) {
                val cell = toReveal[i]
                queued[cell] = false
                if (won || board.isRevealed(cell) || board.isFlagged(cell)) continue
                val result = board.reveal(cell)
                if (result == MoveResult.NOTHING) continue
                reveals++
                moves.add(SnapshotMove(SnapshotAction.REVEAL, cell))
                if (result == MoveResult.WON) won = true
            }
            revealTop = 0
            var changed = false
            for (cell in 0 until cellCount) {
                val now = board.isRevealed(cell) || board.isFlagged(cell)
                if (now && !seen[cell]) {
                    cells.add(cell)
                    waves.add(wave)
                    changed = true
                }
                seen[cell] = now
            }
            if (changed) wave++
            if (won) break
        }
        if (cells.isEmpty()) return AutopilotRun.NOTHING
        return AutopilotRun(
            cells.toIntArray(), waves.toIntArray(), wave, reveals, flags,
            if (won) MoveResult.WON else MoveResult.REVEALED, moves,
        )
    }

    /**
     * One pass of the single-number rule over every revealed open number: new mines in range go straight
     * into [knownMine], safe cells in range into [toReveal]. Returns the number of new known mines.
     */
    private fun collect(): Int {
        var newMines = 0
        revealTop = 0
        for (cell in 0 until cellCount) {
            if (!board.isRevealed(cell) || !board.showsNumber(cell)) continue
            var known = 0
            var unknown = 0
            for (nb in neighbors[cell]) {
                if (board.isRevealed(nb)) continue
                if (knownMine[nb]) known++ else unknown++
            }
            if (unknown == 0) continue
            val left = board.adjacentMines(cell) - known
            if (left == unknown) {
                for (nb in neighbors[cell]) {
                    if (board.isRevealed(nb) || knownMine[nb] || !inRange(nb)) continue
                    knownMine[nb] = true
                    newMines++
                }
            } else if (left == 0) {
                for (nb in neighbors[cell]) {
                    if (board.isRevealed(nb) || knownMine[nb] || board.isFlagged(nb) || queued[nb] || !inRange(nb)) continue
                    queued[nb] = true
                    toReveal[revealTop++] = nb
                }
            }
        }
        return newMines
    }

    /**
     * Adds to [knownMine] the player's flags that the board as the player sees it proves, in range or
     * not: the player placed them, so the autopilot adds no move of its own. Returns true when at least
     * one flag joined.
     */
    private fun acceptPlayerFlags(): Boolean {
        var pending = false
        for (cell in 0 until cellCount) {
            if (board.isFlagged(cell) && !knownMine[cell]) {
                pending = true
                break
            }
        }
        if (!pending) return false
        val state = deduction.solve(knownMine)
        var accepted = false
        for (cell in 0 until cellCount) {
            if (board.isFlagged(cell) && !knownMine[cell] && state[cell] == PublicDeduction.MINE) {
                knownMine[cell] = true
                accepted = true
            }
        }
        return accepted
    }

    companion object {
        /** Steps from the player's last move within which the autopilot of the "Esencja" mode acts. */
        const val ESSENCE_RADIUS = 3
    }
}

/**
 * What the board as the player sees it proves about its covered cells, without revealing any.
 *
 * It reads only what the player sees: the numbers of revealed cells whose lock is open, the mines that
 * went off and the mine count. Flags are not trusted. It applies the rules of [LogicSolver] until
 * nothing more follows: one number alone, two numbers that share covered cells, and the mine counter.
 * A cell proven safe stays covered here, so it brings no new number, but it no longer counts as unknown.
 */
internal class PublicDeduction(private val board: MinesweeperBoard) {

    private val cellCount = board.cellCount
    private val neighbors = board.neighbors

    /** Cells whose lists contain c are watchers[watchStart[c] until watchStart[c + 1]]. */
    private val watchStart = IntArray(cellCount + 1)
    private val watchers: IntArray

    init {
        for (list in neighbors) {
            for (cell in list) watchStart[cell + 1]++
        }
        for (cell in 0 until cellCount) watchStart[cell + 1] += watchStart[cell]
        watchers = IntArray(watchStart[cellCount])
        val fill = watchStart.copyOf(cellCount)
        for (owner in 0 until cellCount) {
            for (cell in neighbors[owner]) watchers[fill[cell]++] = owner
        }
    }

    private val state = ByteArray(cellCount)
    private val markA = IntArray(cellCount)
    private val markB = IntArray(cellCount)
    private val seenPartner = IntArray(cellCount)
    private var stamp = 0

    /**
     * State of every cell: [REVEALED], [MINE], [SAFE] for a covered cell proven safe, [UNKNOWN] or
     * [ABSENT] for ocean. [known] lists cells already known to be mines (true mines only); mines that
     * went off count as known too. The returned array is reused by the next call.
     */
    fun solve(known: BooleanArray): ByteArray {
        for (cell in 0 until cellCount) {
            state[cell] = when {
                !board.isPresent(cell) -> ABSENT
                board.isRevealed(cell) -> REVEALED
                known[cell] || board.isDetonated(cell) -> MINE
                else -> UNKNOWN
            }
        }
        while (true) {
            var changed = false
            for (cell in 0 until cellCount) {
                if (isConstraint(cell) && applySingle(cell)) changed = true
            }
            if (changed) continue
            for (cell in 0 until cellCount) {
                if (isConstraint(cell) && applyPairs(cell)) changed = true
            }
            if (changed) continue
            if (applyCounter()) continue
            return state
        }
    }

    private fun isConstraint(cell: Int): Boolean = state[cell] == REVEALED && board.showsNumber(cell)

    private fun applySingle(cell: Int): Boolean {
        var unknown = 0
        var mines = 0
        for (nb in neighbors[cell]) {
            when (state[nb]) {
                UNKNOWN -> unknown++
                MINE -> mines++
            }
        }
        if (unknown == 0) return false
        val left = board.adjacentMines(cell) - mines
        val mark = when (left) {
            0 -> SAFE
            unknown -> MINE
            else -> return false
        }
        for (nb in neighbors[cell]) {
            if (state[nb] == UNKNOWN) state[nb] = mark
        }
        return true
    }

    /** The rule for two numbers, as in [LogicSolver]: [a] against every number sharing an unknown cell. */
    private fun applyPairs(a: Int): Boolean {
        val s = nextStamp()
        var unknownA = 0
        var minesA = 0
        for (nb in neighbors[a]) {
            when (state[nb]) {
                UNKNOWN -> {
                    markA[nb] = s
                    unknownA++
                }
                MINE -> minesA++
            }
        }
        if (unknownA == 0) return false
        seenPartner[a] = s
        for (cell in neighbors[a]) {
            if (state[cell] != UNKNOWN) continue
            for (k in watchStart[cell] until watchStart[cell + 1]) {
                val b = watchers[k]
                if (seenPartner[b] == s) continue
                seenPartner[b] = s
                if (!isConstraint(b)) continue
                // The state of [a] changes with the first pair that resolves something; the next pass goes on.
                if (checkPair(a, board.adjacentMines(a) - minesA, unknownA, b, s)) return true
            }
        }
        return false
    }

    private fun checkPair(a: Int, leftA: Int, unknownA: Int, b: Int, s: Int): Boolean {
        var shared = 0
        var unknownB = 0
        var minesB = 0
        for (nb in neighbors[b]) {
            when (state[nb]) {
                UNKNOWN -> {
                    unknownB++
                    if (markA[nb] == s) shared++
                }
                MINE -> minesB++
            }
        }
        if (shared == 0) return false
        val onlyA = unknownA - shared
        val onlyB = unknownB - shared
        val leftB = board.adjacentMines(b) - minesB
        val low = maxOf(0, leftA - onlyA, leftB - onlyB)
        val high = minOf(shared, leftA, leftB)
        if (low > high) return false
        val onlyAMark = when {
            onlyA > 0 && leftA - low == 0 -> SAFE
            onlyA > 0 && leftA - high == onlyA -> MINE
            else -> UNKNOWN
        }
        val onlyBMark = when {
            onlyB > 0 && leftB - low == 0 -> SAFE
            onlyB > 0 && leftB - high == onlyB -> MINE
            else -> UNKNOWN
        }
        val sharedMark = when {
            high == 0 -> SAFE
            low == shared -> MINE
            else -> UNKNOWN
        }
        if (onlyAMark == UNKNOWN && onlyBMark == UNKNOWN && sharedMark == UNKNOWN) return false
        val sb = nextStampB()
        for (nb in neighbors[b]) markB[nb] = sb
        // Read every part before writing any, so the parts are taken from the same state.
        val onlyACells = neighbors[a].filter { state[it] == UNKNOWN && markB[it] != sb }
        val sharedCells = neighbors[b].filter { state[it] == UNKNOWN && markA[it] == s }
        val onlyBCells = neighbors[b].filter { state[it] == UNKNOWN && markA[it] != s }
        if (onlyAMark != UNKNOWN) for (c in onlyACells) state[c] = onlyAMark
        if (sharedMark != UNKNOWN) for (c in sharedCells) state[c] = sharedMark
        if (onlyBMark != UNKNOWN) for (c in onlyBCells) state[c] = onlyBMark
        return true
    }

    /** The mine counter: no mines left makes every unknown cell safe, as many as unknown cells makes them mines. */
    private fun applyCounter(): Boolean {
        var unknown = 0
        var mines = 0
        for (cell in 0 until cellCount) {
            when (state[cell]) {
                UNKNOWN -> unknown++
                MINE -> mines++
            }
        }
        if (unknown == 0) return false
        val left = board.mineCount - mines
        val mark = when (left) {
            0 -> SAFE
            unknown -> MINE
            else -> return false
        }
        for (cell in 0 until cellCount) {
            if (state[cell] == UNKNOWN) state[cell] = mark
        }
        return true
    }

    private fun nextStamp(): Int {
        if (stamp == Int.MAX_VALUE) {
            markA.fill(0)
            seenPartner.fill(0)
            stamp = 0
        }
        return ++stamp
    }

    private var stampB = 0

    private fun nextStampB(): Int {
        if (stampB == Int.MAX_VALUE) {
            markB.fill(0)
            stampB = 0
        }
        return ++stampB
    }

    companion object {
        const val UNKNOWN: Byte = 0
        const val REVEALED: Byte = 1
        const val MINE: Byte = 2
        const val SAFE: Byte = 3
        const val ABSENT: Byte = 4
    }
}
