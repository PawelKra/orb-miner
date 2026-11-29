package com.example.spheresweeper.logic

/**
 * Chooses the cell a hint opens in a single-player game.
 *
 * A flag on a safe cell (a wrong flag) comes first: while one exists, the hint picks a wrong flag, so a
 * mistake that blocks the end of the game is always pointed out. Otherwise it picks a covered safe cell
 * without a flag. Lock cells and portal cells never hold a mine, so the player already knows they are
 * safe and a hint on them gives nothing new: among covered cells without a flag the hint takes one of
 * them only when no other safe cell is left. Among the candidates of the chosen kind the highest score
 * wins: how much the cell faces the viewer, in -1..1, plus [TOUCH_BONUS] when one of its neighbours is
 * revealed. Equal scores keep the lowest cell index.
 */
object HintPicker {

    /** Score bonus of a cell next to the revealed area; larger than any difference in facing. */
    const val TOUCH_BONUS = 2f

    /** Like the other [pick], on a board without portals. */
    fun pick(board: MinesweeperBoard, adjacent: Array<IntArray>, facing: (Int) -> Float): Int =
        pick(board, adjacent, null, facing)

    /**
     * Cell the hint should open on [board], or -1 when no safe cell is left covered. [adjacent] lists the
     * cells touching each cell on the ball; [portals] marks the portal cells ([BoardLayout.portalMask]),
     * null when there are none; [facing] gives how much a cell faces the viewer, in -1..1. The caller
     * removes the flag of a picked flagged cell before it reveals the cell.
     */
    fun pick(
        board: MinesweeperBoard,
        adjacent: Array<IntArray>,
        portals: BooleanArray?,
        facing: (Int) -> Float,
    ): Int {
        val wrongFlag = best(board, adjacent, facing, flagged = true, skipKnownSafe = null)
        if (wrongFlag >= 0) return wrongFlag
        val unknown = best(board, adjacent, facing, flagged = false, skipKnownSafe = portals ?: NO_PORTALS)
        return if (unknown >= 0) unknown else best(board, adjacent, facing, flagged = false, skipKnownSafe = null)
    }

    /**
     * Best covered safe cell whose flag state equals [flagged], or -1 when there is none. With
     * [skipKnownSafe] the lock cells and the cells it marks as portals are left out.
     */
    private fun best(
        board: MinesweeperBoard,
        adjacent: Array<IntArray>,
        facing: (Int) -> Float,
        flagged: Boolean,
        skipKnownSafe: BooleanArray?,
    ): Int {
        var best = -1
        var bestScore = Float.NEGATIVE_INFINITY
        for (cell in 0 until board.cellCount) {
            if (!board.isPresent(cell) || board.isMine(cell) || board.isRevealed(cell)) continue
            if (board.isFlagged(cell) != flagged) continue
            if (skipKnownSafe != null && isKnownSafe(board, skipKnownSafe, cell)) continue
            var score = facing(cell)
            if (adjacent[cell].any { board.isRevealed(it) }) score += TOUCH_BONUS
            if (score > bestScore) {
                bestScore = score
                best = cell
            }
        }
        return best
    }

    /** True for a lock cell or a cell [portals] marks: neither can hold a mine. */
    private fun isKnownSafe(board: MinesweeperBoard, portals: BooleanArray, cell: Int): Boolean =
        board.lockThreshold(cell) > 0 || (cell < portals.size && portals[cell])

    private val NO_PORTALS = BooleanArray(0)
}
