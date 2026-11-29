package com.example.spheresweeper.logic

/**
 * The horde of the zombie pursuit: an overlay on a [MinesweeperBoard] that eats the revealed cells, one
 * after another, starting from the start cell.
 *
 * The horde only reads the board. It never changes mines, numbers, flags or revealed cells, so the board
 * stays exactly as solvable as it was; an eaten cell keeps its number and can still be played on.
 *
 * Movement: [startDelayMillis] after the clock starts, the horde earns [unitsPerSecond] units per second
 * of [advance]. It spends them on the next cell in breadth-first order over [links] (the neighbour graph
 * without the pairs a wall separates, with the portal pairs added), so walls stop it and portals carry it
 * over. It eats only revealed cells: a covered cell next to the horde waits until the player reveals it,
 * and then joins the end of the queue. A cell costs [ZERO_COST] when it shows 0, [NUMBER_COST] for a
 * number or a closed lock, and [BARRICADE_COST] for a number whose count of gone-off mines and proven
 * flags in its scope equals the number (the player has marked all its mines). A flag is proven when the
 * board as the player sees it proves a mine under it ([PublicDeduction]: the shown numbers, the mines
 * that went off and the mine count). Wrong flags and right flags that were a guess do not count, so they
 * cannot slow the horde, and the cost never depends on where the mines are: it tells the player nothing
 * the shown numbers do not. The cost is read when the horde reaches the cell.
 *
 * When the horde has no revealed cell left to eat but an uneaten frontier cell remains, it crosses the
 * covered cells next to it, one at a time in the order it found them, for [CROSS_COST] each. A crossed
 * cell is neither eaten nor revealed; the horde goes on from it as from an eaten cell, and the cell joins
 * the queue once the player reveals it. So a frontier the player keeps behind covered cells is reached
 * too, only more slowly; walls still stop the horde.
 *
 * While the horde has nothing to eat or cross, the units it earns do not pile up beyond [STALL_CAP] (or
 * beyond what it already had), so a long wait does not end in a sudden rush. [boost] adds units at once
 * (a hint costs [HINT_UNITS]).
 *
 * A frontier cell is a revealed cell with a cell in its scope ([MinesweeperBoard.neighbors]) that is not
 * revealed, not flagged and not a gone-off mine: a place where the player can still make progress. The
 * horde overruns the player ([isOverrun]) when it eats the last uneaten frontier cell. With no uneaten
 * frontier cell at all (every covered cell flagged, say) it cannot overrun the player. The horde stops
 * for good once it has overrun the player or the board is no longer PLAYING.
 *
 * Everything here is deterministic: the same board, moves and calls give the same horde.
 */
class ZombieTrail(
    private val board: MinesweeperBoard,
    private val links: Array<IntArray>,
    /** Cell the horde starts from: the start cell of the board. */
    val start: Int,
    /** Units the horde earns per second once it runs. */
    val unitsPerSecond: Double,
    /** Clock time before the horde starts to move. */
    val startDelayMillis: Long = START_DELAY_MILLIS,
) {
    private val cellCount = board.cellCount

    init {
        require(links.size == cellCount) { "links has ${links.size} cells, expected $cellCount" }
        require(start in 0 until cellCount && board.isPresent(start)) { "start $start out of range or not present" }
        require(unitsPerSecond > 0.0 && unitsPerSecond.isFinite()) { "units per second $unitsPerSecond" }
        require(startDelayMillis >= 0L) { "negative start delay $startDelayMillis" }
    }

    /** State of the horde. */
    private val walk = Walk(cellCount)

    /** Copy of [walk] that [unitsToOverrun] plays forward; overwritten on every call, so it allocates nothing. */
    private val forecast = Walk(cellCount)

    /** Clock time passed to [advance] so far, in milliseconds. */
    var clockMillis: Long = 0L
        private set

    /** Units earned and not spent yet. */
    var units: Double = 0.0
        private set

    /** True once the horde has eaten the last uneaten frontier cell; the game is then lost. */
    var isOverrun: Boolean = false
        private set

    init {
        if (board.isRevealed(start)) walk.enqueue(start) else markWaiting(walk, start)
    }

    /** True once the start delay has passed. */
    val isRunning: Boolean get() = clockMillis >= startDelayMillis

    /** Milliseconds left before the horde starts, 0 once it runs. */
    val delayLeftMillis: Long get() = (startDelayMillis - clockMillis).coerceAtLeast(0L)

    /** Cells eaten so far. */
    val eatenCount: Int get() = walk.eatenCount

    /** The cell eaten last, the head of the horde; -1 before the first one. */
    val headCell: Int get() = if (walk.eatenCount == 0) -1 else walk.order[walk.eatenCount - 1]

    fun isEaten(cell: Int): Boolean = walk.eaten[cell]

    /** Eaten cells in the order the horde ate them. */
    fun eatenOrder(): IntArray = walk.order.copyOf(walk.eatenCount)

    /** Covered cells the horde has crossed and that are still covered, in the order it crossed them. */
    fun crossedCells(): IntArray {
        val out = IntArray(walk.crossedCount)
        var n = 0
        for (k in 0 until walk.crossedCount) {
            val cell = walk.crossed[k]
            if (!board.isRevealed(cell)) out[n++] = cell
        }
        return out.copyOf(n)
    }

    /** True for a revealed cell whose scope still has a cell the player can act on; see [ZombieTrail]. */
    fun isFrontier(cell: Int): Boolean {
        if (!board.isRevealed(cell)) return false
        for (nb in board.neighbors[cell]) {
            if (!board.isRevealed(nb) && !board.isFlagged(nb) && !board.isDetonated(nb)) return true
        }
        return false
    }

    /** Frontier cells the horde has not eaten yet. */
    fun uneatenFrontierCount(): Int {
        var count = 0
        for (cell in 0 until cellCount) {
            if (!walk.eaten[cell] && isFrontier(cell)) count++
        }
        return count
    }

    /** Units the horde spends on eating [cell] now; see [ZombieTrail]. */
    fun cost(cell: Int): Double {
        if (!board.showsNumber(cell)) return NUMBER_COST
        val number = board.adjacentMines(cell)
        if (number == 0) return ZERO_COST
        return if (markedMineNeighbors(cell) == number) BARRICADE_COST else NUMBER_COST
    }

    /**
     * Cells in the scope of [cell] that hold a mine that went off or a flag the board as the player sees
     * it proves ([provenState]); wrong and unproven flags are left out.
     */
    private fun markedMineNeighbors(cell: Int): Int {
        var count = 0
        var flags = false
        for (nb in board.neighbors[cell]) {
            if (board.isDetonated(nb)) count++ else if (board.isFlagged(nb)) flags = true
        }
        if (!flags) return count
        val state = provenState()
        for (nb in board.neighbors[cell]) {
            if (!board.isDetonated(nb) && board.isFlagged(nb) && state[nb] == PublicDeduction.MINE) count++
        }
        return count
    }

    private val deduction by lazy { PublicDeduction(board) }

    /** Nothing known beyond the board: [PublicDeduction.solve] takes the mines that went off by itself. */
    private val noKnownMines by lazy { BooleanArray(cellCount) }

    /** Last [PublicDeduction.solve] result and the board counts it was made for. */
    private var proven: ByteArray? = null
    private var provenRevealed = -1
    private var provenDetonated = -1
    private var provenMineCount = -1

    /**
     * What the shown numbers, the mines that went off and the mine count prove about every cell. Flags do
     * not enter it. Revealed cells and gone-off mines only ever grow, so their counts tell whether the
     * board changed since the last solve; the result is reused until they do.
     */
    private fun provenState(): ByteArray {
        val cached = proven
        if (cached != null && provenRevealed == board.revealedCount && provenDetonated == board.detonatedCount &&
            provenMineCount == board.mineCount
        ) {
            return cached
        }
        val state = deduction.solve(noKnownMines)
        proven = state
        provenRevealed = board.revealedCount
        provenDetonated = board.detonatedCount
        provenMineCount = board.mineCount
        return state
    }

    /** Adds [extra] units at once, e.g. [HINT_UNITS] for a hint. Ignored once the horde has stopped. */
    fun boost(extra: Double) {
        require(extra >= 0.0 && extra.isFinite()) { "boost $extra" }
        if (isStopped) return
        units += extra
    }

    /**
     * Moves the clock on by [dtMillis] (negative counts as 0) and lets the horde eat and cross what the
     * units earned after the start delay pay for. Returns the number of cells eaten in this call. Does
     * nothing once the horde has overrun the player or the board is not PLAYING.
     */
    fun advance(dtMillis: Long): Int {
        if (isStopped) return 0
        val dt = dtMillis.coerceAtLeast(0L)
        val before = clockMillis
        clockMillis = if (Long.MAX_VALUE - before < dt) Long.MAX_VALUE else before + dt
        val activeMillis = clockMillis - maxOf(before, startDelayMillis)
        if (activeMillis <= 0L) return 0
        val unitsBefore = units
        units += activeMillis / 1000.0 * unitsPerSecond
        admitRevealed(walk)
        var frontier = uneatenFrontierCount()
        var eatenNow = 0
        while (true) {
            val eating = walk.hasNext()
            if (!eating && (frontier <= 0 || !walk.canCross())) break
            val price = if (eating) cost(walk.peek()) else CROSS_COST
            if (units < price) break
            units -= price
            if (!eating) {
                cross(walk)
                continue
            }
            val next = walk.peek()
            val wasFrontier = isFrontier(next)
            eat(walk, next)
            eatenNow++
            if (wasFrontier) {
                frontier--
                if (frontier == 0) {
                    isOverrun = true
                    break
                }
            }
        }
        if (!walk.hasNext() && units > STALL_CAP) units = minOf(units, maxOf(STALL_CAP, unitsBefore))
        return eatenNow
    }

    /**
     * Units the horde still has to earn before it overruns the player if the board stays as it is now:
     * the costs of the cells it would eat and cross, in its order, up to the last uneaten frontier cell,
     * less the units it already has; 0 when it would overrun with what it has. Infinite when no frontier
     * cell is left uneaten or the horde cannot reach the last one (it would stall first). The start delay
     * is not counted; see [secondsToOverrun].
     */
    fun unitsToOverrun(): Double {
        if (isOverrun) return 0.0
        var frontier = uneatenFrontierCount()
        if (frontier <= 0) return Double.POSITIVE_INFINITY
        val sim = forecast
        sim.copyFrom(walk)
        // Covered cells the player has revealed since the last advance join the queue as in advance.
        admitRevealed(sim)
        var total = 0.0
        while (true) {
            if (!sim.hasNext()) {
                if (!sim.canCross()) return Double.POSITIVE_INFINITY
                total += CROSS_COST
                cross(sim)
                continue
            }
            val next = sim.peek()
            total += cost(next)
            val wasFrontier = isFrontier(next)
            eat(sim, next)
            if (wasFrontier) {
                frontier--
                if (frontier == 0) return maxOf(0.0, total - units)
            }
        }
    }

    /** Seconds the player has left if the board stays as it is: the start delay plus [unitsToOverrun] at full speed. */
    fun secondsToOverrun(): Double = delayLeftMillis / 1000.0 + unitsToOverrun() / unitsPerSecond

    private val isStopped: Boolean get() = isOverrun || board.status != GameStatus.PLAYING

    /**
     * Moves the waiting and the crossed cells of [w] the player has revealed into its queue, waiting
     * cells first, each group in the order the horde found them.
     */
    private fun admitRevealed(w: Walk) {
        var kept = w.waitHead
        for (k in w.waitHead until w.waitTail) {
            val cell = w.waiting[k]
            if (board.isRevealed(cell)) {
                if (!w.queued[cell]) w.enqueue(cell)
            } else {
                w.waiting[kept++] = cell
            }
        }
        w.waitTail = kept
        kept = 0
        for (k in 0 until w.crossedCount) {
            val cell = w.crossed[k]
            if (board.isRevealed(cell)) {
                if (!w.queued[cell]) w.enqueue(cell)
            } else {
                w.crossed[kept++] = cell
            }
        }
        w.crossedCount = kept
    }

    /** Eats the head of the queue of [w], [cell], and lines up the cells linked to it. */
    private fun eat(w: Walk, cell: Int) {
        w.eat(cell)
        spreadFrom(w, cell)
    }

    /** Crosses the first waiting cell of [w] without eating it and lines up the cells linked to it. */
    private fun cross(w: Walk) {
        spreadFrom(w, w.takeCrossing())
    }

    private fun spreadFrom(w: Walk, cell: Int) {
        for (nb in links[cell]) {
            if (w.queued[nb]) continue
            if (board.isRevealed(nb)) w.enqueue(nb) else markWaiting(w, nb)
        }
    }

    private fun markWaiting(w: Walk, cell: Int) {
        if (w.seen[cell] || !board.isPresent(cell)) return
        w.addWaiting(cell)
    }

    /**
     * Breadth-first state of the horde: the eaten cells in order, the queue of revealed cells to eat
     * next, the covered cells next to the horde it has not crossed ([waiting]) and those it has
     * crossed. A cell enters the queue at most once and the waiting list at most once ([seen]), and the
     * crossed cells come from the waiting list, so no array overflows.
     */
    private class Walk(cellCount: Int) {
        val eaten = BooleanArray(cellCount)
        val queued = BooleanArray(cellCount)
        val order = IntArray(cellCount)
        var eatenCount = 0
        val queue = IntArray(cellCount)
        var head = 0
        var tail = 0

        /** True once a covered cell has entered [waiting]. */
        val seen = BooleanArray(cellCount)

        /** Covered cells next to the horde, not crossed yet, in the order found: indices waitHead until waitTail. */
        val waiting = IntArray(cellCount)
        var waitHead = 0
        var waitTail = 0

        /** Crossed cells not admitted to the queue yet: indices 0 until crossedCount. */
        val crossed = IntArray(cellCount)
        var crossedCount = 0

        fun hasNext(): Boolean = head < tail

        fun peek(): Int = queue[head]

        fun enqueue(cell: Int) {
            queued[cell] = true
            queue[tail++] = cell
        }

        /** Eats [cell], which must be at the head of the queue. */
        fun eat(cell: Int) {
            head++
            eaten[cell] = true
            order[eatenCount++] = cell
        }

        fun addWaiting(cell: Int) {
            seen[cell] = true
            waiting[waitTail++] = cell
        }

        fun canCross(): Boolean = waitHead < waitTail

        /** Moves the first waiting cell to the crossed cells and returns it. */
        fun takeCrossing(): Int {
            val cell = waiting[waitHead++]
            crossed[crossedCount++] = cell
            return cell
        }

        /** Makes this walk an exact copy of [other], which has the same cell count. */
        fun copyFrom(other: Walk) {
            System.arraycopy(other.eaten, 0, eaten, 0, eaten.size)
            System.arraycopy(other.queued, 0, queued, 0, queued.size)
            System.arraycopy(other.seen, 0, seen, 0, seen.size)
            System.arraycopy(other.order, 0, order, 0, other.eatenCount)
            System.arraycopy(other.queue, 0, queue, 0, other.tail)
            System.arraycopy(other.waiting, 0, waiting, 0, other.waitTail)
            System.arraycopy(other.crossed, 0, crossed, 0, other.crossedCount)
            eatenCount = other.eatenCount
            head = other.head
            tail = other.tail
            waitHead = other.waitHead
            waitTail = other.waitTail
            crossedCount = other.crossedCount
        }
    }

    companion object {
        /** Clock time after the first move before the horde starts. */
        const val START_DELAY_MILLIS = 15_000L

        /** Units for a revealed 0. */
        const val ZERO_COST = 0.5

        /** Units for a revealed number, and for a cell whose lock is still closed. */
        const val NUMBER_COST = 1.0

        /** Units for a number whose mines have all gone off or carry a proven flag. */
        const val BARRICADE_COST = 3.0

        /** Units for crossing a covered cell while no revealed cell is left to eat. */
        const val CROSS_COST = 2.0

        /** Units a hint gives the horde. */
        const val HINT_UNITS = 8.0

        /** Most units the horde keeps from time while it has nothing to eat or cross. */
        const val STALL_CAP = BARRICADE_COST
    }
}
