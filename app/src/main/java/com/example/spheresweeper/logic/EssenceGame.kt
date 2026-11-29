package com.example.spheresweeper.logic

import java.util.concurrent.CancellationException
import kotlin.random.Random

/**
 * Free games of the "Esencja" mode, in which an [Autopilot] makes the moves a single number decides near
 * the player's last move.
 *
 * Most free boards need very few moves beyond those single-number moves, counted over the whole board:
 * on the larger sizes a few, and on the small ones none at all. These moves are the real decisions of a
 * game. So an Essence game is a free game of [FreeGame.draw], unchanged, picked among several draws: the
 * first one that leaves the player at least [targetMoves] real decisions, or else the one that leaves
 * the most. The boards themselves, their mine count and their seeds are those of ordinary free games,
 * and [FreeGame.build] rebuilds a picked game from its spec like any other. With a hardness above 0 the
 * draws are hard boards of that level ([FreeGameSpec.hardness]), so the picked game is an ordinary hard
 * game, picked the same way.
 *
 * On [BoardSize.TINY] the autopilot solves nearly every board from the start area, so the mode is not
 * offered there ([supports]).
 */
object EssenceGame {

    /**
     * How long [draw] may keep drawing, in nanoseconds, before it settles for the best board so far.
     * The search stops before a draw that would likely end past it, but one slow draw of the largest
     * sizes can still overrun it. It stays short, so a phone starts the game without a long wait.
     */
    const val DRAW_BUDGET_NANOS = 300_000_000L

    /**
     * Draws [draw] makes at most, whatever the time. Small boards are cheap to draw and, without walls,
     * seldom leave a move, so this bounds them; the large ones meet the time budget first.
     */
    const val MAX_DRAWS = 200

    /** True for the sizes the mode is offered on: every size but [BoardSize.TINY]. */
    fun supports(size: BoardSize): Boolean = size.frequency >= 3

    /** Moves an Essence board should leave the player on [size]: half the frequency, rounded up. */
    fun targetMoves(size: BoardSize): Int = (size.frequency + 1) / 2

    /**
     * [draw] gives up its first draw of a plain board after the budget divided by this, while no draw
     * has ended yet to tell how long one takes on this device.
     */
    private const val FIRST_DRAW_DIVISOR = 2

    /**
     * [draw] gives up a later draw once it takes [SLOW_DRAW_FACTOR] times as long as the finished draws
     * did on average, or the budget divided by [SLOW_DRAW_DIVISOR], whichever is longer.
     */
    private const val SLOW_DRAW_FACTOR = 4
    private const val SLOW_DRAW_DIVISOR = 8

    /**
     * A new Essence game of [size] on [geometry]: free games from [FreeGame.draw] with seeds from [seeds],
     * hard boards of level [hardness] when it is above 0 ([FreeGameSpec.hardness]), until one leaves at
     * least [targetMoves] real decisions ([playerMoves]), [MAX_DRAWS] are made, or some game leaves at
     * least one decision and one more draw of average length would end past [budgetNanos] on [clock].
     * Returns the game that leaves the most decisions (the first of equal ones) as [FreeGame.draw] gave
     * it, with only its start area revealed, so the caller runs the autopilot on it: [playerMoves] plays
     * on a copy of each board ([MinesweeperBoard.copy]), so the game needs no second build.
     *
     * A few seeds make [FreeGame.draw] try many layouts and take a hundred times as long as a usual one,
     * so a draw that runs too long is given up, and its seeds with it, while there is budget left: the
     * first one after half of [budgetNanos], a later one after [SLOW_DRAW_FACTOR] times the average of
     * the finished draws or an eighth of the budget, whichever is longer. Once some game leaves at least
     * one decision, a draw still running when the budget is used up is given up too and the search ends.
     * Past the budget without such a game, draws run to their end as before. The first draw of a hard
     * board is never given up for its time: on the largest sizes the search for a hard board alone can
     * take half the budget or more, so the cut would throw away the first draw and its time on a slow
     * device, and a hard board nearly always leaves the target, so that first draw ends the search. It
     * then takes as long as a hard game of [FreeGame.draw], plus [playerMoves]. Every given up draw
     * counts towards [MAX_DRAWS], but at least one draw always ends, so there is always a game to return.
     * Every returned game is an unchanged result of [FreeGame.draw], so [FreeGame.build] rebuilds it from
     * its spec, whatever the timing was.
     *
     * [cancelled] is asked before every draw and once more before the game is returned, and passed to
     * [FreeGame.draw]; asking it draws nothing from [seeds].
     *
     * @throws IllegalStateException or [IllegalArgumentException] when [FreeGame.draw] fails, at once
     *   for a [hardness] [FreeGame.draw] does not take for [size].
     * @throws CancellationException when [cancelled] returns true.
     */
    fun draw(
        geometry: SphereGeometry,
        size: BoardSize,
        walls: Boolean,
        seeds: Random = Random.Default,
        budgetNanos: Long = DRAW_BUDGET_NANOS,
        clock: () -> Long = System::nanoTime,
        cancelled: () -> Boolean = { false },
        hardness: Int = 0,
    ): PreparedFreeGame {
        val target = targetMoves(size)
        val start = clock()
        var best: PreparedFreeGame? = null
        var bestMoves = -1
        var draws = 0
        var givenUp = 0
        var drawNanos = 0L
        while (draws + givenUp < MAX_DRAWS || best == null) {
            if (cancelled()) throw CancellationException("essence draw cancelled after ${draws + givenUp} draws")
            val drawStart = clock()
            val slow = when {
                draws > 0 -> maxOf(SLOW_DRAW_FACTOR * drawNanos / draws, budgetNanos / SLOW_DRAW_DIVISOR)
                hardness > 0 -> Long.MAX_VALUE
                else -> budgetNanos / FIRST_DRAW_DIVISOR
            }
            var timedOut = false
            val decided = bestMoves > 0
            val tooLong = {
                val now = clock()
                val withinBudget = now - start < budgetNanos
                timedOut = (withinBudget && now - drawStart > slow) || (decided && !withinBudget)
                timedOut
            }
            val game = try {
                FreeGame.draw(
                    geometry, size, walls, seeds, cancelled = { cancelled() || tooLong() }, hardness = hardness,
                )
            } catch (e: CancellationException) {
                if (!timedOut) throw e
                givenUp++
                if (decided && clock() - start >= budgetNanos) break
                continue
            }
            draws++
            drawNanos += clock() - drawStart
            // The copy keeps the drawn board as FreeGame.build gives it, in case this game is picked.
            val moves = playerMoves(game.board.copy(), target)
            if (moves > bestMoves) {
                best = game
                bestMoves = moves
            }
            if (bestMoves >= target) break
            // Stops before a draw that would likely end past the budget, judged by the draws so far.
            val elapsed = clock() - start
            if (bestMoves > 0 && elapsed + elapsed / (draws + givenUp) >= budgetNanos) break
        }
        if (cancelled()) throw CancellationException("essence draw cancelled after ${draws + givenUp} draws")
        return checkNotNull(best)
    }

    /**
     * Plays [board] to its end with an [Autopilot] on the whole board ([Autopilot.runEverywhere]) and
     * counts the moves left to the player, who each time reveals one covered cell that the shown numbers
     * prove safe or, when there is none, flags one proven mine. The player looks for such a cell first
     * with one number, two numbers and the mine counter ([PublicDeduction]), and only when these prove
     * nothing with three or more numbers together ([DeepSolver.loadView]), as the very hard boards
     * ([FreeGameSpec.hardness] 3) need. Either way the cell is one move. That is the number of real
     * decisions: the moves no single number decides, which a player who never guesses must make
     * whatever the range of the autopilot. A mine the player has proven and flagged stays known to the
     * player, while the autopilot takes a player's flag only as [Autopilot] describes. Changes [board].
     * Stops early, without counting further, when no such move exists, or once the count reaches
     * [limit], for a caller that only needs to know whether a board leaves that many. A board of
     * [NoGuessGenerator] always has such a move up to the deep rule; only that rule's windows, which are
     * bounded ([DeepSolver.windowCells]) and so depend on the cells resolved so far, can now and then
     * miss on a very hard board, in this order of play, a move they found in the generator's. The count
     * is then that of the moves before.
     *
     * On a board that one number, two numbers and the mine counter clear, the deep rule is never asked
     * and every flag of the player is one the autopilot takes, so the count is the one these rules give.
     */
    fun playerMoves(board: MinesweeperBoard, limit: Int = Int.MAX_VALUE): Int {
        // The links only bound a local run; settle, like runEverywhere, does not read them.
        val autopilot = Autopilot(board, board.neighbors)
        val deduction = PublicDeduction(board)
        val deep by lazy { DeepView(board) }
        val cellCount = board.cellCount
        val known = BooleanArray(cellCount)
        // Mines the player has proven and flagged; the autopilot takes only those PublicDeduction proves.
        val proven = BooleanArray(cellCount)
        var moves = 0
        autopilot.settle()
        while (board.status == GameStatus.PLAYING && moves < limit) {
            for (cell in 0 until cellCount) known[cell] = proven[cell] || autopilot.isKnownMine(cell)
            val state = deduction.solve(known)
            var safe = -1
            var mine = -1
            for (cell in 0 until cellCount) {
                if (board.isFlagged(cell) || known[cell]) continue
                if (state[cell] == PublicDeduction.SAFE) {
                    safe = cell
                    break
                }
                if (mine < 0 && state[cell] == PublicDeduction.MINE) mine = cell
            }
            if (safe < 0 && mine < 0) {
                val solver = deep.solve(known)
                for (cell in 0 until cellCount) {
                    if (board.isFlagged(cell) || known[cell] || board.isRevealed(cell)) continue
                    if (solver.isRevealed(cell)) {
                        safe = cell
                        break
                    }
                    if (mine < 0 && solver.isMarked(cell)) mine = cell
                }
            }
            when {
                safe >= 0 -> board.reveal(safe)
                mine >= 0 -> {
                    board.toggleFlag(mine)
                    proven[mine] = true
                }
                else -> return moves
            }
            moves++
            autopilot.settle()
        }
        return moves
    }

    /**
     * A [DeepSolver] on the view a player has of [board]: the numbers shown on revealed cells, the mine
     * count, and as known mines the mines that went off and those a caller lists. One solver serves
     * every call.
     */
    private class DeepView(private val board: MinesweeperBoard) {
        private val cellCount = board.cellCount
        private val solver = DeepSolver(board.neighbors, BooleanArray(cellCount) { board.isPresent(it) })
        private val numbers = IntArray(cellCount)
        private val shown = BooleanArray(cellCount)
        private val revealed = BooleanArray(cellCount)
        private val knownMines = BooleanArray(cellCount)

        /**
         * Runs the solver on the board as the player sees it, with [known] (true mines only) and the
         * mines that went off as known mines, and returns it: a covered cell proven safe is then
         * [DeepSolver.isRevealed], a proven mine [DeepSolver.isMarked].
         */
        fun solve(known: BooleanArray): DeepSolver {
            for (cell in 0 until cellCount) {
                revealed[cell] = board.isRevealed(cell)
                shown[cell] = revealed[cell] && board.showsNumber(cell)
                numbers[cell] = if (shown[cell]) board.adjacentMines(cell) else 0
                knownMines[cell] = !revealed[cell] && (known[cell] || board.isDetonated(cell))
            }
            solver.loadView(numbers, shown, revealed, knownMines, board.mineCount)
            solver.run()
            return solver
        }
    }
}
