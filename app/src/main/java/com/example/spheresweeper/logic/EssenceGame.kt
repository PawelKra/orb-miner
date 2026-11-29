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
 * and [FreeGame.build] rebuilds a picked game from its spec like any other.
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
     * A new Essence game of [size] on [geometry]: free games from [FreeGame.draw] with seeds from [seeds],
     * until one leaves at least [targetMoves] real decisions ([playerMoves]), [MAX_DRAWS] are made, or
     * some game leaves at least one decision and one more draw of average length would end past
     * [budgetNanos] on [clock]. At least one game is always drawn. Returns a fresh build of the game that
     * leaves the most decisions (the first of equal ones), with only its start area revealed, so the
     * caller runs the autopilot on it.
     *
     * [cancelled] is asked before every draw and passed to [FreeGame.draw] and [FreeGame.build]; asking it
     * draws nothing from [seeds].
     *
     * @throws IllegalStateException or [IllegalArgumentException] when [FreeGame.draw] fails.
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
    ): PreparedFreeGame {
        val target = targetMoves(size)
        val start = clock()
        var best: FreeGameSpec? = null
        var bestMoves = -1
        var draws = 0
        while (draws < MAX_DRAWS) {
            if (cancelled()) throw CancellationException("essence draw cancelled after $draws draws")
            val game = FreeGame.draw(geometry, size, walls, seeds, cancelled = cancelled)
            draws++
            val moves = playerMoves(game.board)
            if (moves > bestMoves) {
                best = game.spec
                bestMoves = moves
            }
            if (bestMoves >= target) break
            // Stops before a draw that would likely end past the budget, judged by the draws so far.
            val elapsed = clock() - start
            if (bestMoves > 0 && elapsed + elapsed / draws >= budgetNanos) break
        }
        return FreeGame.build(checkNotNull(best), geometry, cancelled)
    }

    /**
     * Plays [board] to its end with an [Autopilot] on the whole board ([Autopilot.runEverywhere]) and
     * counts the moves left to the player, who each time reveals one covered cell that the shown numbers
     * prove safe ([PublicDeduction]) or, when there is none, flags one proven mine. That is the number of
     * real decisions: the moves no single number decides, which a player who never guesses must make
     * whatever the range of the autopilot. Changes [board]. Stops early, without counting further, when
     * no such move exists, which a board of [NoGuessGenerator] never gives.
     */
    fun playerMoves(board: MinesweeperBoard): Int {
        // The links only bound a local run; runEverywhere does not read them.
        val autopilot = Autopilot(board, board.neighbors)
        val deduction = PublicDeduction(board)
        val known = BooleanArray(board.cellCount)
        var moves = 0
        autopilot.runEverywhere()
        while (board.status == GameStatus.PLAYING) {
            for (cell in 0 until board.cellCount) known[cell] = autopilot.isKnownMine(cell)
            val state = deduction.solve(known)
            var safe = -1
            var mine = -1
            for (cell in 0 until board.cellCount) {
                if (board.isFlagged(cell) || known[cell]) continue
                if (state[cell] == PublicDeduction.SAFE) {
                    safe = cell
                    break
                }
                if (mine < 0 && state[cell] == PublicDeduction.MINE) mine = cell
            }
            when {
                safe >= 0 -> board.reveal(safe)
                mine >= 0 -> board.toggleFlag(mine)
                else -> return moves
            }
            moves++
            autopilot.runEverywhere()
        }
        return moves
    }
}
