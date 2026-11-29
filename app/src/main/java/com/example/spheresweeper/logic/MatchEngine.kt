package com.example.spheresweeper.logic

/** What one move of a match did; see [MatchEngine]. */
enum class MatchMoveKind {
    /**
     * The move did not apply and changed nothing: the match is over, the cell is not in play, or it does
     * not suit the action (see [MatchAction]).
     */
    IGNORED,

    /**
     * Safe cells revealed: one cell with its zero flood, or by a chord ([MatchAction.CHORD]) the hidden
     * cells around a number with their floods.
     */
    REVEAL,

    /**
     * Correct claims of mines, marked as found: one mine, or by an auto claim ([MatchAction.AUTO_CLAIM])
     * every mine a number proves.
     */
    MINE_FOUND,

    /** A claim of a safe cell; the cell is revealed with its flood. */
    WRONG_CLAIM,

    /**
     * A revealed mine; the mine is marked as found and the match goes on. In a territory match it also
     * ends the turn ([TerritoryRules]).
     */
    EXPLOSION,
}

/** What a player does in one move of a match; [MatchMoveKind] tells what came of it. */
enum class MatchAction {
    /** Reveal one hidden cell ([MatchEngine.reveal]). */
    REVEAL,

    /** Claim one hidden cell as a mine ([MatchEngine.claim]). */
    CLAIM,

    /** Reveal the hidden cells around a revealed number whose mines are all found ([MatchEngine.chord]). */
    CHORD,

    /** Claim every hidden cell around a revealed number that must all be mines ([MatchEngine.autoClaim]). */
    AUTO_CLAIM,
}

/** Result of one move of a match. */
class MatchMove(
    val kind: MatchMoveKind,
    /** Player who made the move, -1 when it was [MatchMoveKind.IGNORED]. */
    val mover: Int,
    /** Player whose score the move changed by [points], -1 when the move was ignored. */
    val gainer: Int,
    /**
     * Score change of [gainer]: cells taken in a territory match, with the penalty on top for an
     * explosion ([TerritoryRules.EXPLOSION_PENALTY]); points (maybe negative) in a war.
     */
    val points: Int,
    /**
     * Cells the move revealed or marked as found, ascending; empty when the move was ignored. In a
     * territory match they all go to [gainer].
     */
    val cells: IntArray,
    /**
     * True when the move ended the turn and the other player moves next: it used the last move of the
     * turn, or it was a move that ends the turn at once ([MatchRules.endsTurn]).
     */
    val turnEnded: Boolean,
    /** True when the move ended the match. */
    val matchOver: Boolean,
) {
    companion object {
        val IGNORED = MatchMove(MatchMoveKind.IGNORED, -1, -1, 0, IntArray(0), turnEnded = false, matchOver = false)
    }
}

/** The two-player modes; each plays by its own [MatchRules]. */
enum class MatchMode {
    /** Territory match ([TerritoryRules]). */
    TERRITORY,

    /** Five-move war ([WarRules]). */
    WAR,
}

/** Score change of one move: [player] gets [points], and the cells of the move go to [owner]. */
class MatchAward(val player: Int, val points: Int, val owner: Int)

/**
 * How a match is scored, how long its turns are and when it ends; [MatchEngine] plays by one of them.
 * A round is one turn of the first player ([MatchEngine.firstPlayer]) followed by one turn of the other;
 * rounds are counted from 0.
 */
sealed class MatchRules {
    /** Moves in each turn of the first round. */
    abstract val movesPerTurn: Int

    /** Moves in each turn of round [round]. */
    abstract fun movesInRound(round: Int): Int

    /** True when the turns of round [round] are tie-break turns. */
    open fun isTieBreak(round: Int): Boolean = false

    /**
     * Who gets the points of a move of [kind] by [mover], made by [action] on [cell], how many, and who
     * owns [cells], the cells the move revealed or marked as found. [board] is the state after the move.
     */
    abstract fun award(
        action: MatchAction,
        kind: MatchMoveKind,
        mover: Int,
        cell: Int,
        cells: IntArray,
        board: MinesweeperBoard,
    ): MatchAward

    /** True when a move of [kind] ends the turn at once, whatever moves are left in it. */
    open fun endsTurn(kind: MatchMoveKind): Boolean = false

    /** True when the match ends right after a move, whatever is left of the turn. */
    abstract fun endsAfterMove(engine: MatchEngine): Boolean

    /** True when the match ends after the last move of a round. */
    abstract fun endsAfterRound(engine: MatchEngine): Boolean
}

/**
 * Rules of the two-player territory match ("Gra o teren"): two players share one board and take turns on
 * the same phone. Whoever owns more cells at the end wins.
 *
 * 1. The board is a free-game board whose start area is already revealed. Those cells are neutral: they
 *    belong to no player.
 * 2. A turn is [movesPerTurn] moves, the same number for both players. A move is revealing a hidden cell
 *    ([MatchEngine.reveal]), claiming a hidden cell as a mine ([MatchEngine.claim]), a chord on a revealed
 *    number ([MatchEngine.chord]) or an auto claim on a revealed number ([MatchEngine.autoClaim]). The
 *    first player ([MatchEngine.firstPlayer]) moves first; a rematch lets the other player start.
 * 3. Revealing a safe cell gives the mover that cell and every cell the move revealed with it (the zero
 *    flood, and zeros that a lock opened by the move lets spread). These are found as the cells revealed
 *    after the move that were not revealed before it. A chord gives the mover every cell it revealed in
 *    the same way.
 * 4. A claim is checked at once. On a mine it is correct: the mover gets the mine, which is marked as
 *    found. On a safe cell it is wrong: the cell is revealed with its flood, and those cells go to the
 *    opponent. An auto claim claims only cells that must be mines, so it is always correct: the mover
 *    gets every one of them.
 * 5. Revealing a mine is an explosion. The match does not end: the mine goes to the opponent and is marked
 *    as found as well, the opponent scores [EXPLOSION_PENALTY] points on top of it, and the turn of the
 *    mover ends at once, whatever moves were left in it. A wrong claim keeps the turn going: it already
 *    gives the opponent at least as much as a correct claim would have given the mover.
 * 6. A player's score is the number of cells they own plus the penalty points of rule 5; a mine counts 1
 *    like any cell. The match ends as soon as the last safe cell is revealed, by a reveal or by a wrong
 *    claim. Mines nobody found by then stay unowned and count for nobody. The higher score wins, equal
 *    scores are a draw.
 * 7. Locks, portals, far cells, line cells and rooms work as in a single-player game.
 *
 * @throws IllegalArgumentException when [movesPerTurn] is outside
 *   [MatchEngine.MIN_MOVES_PER_TURN]..[MatchEngine.MAX_MOVES_PER_TURN].
 */
class TerritoryRules(override val movesPerTurn: Int = MatchEngine.DEFAULT_MOVES_PER_TURN) : MatchRules() {

    init {
        require(movesPerTurn in MatchEngine.MIN_MOVES_PER_TURN..MatchEngine.MAX_MOVES_PER_TURN) {
            "moves per turn $movesPerTurn"
        }
    }

    override fun movesInRound(round: Int): Int = movesPerTurn

    override fun award(
        action: MatchAction,
        kind: MatchMoveKind,
        mover: Int,
        cell: Int,
        cells: IntArray,
        board: MinesweeperBoard,
    ): MatchAward =
        when (kind) {
            MatchMoveKind.REVEAL, MatchMoveKind.MINE_FOUND -> MatchAward(mover, cells.size, mover)
            MatchMoveKind.WRONG_CLAIM -> MatchAward(1 - mover, cells.size, 1 - mover)
            MatchMoveKind.EXPLOSION -> MatchAward(1 - mover, cells.size + EXPLOSION_PENALTY, 1 - mover)
            MatchMoveKind.IGNORED -> throw IllegalArgumentException("an ignored move has no award")
        }

    /** Rule 5: an explosion ends the turn. */
    override fun endsTurn(kind: MatchMoveKind): Boolean = kind == MatchMoveKind.EXPLOSION

    /** Rule 6: the last safe cell is revealed, so the board is solved. */
    override fun endsAfterMove(engine: MatchEngine): Boolean = engine.board.status == GameStatus.WON

    override fun endsAfterRound(engine: MatchEngine): Boolean = false

    companion object {
        /**
         * Points the opponent scores for an explosion on top of the mine (rule 5). Without them a blind
         * reveal pays: its flood often takes many cells, while the mine it may hit gives the opponent
         * only 1. Simulated matches on small, medium and large boards showed a player who guesses
         * whenever a guess looks better than a certain move winning more often than one who never
         * guesses, in either seat, up to a penalty of about 12; at 14 the guesser wins less often in
         * every seat. The match rules texts (strings match_rules, how_to_match) quote this number.
         */
        const val EXPLOSION_PENALTY = 14
    }
}

/**
 * Rules of the five-move war ("Wojna pięciu ruchów"): two players share one board on the same phone and
 * score points for what their moves uncover. The higher score wins.
 *
 * 1. The board is a free-game board whose start area is already revealed and neutral.
 * 2. A move is revealing a hidden cell ([MatchEngine.reveal]), claiming a hidden cell as a mine
 *    ([MatchEngine.claim]), a chord on a revealed number ([MatchEngine.chord]) or an auto claim on a
 *    revealed number ([MatchEngine.autoClaim]). The first player ([MatchEngine.firstPlayer]) makes all
 *    of their [MOVES_PER_TURN] moves, then the other player makes all of theirs. A rematch lets the
 *    other player start.
 * 3. Revealing a safe cell gives the mover the number of the cell (its [MinesweeperBoard.adjacentMines],
 *    0 for a zero) plus 1 for every other cell the move revealed with it: the zero flood, and zeros that
 *    a lock opened by the move lets spread. A revealed zero that floods n other cells gives n points, a
 *    number k that floods nothing gives k. A cell whose lock is still closed after the move hides its
 *    number, so it counts 0 for itself. A chord gives 1 for every cell it revealed, floods included, and
 *    no numbers. The cells a move floods count at most [MAX_FLOOD_POINTS] per move: a reveal gives the
 *    number of its cell plus at most [MAX_FLOOD_POINTS], a chord at most [MAX_FLOOD_POINTS] in all.
 * 4. A claim is checked at once. On a mine it is correct: [MINE_FOUND_POINTS] points, and the mine is
 *    marked as found. On a safe cell it is wrong: [WRONG_CLAIM_POINTS] points, and the cell is revealed
 *    with its flood, which gives no points. An auto claim is always correct and gives [MINE_FOUND_POINTS]
 *    for every mine it claims.
 * 5. Revealing a mine is an explosion: [EXPLOSION_POINTS] points. The mine is marked as found, and the
 *    war goes on.
 * 6. After both players' moves the higher score wins. On equal scores each player makes one more move,
 *    the first player then the other, and this repeats until the scores differ after the second
 *    player's move.
 * 7. The war ends at once when the last safe cell is revealed, by a reveal or by a wrong claim, as in a
 *    territory match; mines nobody found by then stay hidden and score for nobody. The higher score wins
 *    then, and equal scores are a draw.
 * 8. Cells a reveal took and a correctly claimed mine belong to the mover, so the board shows them in
 *    the mover's colour; cells of a wrong claim and an exploded mine belong to nobody.
 * 9. Locks, portals, far cells, line cells and rooms work as in a single-player game.
 */
object WarRules : MatchRules() {
    const val MOVES_PER_TURN = 5
    const val TIE_BREAK_MOVES = 1
    const val MINE_FOUND_POINTS = 3
    const val WRONG_CLAIM_POINTS = -3
    const val EXPLOSION_POINTS = -5

    /** Most points the flooded cells of one move give (rule 3); a reveal adds its own number on top. */
    const val MAX_FLOOD_POINTS = 10

    override val movesPerTurn: Int get() = MOVES_PER_TURN

    override fun movesInRound(round: Int): Int = if (round == 0) MOVES_PER_TURN else TIE_BREAK_MOVES

    override fun isTieBreak(round: Int): Boolean = round > 0

    override fun award(
        action: MatchAction,
        kind: MatchMoveKind,
        mover: Int,
        cell: Int,
        cells: IntArray,
        board: MinesweeperBoard,
    ): MatchAward =
        when (kind) {
            MatchMoveKind.REVEAL -> {
                val points = if (action == MatchAction.CHORD) chordPoints(cells) else revealPoints(board, cell, cells)
                MatchAward(mover, points, mover)
            }
            MatchMoveKind.MINE_FOUND -> MatchAward(mover, MINE_FOUND_POINTS * cells.size, mover)
            MatchMoveKind.WRONG_CLAIM -> MatchAward(mover, WRONG_CLAIM_POINTS, MatchEngine.NO_OWNER)
            MatchMoveKind.EXPLOSION -> MatchAward(mover, EXPLOSION_POINTS, MatchEngine.NO_OWNER)
            MatchMoveKind.IGNORED -> throw IllegalArgumentException("an ignored move has no award")
        }

    /**
     * Rule 3: the number of the revealed [cell] plus 1 for each other cell in [cells], which include it,
     * those other cells counting at most [MAX_FLOOD_POINTS]. The number counts only when the lock of
     * [cell] is open on [board], the state after the move, so the points never tell a number the board
     * still hides.
     */
    fun revealPoints(board: MinesweeperBoard, cell: Int, cells: IntArray): Int =
        (if (board.isLockOpen(cell)) board.adjacentMines(cell) else 0) + minOf(cells.size - 1, MAX_FLOOD_POINTS)

    /** Rule 3: 1 for each cell a chord revealed, [cells], at most [MAX_FLOOD_POINTS] in all. */
    fun chordPoints(cells: IntArray): Int = minOf(cells.size, MAX_FLOOD_POINTS)

    /** Rule 7: the last safe cell is revealed, or nothing is left to reveal or to find. */
    override fun endsAfterMove(engine: MatchEngine): Boolean =
        engine.hiddenCount == 0 || engine.board.status == GameStatus.WON

    /** Rule 6: the scores differ after the second player's turn. */
    override fun endsAfterRound(engine: MatchEngine): Boolean = engine.leader >= 0
}

/**
 * A two-player match on one board, played by [rules]: [TerritoryRules] or [WarRules], which describe the
 * modes. The engine checks moves, keeps the turns, the scores and the owner of every cell.
 *
 * A turn is [MatchRules.movesInRound] moves, or fewer when a move ends it at once ([MatchRules.endsTurn]);
 * [firstPlayer] starts every round and the other player ends it. A hidden cell is a present cell that is
 * neither revealed nor a found mine. A reveal and a claim take a hidden cell; a chord and an auto claim
 * take a revealed number and act on the hidden cells around it, all in one move.
 *
 * The engine never reveals a mine on [board]: a found mine, claimed or exploded, gets a flag there while
 * the board still takes flags, so numbers, chords and the renderer see it as a known mine and the board
 * never loses a life. Once every safe cell is revealed the board is [GameStatus.WON] and takes no more
 * flags; a mine found after that is known through [isFound] only.
 *
 * All moves of the match must go through the engine; [board] must not be changed directly meanwhile.
 *
 * @throws IllegalArgumentException when [board] is not a game in progress without flags and lost lives,
 *   or [firstPlayer] is not a player.
 */
class MatchEngine(
    val board: MinesweeperBoard,
    val rules: MatchRules = TerritoryRules(),
    /** Player who makes the first move of the match and of every round, 0 or 1. */
    val firstPlayer: Int = 0,
) {

    /** A territory match with [movesPerTurn] moves per turn. */
    constructor(board: MinesweeperBoard, movesPerTurn: Int) : this(board, TerritoryRules(movesPerTurn))

    init {
        require(board.minesPlaced && board.status == GameStatus.PLAYING) { "the board must be opened and in play" }
        require(board.flagCount == 0 && board.detonatedCount == 0) { "the board must have no flags and no lost lives" }
        require(firstPlayer in 0 until PLAYERS) { "first player $firstPlayer" }
    }

    /** Moves in each turn of the first round. */
    val movesPerTurn: Int get() = rules.movesPerTurn

    private val cellCount = board.cellCount

    /** Owner per cell: a player index, or [NO_OWNER]. */
    private val owners = IntArray(cellCount) { NO_OWNER }

    /** Revealed cells as of the end of the last move; the next move's cells are the ones it adds. */
    private val known = BooleanArray(cellCount) { board.isRevealed(it) }

    /** Mines claimed correctly or exploded. */
    private val found = BooleanArray(cellCount)

    private val scores = IntArray(PLAYERS)

    /** Present cells neither revealed nor found. */
    var hiddenCount: Int = (0 until cellCount).count { board.isPresent(it) && !board.isRevealed(it) }
        private set

    /** Player whose turn it is, 0 or 1. Stays on the last mover once the match is over. */
    var currentPlayer: Int = firstPlayer
        private set

    /** Player who starts a rematch of this match: the one who did not start it. */
    val rematchFirstPlayer: Int get() = PLAYERS - 1 - firstPlayer

    /** Moves applied so far; ignored moves do not count. */
    var moveCount: Int = 0
        private set

    /** Rounds completed so far; the current turn belongs to round [round]. */
    var round: Int = 0
        private set

    /** Moves in the current turn: [MatchRules.movesInRound] of [round]. */
    var turnMoves: Int = rules.movesInRound(0)
        private set

    /** Moves the current player has left in this turn, 1..[turnMoves] while the match goes on. */
    var movesLeft: Int = turnMoves
        private set

    /** True once the match has ended by its [rules]; no more moves apply then. */
    var isOver: Boolean = false
        private set

    /** True while the current turn is a tie-break turn of [rules]. */
    val isTieBreak: Boolean get() = rules.isTieBreak(round)

    /** Player with the higher score, or -1 while both have the same score; the winner once [isOver]. */
    val leader: Int
        get() = when {
            scores[0] > scores[1] -> 0
            scores[1] > scores[0] -> 1
            else -> -1
        }

    /** Owner of [cell]: a player index, or [NO_OWNER] for hidden cells, neutral cells and cells nobody scored. */
    fun owner(cell: Int): Int = owners[cell]

    /**
     * Score of [player]: cells owned plus explosion penalties won in a territory match, points in a war
     * (maybe negative).
     */
    fun score(player: Int): Int = scores[player]

    /** True for a mine that was claimed correctly or exploded. */
    fun isFound(cell: Int): Boolean = found[cell]

    /** True for a present cell that is neither revealed nor a found mine; only these take moves. */
    fun isHidden(cell: Int): Boolean =
        cell in 0 until cellCount && board.isPresent(cell) && !board.isRevealed(cell) && !found[cell]

    /**
     * The current player reveals [cell]: a safe cell is revealed with its flood, a mine explodes and is
     * marked as found. Ignored when the match is over or [cell] is not hidden.
     */
    fun reveal(cell: Int): MatchMove {
        if (isOver || !isHidden(cell)) return MatchMove.IGNORED
        if (board.isMine(cell)) return finish(MatchAction.REVEAL, MatchMoveKind.EXPLOSION, cell, takeMine(cell))
        board.reveal(cell)
        return finish(MatchAction.REVEAL, MatchMoveKind.REVEAL, cell, takeRevealed())
    }

    /**
     * The current player claims [cell] as a mine: a mine is marked as found, a safe cell is revealed with
     * its flood. Ignored when the match is over or [cell] is not hidden.
     */
    fun claim(cell: Int): MatchMove {
        if (isOver || !isHidden(cell)) return MatchMove.IGNORED
        if (board.isMine(cell)) return finish(MatchAction.CLAIM, MatchMoveKind.MINE_FOUND, cell, takeMine(cell))
        board.reveal(cell)
        return finish(MatchAction.CLAIM, MatchMoveKind.WRONG_CLAIM, cell, takeRevealed())
    }

    /**
     * The current player chords on the revealed number [cell]: when the found mines around it are as many
     * as its number, every other hidden cell around it is revealed with its flood, in one move of kind
     * [MatchMoveKind.REVEAL]. Ignored when the match is over, the lock of [cell] is closed, the found
     * mines around it are not as many as its number, or nothing around it is left to reveal
     * ([MinesweeperBoard.canChord]).
     *
     * Found mines are the only flags of a match and they are all mines, so the cells a chord reveals are
     * always safe. Should a cell it would reveal still hold a mine (a board flagged outside the engine),
     * the chord is ignored and the board stays as it was, since the board would lose a life.
     */
    fun chord(cell: Int): MatchMove {
        if (isOver || cell !in 0 until cellCount || !board.canChord(cell)) return MatchMove.IGNORED
        for (nb in board.neighbors[cell]) {
            if (!board.isRevealed(nb) && !board.isFlagged(nb) && !board.isDetonated(nb) && board.isMine(nb)) {
                return MatchMove.IGNORED
            }
        }
        board.chord(cell)
        return finish(MatchAction.CHORD, MatchMoveKind.REVEAL, cell, takeRevealed())
    }

    /**
     * The current player claims, in one move, every hidden cell around the revealed number [cell] when
     * they must all be mines ([MinesweeperBoard.autoFlagCells]): the hidden cells and the found mines
     * around it are as many as its number. Each one is marked as found, as by a correct [claim]; the move
     * is of kind [MatchMoveKind.MINE_FOUND] and its cells are those mines. Ignored when the match is over,
     * the lock of [cell] is closed, the number gives no such certainty, or no hidden cell is around it.
     */
    fun autoClaim(cell: Int): MatchMove {
        if (isOver || cell !in 0 until cellCount) return MatchMove.IGNORED
        val mines = board.autoFlagCells(cell) ?: return MatchMove.IGNORED
        if (mines.isEmpty()) return MatchMove.IGNORED
        // The number proves every one of them a mine; a cell that is not one leaves the board as it was.
        for (mine in mines) if (!isHidden(mine) || !board.isMine(mine)) return MatchMove.IGNORED
        for (mine in mines) takeMine(mine)
        mines.sort()
        return finish(MatchAction.AUTO_CLAIM, MatchMoveKind.MINE_FOUND, cell, mines)
    }

    /** Marks the mine [cell] as found and flags it while the board takes flags; returns the cells taken. */
    private fun takeMine(cell: Int): IntArray {
        found[cell] = true
        // A solved board takes no flags; isFound still knows the mine.
        if (board.status == GameStatus.PLAYING) board.toggleFlag(cell)
        hiddenCount--
        return intArrayOf(cell)
    }

    /** Every cell revealed since the last move, in ascending order. */
    private fun takeRevealed(): IntArray {
        var count = 0
        for (cell in 0 until cellCount) {
            if (!known[cell] && board.isRevealed(cell)) count++
        }
        val cells = IntArray(count)
        var k = 0
        for (cell in 0 until cellCount) {
            if (known[cell] || !board.isRevealed(cell)) continue
            known[cell] = true
            cells[k++] = cell
        }
        hiddenCount -= count
        return cells
    }

    /**
     * Scores the move, counts it against the turn and passes the turn on after its last move or a move
     * that ends it at once.
     */
    private fun finish(action: MatchAction, kind: MatchMoveKind, cell: Int, cells: IntArray): MatchMove {
        val mover = currentPlayer
        moveCount++
        val award = rules.award(action, kind, mover, cell, cells, board)
        scores[award.player] += award.points
        if (award.owner != NO_OWNER) for (taken in cells) owners[taken] = award.owner
        fun result(turnEnded: Boolean) =
            MatchMove(kind, mover, award.player, award.points, cells, turnEnded, matchOver = isOver)
        if (rules.endsAfterMove(this)) {
            isOver = true
            return result(turnEnded = false)
        }
        movesLeft--
        if (movesLeft > 0 && !rules.endsTurn(kind)) return result(turnEnded = false)
        // The turn of the second player ends the round.
        if (mover != firstPlayer) {
            if (rules.endsAfterRound(this)) {
                isOver = true
                return result(turnEnded = false)
            }
            round++
        }
        currentPlayer = 1 - mover
        turnMoves = rules.movesInRound(round)
        movesLeft = turnMoves
        return result(turnEnded = true)
    }

    companion object {
        const val PLAYERS = 2
        const val NO_OWNER = -1
        const val MIN_MOVES_PER_TURN = 1
        const val MAX_MOVES_PER_TURN = 5
        const val DEFAULT_MOVES_PER_TURN = 1
    }
}
