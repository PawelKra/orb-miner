package com.example.spheresweeper.logic

/**
 * A solver like [LogicSolver] with one more, stronger rule: it also makes the moves that need three or
 * more numbers together. It reads only what the player sees, the same information [LogicSolver] reads.
 *
 * The rules are tried in this order, each only when the ones before it resolve nothing:
 *
 * 1. One number, 2. two numbers sharing unknown cells, 3. the mine counter: exactly the rules of
 *    [LogicSolver], applied in the same order from the same work queues. So on a board that
 *    [LogicSolver] clears, this solver makes the same moves, counts the same [reasoningSteps] and needs
 *    no deep step.
 * 4. The deep rule, on a window of the board. A window is grown from one revealed number (the seed):
 *    its unknown cells, then the unknown cells of each number that shares an unknown cell with the seed
 *    (a partner), partner by partner while the window stays within [windowCells] cells. Every usable
 *    number that sees a cell of the window then bounds the mines inside it: a number with r mines left
 *    and u of its unknown cells outside the window puts between max(0, r - u) and min(r, inside) mines
 *    inside, exactly r when it lies wholly inside. Every assignment of mines to the window cells that
 *    keeps all these bounds is explored by a search; a cell that is a mine in every such assignment is a
 *    mine, a cell that is safe in every one is safe. The bounds hold for every real layout, so the
 *    rule is sound: it never resolves a cell the visible numbers do not decide. One use that resolves
 *    something is one [deepSteps]. The mine counter takes no part in a window, so a window's result
 *    depends only on the numbers in and around it, which lets the solver skip windows that did not
 *    change since they last failed.
 *
 * Rule 4 is only tried once rules 1 to 3 are stuck, so every deep step is a move that one number, two
 * numbers and the mine counter cannot make. A window search is cut after [windowNodes] search nodes;
 * a cut window resolves only the cells already proven before the cut. The cut is a fixed count, so the
 * solver's result depends only on its input, never on the speed of the device.
 *
 * Numbers, locks, lock regions, far cells, line cells, portals and the ocean are modelled exactly as in
 * [LogicSolver]: a cell's number counts the mines in its list in [neighbors], a number under a closed
 * lock is not used and a zero there does not spread, and cells outside [present] never count.
 *
 * Two ways to fill the solver:
 * - [load] with the true layout, then [reveal] the start: as [LogicSolver], each revealed cell shows its
 *   number, so the solver clears as much of the board as a player could without guessing. A generator
 *   uses this to check a layout, and a puzzle whose numbers stay hidden passes those cells a lock that
 *   never opens, as [FrozenPuzzle] does with [LogicSolver].
 * - [loadView] with what a player sees in a game in progress: the shown numbers, the revealed cells and
 *   the known mines, without the layout. A cell proven safe then counts as revealed but brings no
 *   number, since the player has not opened it yet. [deduce] wraps this in one call.
 *
 * One instance can be reused: each load starts over.
 */
class DeepSolver(
    val neighbors: Array<IntArray>,
    present: BooleanArray? = null,
    /** Most unknown cells in one window of the deep rule. */
    val windowCells: Int = DEFAULT_WINDOW_CELLS,
    /** Most search nodes one window of the deep rule may visit before it is cut. */
    val windowNodes: Int = DEFAULT_WINDOW_NODES,
) {
    val cellCount: Int = neighbors.size

    init {
        require(windowCells > 0) { "window of $windowCells cells" }
        require(windowNodes > 0) { "window search of $windowNodes nodes" }
        require(present == null || present.size == cellCount) { "present needs $cellCount cells" }
    }

    private val present: BooleanArray = present?.copyOf() ?: BooleanArray(cellCount) { true }

    /** Cells that take part in the game. */
    val presentCount: Int = this.present.count { it }

    /** Cells whose lists contain c are watchers[watchStart[c] until watchStart[c + 1]]. */
    private val watchStart = IntArray(cellCount + 1)
    private val watchers: IntArray

    /** Most cells watching one cell. */
    private val maxWatchers: Int

    init {
        for (list in neighbors) {
            for (cell in list) watchStart[cell + 1]++
        }
        var most = 0
        for (cell in 0 until cellCount) most = maxOf(most, watchStart[cell + 1])
        maxWatchers = most
        for (cell in 0 until cellCount) watchStart[cell + 1] += watchStart[cell]
        watchers = IntArray(watchStart[cellCount])
        val fill = watchStart.copyOf(cellCount)
        for (owner in 0 until cellCount) {
            for (cell in neighbors[owner]) watchers[fill[cell]++] = owner
        }
    }

    private val mine = BooleanArray(cellCount)
    private val state = ByteArray(cellCount)

    /** True after [load]: every deduction is checked against the layout. False after [loadView]. */
    private var trusted = true

    /** Number of each cell: mines in its list, from the layout ([load]) or as shown ([loadView]). */
    private val number = IntArray(cellCount)

    /** Unknown and marked cells in the list of each cell. */
    private val unknownIn = IntArray(cellCount)
    private val markedIn = IntArray(cellCount)

    /** Sequence number of the step that resolved each cell, -1 while unknown. */
    private val order = IntArray(cellCount)
    private var steps = 0

    /** Constraints to check alone; each cell at most once (stack). */
    private val singleStack = IntArray(cellCount)
    private val inSingle = BooleanArray(cellCount)
    private var singleTop = 0

    /** Constraints to pair with their partners; each cell at most once (ring buffer). */
    private val pairQueue = IntArray(cellCount)
    private val inPair = BooleanArray(cellCount)
    private var pairHead = 0
    private var pairSize = 0

    /** Each cell is pushed once when revealed and a lock cell once more when its lock opens. */
    private val floodStack = IntArray(2 * cellCount)
    private var floodTop = 0

    /** Per cell: revealed cells needed before its number is used, 0 without a lock. */
    private val lockThreshold = IntArray(cellCount)

    /** Lock cells by rising threshold; without lock regions, those before [nextLock] are open. */
    private var lockOrder = IntArray(0)
    private var nextLock = 0

    /** Per cell: region counted by the locks in it, -1 outside such regions; null: whole board. */
    private var lockRegion: IntArray? = null

    /** Revealed cells per counted region, indexed by region (regions are below [cellCount]). */
    private val regionRevealed = IntArray(cellCount)

    /** Stamps for the unknown cells of the first constraint of a pair and for its partners. */
    private val markA = IntArray(cellCount)
    private val seen = IntArray(cellCount)
    private var stamp = 0

    /** Stamps for the cells of the second constraint of a pair. */
    private val markB = IntArray(cellCount)
    private var stampB = 0

    /** Cells resolved by one pair or one window, applied after it has been fully read. */
    private val safeBuffer = IntArray(cellCount)
    private val mineBuffer = IntArray(cellCount)

    /**
     * Change clock of the deep rule: per cell the tick at which its constraint last changed (a cell of
     * its list resolved, the cell revealed or its lock opened), and per seed the tick at which its
     * window last failed. A window whose constraints all changed before that tick fails again.
     */
    private var clock = 0
    private val touched = IntArray(cellCount)
    private val failedAt = IntArray(cellCount)

    var mineCount: Int = 0
        private set

    var revealedCount: Int = 0
        private set

    var markedCount: Int = 0
        private set

    /**
     * Uses of rule 2 (a pair of numbers) and of rule 3 (the mine counter) since the last load, counted
     * as [LogicSolver.reasoningSteps] counts them.
     */
    var reasoningSteps: Int = 0
        private set

    /** Uses of rule 4 that resolved something since the last load: moves beyond rules 1 to 3. */
    var deepSteps: Int = 0
        private set

    val unknownCount: Int get() = presentCount - revealedCount - markedCount

    /** True once every present safe cell is revealed (after [loadView]: proven safe). */
    val isSolved: Boolean get() = revealedCount == presentCount - mineCount

    fun isUnknown(cell: Int): Boolean = state[cell] == UNKNOWN

    fun isRevealed(cell: Int): Boolean = state[cell] == REVEALED

    fun isMarked(cell: Int): Boolean = state[cell] == MARKED

    fun isPresent(cell: Int): Boolean = present[cell]

    /** True when the number of [cell] may be used: no lock, or enough cells revealed for it. */
    fun isLockOpen(cell: Int): Boolean = lockThreshold[cell] <= lockCounted(cell)

    private fun lockCounted(cell: Int): Int {
        val regions = lockRegion ?: return revealedCount
        val region = regions[cell]
        return if (region >= 0) regionRevealed[region] else revealedCount
    }

    /** Unknown cells in the list of [cell]. */
    fun unknownNeighbors(cell: Int): Int = unknownIn[cell]

    /** Number of [cell]: mines in its list, from the layout ([load]) or as shown ([loadView], 0 if not shown). */
    fun number(cell: Int): Int = number[cell]

    /** Order in which cells were resolved or revealed: 0 for the first, -1 while unknown. */
    internal fun resolveOrder(cell: Int): Int = order[cell]

    /**
     * Starts over with the layout [mines] and the locks [lockThresholds] and [lockRegions], with the
     * meaning of [LogicSolver.load]; every present cell becomes unknown.
     */
    fun load(mines: BooleanArray, lockThresholds: IntArray? = null, lockRegions: IntArray? = null) {
        require(mines.size == cellCount) { "layout has ${mines.size} cells, expected $cellCount" }
        require(lockThresholds == null || lockThresholds.size == cellCount) { "lock thresholds need $cellCount cells" }
        require(lockRegions == null || lockRegions.size == cellCount) { "lock regions need $cellCount cells" }
        if (lockRegions != null) {
            for (cell in 0 until cellCount) {
                val region = lockRegions[cell]
                require(region in -1 until cellCount) { "cell $cell has lock region $region" }
                require(region < 0 || present[cell]) { "cell $cell is not present but has a lock region" }
                require((lockThresholds?.get(cell) ?: 0) == 0 || region >= 0) { "lock cell $cell has no lock region" }
            }
        }
        var count = 0
        for (cell in 0 until cellCount) {
            require(present[cell] || !mines[cell]) { "cell $cell is not present but holds a mine" }
            mine[cell] = mines[cell]
            if (mines[cell]) count++
            val threshold = lockThresholds?.get(cell) ?: 0
            require(threshold >= 0) { "cell $cell has negative lock threshold" }
            lockThreshold[cell] = threshold
        }
        for (cell in 0 until cellCount) {
            var n = 0
            for (nb in neighbors[cell]) {
                if (mine[nb]) n++
            }
            number[cell] = n
        }
        reset(count, lockRegions)
        trusted = true
    }

    /**
     * Starts over from what a player sees, without the layout: [revealed] cells are open, those of them
     * marked in [shown] show [numbers] (a revealed cell with a closed lock or a silent number is not
     * shown), [knownMines] are mines the player knows of (mines that went off, cells proven before) and
     * [mineCount] is the mine count of the board. Every other present cell is unknown. The view must
     * come from a real layout: with a wrong number or a wrong known mine the deductions mean nothing.
     *
     * After [run], a cell proven safe is [isRevealed] but adds no number, a proven mine is [isMarked].
     */
    fun loadView(
        numbers: IntArray,
        shown: BooleanArray,
        revealed: BooleanArray,
        knownMines: BooleanArray,
        mineCount: Int,
    ) {
        for (array in listOf(numbers.size, shown.size, revealed.size, knownMines.size)) {
            require(array == cellCount) { "view arrays need $cellCount cells" }
        }
        for (cell in 0 until cellCount) {
            require(present[cell] || (!revealed[cell] && !knownMines[cell])) { "cell $cell is not present" }
            require(!(revealed[cell] && knownMines[cell])) { "cell $cell is revealed and a known mine" }
            require(!shown[cell] || revealed[cell]) { "cell $cell shows a number but is not revealed" }
            mine[cell] = false
            number[cell] = if (shown[cell]) numbers[cell] else 0
            lockThreshold[cell] = if (shown[cell]) 0 else NEVER
        }
        reset(mineCount, null)
        trusted = false
        for (cell in 0 until cellCount) {
            if (knownMines[cell]) markMine(cell)
        }
        floodTop = 0
        for (cell in 0 until cellCount) {
            if (revealed[cell]) setRevealed(cell)
        }
        floodTop = 0
    }

    private fun reset(mines: Int, lockRegions: IntArray?) {
        lockRegion = lockRegions?.copyOf()
        regionRevealed.fill(0)
        var locks = 0
        for (cell in 0 until cellCount) {
            if (lockThreshold[cell] > 0) locks++
        }
        if (lockOrder.size != locks) lockOrder = IntArray(locks)
        var k = 0
        for (cell in 0 until cellCount) {
            if (lockThreshold[cell] > 0) lockOrder[k++] = cell
        }
        sortByThreshold(lockOrder)
        nextLock = 0
        mineCount = mines
        for (cell in 0 until cellCount) unknownIn[cell] = neighbors[cell].size
        markedIn.fill(0)
        for (cell in 0 until cellCount) state[cell] = if (present[cell]) UNKNOWN else ABSENT
        revealedCount = 0
        markedCount = 0
        order.fill(-1)
        steps = 0
        reasoningSteps = 0
        deepSteps = 0
        inSingle.fill(false)
        singleTop = 0
        inPair.fill(false)
        pairHead = 0
        pairSize = 0
        clock = 0
        touched.fill(0)
        failedAt.fill(-1)
    }

    /** Reveals a safe unknown [cell] given from outside (the start cell); zeros spread as in the game. */
    fun reveal(cell: Int) {
        require(state[cell] == UNKNOWN) { "cell $cell is not unknown or not present" }
        require(!trusted || !mine[cell]) { "cell $cell is a mine" }
        flood(cell)
    }

    /** Applies the four rules until nothing more follows. Returns [isSolved]. */
    fun run(): Boolean {
        while (true) {
            if (singleTop > 0) {
                val cell = singleStack[--singleTop]
                inSingle[cell] = false
                applySingle(cell)
                continue
            }
            if (pairSize > 0) {
                val cell = pairQueue[pairHead]
                pairHead = if (pairHead + 1 == cellCount) 0 else pairHead + 1
                pairSize--
                inPair[cell] = false
                applyPairs(cell)
                continue
            }
            if (applyCounter()) continue
            if (applyDeep()) continue
            return isSolved
        }
    }

    private fun isConstraint(cell: Int): Boolean =
        state[cell] == REVEALED && unknownIn[cell] > 0 && isLockOpen(cell)

    private fun applySingle(cell: Int) {
        if (!isConstraint(cell)) return
        val left = number[cell] - markedIn[cell]
        if (left == 0) {
            for (nb in neighbors[cell]) {
                if (state[nb] == UNKNOWN) flood(nb)
            }
        } else if (left == unknownIn[cell]) {
            for (nb in neighbors[cell]) {
                if (state[nb] == UNKNOWN) markMine(nb)
            }
        }
    }

    /** Rule 2 for [a], as in [LogicSolver]: stops at the first pair that resolves something. */
    private fun applyPairs(a: Int) {
        if (!isConstraint(a)) return
        val leftA = number[a] - markedIn[a]
        val s = nextStamp()
        for (nb in neighbors[a]) {
            if (state[nb] == UNKNOWN) markA[nb] = s
        }
        seen[a] = s
        for (cell in neighbors[a]) {
            if (state[cell] != UNKNOWN) continue
            for (k in watchStart[cell] until watchStart[cell + 1]) {
                val b = watchers[k]
                if (seen[b] == s) continue
                seen[b] = s
                if (!isConstraint(b)) continue
                if (checkPair(a, leftA, b, s)) {
                    enqueuePair(a)
                    return
                }
            }
        }
    }

    private fun checkPair(a: Int, leftA: Int, b: Int, s: Int): Boolean {
        var shared = 0
        for (nb in neighbors[b]) {
            if (state[nb] == UNKNOWN && markA[nb] == s) shared++
        }
        val onlyA = unknownIn[a] - shared
        val onlyB = unknownIn[b] - shared
        val leftB = number[b] - markedIn[b]
        val low = maxOf(0, leftA - onlyA, leftB - onlyB)
        val high = minOf(shared, leftA, leftB)
        if (low > high) return false

        val onlyASafe = onlyA > 0 && leftA - low == 0
        val onlyAMines = onlyA > 0 && leftA - high == onlyA
        val onlyBSafe = onlyB > 0 && leftB - low == 0
        val onlyBMines = onlyB > 0 && leftB - high == onlyB
        val sharedSafe = shared > 0 && high == 0
        val sharedMines = shared > 0 && low == shared
        if (!(onlyASafe || onlyAMines || onlyBSafe || onlyBMines || sharedSafe || sharedMines)) return false

        var safeCount = 0
        var mineCountFound = 0
        if (onlyASafe || onlyAMines) {
            val sb = nextStampB()
            for (nb in neighbors[b]) markB[nb] = sb
            for (nb in neighbors[a]) {
                if (state[nb] != UNKNOWN || markB[nb] == sb) continue
                if (onlyASafe) safeBuffer[safeCount++] = nb else mineBuffer[mineCountFound++] = nb
            }
        }
        for (nb in neighbors[b]) {
            if (state[nb] != UNKNOWN) continue
            if (markA[nb] == s) {
                if (sharedSafe) safeBuffer[safeCount++] = nb else if (sharedMines) mineBuffer[mineCountFound++] = nb
            } else {
                if (onlyBSafe) safeBuffer[safeCount++] = nb else if (onlyBMines) mineBuffer[mineCountFound++] = nb
            }
        }
        apply(safeCount, mineCountFound)
        reasoningSteps++
        return true
    }

    /** Marks the first [mines] cells of [mineBuffer], then reveals the first [safe] cells of [safeBuffer]. */
    private fun apply(safe: Int, mines: Int) {
        for (i in 0 until mines) {
            if (state[mineBuffer[i]] == UNKNOWN) markMine(mineBuffer[i])
        }
        for (i in 0 until safe) {
            if (state[safeBuffer[i]] == UNKNOWN) flood(safeBuffer[i])
        }
    }

    /** Rule 3, the mine counter. */
    private fun applyCounter(): Boolean {
        val unknown = unknownCount
        if (unknown == 0) return false
        val left = mineCount - markedCount
        if (left == 0) {
            for (cell in 0 until cellCount) {
                if (state[cell] == UNKNOWN) flood(cell)
            }
            reasoningSteps++
            return true
        }
        if (left == unknown) {
            for (cell in 0 until cellCount) {
                if (state[cell] == UNKNOWN) markMine(cell)
            }
            reasoningSteps++
            return true
        }
        return false
    }

    // ---- Rule 4: windows ----

    /** Per cell: stamp of the window holding it as a cell, and its index there. */
    private val inWindow = IntArray(cellCount)
    private val windowIndex = IntArray(cellCount)

    /** Per cell: stamp of the window that already looked at it as a partner or a constraint. */
    private val partnerSeen = IntArray(cellCount)
    private val constraintSeen = IntArray(cellCount)
    private var windowStamp = 0

    /** Cells of the current window, in the order they joined it. */
    private val windowCell = IntArray(windowCells)
    private var windowSize = 0

    /** Constraints of the current window: bounds on the mines among their cells in the window. */
    private val boundLow = IntArray(cellCount)
    private val boundHigh = IntArray(cellCount)
    private val boundStart = IntArray(cellCount + 1)
    private val boundCells = IntArray(windowCells * maxOf(1, maxWatchers))
    private var boundCount = 0

    /** Per window cell: its constraints, cellBounds[cellBoundStart[v] until cellBoundStart[v + 1]]. */
    private val cellBoundStart = IntArray(windowCells + 1)
    private val cellBounds = IntArray(windowCells * maxOf(1, maxWatchers))
    private val fillAt = IntArray(windowCells)

    /** Search state: per window cell -1 (open), 0 (safe) or 1 (mine); per constraint mines and open cells. */
    private val value = IntArray(windowCells)
    private val fixedValue = IntArray(windowCells)
    private val boundMines = IntArray(cellCount)
    private val boundOpen = IntArray(cellCount)
    private val seenMine = BooleanArray(windowCells)
    private val seenSafe = BooleanArray(windowCells)
    private var nodes = 0

    /**
     * Rule 4: tries the window of every usable number in cell order and applies the first that resolves
     * something. A window whose constraints have not changed since it last failed is skipped.
     */
    private fun applyDeep(): Boolean {
        if (unknownCount == 0) return false
        for (seed in 0 until cellCount) {
            if (!isConstraint(seed) || unknownIn[seed] > windowCells) continue
            val changed = buildWindow(seed)
            if (changed <= failedAt[seed]) continue
            if (solveWindow()) {
                deepSteps++
                return true
            }
            failedAt[seed] = clock
        }
        return false
    }

    /**
     * Builds the window of [seed] (see the class description) with its constraints. Returns the latest
     * change tick ([touched]) among the usable numbers that see a cell of the window.
     */
    private fun buildWindow(seed: Int): Int {
        val ws = nextWindowStamp()
        windowSize = 0
        for (cell in neighbors[seed]) {
            if (state[cell] == UNKNOWN) addToWindow(cell, ws)
        }
        partnerSeen[seed] = ws
        for (cell in neighbors[seed]) {
            if (state[cell] != UNKNOWN) continue
            for (k in watchStart[cell] until watchStart[cell + 1]) {
                val b = watchers[k]
                if (partnerSeen[b] == ws) continue
                partnerSeen[b] = ws
                if (!isConstraint(b)) continue
                var extra = 0
                for (nb in neighbors[b]) {
                    if (state[nb] == UNKNOWN && inWindow[nb] != ws) extra++
                }
                if (windowSize + extra > windowCells) continue
                for (nb in neighbors[b]) {
                    if (state[nb] == UNKNOWN && inWindow[nb] != ws) addToWindow(nb, ws)
                }
            }
        }
        var latest = 0
        boundCount = 0
        var filled = 0
        for (v in 0 until windowSize) {
            val cell = windowCell[v]
            for (k in watchStart[cell] until watchStart[cell + 1]) {
                val c = watchers[k]
                if (constraintSeen[c] == ws) continue
                constraintSeen[c] = ws
                if (!isConstraint(c)) continue
                if (touched[c] > latest) latest = touched[c]
                var inside = 0
                for (nb in neighbors[c]) {
                    if (state[nb] == UNKNOWN && inWindow[nb] == ws) inside++
                }
                val left = number[c] - markedIn[c]
                val low = maxOf(0, left - (unknownIn[c] - inside))
                val high = minOf(inside, left)
                // A constraint that allows every count inside the window tells nothing about it.
                if (low == 0 && high == inside) continue
                boundLow[boundCount] = low
                boundHigh[boundCount] = high
                boundStart[boundCount] = filled
                for (nb in neighbors[c]) {
                    if (state[nb] == UNKNOWN && inWindow[nb] == ws) boundCells[filled++] = windowIndex[nb]
                }
                boundCount++
            }
        }
        boundStart[boundCount] = filled
        // Inverts the constraint lists into lists per window cell.
        cellBoundStart.fill(0, 0, windowSize + 1)
        for (i in 0 until filled) cellBoundStart[boundCells[i] + 1]++
        for (v in 0 until windowSize) cellBoundStart[v + 1] += cellBoundStart[v]
        for (v in 0 until windowSize) fillAt[v] = cellBoundStart[v]
        for (b in 0 until boundCount) {
            for (i in boundStart[b] until boundStart[b + 1]) cellBounds[fillAt[boundCells[i]]++] = b
        }
        return latest
    }

    private fun addToWindow(cell: Int, ws: Int) {
        inWindow[cell] = ws
        windowIndex[cell] = windowSize
        windowCell[windowSize++] = cell
    }

    /**
     * Searches the current window for cells with the same value in every assignment that keeps all its
     * constraints and applies them. True when some cell was resolved.
     */
    private fun solveWindow(): Boolean {
        val n = windowSize
        for (v in 0 until n) {
            seenMine[v] = false
            seenSafe[v] = false
            fixedValue[v] = -1
        }
        nodes = 0
        var found = 0
        search@ for (v in 0 until n) {
            for (wanted in 0..1) {
                if (seenValue(v, wanted)) continue
                val result = findAssignment(v, wanted)
                if (result == CUT) break@search
                if (result == FOUND) {
                    markSeen()
                    continue
                }
                // No assignment gives the cell this value, so every one gives it the other.
                val other = 1 - wanted
                if (!seenValue(v, other)) {
                    val check = findAssignment(v, other)
                    // Neither value fits: the window contradicts itself, which only a wrong view can do.
                    if (check == NONE) return false
                    if (check == CUT) break@search
                    markSeen()
                }
                fixedValue[v] = other
                found++
                break
            }
        }
        if (found == 0) return false
        var safe = 0
        var mines = 0
        for (v in 0 until n) {
            when (fixedValue[v]) {
                0 -> safeBuffer[safe++] = windowCell[v]
                1 -> mineBuffer[mines++] = windowCell[v]
            }
        }
        apply(safe, mines)
        return true
    }

    private fun seenValue(v: Int, x: Int): Boolean = if (x == 1) seenMine[v] else seenSafe[v]

    /** Records the values of the assignment in [value] as possible. */
    private fun markSeen() {
        for (u in 0 until windowSize) {
            if (value[u] == 1) seenMine[u] = true else seenSafe[u] = true
        }
    }

    /**
     * Looks for an assignment of the window with cell [v] set to [wanted] and the cells proven so far
     * ([fixedValue]) set to their values. Leaves it in [value] when found.
     */
    private fun findAssignment(v: Int, wanted: Int): Int {
        val n = windowSize
        for (u in 0 until n) value[u] = -1
        for (b in 0 until boundCount) {
            boundMines[b] = 0
            boundOpen[b] = boundStart[b + 1] - boundStart[b]
        }
        var ok = assign(v, wanted)
        for (u in 0 until n) {
            if (u != v && fixedValue[u] >= 0) ok = assign(u, fixedValue[u]) && ok
        }
        if (!ok) return NONE
        return extend(0)
    }

    /** Depth-first search over the open cells from index [from] on. */
    private fun extend(from: Int): Int {
        var u = from
        while (u < windowSize && value[u] >= 0) u++
        if (u == windowSize) return FOUND
        if (++nodes > windowNodes) return CUT
        for (x in 0..1) {
            if (assign(u, x)) {
                val result = extend(u + 1)
                if (result != NONE) return result
            }
            unassign(u)
        }
        return NONE
    }

    /** Sets window cell [u] to [x]; false when some constraint can no longer be kept. */
    private fun assign(u: Int, x: Int): Boolean {
        value[u] = x
        var ok = true
        for (i in cellBoundStart[u] until cellBoundStart[u + 1]) {
            val b = cellBounds[i]
            boundOpen[b]--
            if (x == 1) boundMines[b]++
            if (boundMines[b] > boundHigh[b] || boundMines[b] + boundOpen[b] < boundLow[b]) ok = false
        }
        return ok
    }

    private fun unassign(u: Int) {
        val x = value[u]
        for (i in cellBoundStart[u] until cellBoundStart[u + 1]) {
            val b = cellBounds[i]
            boundOpen[b]++
            if (x == 1) boundMines[b]--
        }
        value[u] = -1
    }

    // ---- Board updates, as in LogicSolver ----

    private fun flood(start: Int) {
        floodTop = 0
        setRevealed(start)
        while (floodTop > 0) {
            val cell = floodStack[--floodTop]
            if (number[cell] != 0 || !isLockOpen(cell)) continue
            for (nb in neighbors[cell]) {
                if (state[nb] == UNKNOWN) setRevealed(nb)
            }
        }
    }

    private fun setRevealed(cell: Int) {
        check(!trusted || !mine[cell]) { "deduced cell $cell as safe but it is a mine" }
        state[cell] = REVEALED
        revealedCount++
        order[cell] = steps++
        floodStack[floodTop++] = cell
        clock++
        touched[cell] = clock
        for (k in watchStart[cell] until watchStart[cell + 1]) {
            val w = watchers[k]
            unknownIn[w]--
            touched[w] = clock
            if (state[w] == REVEALED) enqueue(w)
        }
        if (unknownIn[cell] > 0) enqueue(cell)
        val regions = lockRegion
        if (regions != null) {
            val region = regions[cell]
            if (region < 0) return
            val count = ++regionRevealed[region]
            for (opened in lockOrder) {
                if (regions[opened] == region && lockThreshold[opened] == count) open(opened)
            }
            return
        }
        while (nextLock < lockOrder.size && lockThreshold[lockOrder[nextLock]] <= revealedCount) {
            open(lockOrder[nextLock++])
        }
    }

    private fun open(opened: Int) {
        clock++
        touched[opened] = clock
        if (state[opened] != REVEALED) return
        if (unknownIn[opened] > 0) enqueue(opened)
        if (number[opened] == 0) floodStack[floodTop++] = opened
    }

    private fun markMine(cell: Int) {
        check(!trusted || mine[cell]) { "deduced cell $cell as a mine but it is safe" }
        state[cell] = MARKED
        markedCount++
        order[cell] = steps++
        clock++
        for (k in watchStart[cell] until watchStart[cell + 1]) {
            val w = watchers[k]
            unknownIn[w]--
            markedIn[w]++
            touched[w] = clock
            if (state[w] == REVEALED) enqueue(w)
        }
    }

    private fun enqueue(cell: Int) {
        if (!inSingle[cell]) {
            inSingle[cell] = true
            singleStack[singleTop++] = cell
        }
        enqueuePair(cell)
    }

    private fun enqueuePair(cell: Int) {
        if (inPair[cell]) return
        inPair[cell] = true
        var tail = pairHead + pairSize
        if (tail >= cellCount) tail -= cellCount
        pairQueue[tail] = cell
        pairSize++
    }

    private fun nextStamp(): Int {
        if (stamp == Int.MAX_VALUE) {
            markA.fill(0)
            seen.fill(0)
            stamp = 0
        }
        return ++stamp
    }

    private fun nextStampB(): Int {
        if (stampB == Int.MAX_VALUE) {
            markB.fill(0)
            stampB = 0
        }
        return ++stampB
    }

    private fun nextWindowStamp(): Int {
        if (windowStamp == Int.MAX_VALUE) {
            inWindow.fill(0)
            partnerSeen.fill(0)
            constraintSeen.fill(0)
            windowStamp = 0
        }
        return ++windowStamp
    }

    private fun sortByThreshold(cells: IntArray) {
        for (i in 1 until cells.size) {
            val cell = cells[i]
            var j = i - 1
            while (j >= 0 && lockThreshold[cells[j]] > lockThreshold[cell]) {
                cells[j + 1] = cells[j]
                j--
            }
            cells[j + 1] = cell
        }
    }

    companion object {
        private const val UNKNOWN: Byte = 0
        private const val REVEALED: Byte = 1
        private const val MARKED: Byte = 2
        private const val ABSENT: Byte = 3

        /** A lock threshold no count reaches: the number of such a cell is never used. */
        private const val NEVER = Int.MAX_VALUE

        private const val FOUND = 0
        private const val NONE = 1
        private const val CUT = 2

        /**
         * Solves [mines] on [neighbors] from the revealed [start] with all four rules; true if no guess
         * is needed. The arguments are those of [LogicSolver.solves].
         */
        fun solves(
            neighbors: Array<IntArray>,
            mines: BooleanArray,
            start: Int,
            present: BooleanArray? = null,
            lockThresholds: IntArray? = null,
            lockRegions: IntArray? = null,
        ): Boolean {
            val solver = DeepSolver(neighbors, present)
            solver.load(mines, lockThresholds, lockRegions)
            solver.reveal(start)
            return solver.run()
        }

        /**
         * Everything the view of a player proves, by [loadView] and [run] on a new solver; the arguments
         * are those of [loadView], [neighbors] and [present] those of the constructor.
         */
        fun deduce(
            neighbors: Array<IntArray>,
            present: BooleanArray?,
            numbers: IntArray,
            shown: BooleanArray,
            revealed: BooleanArray,
            knownMines: BooleanArray,
            mineCount: Int,
        ): DeepDeduction {
            val solver = DeepSolver(neighbors, present)
            solver.loadView(numbers, shown, revealed, knownMines, mineCount)
            solver.run()
            val safe = (0 until solver.cellCount).filter { solver.isRevealed(it) && !revealed[it] }
            val mines = (0 until solver.cellCount).filter { solver.isMarked(it) && !knownMines[it] }
            return DeepDeduction(safe.toIntArray(), mines.toIntArray(), solver.reasoningSteps, solver.deepSteps)
        }

        /** Default of [windowCells]. */
        const val DEFAULT_WINDOW_CELLS = 16

        /** Default of [windowNodes]. */
        const val DEFAULT_WINDOW_NODES = 4000
    }
}

/**
 * What [DeepSolver.deduce] proves from a player's view: the covered cells proven safe ([safe]) and
 * proven mines ([mines]), both sorted ascending, and the steps it took. [deepSteps] above 0 means that
 * some of it needs the deep rule: three or more numbers together.
 */
class DeepDeduction(
    val safe: IntArray,
    val mines: IntArray,
    /** [DeepSolver.reasoningSteps] of the deduction. */
    val reasoningSteps: Int,
    /** [DeepSolver.deepSteps] of the deduction. */
    val deepSteps: Int,
) {
    /** True when the deduction needs the deep rule somewhere. */
    val needsDeep: Boolean get() = deepSteps > 0
}
