package com.example.spheresweeper.ui

import android.app.Application
import android.net.Uri
import android.os.SystemClock
import android.util.Log
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshots.SnapshotStateMap
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.platform.AndroidUiDispatcher
import androidx.lifecycle.AndroidViewModel
import com.example.spheresweeper.data.GamePreferences
import com.example.spheresweeper.logic.AbandonedGame
import com.example.spheresweeper.logic.Autopilot
import com.example.spheresweeper.logic.BoardFeature
import com.example.spheresweeper.logic.BoardFeatures
import com.example.spheresweeper.logic.BoardLayout
import com.example.spheresweeper.logic.BoardSize
import com.example.spheresweeper.logic.Campaign
import com.example.spheresweeper.logic.CampaignProgress
import com.example.spheresweeper.logic.EssenceGame
import com.example.spheresweeper.logic.FreeGame
import com.example.spheresweeper.logic.FreeGameSpec
import com.example.spheresweeper.logic.FrozenPuzzle
import com.example.spheresweeper.logic.FrozenSpec
import com.example.spheresweeper.logic.GameMode
import com.example.spheresweeper.logic.GameRecord
import com.example.spheresweeper.logic.GameSnapshot
import com.example.spheresweeper.logic.GameStats
import com.example.spheresweeper.logic.GameStatus
import com.example.spheresweeper.logic.HintPicker
import com.example.spheresweeper.logic.LastGame
import com.example.spheresweeper.logic.LevelSpec
import com.example.spheresweeper.logic.MatchAction
import com.example.spheresweeper.logic.MatchEngine
import com.example.spheresweeper.logic.MatchMode
import com.example.spheresweeper.logic.MatchMoveKind
import com.example.spheresweeper.logic.MatchRules
import com.example.spheresweeper.logic.TerritoryRules
import com.example.spheresweeper.logic.WarRules
import com.example.spheresweeper.logic.MinesweeperBoard
import com.example.spheresweeper.logic.MoveResult
import com.example.spheresweeper.logic.NoGuessGenerator
import com.example.spheresweeper.logic.RecordResult
import com.example.spheresweeper.logic.SaveBackup
import com.example.spheresweeper.logic.SnapshotAction
import com.example.spheresweeper.logic.SnapshotMatch
import com.example.spheresweeper.logic.SnapshotMove
import com.example.spheresweeper.logic.SnapshotView
import com.example.spheresweeper.logic.SnapshotZombie
import com.example.spheresweeper.logic.SphereGeometry
import com.example.spheresweeper.logic.ZombiePace
import com.example.spheresweeper.logic.ZombieProgress
import com.example.spheresweeper.logic.ZombieTrail
import com.example.spheresweeper.math.Quaternion
import com.example.spheresweeper.ui.theme.GameTheme
import com.example.spheresweeper.ui.theme.GameThemes
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.ByteArrayOutputStream
import java.io.FileNotFoundException
import kotlin.math.acos
import kotlin.math.pow
import kotlin.math.sqrt

/**
 * Screens of the app. [MENU] is the home screen; [FREE_PLAY], [FROZEN], [ZOMBIE] and [MATCH] hold the
 * options and start actions of one mode each, [SETTINGS] the settings, the theme and the results backup.
 */
enum class Screen { MENU, CAMPAIGN, GAME, HOW_TO, STATS, FREE_PLAY, FROZEN, ZOMBIE, MATCH, SETTINGS }

/**
 * What the current game is played on: a free game on a [BoardSize], a fixed campaign level or a
 * match for two players. The numbers the game needs before a board exists come from here.
 */
sealed class GameConfig {
    abstract val frequency: Int

    /**
     * Mines expected before the board exists. With ocean the board puts the mine density on its real
     * land, so [MinesweeperBoard.mineCount] may differ by a few; once a board exists, it counts.
     */
    abstract val mines: Int
    abstract val lives: Int
    abstract val hints: Int

    /**
     * Free game: a new random board of [size] on every start. Whether the autopilot of the "Esencja"
     * mode plays along is the player's choice during the game ([GameViewModel.essence]).
     */
    data class Free(val size: BoardSize) : GameConfig() {
        override val frequency: Int get() = size.frequency
        override val mines: Int get() = size.expectedMines
        override val lives: Int get() = size.lives
        override val hints: Int get() = size.hints
    }

    /**
     * Frozen puzzle ("Zastygła kula") of [size]: a new puzzle of [FrozenPuzzle] on every start, with
     * the lives and hints of the size. Every number is shown from the start and no new one appears.
     * [hard] picks the hard tier ([FrozenSpec.hard]), whose puzzles need three or more numbers together.
     */
    data class Frozen(val size: BoardSize, val hard: Boolean = false) : GameConfig() {
        override val frequency: Int get() = size.frequency
        override val mines: Int get() = size.expectedMines
        override val lives: Int get() = size.lives
        override val hints: Int get() = size.hints
    }

    /** Campaign level: the same board on every start, built by [Campaign.buildLevel]. */
    data class Level(val spec: LevelSpec) : GameConfig() {
        override val frequency: Int get() = spec.frequency
        override val mines: Int get() = spec.mines
        override val lives: Int get() = spec.lives
        override val hints: Int get() = spec.hints
    }

    /**
     * Match of two players taking turns on one phone, played by [MatchEngine] on a new free-game board
     * of [size] on every start. [mode] picks the rules: a territory match ("Gra o teren") with
     * [movesPerTurn] moves per turn for both players, or a five-move war ("Wojna pięciu ruchów"), whose
     * turns [WarRules] fixes and which ignores [movesPerTurn]. A mine that goes off never ends a match,
     * so there are no lives to show; there are no hints, no timer, and matches count neither in the
     * statistics nor in the best times.
     */
    data class Match(
        val size: BoardSize,
        val movesPerTurn: Int,
        val mode: MatchMode = MatchMode.TERRITORY,
    ) : GameConfig() {
        init {
            require(movesPerTurn in MatchEngine.MIN_MOVES_PER_TURN..MatchEngine.MAX_MOVES_PER_TURN) {
                "moves per turn $movesPerTurn"
            }
        }

        /** Rules of a new match of this config. */
        fun rules(): MatchRules = when (mode) {
            MatchMode.TERRITORY -> TerritoryRules(movesPerTurn)
            MatchMode.WAR -> WarRules
        }

        override val frequency: Int get() = size.frequency

        /** A match board is mined at [FreeGame.MATCH_MINE_DENSITY], not at the free-game density. */
        override val mines: Int get() = size.expectedMinesAt(FreeGame.MATCH_MINE_DENSITY)
        override val lives: Int get() = 1
        override val hints: Int get() = 0
    }

    /**
     * Zombie pursuit ("Zombi — Pogoń"): a new free-game board of [size] on every start, chased by the
     * horde of [ZombieTrail]. Lives and hints are those of the size; a hint feeds the horde. Zombie games
     * count neither in the statistics nor in the best times, only in [ZombieProgress].
     */
    data class Zombie(val size: BoardSize) : GameConfig() {
        override val frequency: Int get() = size.frequency
        override val mines: Int get() = size.expectedMines
        override val lives: Int get() = size.lives
        override val hints: Int get() = size.hints
    }
}

/** Outcome of an export or import of results through a file; see [GameViewModel.backupResult]. */
enum class BackupResult { EXPORTED, EXPORT_FAILED, IMPORTED, IMPORT_FAILED, IMPORT_INVALID }

/**
 * Score change [points] of the move [id] of a war, or of an explosion in a territory match, scored by
 * [player]; see [GameViewModel.matchPoints].
 */
data class MatchPoints(val id: Int, val player: Int, val points: Int)

/** Data of the result card of a finished game, taken once when it ends; see [GameViewModel.gameResult]. */
sealed class GameResult {
    /** A free game or a frozen puzzle; [hardness] is that of a free game's board, 0 for a plain one. */
    data class Free(
        val won: Boolean,
        val timeMillis: Long,
        val newBest: Boolean,
        val bestMillis: Long?,
        val hardness: Int = 0,
    ) : GameResult()

    data class Level(
        val level: LevelSpec,
        val won: Boolean,
        val record: RecordResult?,
        val timeMillis: Long,
        val hasNext: Boolean,
    ) : GameResult()

    data class Match(
        val mode: MatchMode,
        val leader: Int,
        val firstScore: Int,
        val secondScore: Int,
        val unownedMines: Int,
    ) : GameResult()

    /**
     * A zombie pursuit: [overrun] when the horde caught the player, [level] the level it was played at
     * and [nextLevel] the level of the size after it.
     */
    data class Zombie(
        val won: Boolean,
        val overrun: Boolean,
        val level: Int,
        val nextLevel: Int,
        val timeMillis: Long,
    ) : GameResult()
}

/**
 * Feature cards of the current board, opened from the HUD and shown over the board one at a time:
 * [features] in order, [index] the one on screen.
 */
data class FeatureCards(val features: List<BoardFeature>, val index: Int) {
    val current: BoardFeature get() = features[index]
}

/**
 * Holds the whole game state so it survives configuration changes (device rotation):
 * current screen, board, timer, settings, best times, campaign progress and the ball orientation
 * and zoom.
 */
class GameViewModel(application: Application) : AndroidViewModel(application) {

    private val prefs = GamePreferences(application)

    // Own main-thread scope, cancelled in onCleared().
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)

    /** Geometries by subdivision frequency; free games and levels of the same frequency share one. */
    private val geometryCache = HashMap<Int, SphereGeometry>()
    private var loadJob: Job? = null
    private var tickerJob: Job? = null
    private var focusJob: Job? = null

    /** Waits [HINT_REVEAL_DELAY_MILLIS] after a hint, then reveals [pendingHintCell]; see [useHint]. */
    private var hintJob: Job? = null

    /** Covered cell a used hint points at and reveals once [hintJob] ends; -1 while no hint waits. */
    private var pendingHintCell = -1

    /** [gameId] of the game [pendingHintCell] belongs to. */
    private var pendingHintGame = -1
    private val focusRotation = Quaternion()
    private val scratch = FloatArray(3)

    /**
     * Last view of each player of a match, the orientation and the zoom their last turn ended with; both
     * hold the start view until that player's first turn ends. See [switchMatchView].
     */
    private val matchOrientations = Array(MatchEngine.PLAYERS) { Quaternion() }
    private val matchZooms = FloatArray(MatchEngine.PLAYERS) { 1f }

    /**
     * Every move of the current game that changed the board, in order. Replayed on the same board rebuilt
     * from its spec, it gives back the board on screen; see [saveGameInProgress].
     */
    private val moveLog = ArrayList<SnapshotMove>()

    /** Spec the board of the current free game or match was built from; null for a campaign level. */
    private var boardSpec: FreeGameSpec? = null

    /** True between [pauseInBackground] and [resumeFromBackground]. */
    private var inBackground = false

    /**
     * Text of the stored game that [restoreSavedGame] is loading, or null. The stored copy is removed
     * when the load starts, so a game that cannot be shown never comes back on the next start; should
     * the app stop before the load ends, [saveGameInProgress] writes this text back.
     */
    private var restoringText: String? = null

    var screen by mutableStateOf(Screen.MENU)
        private set

    /** Board size or campaign level of the current (or last) game. */
    var config by mutableStateOf<GameConfig>(GameConfig.Free(BoardSize.SMALL))
        private set

    /**
     * Seed, room count and walls of the free game on screen; [FreeGame.build] rebuilds the same board
     * from it. Null before the first free game and while a campaign level is shown.
     */
    var freeGameSpec by mutableStateOf<FreeGameSpec?>(null)
        private set

    /** Spec of the frozen puzzle on screen, for its statistics entry; null outside a frozen puzzle. */
    private var frozenSpec: FrozenSpec? = null

    var geometry by mutableStateOf<SphereGeometry?>(null)
        private set

    var board by mutableStateOf<MinesweeperBoard?>(null)
        private set

    /** Ocean, walls, portals, far cells and line cells of the current game. */
    var layout by mutableStateOf<BoardLayout?>(null)
        private set

    /** Hints the player can still use in this game. */
    var hintsLeft by mutableIntStateOf(0)
        private set

    /** Bumped after every change of the (mutable) board so Compose redraws. */
    var boardVersion by mutableIntStateOf(0)
        private set

    /**
     * False until the player's first move in this game (reveal, flag, auto flag, chord or hint). The game opens
     * on a start area already revealed, so the status is PLAYING before that; the help line stays
     * and the timer waits until the player acts.
     */
    var playerMoved by mutableStateOf(false)
        private set

    /** Identifies the current game; delayed taps from an older game are ignored. */
    var gameId by mutableIntStateOf(0)
        private set

    /** Ball orientation (model to world). Mutated in place; [viewVersion] signals changes. */
    val orientation = Quaternion()

    var viewVersion by mutableIntStateOf(0)
        private set

    var zoom by mutableFloatStateOf(1f)
        private set

    /** Elapsed whole seconds shown by the HUD. */
    var elapsedSeconds by mutableLongStateOf(0L)
        private set

    /** Final time of the finished game in milliseconds. */
    var finalTimeMillis by mutableLongStateOf(0L)
        private set

    var isNewBest by mutableStateOf(false)
        private set

    var effect by mutableStateOf(SphereEffect.NONE)
        private set

    /** System.nanoTime() when [effect] started. */
    var effectStartNanos by mutableLongStateOf(0L)
        private set

    /**
     * Cell where a [SphereEffect.MINE_HIT] goes off or a [SphereEffect.HINT] points (a covered cell the
     * hint reveals a moment later); -1 otherwise.
     */
    var effectCell by mutableIntStateOf(-1)
        private set

    /**
     * Revealed far cell whose scope the ball highlights, -1 for none. A tap on it sets it (see
     * [singleTap] and [tapImmediate]). The next move, a tap on another cell, a new board and the end
     * of the game clear it; turning and zooming the ball keep it.
     */
    var highlightCell by mutableIntStateOf(-1)
        private set

    var flagByLongPress by mutableStateOf(prefs.flagByLongPress)
        private set

    var hapticsEnabled by mutableStateOf(prefs.hapticsEnabled)
        private set

    /** Look of the game; an unknown stored identifier falls back to the default theme. */
    var theme by mutableStateOf(GameThemes.byId(prefs.themeId))
        private set

    /** Whether free games get the walls and rooms of their board size. */
    var randomWalls by mutableStateOf(prefs.randomWalls)
        private set

    /**
     * Hardness of the boards of new free games ([FreeGameSpec.hardness]), 0 for plain boards. It applies
     * to free games with and without the autopilot, on sizes with [BoardSize.supportsHard]; other sizes
     * and the other modes always get plain boards ([hardnessFor]). The menu chooses it and the choice
     * is stored.
     */
    var boardHardness by mutableIntStateOf(prefs.boardHardness)
        private set

    /**
     * Hardness of the free game on screen ([freeGameSpec]), 0 for a plain board and outside free games.
     * Its records live in their own statistics rows ([bestTimeMillis]).
     */
    val currentHardness: Int get() = freeGameSpec?.hardness ?: 0

    /**
     * Whether the free game on screen ([freeGameSpec]) has walls; the setting of new free games outside
     * free games. Boards with and without walls keep their records in rows of their own.
     */
    private val currentWalls: Boolean get() = freeGameSpec?.walls ?: randomWalls

    /**
     * Whether the autopilot of the "Esencja" mode is on: in the current free game, and at the start of
     * the next ones. Off on a new install. The menu switch and the button in the game both set it, and
     * the last choice is stored. Only free games of the sizes [EssenceGame.supports] have the autopilot.
     */
    var essence by mutableStateOf(prefs.essence)
        private set

    /**
     * Autopilot of the current free game, created with its board whether it is on or not; null in other
     * games and on sizes without the mode. It acts only while [essence] is on.
     */
    private var autopilot: Autopilot? = null

    /**
     * True once the autopilot has been on at some moment of the current game, from its start or turned
     * on later. Such a game counts as an Essence game: its result goes to the Essence statistics and
     * never to the ordinary best times, even if the autopilot is turned off again.
     */
    var autopilotUsed by mutableStateOf(false)
        private set

    /** Cell of the player's last move in the current game, the start cell before the first one. */
    private var lastMoveCell = -1

    /** True when the current game is a free game whose size has the autopilot ([EssenceGame.supports]). */
    val autopilotAvailable: Boolean
        get() = (config as? GameConfig.Free)?.let { EssenceGame.supports(it.size) } == true

    /** Cells the last autopilot run changed, glowing for a moment on the ball; null when there are none. */
    var autopilotMarks by mutableStateOf<AutopilotMarks?>(null)
        private set

    /**
     * Per-size best times of plain free games on every board, with walls or without; the statistics
     * screen shows them with the row of every board. The menu and the result card show the records of
     * the statistics rows of walls instead ([bestTimeMillis]).
     */
    val bestTimes: SnapshotStateMap<BoardSize, Long> = mutableStateMapOf<BoardSize, Long>().also {
        it.putAll(prefs.loadBestTimes())
    }

    /** Best stars per campaign level. */
    var progress by mutableStateOf(CampaignProgress.parse(prefs.campaignProgress))
        private set

    /**
     * Statistics of every finished game, won or lost; [finishGame] adds each game once, and
     * [recordAbandonedGame] a game left mid-play as lost.
     */
    var stats by mutableStateOf<GameStats>(prefs.gameStats)
        private set

    /** [gameId] of the last game added to [stats], so a game is never counted twice. */
    private var statsRecordedFor = -1

    /**
     * Loss to record for the stored free game, campaign level or frozen puzzle [restoreSavedGame] is
     * loading, when the player had moved in it; null otherwise. Leaving before the board is back counts
     * it as lost ([recordAbandonedGame]), as leaving the game itself would; its [GameRecord.finishedAt]
     * is set then. A zombie pursuit uses [restoringZombie] instead.
     */
    private var restoringLoss: GameRecord? = null

    /** Stars of the finished campaign game, for the result card; null in free games and while playing. */
    var lastRecord by mutableStateOf<RecordResult?>(null)
        private set

    /**
     * Result card data of the game or match that has just ended, taken when it ended ([resultOf]), so
     * that neither "Next level", which switches [config] and clears [lastRecord] before the next board
     * is ready, nor a recreated game screen (a rotation) changes what the card shows. Null while playing;
     * a new board ([newBoard]) or a cleared one ([clearBoard]) removes it.
     */
    var gameResult by mutableStateOf<GameResult?>(null)
        private set

    /** Features of the current board, in [BoardFeature] order; empty while no board exists. */
    var boardFeatures by mutableStateOf<List<BoardFeature>>(emptyList())
        private set

    /** Feature cards on screen, or null. While they are open the board takes no moves and the timer stands. */
    var featureCards by mutableStateOf<FeatureCards?>(null)
        private set

    /**
     * Match played on [board], or null outside a match. Created with the board, so both belong to the
     * same game; every move of a match goes through it.
     */
    var match by mutableStateOf<MatchEngine?>(null)
        private set

    /**
     * Player who has to take the phone, or -1. Set when a turn of a match ends, and when a new match
     * starts, for its first player; until [confirmHandoff] clears it the board takes no moves, so the
     * player who just moved cannot move for the next one.
     */
    var handoffTo by mutableIntStateOf(-1)
        private set

    /**
     * Player who makes the first move of the next new match ([MatchEngine.firstPlayer]): player 0 for a
     * match started from the menu ([startMatch]), and for a rematch ([restart]) the player who did not
     * start the match before it. A stored match comes back with its own first player.
     */
    private var nextMatchFirstPlayer = 0

    /**
     * Grows by one when a turn of a match ends and when the next player confirms the handoff. The
     * gesture handler ([SphereInputController]) stops a running fling and ignores the rest of a gesture
     * that began under another value, so a spin of the last player cannot turn the next player's view.
     * Read on every gesture event and inertia frame, so it is a plain field, not Compose state.
     */
    var gestureEpoch = 0
        private set

    /**
     * Score change of the last move of a war, or of the last explosion of a territory match (the mine and
     * the penalty, for the opponent), shown for a moment over the board, or null. Each move gets a new
     * [MatchPoints.id], so equal changes in a row still show one after another.
     */
    var matchPoints by mutableStateOf<MatchPoints?>(null)
        private set

    /**
     * [MatchPoints.id] of the last points the screen has shown, 0 for none. It outlives the screen's
     * composition, so a screen built again (after a rotation) does not show the same points twice.
     */
    var matchPointsShownId: Int = 0
        private set

    /** The screen has shown the points [id]; see [matchPointsShownId]. */
    fun markMatchPointsShown(id: Int) {
        matchPointsShownId = id
    }

    /** Two-player mode the menu offers for the next match: the last one chosen, stored in [prefs]. */
    var matchMode by mutableStateOf(prefs.matchMode ?: MatchMode.TERRITORY)
        private set

    /** Board size the menu offers for the next match: the last one chosen, stored in [prefs]. */
    var matchSize by mutableStateOf(prefs.matchSize ?: BoardSize.SMALL)
        private set

    /** Moves per turn the menu offers for the next match: the last number chosen, stored in [prefs]. */
    var matchMovesPerTurn by mutableIntStateOf(
        (prefs.matchMovesPerTurn ?: MatchEngine.DEFAULT_MOVES_PER_TURN)
            .coerceIn(MatchEngine.MIN_MOVES_PER_TURN, MatchEngine.MAX_MOVES_PER_TURN),
    )
        private set

    /** Board size the menu offers for the next frozen puzzle: the last one chosen, stored in [prefs]. */
    var frozenSize by mutableStateOf(prefs.frozenSize ?: BoardSize.SMALL)
        private set

    /**
     * True when the menu offers the hard tier for the next frozen puzzle ([GameConfig.Frozen.hard]): the
     * last tier chosen, stored in [prefs].
     */
    var frozenHard by mutableStateOf(prefs.frozenHard)
        private set

    /**
     * Last game started from the menu or the campaign map, which the home screen's "play again" starts
     * once more ([playAgain]); null before the first game. Stored in [prefs], so it outlives the process.
     */
    var lastGame by mutableStateOf(prefs.lastGame)
        private set

    /** Levels of the zombie pursuit per board size; [finishGame] records each zombie game once. */
    var zombieProgress by mutableStateOf(prefs.zombieProgress)
        private set

    /** Board size the menu offers for the next zombie pursuit: the last one chosen, stored in [prefs]. */
    var zombieSize by mutableStateOf(prefs.zombieSize ?: BoardSize.SMALL)
        private set

    /** Horde of the zombie pursuit on [board], or null outside one. Created with the board. */
    var zombie by mutableStateOf<ZombieTrail?>(null)
        private set

    /** Level the zombie pursuit on screen is played at. */
    var zombieLevel by mutableIntStateOf(ZombieProgress.START_LEVEL)
        private set

    /**
     * Seconds the player has before the horde overruns them if the board stays as it is
     * ([ZombieTrail.secondsToOverrun]); infinite while the horde cannot reach the last frontier cell.
     * Updated on every step of the horde.
     */
    var zombieSecondsLeft by mutableFloatStateOf(Float.POSITIVE_INFINITY)
        private set

    /**
     * True from the moment the horde overruns the player until the screen has played the explosion
     * vibration for it ([consumeZombieOverrunFeedback]). It lives here so a rotation does not play it twice.
     */
    var zombieOverrunFeedback by mutableStateOf(false)
        private set

    /** The screen has played the vibration of an overrun; see [zombieOverrunFeedback]. */
    fun consumeZombieOverrunFeedback() {
        zombieOverrunFeedback = false
    }

    /** Steps the horde every [ZOMBIE_TICK_MILLIS] while a zombie pursuit is on screen; see [setUpZombie]. */
    private var zombieJob: Job? = null

    /** Game-clock time the horde has been moved to, in milliseconds. */
    private var zombieClockMillis = 0L

    /** [gameId] of the last zombie game added to [zombieProgress], so a game is never counted twice. */
    private var zombieRecordedFor = -1

    /** Board size of the zombie pursuit on [board]; set with [zombie]. */
    private var zombieGameSize = BoardSize.SMALL

    /**
     * Board size of the stored zombie pursuit [restoreSavedGame] is loading, when the player had moved
     * in it; null otherwise. Leaving before the board is back counts it as lost ([recordAbandonedZombie]),
     * as leaving the pursuit itself would.
     */
    private var restoringZombie: BoardSize? = null

    /**
     * True when a stored zombie pursuit could not be continued (damaged, or a board this version builds
     * differently): it counts neither as won nor as lost, and the screen tells the player so until
     * [dismissZombieRestoreFailed].
     */
    var zombieRestoreFailed by mutableStateOf(false)
        private set

    /** The player has read that the stored zombie pursuit could not be continued. */
    fun dismissZombieRestoreFailed() {
        zombieRestoreFailed = false
    }

    private var timerStartRealtime = 0L

    /**
     * elapsedRealtime when the running timer was paused ([pausedForCards] or [inBackground]);
     * 0 while it is not paused.
     */
    private var pausedAtRealtime = 0L

    /** True while feature cards are open; see [openFeatureHelp]. */
    private var pausedForCards = false

    /** Current status; reading it subscribes the caller to board changes. */
    val status: GameStatus
        get() {
            boardVersion
            return board?.status ?: GameStatus.READY
        }

    /**
     * Mines minus flags, and 0 once the game is won, since every mine is then known even where no flag
     * stands; reading it subscribes the caller to board changes.
     */
    val minesRemaining: Int
        get() {
            boardVersion
            val b = board ?: return config.mines
            return if (b.status == GameStatus.WON) 0 else b.minesRemaining
        }

    /** Lives not yet lost; reading it subscribes the caller to board changes. */
    val livesLeft: Int
        get() {
            boardVersion
            return board?.livesLeft ?: config.lives
        }

    /**
     * Score of [player] in the match: cells owned plus explosion penalties won in a territory match,
     * points in a war; 0 outside a match. Reading it subscribes the caller to board changes.
     */
    fun matchScore(player: Int): Int {
        boardVersion
        return match?.score(player) ?: 0
    }

    /** Player whose turn it is in the match; reading it subscribes the caller to board changes. */
    val matchPlayer: Int
        get() {
            boardVersion
            return match?.currentPlayer ?: 0
        }

    /** Moves left in the current turn of the match; reading it subscribes the caller to board changes. */
    val matchMovesLeft: Int
        get() {
            boardVersion
            return match?.movesLeft ?: 0
        }

    /**
     * Moves of the current turn of the match ([MatchEngine.turnMoves]); reading it subscribes the caller
     * to board changes.
     */
    val matchTurnMoves: Int
        get() {
            boardVersion
            return match?.turnMoves ?: 0
        }

    /** True during a tie-break turn of a war; reading it subscribes the caller to board changes. */
    val matchTieBreak: Boolean
        get() {
            boardVersion
            return match?.isTieBreak == true
        }

    /** True once the match has ended; reading it subscribes the caller to board changes. */
    val matchOver: Boolean
        get() {
            boardVersion
            return match?.isOver == true
        }

    /**
     * True while the match waits for its first move, so the handoff panel names the player who starts;
     * reading it subscribes the caller to board changes.
     */
    val matchStarting: Boolean
        get() {
            boardVersion
            return match?.moveCount == 0
        }

    /**
     * Mines nobody found in a finished territory match, which count for nobody; 0 while the match goes
     * on, in a war and outside a match. Reading it subscribes the caller to board changes.
     */
    val matchUnownedMines: Int
        get() {
            boardVersion
            val m = match ?: return 0
            // A territory match ends with every safe cell revealed, so the cells still hidden are mines.
            return if (m.isOver && m.rules is TerritoryRules) m.hiddenCount else 0
        }

    /** Player with the higher score, -1 for equal scores ([MatchEngine.leader]); subscribes to board changes. */
    val matchLeader: Int
        get() {
            boardVersion
            return match?.leader ?: -1
        }

    /** The level after the current one if it is open, or null (free game, last level of a branch). */
    val nextLevel: LevelSpec?
        get() {
            val level = (config as? GameConfig.Level)?.spec ?: return null
            return Campaign.next(level)?.takeIf { progress.isUnlocked(it) }
        }

    // ---------------------------------------------------------------- navigation

    /**
     * Starts a free game on [size], with the autopilot on when [essence] is on and the size has it, on
     * a board of [boardHardness] when the size has hard boards.
     */
    fun startGame(size: BoardSize) {
        start(GameConfig.Free(size))
    }

    /**
     * Best time of the free games of [size] on boards of [hardness] with ([walls] true) or without
     * walls, of the "Esencja" mode when [essence]; null before the first unassisted win
     * ([GameRecord.unassisted]). [walls] defaults to the setting new free games are drawn with. Each
     * mode, hardness and walls has a row of its own in the statistics, so the records never mix; the
     * per-size [bestTimes] of every board count only in the statistics screen. Reading it subscribes the
     * caller to their changes.
     */
    fun bestTimeMillis(size: BoardSize, essence: Boolean, hardness: Int = 0, walls: Boolean = randomWalls): Long? =
        stats.freeTotals(size, essence, hardness, walls).bestTimeMillis

    /**
     * Hardness a new game of [forConfig] is drawn with: [boardHardness] for a free game of a size with
     * [BoardSize.supportsHard], 0 for every other game.
     */
    private fun hardnessFor(forConfig: GameConfig): Int =
        if (forConfig is GameConfig.Free && forConfig.size.supportsHard) boardHardness else 0

    /**
     * Starts a match of the mode, size and, for a territory match, moves per turn chosen in the menu. A
     * war keeps the config valid with the fixed [WarRules.MOVES_PER_TURN]. Player 0 starts it.
     */
    fun startMatch() {
        nextMatchFirstPlayer = 0
        val moves = when (matchMode) {
            MatchMode.TERRITORY -> matchMovesPerTurn
            MatchMode.WAR -> WarRules.MOVES_PER_TURN
        }
        start(GameConfig.Match(matchSize, moves, matchMode))
    }

    /** Starts a frozen puzzle of the size and tier chosen in the menu ([frozenSize], [frozenHard]). */
    fun startFrozen() {
        start(GameConfig.Frozen(frozenSize, frozenHard))
    }

    /** Starts a zombie pursuit on the size chosen in the menu ([zombieSize]). */
    fun startZombie() {
        start(GameConfig.Zombie(zombieSize))
    }

    /** Starts campaign [level]; a locked level is ignored. */
    fun startLevel(level: LevelSpec) {
        if (!progress.isUnlocked(level)) return
        start(GameConfig.Level(level))
    }

    /**
     * Starts the level after the current one, if it is open. The finished board stays in view until
     * the next one is ready; taps while it loads are ignored, so a double tap never skips a level.
     */
    fun startNextLevel() {
        if (loading || screen != Screen.GAME) return
        val next = nextLevel ?: return
        start(GameConfig.Level(next), keepBoard = board != null)
    }

    /**
     * Starts one more game like [lastGame], the home screen's "play again": a new board of the same size
     * and settings, or the same campaign level. The menu choices it needs (walls, hardness, the
     * "Esencja" mode, the size, tier or rules of the mode) are first set to those of the last game and
     * stored, so the game is drawn with them and the mode screens show them. A hardness or the autopilot
     * the size does not have is left as chosen. A locked or unknown level, or no last game, starts nothing.
     */
    fun playAgain() {
        when (val last = lastGame ?: return) {
            is LastGame.Free -> {
                updateRandomWalls(last.walls)
                if (last.size.supportsHard) updateBoardHardness(last.hardness)
                if (EssenceGame.supports(last.size)) updateEssence(last.essence)
                startGame(last.size)
            }
            is LastGame.Frozen -> {
                updateRandomWalls(last.walls)
                updateFrozenSize(last.size)
                updateFrozenHard(last.hard)
                startFrozen()
            }
            is LastGame.Zombie -> {
                updateRandomWalls(last.walls)
                updateZombieSize(last.size)
                startZombie()
            }
            is LastGame.Match -> {
                updateRandomWalls(last.walls)
                updateMatchMode(last.mode)
                updateMatchSize(last.size)
                if (last.mode == MatchMode.TERRITORY) updateMatchMovesPerTurn(last.movesPerTurn)
                startMatch()
            }
            is LastGame.Level -> startLevel(last.spec)
        }
    }

    /**
     * Stores [newConfig], with the walls, hardness and autopilot a new board of it is drawn with, as the
     * [lastGame]. Called before the load starts, while those settings are the ones [loadGame] reads.
     */
    private fun rememberLastGame(newConfig: GameConfig) {
        val walls = randomWalls
        val last = when (newConfig) {
            is GameConfig.Free -> LastGame.free(newConfig.size, hardnessFor(newConfig), walls, essence)
            is GameConfig.Frozen -> LastGame.Frozen(newConfig.size, newConfig.hard, walls)
            is GameConfig.Zombie -> LastGame.Zombie(newConfig.size, walls)
            is GameConfig.Match -> LastGame.Match(newConfig.size, newConfig.mode, newConfig.movesPerTurn, walls)
            is GameConfig.Level -> LastGame.Level(newConfig.spec)
        }
        lastGame = last
        prefs.lastGame = last
    }

    /**
     * Shows the game screen and loads a game for [newConfig]. With [keepBoard] the board on screen
     * stays in view until the new one is ready (see [loadGame]); a game started from the menu or the
     * campaign map clears it, since it belongs to a game the player has left. The game becomes the
     * [lastGame].
     */
    private fun start(newConfig: GameConfig, keepBoard: Boolean = false) {
        // Recorded while the config still names the game on the board.
        recordAbandonedGame()
        rememberLastGame(newConfig)
        config = newConfig
        screen = Screen.GAME
        zoom = 1f
        lastRecord = null
        loadGame(keepBoard)
    }

    /**
     * New board for the same config; a campaign level comes back exactly as it was. The current board
     * stays in view until the new one is ready. In a rematch the player who did not start the match on
     * screen starts. A game still in play after the player's first move counts as lost
     * ([recordAbandonedGame]); the game screen asks first ([leavingCountsAsLoss]). So does a stored game
     * whose board still loads ([restoringLoss], [restoringZombie]): a restart drops it for a new game.
     * Without a board or a stored game to replace, a restart while the first board loads does nothing.
     */
    fun restart() {
        if (geometry == null && restoringLoss == null && restoringZombie == null) return
        match?.let { nextMatchFirstPlayer = it.rematchFirstPlayer }
        loadGame(keepBoard = board != null)
    }

    /** True while [loadGame] builds the next game; a board still in view then takes no moves. */
    private val loading: Boolean get() = loadJob?.isActive == true

    /**
     * True when the last [loadGame] could not build a board for [config]; the game screen then shows an
     * error in place of the board, and the restart button tries again. A new load clears it.
     */
    var loadFailed by mutableStateOf(false)
        private set

    /**
     * Replaces the current game with a new one for [config], generated off the main thread. While it
     * loads, the timer stands and no move, hint or card applies.
     *
     * With [keepBoard] the board, its layout and geometry stay in view, frozen, so a quick load swaps
     * the boards without a loading text in between. Only when the load takes longer than
     * [LOADING_TEXT_DELAY_MILLIS] is the board cleared, and the game screen shows its loading text.
     * Without [keepBoard] the board is cleared at once.
     *
     * The geometry comes from [geometryCache] or is built together with the game. A newer call, or
     * leaving the game ([backToMenu], [exitGame]), cancels a load still running, and its result is
     * dropped; a result for a config that is no longer current is dropped too. When no board can be
     * built ([buildGame] gives up), the board is cleared and [loadFailed] is set instead.
     *
     * With [restore] the board is not drawn anew but rebuilt from the stored game and brought to its
     * stored state ([rebuildGame]); when that fails, the stored game is dropped and the menu opens.
     * Without it the stored game, if any, belongs to the game being replaced and is removed.
     */
    private fun loadGame(keepBoard: Boolean, restore: GameSnapshot? = null) {
        val forConfig = config
        val walls = randomWalls
        // A game that starts with the autopilot on gets a board picked for it.
        val essenceBoard = essence && autopilotAvailable
        val hardness = hardnessFor(forConfig)
        val cached = geometryCache[forConfig.frequency]
        recordAbandonedZombie()
        recordAbandonedGame()
        loadJob?.cancel()
        restoringText = null
        restoringZombie = null
        restoringLoss = null
        if (restore == null) prefs.clearSavedGame()
        cancelPendingHint()
        stopTimer()
        stopZombie()
        featureCards = null
        pausedForCards = false
        handoffTo = -1
        highlightCell = -1
        pausedAtRealtime = 0L
        loadFailed = false
        if (!keepBoard) clearBoard(cached)
        loadJob = scope.launch {
            // A child of the load: cancelled with it, or once the new game is ready.
            val slow = if (keepBoard) {
                launch {
                    delay(LOADING_TEXT_DELAY_MILLIS)
                    clearBoard(cached)
                }
            } else {
                null
            }
            // withContext drops the result once this job is cancelled, so a newer load always wins.
            val (built, game) = withContext(Dispatchers.Default) {
                ensureActive()
                val g = cached ?: SphereGeometry.build(forConfig.frequency)
                ensureActive()
                val prepared = if (restore != null) {
                    rebuildGame(g, forConfig, restore, cancelled = { !isActive })
                } else {
                    buildGame(g, forConfig, walls, essenceBoard, hardness)
                }
                g to prepared
            }
            // A load cancelled while its result was on the way back changes nothing.
            ensureActive()
            slow?.cancel()
            geometryCache[forConfig.frequency] = built
            restoringText = null
            restoringZombie = null
            restoringLoss = null
            if (config != forConfig) return@launch
            if (game != null) {
                geometry = built
                newBoard(game)
            } else if (restore != null) {
                prefs.clearSavedGame()
                clearBoard(built)
                screen = Screen.MENU
                // A pursuit that cannot go on counts for nothing; the player learns why it is gone.
                if (restore.zombie != null) zombieRestoreFailed = true
            } else {
                clearBoard(built)
                loadFailed = true
            }
        }
    }

    /**
     * The board of the stored game [saved] for [forConfig] on [g], rebuilt from its spec, frozen-puzzle
     * spec or level and brought to the stored state by replaying its moves ([GameSnapshot.replayOn]); a
     * match gets its [MatchEngine] with the replayed turns and scores, a zombie pursuit its [ZombieTrail]
     * brought back to the stored horde ([ZombieTrail.restore]). Null when the board cannot be built, is
     * not the stored one ([GameSnapshot.fingerprint]), the moves do not replay or the stored horde does
     * not fit the board. Touches no view-model state, so it
     * runs off the main thread like [buildGame]. Cancellation is passed on: [cancelled] goes to
     * [FreeGame.build] and [FrozenPuzzle.build], which stop with a [CancellationException] once it
     * returns true.
     */
    private fun rebuildGame(
        g: SphereGeometry,
        forConfig: GameConfig,
        saved: GameSnapshot,
        cancelled: () -> Boolean,
    ): PreparedGame? {
        try {
            val prepared = when (forConfig) {
                is GameConfig.Level -> {
                    val level = Campaign.buildLevel(forConfig.spec, g)
                    PreparedGame(level.layout, level.board, level.start, null)
                }
                is GameConfig.Free, is GameConfig.Match -> {
                    val spec = saved.freeGameSpec() ?: return null
                    if (spec.size.frequency != forConfig.frequency) return null
                    val game = FreeGame.build(spec, g, cancelled)
                    PreparedGame(game.layout, game.board, game.start, game.spec)
                }
                is GameConfig.Frozen -> {
                    val mode = saved.mode as? GameMode.Frozen ?: return null
                    if (mode.size != forConfig.size || mode.hard != forConfig.hard) return null
                    val puzzle = FrozenPuzzle.build(mode.spec, g, cancelled)
                    PreparedGame(puzzle.layout, puzzle.board, puzzle.focus, null, frozen = puzzle.spec)
                }
                is GameConfig.Zombie -> {
                    val spec = saved.freeGameSpec() ?: return null
                    if (saved.zombie == null || spec.size != forConfig.size) return null
                    val game = FreeGame.build(spec, g, cancelled)
                    PreparedGame(game.layout, game.board, game.start, game.spec)
                }
            }
            if (GameSnapshot.fingerprint(prepared.board) != saved.fingerprint) return null
            if (forConfig is GameConfig.Match) {
                val engine = MatchEngine(prepared.board, forConfig.rules(), saved.match?.firstPlayer ?: 0)
                if (!saved.replayOn(engine)) return null
                return PreparedGame(prepared.layout, prepared.board, prepared.start, prepared.spec, engine, saved)
            }
            if (!saved.replayOn(prepared.board)) return null
            // The horde of a pursuit comes back on the replayed board; a state that does not fit it throws.
            val savedZombie = saved.zombie
            val trail = if (forConfig is GameConfig.Zombie && savedZombie != null) {
                ZombieTrail(prepared.board, prepared.layout.links, prepared.start, savedZombie.unitsPerSecond)
                    .also { it.restore(savedZombie.trail) }
            } else {
                null
            }
            return PreparedGame(
                prepared.layout, prepared.board, prepared.start, prepared.spec, null, saved, prepared.frozen, trail,
            )
        } catch (e: CancellationException) {
            throw e
        } catch (e: RuntimeException) {
            Log.w(LOG_TAG, "stored game could not be restored for $forConfig", e)
            return null
        }
    }

    /**
     * [prepareGame] that never throws: a generator failure is retried with a fresh seed, up to
     * [LOAD_ATTEMPTS] times for a free game, a frozen puzzle or a match. A campaign level is built from
     * its own seed, so it gets one attempt. Gives null when every attempt fails. Cancellation of the
     * calling coroutine is passed on, and it is checked between attempts, so a cancelled load stops at
     * the next one. [essenceBoard] and [hardness] go to [prepareGame].
     *
     * Within an attempt the generators ask the calling coroutine's context whether it is still active
     * ([FreeGame.draw], [EssenceGame.draw], [FrozenPuzzle.draw]), so a cancelled load stops inside the
     * attempt too. The [CancellationException] they then throw is passed on, not counted as a failed
     * attempt.
     */
    private suspend fun buildGame(
        g: SphereGeometry,
        forConfig: GameConfig,
        walls: Boolean,
        essenceBoard: Boolean,
        hardness: Int,
    ): PreparedGame? {
        val attempts = if (forConfig is GameConfig.Level) 1 else LOAD_ATTEMPTS
        val context = currentCoroutineContext()
        val cancelled = { !context.isActive }
        repeat(attempts) {
            context.ensureActive()
            try {
                return prepareGame(g, forConfig, walls, essenceBoard, hardness, cancelled)
            } catch (e: CancellationException) {
                throw e
            } catch (e: RuntimeException) {
                Log.w(LOG_TAG, "board generation failed for $forConfig", e)
            }
        }
        return null
    }

    /** Removes the board from view, so the game screen shows its loading text; [g] may be null. */
    private fun clearBoard(g: SphereGeometry?) {
        geometry = g
        board = null
        layout = null
        match = null
        matchPoints = null
        matchPointsShownId = 0
        handoffTo = -1
        boardFeatures = emptyList()
        highlightCell = -1
        gameResult = null
        autopilot = null
        autopilotMarks = null
        zombie = null
    }

    fun openCampaign() {
        screen = Screen.CAMPAIGN
    }

    /** Opens the legend of cell marks and rules; back returns to the menu through [backToMenu]. */
    fun openHowTo() {
        screen = Screen.HOW_TO
    }

    /** Opens the statistics of finished games; back returns to the menu through [backToMenu]. */
    fun openStats() {
        screen = Screen.STATS
    }

    /**
     * Opens a screen reached from the home screen: a mode screen ([Screen.FREE_PLAY], [Screen.FROZEN],
     * [Screen.ZOMBIE], [Screen.MATCH]) or the settings ([Screen.SETTINGS]); back returns to the home
     * screen through [backToMenu]. Any other screen is ignored, as those have their own ways in.
     */
    fun openMenuPage(page: Screen) {
        when (page) {
            Screen.FREE_PLAY, Screen.FROZEN, Screen.ZOMBIE, Screen.MATCH, Screen.SETTINGS -> screen = page
            Screen.MENU, Screen.CAMPAIGN, Screen.GAME, Screen.HOW_TO, Screen.STATS -> Unit
        }
    }

    /** Opens the menu; a game left this way is over, so its stored copy is removed. */
    fun backToMenu() {
        leaveGame()
        screen = Screen.MENU
    }

    /**
     * Leaves the game screen for the screen of the game's mode ([exitScreenOf]): the campaign map after a
     * level, the mode screen after any other game. The stored copy of the game is removed.
     */
    fun exitGame() {
        leaveGame()
        screen = exitScreenOf(config)
    }

    /**
     * Stops everything that runs for the game on screen before another screen opens. No way leads back
     * to the game, so a paused timer is dropped too, and a later [resumeFromBackground] starts nothing.
     * Like a restart, leaving a game still in play after the player's first move counts it as lost.
     */
    private fun leaveGame() {
        recordAbandonedZombie()
        recordAbandonedGame()
        loadJob?.cancel()
        cancelPendingHint()
        stopTimer()
        stopZombie()
        pausedAtRealtime = 0L
        prefs.clearSavedGame()
    }

    /** Geometry for decorative use (menu orb); built synchronously, cheap for small sizes. */
    fun geometryFor(size: BoardSize): SphereGeometry =
        geometryCache.getOrPut(size.frequency) { SphereGeometry.build(size.frequency) }

    // ---------------------------------------------------------------- settings

    fun updateFlagByLongPress(enabled: Boolean) {
        flagByLongPress = enabled
        prefs.flagByLongPress = enabled
    }

    fun updateHapticsEnabled(enabled: Boolean) {
        hapticsEnabled = enabled
        prefs.hapticsEnabled = enabled
    }

    /** Free games started from now on are drawn with ([enabled]) or without walls and rooms. */
    fun updateRandomWalls(enabled: Boolean) {
        randomWalls = enabled
        prefs.randomWalls = enabled
    }

    /**
     * Free games started from now on get boards of [level] ([boardHardness]), 0 for plain boards; a
     * level outside 0..[BoardSize.HARD_LEVELS] is ignored. Stores the choice.
     */
    fun updateBoardHardness(level: Int) {
        if (level !in 0..BoardSize.HARD_LEVELS) return
        boardHardness = level
        prefs.boardHardness = level
    }

    /** Sets whether free games start with the autopilot of the "Esencja" mode on, and stores the choice. */
    fun updateEssence(enabled: Boolean) {
        essence = enabled
        prefs.essence = enabled
    }

    /**
     * The autopilot button of a free game: switches the autopilot off or on, for the current game and
     * as the starting state of the next ones ([updateEssence]). Turned off, it makes no further move.
     * Turned on during a game that goes on, it marks the game as an Essence game ([autopilotUsed]) and
     * at once makes the obvious moves near the player's last move, or near the start cell before the
     * first move. Moves that change the board start the timer like a player's move, so a game the
     * autopilot finishes at once never ends in no time. A board kept in view while the next one loads
     * takes no moves; the new game starts in the chosen state. While feature cards are open the button
     * is ignored, as the board takes no moves then.
     */
    fun toggleAutopilot() {
        if (featureCards != null) return
        updateEssence(!essence)
        if (!essence) return
        val b = board ?: return
        if (screen != Screen.GAME || loading || autopilot == null || b.status != GameStatus.PLAYING) return
        autopilotUsed = true
        val won = runAutopilot()
        boardVersion++
        if (won) finishGame(won = true)
    }

    fun updateTheme(value: GameTheme) {
        theme = value
        prefs.themeId = value.id
    }

    /** Two-player mode of the matches started from the menu from now on; stored for the next launch. */
    fun updateMatchMode(mode: MatchMode) {
        matchMode = mode
        prefs.matchMode = mode
    }

    /** Board size of the matches started from the menu from now on; stored for the next launch. */
    fun updateMatchSize(size: BoardSize) {
        matchSize = size
        prefs.matchSize = size
    }

    /** Board size of the frozen puzzles started from the menu from now on; stored for the next launch. */
    fun updateFrozenSize(size: BoardSize) {
        frozenSize = size
        prefs.frozenSize = size
    }

    /** Tier of the frozen puzzles started from the menu from now on: hard when [hard]; stored for the next launch. */
    fun updateFrozenHard(hard: Boolean) {
        frozenHard = hard
        prefs.frozenHard = hard
    }

    /** Board size of the zombie pursuits started from the menu from now on; stored for the next launch. */
    fun updateZombieSize(size: BoardSize) {
        zombieSize = size
        prefs.zombieSize = size
    }

    /** Moves per turn of the matches started from now on, kept within the allowed range and stored. */
    fun updateMatchMovesPerTurn(moves: Int) {
        val value = moves.coerceIn(MatchEngine.MIN_MOVES_PER_TURN, MatchEngine.MAX_MOVES_PER_TURN)
        matchMovesPerTurn = value
        prefs.matchMovesPerTurn = value
    }

    /**
     * Outcome of the last export or import ([exportResults], [importResultsFrom]) not shown yet, or null.
     * It lives here so a rotation while the file is written or read does not lose it; the menu shows it
     * once and clears it with [clearBackupResult].
     */
    var backupResult by mutableStateOf<BackupResult?>(null)
        private set

    fun clearBackupResult() {
        backupResult = null
    }

    /**
     * Writes the stored results and settings ([SaveBackup.encode]) to the file at [uri] the player picked,
     * off the main thread, then sets [backupResult]. Runs in the view model's scope, so a rotation does
     * not stop it.
     */
    fun exportResults(uri: Uri) {
        scope.launch {
            val written = withContext(Dispatchers.IO) { writeBackup(uri) }
            backupResult = if (written) BackupResult.EXPORTED else BackupResult.EXPORT_FAILED
        }
    }

    /**
     * Reads and decodes the backup file at [uri] off the main thread, joins it into the stored results
     * ([importResults]) and sets [backupResult]. Runs in the view model's scope, so a rotation does not
     * stop it.
     */
    fun importResultsFrom(uri: Uri) {
        scope.launch {
            val text = withContext(Dispatchers.IO) { readBackupText(uri) }
            val backup = if (text != null) withContext(Dispatchers.Default) { SaveBackup.decode(text) } else null
            if (backup != null) importResults(backup)
            backupResult = when {
                text == null -> BackupResult.IMPORT_FAILED
                backup == null -> BackupResult.IMPORT_INVALID
                else -> BackupResult.IMPORTED
            }
        }
    }

    /** Writes the stored results and settings to [uri]; false when the file cannot be written. Blocking. */
    private fun writeBackup(uri: Uri): Boolean = try {
        val bytes = prefs.snapshot().encode().toByteArray(Charsets.UTF_8)
        val resolver = getApplication<Application>().contentResolver
        // "wt" truncates the file, so a shorter backup leaves no tail of an older, longer one. Some
        // document providers reject that mode; they get plain "w", the default mode of openOutputStream.
        val stream = try {
            resolver.openOutputStream(uri, "wt")
        } catch (e: IllegalArgumentException) {
            resolver.openOutputStream(uri, "w")
        } catch (e: FileNotFoundException) {
            resolver.openOutputStream(uri, "w")
        } catch (e: UnsupportedOperationException) {
            resolver.openOutputStream(uri, "w")
        }
        stream?.use { it.write(bytes) }
        stream != null
    } catch (e: Exception) {
        false
    }

    /**
     * Text of the file at [uri] read as UTF-8, or null when it cannot be read or is larger than
     * [MAX_BACKUP_BYTES], which no backup reaches. Blocking.
     */
    private fun readBackupText(uri: Uri): String? = try {
        getApplication<Application>().contentResolver.openInputStream(uri)?.use { input ->
            val out = ByteArrayOutputStream()
            val buffer = ByteArray(8192)
            var tooLarge = false
            while (true) {
                val read = input.read(buffer)
                if (read < 0) break
                out.write(buffer, 0, read)
                if (out.size() > MAX_BACKUP_BYTES) {
                    tooLarge = true
                    break
                }
            }
            if (tooLarge) null else out.toString(Charsets.UTF_8.name())
        }
    } catch (e: Exception) {
        null
    }

    /**
     * Joins the results and settings read from a backup file into the stored ones ([SaveBackup.merge]),
     * stores the outcome and reloads from it every result and setting the screens show. Main thread.
     */
    fun importResults(imported: SaveBackup) {
        prefs.apply(SaveBackup.merge(prefs.snapshot(), imported))
        flagByLongPress = prefs.flagByLongPress
        hapticsEnabled = prefs.hapticsEnabled
        theme = GameThemes.byId(prefs.themeId)
        randomWalls = prefs.randomWalls
        boardHardness = prefs.boardHardness
        essence = prefs.essence
        bestTimes.clear()
        bestTimes.putAll(prefs.loadBestTimes())
        progress = CampaignProgress.parse(prefs.campaignProgress)
        stats = prefs.gameStats
        matchMode = prefs.matchMode ?: MatchMode.TERRITORY
        matchSize = prefs.matchSize ?: BoardSize.SMALL
        matchMovesPerTurn = (prefs.matchMovesPerTurn ?: MatchEngine.DEFAULT_MOVES_PER_TURN)
            .coerceIn(MatchEngine.MIN_MOVES_PER_TURN, MatchEngine.MAX_MOVES_PER_TURN)
        zombieProgress = prefs.zombieProgress
    }

    /**
     * True while a match is under way: its board is on screen, a move has been made and the match has not
     * ended yet. Leaving or restarting the game then asks for confirmation first, since the match would be
     * lost. Reading it subscribes the caller to board changes.
     */
    val matchInProgress: Boolean
        get() {
            boardVersion
            val m = match ?: return false
            return screen == Screen.GAME && board != null && !loading && playerMoved && !m.isOver
        }

    /**
     * True while leaving or restarting the single-player game on screen would count it as lost: a free
     * game, campaign level, frozen puzzle or zombie pursuit still in play after the player's first move
     * ([AbandonedGame.countsAsLoss]), or such a game restored after the end of the process while its
     * board still loads and its loss is held in [restoringLoss] or [restoringZombie]. The game screen
     * then asks for confirmation first. Reading it subscribes the caller to board changes.
     */
    val leavingCountsAsLoss: Boolean
        get() {
            boardVersion
            if (config is GameConfig.Match || screen != Screen.GAME) return false
            if (loading) return restoringLoss != null || restoringZombie != null
            val b = board ?: return false
            return AbandonedGame.countsAsLoss(
                inPlay = b.status == GameStatus.PLAYING,
                playerMoved = playerMoved,
                recorded = false,
            )
        }

    /**
     * The next player has the phone: the board of the match takes moves again. The ball stands on that
     * player's last view ([switchMatchView] has turned it there behind the panel); should anything have
     * moved it since, it is set there now, so every turn starts on the mover's own view.
     */
    fun confirmHandoff() {
        val player = handoffTo
        handoffTo = -1
        if (player < 0 || match == null) return
        gestureEpoch++
        focusJob?.cancel()
        focusJob = null
        stepView(matchOrientations[player], matchZooms[player], 1f)
    }

    // ---------------------------------------------------------------- feature cards

    /**
     * Opens the cards of every feature of the current board and pauses a running timer. Does nothing
     * when the board has no features or cards are already open. A hint still waiting to reveal its cell
     * reveals it first, so no move lands while the cards are open.
     */
    fun openFeatureHelp() {
        if (!featureHelpAvailable || loading || featureCards != null) return
        if (pendingHintCell >= 0) revealPendingHint()
        featureCards = FeatureCards(boardFeatures, 0)
        pausedForCards = true
        applyTimerPause()
    }

    /**
     * True when the feature cards can be opened: on the game screen, for a board with features. In a
     * zombie pursuit only before the first move, since the cards stop the clock and with it the horde.
     */
    val featureHelpAvailable: Boolean
        get() = screen == Screen.GAME && board != null && boardFeatures.isNotEmpty() &&
            !(config is GameConfig.Zombie && playerMoved)

    /**
     * Closes the card on screen and shows the next one. After the last card the board takes moves again
     * and a paused timer goes on, unless the app is in the background.
     */
    fun closeFeatureCard() {
        val cards = featureCards ?: return
        if (cards.index + 1 < cards.features.size) {
            featureCards = cards.copy(index = cards.index + 1)
        } else {
            featureCards = null
            pausedForCards = false
            applyTimerPause()
        }
    }

    // ---------------------------------------------------------------- view

    fun notifyOrientationChanged() {
        viewVersion++
    }

    fun updateZoom(value: Float) {
        zoom = value.coerceIn(SphereCamera.MIN_ZOOM, SphereCamera.MAX_ZOOM)
    }

    // ---------------------------------------------------------------- moves

    /**
     * Single tap in double-tap mode (delayed, or the first tap of a broken double tap). On a revealed
     * far cell it only switches the highlight of its scope on or off (see [highlightCell]). On any
     * other cell it clears the highlight and reveals the cell if it is covered; in a match the reveal
     * is a move of [matchMove]. On another revealed cell, with the autopilot on, it moves the
     * autopilot there ([steerAutopilot]); the actions follow [RevealedTapRules].
     */
    fun singleTap(cell: Int, forGame: Int): Feedback {
        val b = activeBoard(cell, forGame) ?: return Feedback.NONE
        if (b.isRevealed(cell)) {
            when (RevealedTapRules.onTap(false, isFarCell(cell), b.canChord(cell), canSteer())) {
                RevealedTapAction.HIGHLIGHT -> {
                    toggleHighlight(cell)
                    return Feedback.NONE
                }
                RevealedTapAction.STEER -> return steerAutopilot(cell)
                RevealedTapAction.CHORD, RevealedTapAction.NONE -> Unit
            }
        }
        highlightCell = -1
        match?.let { return matchMove(it, cell, MatchAction.REVEAL) }
        // The player opens the cell a hint waits to reveal: the hint has nothing left to do.
        if (cell == pendingHintCell) cancelPendingHint()
        return afterMove(cell, revealOn(b, cell), Feedback.NONE)
    }

    /**
     * Double tap: flag a covered cell, chord a revealed number. A double tap on another cell than the
     * highlighted one clears the highlight; on the highlighted cell only a chord that acts clears it.
     * In a match a double tap claims a covered cell as a mine and chords a revealed number, each as one
     * move of [matchMove].
     */
    fun doubleTap(cell: Int, forGame: Int): Feedback {
        val b = activeBoard(cell, forGame) ?: return Feedback.NONE
        if (cell != highlightCell) highlightCell = -1
        match?.let {
            return matchMove(it, cell, if (b.isRevealed(cell)) MatchAction.CHORD else MatchAction.CLAIM)
        }
        return if (b.isRevealed(cell)) chordOn(b, cell) else toggleFlagOn(b, cell)
    }

    /**
     * Long press, in both modes. On a revealed number it flags every covered cell of its scope when
     * they must all be mines ([MinesweeperBoard.autoFlagCells]); otherwise nothing changes and the
     * result is [Feedback.REJECT], also for a closed lock. A revealed 0 is ignored without feedback.
     * On a covered cell it toggles the flag in long-press mode and does nothing in double-tap mode.
     * In a match the same gestures claim instead of flagging, each as one move of [matchMove]: all the
     * mines a revealed number proves ([MatchEngine.autoClaim]), or a covered cell in long-press mode.
     */
    fun longPress(cell: Int, forGame: Int): Feedback {
        val b = activeBoard(cell, forGame) ?: return Feedback.NONE
        match?.let {
            if (b.isRevealed(cell)) {
                if (b.isLockOpen(cell) && b.adjacentMines(cell) == 0) return Feedback.NONE
                return matchMove(it, cell, MatchAction.AUTO_CLAIM, ignored = Feedback.REJECT)
            }
            return if (flagByLongPress) matchMove(it, cell, MatchAction.CLAIM) else Feedback.NONE
        }
        if (b.isRevealed(cell)) return autoFlagOn(b, cell)
        return if (flagByLongPress) toggleFlagOn(b, cell) else Feedback.NONE
    }

    /**
     * Immediate tap in long-press mode: reveal a covered cell, chord a revealed number.
     *
     * A revealed far cell chords only when the chord would reveal something ([MinesweeperBoard.canChord]:
     * as many known mines in its scope as its number and at least one covered cell without a flag).
     * Otherwise the tap switches the highlight of its scope on or off, like [singleTap] does. A tap on
     * any other cell clears the highlight. In a match the reveal and the chord are each one move of
     * [matchMove]. On another revealed cell that cannot chord, with the autopilot on, the tap moves the
     * autopilot there ([steerAutopilot]); the actions follow [RevealedTapRules].
     */
    fun tapImmediate(cell: Int, forGame: Int): Feedback {
        val b = activeBoard(cell, forGame) ?: return Feedback.NONE
        if (b.isRevealed(cell)) {
            when (RevealedTapRules.onTap(true, isFarCell(cell), b.canChord(cell), canSteer())) {
                RevealedTapAction.HIGHLIGHT -> {
                    toggleHighlight(cell)
                    return Feedback.NONE
                }
                RevealedTapAction.STEER -> return steerAutopilot(cell)
                RevealedTapAction.CHORD, RevealedTapAction.NONE -> Unit
            }
        }
        if (cell != highlightCell) highlightCell = -1
        match?.let {
            return matchMove(it, cell, if (b.isRevealed(cell)) MatchAction.CHORD else MatchAction.REVEAL)
        }
        if (b.isRevealed(cell)) return chordOn(b, cell)
        // The player opens the cell a hint waits to reveal: the hint has nothing left to do.
        if (cell == pendingHintCell) cancelPendingHint()
        return afterMove(cell, revealOn(b, cell), Feedback.NONE)
    }

    /**
     * Shows the player a safe cell, chosen by [HintPicker], and then opens it: a flag on a safe cell
     * first, so a wrong flag is always pointed out, otherwise a covered safe cell, preferring cells next
     * to the revealed area and close to the front of the ball.
     *
     * The press spends the hint and counts as the player's move (it starts the timer). A picked flag is
     * removed at once. The ball turns so the cell faces the player, and the hint rings play on the cell
     * while it is still covered, so they point at the cell to open, not at a cleared one. The cell is
     * revealed [HINT_REVEAL_DELAY_MILLIS] later by [revealPendingHint].
     *
     * While the hint waits, another press of the hint button is ignored. A tap that reveals the same
     * cell opens it at once and drops the wait ([singleTap], [tapImmediate]); any other move is played
     * as usual, and the cell is still revealed afterwards unless the game is over by then or the cell
     * got revealed or flagged meanwhile. A new board, a restart or leaving the game drops the wait
     * ([cancelPendingHint]). Matches have no hints.
     */
    fun useHint(): Feedback {
        val b = board ?: return Feedback.NONE
        val g = geometry ?: return Feedback.NONE
        if (screen != Screen.GAME || b.status != GameStatus.PLAYING || hintsLeft <= 0) return Feedback.NONE
        if (loading || featureCards != null || match != null || pendingHintCell >= 0) return Feedback.NONE
        val cell = HintPicker.pick(b, g.neighbors, layout?.portalMask()) { facing(g, it) }
        if (cell < 0) return Feedback.NONE
        hintsLeft--
        // In a zombie pursuit every hint feeds the horde.
        zombie?.boost(ZombieTrail.HINT_UNITS)
        if (b.isFlagged(cell) && b.toggleFlag(cell)) logMove(SnapshotAction.FLAG, cell)
        onPlayerMove(cell)
        boardVersion++
        startEffect(SphereEffect.HINT, cell)
        focusOn(g, cell)
        pendingHintCell = cell
        pendingHintGame = gameId
        hintJob = scope.launch {
            delay(HINT_REVEAL_DELAY_MILLIS)
            // Cleared first, so revealPendingHint does not cancel the job it runs in.
            hintJob = null
            revealPendingHint()
        }
        return Feedback.CHORD
    }

    /**
     * Reveals the cell a hint waits on ([pendingHintCell]) and ends the wait. The cell is checked again
     * first: nothing happens when the game is no longer the one of the hint, is loading or over, or the
     * cell is no longer covered, is flagged or is a mine.
     */
    private fun revealPendingHint(): Feedback {
        val cell = pendingHintCell
        val forGame = pendingHintGame
        cancelPendingHint()
        val b = board ?: return Feedback.NONE
        if (cell < 0 || cell >= b.cellCount || screen != Screen.GAME || forGame != gameId) return Feedback.NONE
        if (loading || match != null || b.status != GameStatus.PLAYING) return Feedback.NONE
        if (!b.isPresent(cell) || b.isRevealed(cell) || b.isFlagged(cell) || b.isMine(cell)) return Feedback.NONE
        return afterMove(cell, revealOn(b, cell), Feedback.CHORD)
    }

    /** Drops a hint that still waits to reveal its cell; the hint stays spent. */
    private fun cancelPendingHint() {
        hintJob?.cancel()
        hintJob = null
        pendingHintCell = -1
        pendingHintGame = -1
    }

    /** How much [cell] faces the viewer in the current [orientation], in -1..1. */
    private fun facing(g: SphereGeometry, cell: Int): Float {
        orientation.rotate(g.centers[cell * 3], g.centers[cell * 3 + 1], g.centers[cell * 3 + 2], scratch)
        return scratch[2]
    }

    /**
     * Turns the ball so that [cell] ends up in the middle of the view: over [FOCUS_MILLIS], or at once
     * when [animate] is false. The animated turn skips cells already near the middle.
     */
    private fun focusOn(g: SphereGeometry, cell: Int, animate: Boolean = true) {
        orientation.rotate(g.centers[cell * 3], g.centers[cell * 3 + 1], g.centers[cell * 3 + 2], scratch)
        val px = scratch[0]
        val py = scratch[1]
        val pz = scratch[2].coerceIn(-1f, 1f)
        val total = acos(pz)
        if (animate && total < FOCUS_MIN_ANGLE) return
        // Axis p x (0, 0, 1); for a cell straight behind the ball any axis in the screen plane works.
        var ax = py
        var ay = -px
        if (sqrt(ax * ax + ay * ay) < 1e-4f) {
            ax = 1f
            ay = 0f
        }
        focusJob?.cancel()
        focusJob = null
        if (!animate) {
            focusRotation.setFromAxisAngle(ax, ay, 0f, total)
            orientation.preMultiply(focusRotation).normalize()
            notifyOrientationChanged()
            return
        }
        // Paced by the display's frame clock, one step per frame.
        focusJob = scope.launch(AndroidUiDispatcher.Main) {
            val start = withFrameNanos { it }
            var frame = start
            var done = 0f
            while (true) {
                val t = ((frame - start) / NANOS_PER_MILLI / FOCUS_MILLIS).coerceIn(0f, 1f)
                val eased = 1f - (1f - t) * (1f - t) * (1f - t)
                val step = total * eased - done
                done += step
                focusRotation.setFromAxisAngle(ax, ay, 0f, step)
                orientation.preMultiply(focusRotation).normalize()
                notifyOrientationChanged()
                if (t >= 1f) break
                frame = withFrameNanos { it }
            }
        }
    }

    /**
     * The board a move on [cell] applies to, or null when the move must be ignored: another screen or
     * game, a board kept in view while the next one loads, a finished game or match, open feature cards,
     * a match waiting for the next player ([handoffTo]), or a cell that is not in play (out of range or
     * ocean).
     */
    private fun activeBoard(cell: Int, forGame: Int): MinesweeperBoard? {
        val b = board ?: return null
        if (screen != Screen.GAME || forGame != gameId || loading || featureCards != null) return null
        if (handoffTo >= 0) return null
        if (cell < 0 || cell >= b.cellCount || !b.isPresent(cell)) return null
        val m = match
        if (m != null) return if (m.isOver) null else b
        if (b.status == GameStatus.WON || b.status == GameStatus.LOST) return null
        return b
    }

    /**
     * One move of match [m]: [action] on [cell] (a reveal, a claim of a mine, a chord or an auto claim).
     * A move that does not apply changes nothing and gives [ignored]. A mine that goes off shakes the
     * ball; the move that ends the match starts the confetti. In a war the points of the move go to
     * [matchPoints], in a territory match those of an explosion only. After the move that ends a turn the
     * board waits behind the handoff panel for the next player ([handoffTo]), and the ball turns to that
     * player's last view ([switchMatchView]). Moves of a match never start the timer, and a match never
     * reaches [finishGame], so lives, hints, best times and statistics take no part.
     */
    private fun matchMove(m: MatchEngine, cell: Int, action: MatchAction, ignored: Feedback = Feedback.NONE): Feedback {
        val move = when (action) {
            MatchAction.REVEAL -> m.reveal(cell)
            MatchAction.CLAIM -> m.claim(cell)
            MatchAction.CHORD -> m.chord(cell)
            MatchAction.AUTO_CLAIM -> m.autoClaim(cell)
        }
        if (move.kind == MatchMoveKind.IGNORED) return ignored
        logMove(SnapshotAction.of(action), cell)
        highlightCell = -1
        playerMoved = true
        // In a territory match only an explosion shows its points, the mine and the penalty of the opponent.
        if (m.rules is WarRules || move.kind == MatchMoveKind.EXPLOSION) {
            matchPoints = MatchPoints((matchPoints?.id ?: 0) + 1, move.gainer, move.points)
        }
        boardVersion++
        if (move.kind == MatchMoveKind.EXPLOSION) startEffect(SphereEffect.MINE_HIT, cell)
        if (move.matchOver) {
            // A finished match is not continued after a restart of the app.
            prefs.clearSavedGame()
            startEffect(SphereEffect.WIN, -1)
            gameResult = resultOf(won = false)
        } else if (move.turnEnded) {
            handoffTo = m.currentPlayer
            gestureEpoch++
            switchMatchView(from = move.mover, to = m.currentPlayer)
        }
        return when (move.kind) {
            MatchMoveKind.EXPLOSION -> Feedback.EXPLOSION
            MatchMoveKind.MINE_FOUND -> Feedback.FLAG
            MatchMoveKind.WRONG_CLAIM -> Feedback.REJECT
            MatchMoveKind.REVEAL -> if (action == MatchAction.CHORD) Feedback.CHORD else Feedback.NONE
            MatchMoveKind.IGNORED -> ignored
        }
    }

    /**
     * Keeps the view of player [from], whose turn has just ended, and turns the ball to the last view of
     * player [to] over [VIEW_TURN_MILLIS]. The turn runs while the handoff panel is up: the board shows
     * through its scrim, so the players see where the next turn starts, and the turn is over before the
     * panel takes taps (it ignores them for its first 500 ms), so no move is made on a moving ball.
     */
    private fun switchMatchView(from: Int, to: Int) {
        focusJob?.cancel()
        focusJob = null
        matchOrientations[from].set(orientation)
        matchZooms[from] = zoom
        val target = matchOrientations[to]
        val targetZoom = matchZooms[to]
        // Paced by the display's frame clock, one step per frame.
        focusJob = scope.launch(AndroidUiDispatcher.Main) {
            val start = withFrameNanos { it }
            var frame = start
            var done = 0f
            while (true) {
                val t = ((frame - start) / NANOS_PER_MILLI / VIEW_TURN_MILLIS).coerceIn(0f, 1f)
                val eased = 1f - (1f - t) * (1f - t) * (1f - t)
                // Share of the rest of the way this frame covers; the last frame lands on the view exactly.
                val share = if (eased >= 1f) 1f else (eased - done) / (1f - done)
                done = eased
                stepView(target, targetZoom, share)
                if (t >= 1f) break
                frame = withFrameNanos { it }
            }
        }
    }

    /**
     * Turns and zooms the ball [share] (0..1) of the way from the current view to [target] at
     * [targetZoom], along the shortest turn; a share of 1 sets that view exactly. Each step measures
     * the rest of the way afresh, so a turn of the ball by touch meanwhile cannot make it miss the view.
     */
    private fun stepView(target: Quaternion, targetZoom: Float, share: Float) {
        if (share >= 1f) {
            orientation.set(target)
            zoom = targetZoom
            notifyOrientationChanged()
            return
        }
        // Rotation from the current orientation to the target: target * conjugate(orientation).
        val rest = focusRotation.set(orientation.w, -orientation.x, -orientation.y, -orientation.z)
        rest.setMultiply(target, rest)
        // q and -q are the same rotation; the one with w >= 0 is the shorter turn.
        if (rest.w < 0f) rest.set(-rest.w, -rest.x, -rest.y, -rest.z)
        val angle = 2f * acos(rest.w.coerceIn(-1f, 1f))
        rest.setFromAxisAngle(rest.x, rest.y, rest.z, angle * share)
        orientation.preMultiply(rest).normalize()
        zoom *= (targetZoom / zoom).pow(share)
        notifyOrientationChanged()
    }

    private fun toggleFlagOn(b: MinesweeperBoard, cell: Int): Feedback {
        if (!b.toggleFlag(cell)) return Feedback.NONE
        logMove(SnapshotAction.FLAG, cell)
        onPlayerMove(cell)
        afterPlayerFlags()
        return Feedback.FLAG
    }

    /** Flags the cells [MinesweeperBoard.autoFlagCells] finds around the revealed [cell]; see [longPress]. */
    private fun autoFlagOn(b: MinesweeperBoard, cell: Int): Feedback {
        // A silent cell always gets REJECT, so the feedback never tells whether its hidden number is 0.
        if (b.showsNumber(cell) && b.adjacentMines(cell) == 0) return Feedback.NONE
        val cells = b.autoFlagCells(cell)
        if (cells == null || cells.isEmpty()) return Feedback.REJECT
        for (target in cells) {
            if (b.toggleFlag(target)) logMove(SnapshotAction.FLAG, target)
        }
        onPlayerMove(cell)
        afterPlayerFlags()
        return Feedback.FLAG
    }

    /**
     * After the player has changed flags: the autopilot of the "Esencja" mode goes on from a flag the
     * shown numbers prove, and may finish the board.
     */
    private fun afterPlayerFlags() {
        val won = runAutopilot()
        boardVersion++
        if (won) finishGame(won = true)
    }

    /**
     * Runs the autopilot of the "Esencja" mode around the player's last move ([lastMoveCell]), if the
     * game has one and it is on ([essence]), and lets the cells it changed glow ([autopilotMarks]). Its
     * reveals and flags go to [moveLog] like the player's, so a stored game replays them. A run that
     * changes the board starts a timer that does not run yet, as a player's move does, unless
     * [startsTimer] is false (the opening run of a new board). With [markAnchor] the cell of
     * [lastMoveCell] glows too, also when the run changes nothing. Returns true when it finished the
     * board; the caller then ends the game ([finishGame]). The caller bumps [boardVersion].
     */
    private fun runAutopilot(startsTimer: Boolean = true, markAnchor: Boolean = false): Boolean {
        if (!essence) return false
        val pilot = autopilot ?: return false
        val b = board ?: return false
        if (lastMoveCell !in 0 until b.cellCount) return false
        val run = pilot.run(lastMoveCell)
        val anchor = if (markAnchor) lastMoveCell else -1
        if (run.result == MoveResult.NOTHING) {
            if (markAnchor) autopilotMarks = AutopilotMarks(run, b.cellCount, System.nanoTime(), anchor)
            return false
        }
        moveLog.addAll(run.moves)
        autopilotMarks = AutopilotMarks(run, b.cellCount, System.nanoTime(), anchor)
        if (startsTimer && timerStartRealtime == 0L) startTimer()
        return run.result == MoveResult.WON
    }

    /** True when a tap on a revealed cell may move the autopilot: it is on in the current game. */
    private fun canSteer(): Boolean = essence && autopilot != null && match == null

    /**
     * Moves the autopilot of the "Esencja" mode to the revealed [cell] ([lastMoveCell]) and runs it
     * from there at once, for a tap on a revealed cell that has no other action ([RevealedTapRules]).
     * The cell glows briefly with the cells the run changed ([autopilotMarks]). Moving the autopilot is
     * no move of the player: when the run changes nothing, only the autopilot's range moves, the timer
     * does not start and the game does not count as moved in ([playerMoved]). A run that changes the
     * board counts as the player's move on [cell] ([onPlayerMove]), since the player chose where it
     * played; one that finishes the board ends the game. Clears the highlight, as a tap on any other
     * cell does.
     */
    private fun steerAutopilot(cell: Int): Feedback {
        highlightCell = -1
        lastMoveCell = cell
        val logged = moveLog.size
        val won = runAutopilot(markAnchor = true)
        if (moveLog.size > logged) onPlayerMove(cell)
        boardVersion++
        if (won) finishGame(won = true)
        return Feedback.NONE
    }

    /** True for a far cell that shows its number; a silent cell of a frozen puzzle has no scope to show. */
    private fun isFarCell(cell: Int): Boolean = layout?.isFar(cell) == true && board?.isSilent(cell) != true

    /** Highlights the scope of the far [cell], or clears the highlight when it is already on [cell]. */
    private fun toggleHighlight(cell: Int) {
        highlightCell = if (highlightCell == cell) -1 else cell
    }

    private fun chordOn(b: MinesweeperBoard, cell: Int): Feedback {
        if (!b.canChord(cell)) return Feedback.NONE
        val result = b.chord(cell)
        if (result != MoveResult.NOTHING) logMove(SnapshotAction.CHORD, cell)
        return afterMove(cell, result, Feedback.CHORD)
    }

    /** Reveals [cell] on [b] and adds the reveal to [moveLog] when it changed the board. */
    private fun revealOn(b: MinesweeperBoard, cell: Int): MoveResult {
        val result = b.reveal(cell)
        if (result != MoveResult.NOTHING) logMove(SnapshotAction.REVEAL, cell)
        return result
    }

    /** Adds a move that changed the board of the current game to [moveLog]. */
    private fun logMove(action: SnapshotAction, cell: Int) {
        moveLog.add(SnapshotMove(action, cell))
    }

    private fun afterMove(cell: Int, result: MoveResult, success: Feedback): Feedback {
        if (result == MoveResult.NOTHING) return Feedback.NONE
        val b = board
        onPlayerMove(cell)
        // In the "Esencja" mode the autopilot answers every move after which the game goes on.
        val goesOn = result == MoveResult.REVEALED || result == MoveResult.MINE_HIT
        val outcome = if (goesOn && runAutopilot()) MoveResult.WON else result
        boardVersion++
        return when (outcome) {
            MoveResult.NOTHING -> Feedback.NONE
            MoveResult.REVEALED -> success
            MoveResult.MINE_HIT -> {
                startEffect(SphereEffect.MINE_HIT, b?.lastDetonatedCell ?: -1)
                Feedback.EXPLOSION
            }
            MoveResult.WON -> {
                finishGame(won = true)
                success
            }
            MoveResult.LOST -> {
                finishGame(won = false)
                Feedback.EXPLOSION
            }
        }
    }

    /**
     * Marks that the player has acted in this game, on [cell], where the autopilot's range is centred
     * next ([lastMoveCell]). The first move starts the timer; every move clears the highlight.
     */
    private fun onPlayerMove(cell: Int) {
        lastMoveCell = cell
        highlightCell = -1
        playerMoved = true
        if (timerStartRealtime == 0L) startTimer()
    }

    // ---------------------------------------------------------------- lifecycle of a game

    /**
     * Board features and a board already opened at [start], ready to be shown. [spec] is the spec of a
     * free game or a match, null for a campaign level and a frozen puzzle. [frozen] is the spec of a
     * frozen puzzle, whose [start] is only the cell the view turns to. A game rebuilt from a stored one
     * ([rebuildGame]) carries that stored game in [restored], its board already brought to the stored
     * state and, for a match, the [match] that replayed its moves, for a zombie pursuit the horde
     * ([zombie]) brought back to the stored one.
     */
    private class PreparedGame(
        val layout: BoardLayout,
        val board: MinesweeperBoard,
        val start: Int,
        val spec: FreeGameSpec?,
        val match: MatchEngine? = null,
        val restored: GameSnapshot? = null,
        val frozen: FrozenSpec? = null,
        val zombie: ZombieTrail? = null,
    )

    /**
     * Builds a game for [forConfig] on [g] (which has its frequency) without touching view-model
     * state, so it can run on any thread. Mines come from [NoGuessGenerator], which guarantees that
     * the whole board can be solved from the start cell by logic alone, and the start cell is revealed
     * right away. A free game draws a new board from a fresh seed every time ([FreeGame.draw]), with
     * the ocean, portals and locks of its [BoardSize] and, when [walls] is true, its walls and rooms.
     * With [hardness] above 0 (only for a free game of a size with hard boards, see [hardnessFor]) every
     * such draw is a hard board of that level. A free game that starts with the autopilot of the
     * "Esencja" mode on ([essenceBoard]) picks its board with [EssenceGame.draw] among such draws, hard
     * ones included, so the autopilot leaves the player decisions on either. A match draws its board the
     * same way at [FreeGame.MATCH_MINE_DENSITY]; its spec serves only to store the match in progress,
     * since matches are not recorded. A level is built from its own seed and ignores [walls]. A frozen
     * puzzle draws a new puzzle every time ([FrozenPuzzle.draw]), with walls when [walls] is true.
     * [cancelled] goes to [FreeGame.draw], [EssenceGame.draw] and [FrozenPuzzle.draw], which throw a
     * [CancellationException] once it returns true.
     */
    private fun prepareGame(
        g: SphereGeometry,
        forConfig: GameConfig,
        walls: Boolean,
        essenceBoard: Boolean,
        hardness: Int,
        cancelled: () -> Boolean,
    ): PreparedGame = when (forConfig) {
        is GameConfig.Free -> {
            val game = if (essenceBoard) {
                EssenceGame.draw(g, forConfig.size, walls, cancelled = cancelled, hardness = hardness)
            } else {
                FreeGame.draw(g, forConfig.size, walls, cancelled = cancelled, hardness = hardness)
            }
            PreparedGame(game.layout, game.board, game.start, game.spec)
        }
        is GameConfig.Match -> {
            val game = FreeGame.draw(
                g, forConfig.size, walls, mineDensity = FreeGame.MATCH_MINE_DENSITY, cancelled = cancelled,
            )
            PreparedGame(game.layout, game.board, game.start, game.spec)
        }
        is GameConfig.Level -> {
            val level = Campaign.buildLevel(forConfig.spec, g)
            PreparedGame(level.layout, level.board, level.start, null)
        }
        is GameConfig.Frozen -> {
            val puzzle = FrozenPuzzle.draw(g, forConfig.size, walls, cancelled = cancelled, hard = forConfig.hard)
            PreparedGame(puzzle.layout, puzzle.board, puzzle.focus, null, frozen = puzzle.spec)
        }
        // Drawn like a free game. Its spec serves only to store the pursuit in progress, since zombie
        // games are not recorded in the statistics ([newBoard] keeps it out of [freeGameSpec]).
        is GameConfig.Zombie -> {
            val game = FreeGame.draw(g, forConfig.size, walls, cancelled = cancelled)
            PreparedGame(game.layout, game.board, game.start, game.spec)
        }
    }

    /**
     * Shows [game], built off the main thread by [loadGame] for the current [geometry] and [config].
     * Board and [gameId] change together, so moves meant for the old board are ignored. The ball
     * turns at once so the start cell faces the player; the board takes moves straight away. The start
     * cell gets no pulse: the expanding rings belong to [useHint] alone, so they never mark a revealed
     * cell the player did not ask a hint for. Any effect left from the previous board stops. For a match
     * the board comes with a new [MatchEngine], started by [nextMatchFirstPlayer] (the handoff panel names
     * that player before the first move), at the default zoom; this start view becomes the last view of
     * both players, so each player's first turn starts from it and no view of an earlier match is kept.
     * A game rebuilt from a stored one continues where it was stored ([continueRestored]).
     */
    private fun newBoard(game: PreparedGame) {
        val g = geometry ?: return
        stopTimer()
        timerStartRealtime = 0L
        elapsedSeconds = 0L
        finalTimeMillis = 0L
        isNewBest = false
        lastRecord = null
        gameResult = null
        playerMoved = false
        hintsLeft = config.hints
        layout = game.layout
        board = game.board
        val current = config
        match = game.match
            ?: if (current is GameConfig.Match) MatchEngine(game.board, current.rules(), nextMatchFirstPlayer) else null
        autopilot = if (autopilotAvailable) Autopilot(game.board, game.layout.links) else null
        // A stored Essence game stays one; any game whose autopilot is on now is one too.
        val restoredEssence = (game.restored?.mode as? GameMode.Free)?.essence == true
        autopilotUsed = autopilot != null && (essence || restoredEssence)
        lastMoveCell = game.start
        autopilotMarks = null
        matchPoints = null
        matchPointsShownId = 0
        handoffTo = -1
        freeGameSpec = if (current is GameConfig.Free) game.spec else null
        boardSpec = game.spec
        frozenSpec = game.frozen
        moveLog.clear()
        highlightCell = -1
        pausedAtRealtime = 0L
        boardFeatures = BoardFeatures.of(game.layout, game.board).toList()
        featureCards = null
        pausedForCards = false
        gameId++
        boardVersion++
        focusOn(g, game.start, animate = false)
        val newMatch = match
        if (newMatch != null) {
            zoom = 1f
            for (player in 0 until MatchEngine.PLAYERS) {
                matchOrientations[player].set(orientation)
                matchZooms[player] = zoom
            }
            // A new match opens with the handoff panel for its first player; a stored one restores its own.
            if (game.restored == null) {
                handoffTo = newMatch.currentPlayer
                gestureEpoch++
            }
        }
        startEffect(SphereEffect.NONE, -1)
        val restored = game.restored
        var openingWon = false
        if (restored != null) {
            // The stored moves, the autopilot's among them, are already on the board. The autopilot learns
            // which cells it has flagged once, so it never flags again one the player took a flag off.
            autopilot?.restoreFlags(restored.moves)
            continueRestored(restored)
        } else if (autopilotUsed) {
            // When on, the autopilot of the "Esencja" mode makes the obvious moves near the start cell
            // before the player's first move, so the timer does not run for them. EssenceGame.draw leaves
            // the player at least one move the autopilot cannot make; a board drawn without it (the
            // autopilot turned on while the board loaded) may be finished by this run, and then ends here.
            openingWon = runAutopilot(startsTimer = false)
            boardVersion++
        }
        setUpZombie(game)
        if (openingWon) finishGame(won = true)
    }

    /**
     * Brings the view model to the stored game [saved], whose board [newBoard] has just shown: its moves
     * become the start of [moveLog], and the hints left, the first-move state, the views and, in a match,
     * the handoff come back. A single-player game whose timer was running (a stored time above 0, or a
     * move of the player) goes on with the stored time, as after a return from the background; while
     * the app is still in the background the timer waits for [resumeFromBackground].
     */
    private fun continueRestored(saved: GameSnapshot) {
        moveLog.addAll(saved.moves)
        hintsLeft = saved.hintsLeft.coerceAtMost(config.hints)
        playerMoved = saved.playerMoved
        setView(orientation, saved.view)
        zoom = saved.view.zoom.coerceIn(SphereCamera.MIN_ZOOM, SphereCamera.MAX_ZOOM)
        val m = match
        val savedMatch = saved.match
        if (m != null && savedMatch != null) {
            for (player in 0 until MatchEngine.PLAYERS) {
                val playerView = savedMatch.playerViews[player]
                setView(matchOrientations[player], playerView)
                matchZooms[player] = playerView.zoom.coerceIn(SphereCamera.MIN_ZOOM, SphereCamera.MAX_ZOOM)
            }
            if (savedMatch.handoffPending) {
                handoffTo = m.currentPlayer
                gestureEpoch++
                stepView(matchOrientations[m.currentPlayer], matchZooms[m.currentPlayer], 1f)
            }
        } else if (m == null && (saved.playerMoved || saved.elapsedMillis > 0L)) {
            // The timer ran when the game was stored: the player had moved, or the autopilot had.
            val now = SystemClock.elapsedRealtime()
            // 0 stands for a timer that has not started, so a start that would land on it moves 1 ms earlier.
            val start = now - saved.elapsedMillis
            timerStartRealtime = if (start == 0L) -1L else start
            elapsedSeconds = saved.elapsedMillis / 1000L
            if (inBackground) {
                pausedAtRealtime = now
            } else {
                launchTicker()
            }
        }
        notifyOrientationChanged()
    }

    /** Sets [target] to the orientation of [view], normalised. */
    private fun setView(target: Quaternion, view: SnapshotView) {
        target.set(view.w, view.x, view.y, view.z).normalize()
    }

    private fun viewOf(q: Quaternion, viewZoom: Float): SnapshotView = SnapshotView(q.w, q.x, q.y, q.z, viewZoom)

    /**
     * The current game as a [GameSnapshot], or null when there is nothing to keep: another screen, a
     * board still loading or missing, a finished game or match, or a board this version cannot rebuild
     * from what it would store (an unknown level, a free-game spec the snapshot does not reproduce). A
     * free game stores whether it is an Essence game ([autopilotUsed]) in its mode; the autopilot's own on
     * state is the stored [essence] setting, and its moves are in [moveLog]. A frozen puzzle stores its
     * [FrozenSpec].
     *
     * A zombie pursuit stores its board like a free game and its horde as it stands ([SnapshotZombie]):
     * the level, the speed, the game-clock time the horde has been moved to ([zombieClockMillis]) and
     * [ZombieTrail.state]. The horde only moves on [zombieTick], so the pursuit goes on from exactly here.
     */
    private fun currentSnapshot(): GameSnapshot? {
        if (screen != Screen.GAME || loading) return null
        val b = board ?: return null
        val m = match
        if (m != null) {
            if (m.isOver) return null
        } else if (b.status != GameStatus.PLAYING) {
            return null
        }
        val current = config
        val spec = boardSpec
        val mode: GameMode = when (current) {
            is GameConfig.Level -> {
                if (Campaign.byId(current.spec.id) == null) return null
                GameMode.Level(current.spec.id)
            }
            is GameConfig.Free -> {
                if (spec == null) return null
                GameSnapshot.modeOf(spec).copy(essence = autopilotUsed)
            }
            is GameConfig.Match -> {
                if (spec == null) return null
                GameSnapshot.modeOf(spec)
            }
            is GameConfig.Frozen -> {
                val frozen = frozenSpec?.takeIf { it.size == current.size && it.hard == current.hard } ?: return null
                GameMode.Frozen.of(frozen)
            }
            is GameConfig.Zombie -> {
                if (spec == null) return null
                GameSnapshot.modeOf(spec)
            }
        }
        val savedZombie = if (current is GameConfig.Zombie) {
            val trail = zombie ?: return null
            if (trail.isOverrun) return null
            SnapshotZombie(zombieLevel, trail.unitsPerSecond, zombieClockMillis, trail.state())
        } else {
            null
        }
        val savedMatch = if (current is GameConfig.Match && m != null) {
            SnapshotMatch(
                mode = current.mode,
                movesPerTurn = current.movesPerTurn,
                handoffPending = handoffTo >= 0,
                playerViews = (0 until MatchEngine.PLAYERS).map { viewOf(matchOrientations[it], matchZooms[it]) },
                firstPlayer = m.firstPlayer,
            )
        } else {
            null
        }
        val elapsed = if (timerStartRealtime == 0L) {
            0L
        } else {
            val end = if (pausedAtRealtime != 0L) pausedAtRealtime else SystemClock.elapsedRealtime()
            (end - timerStartRealtime).coerceAtLeast(0L)
        }
        val snapshot = GameSnapshot(
            mode = mode,
            match = savedMatch,
            fingerprint = GameSnapshot.fingerprint(b),
            moves = moveLog.toList(),
            hintsLeft = hintsLeft.coerceAtLeast(0),
            playerMoved = playerMoved,
            elapsedMillis = elapsed,
            view = viewOf(orientation, zoom),
            zombie = savedZombie,
        )
        // A spec the snapshot would not rebuild exactly is not stored, since the rebuilt board would differ.
        val freeBoard = current is GameConfig.Free || current is GameConfig.Match || current is GameConfig.Zombie
        if (freeBoard && snapshot.freeGameSpec() != spec) return null
        return snapshot
    }

    /**
     * Stores the current game ([currentSnapshot]) so it survives the end of the app's process, or removes
     * the stored one when there is nothing to keep. While a board loads nothing changes, except that a
     * stored game still being restored ([restoringText]) is written back. Main thread.
     */
    private fun saveGameInProgress() {
        if (loading) {
            restoringText?.let { prefs.savedGame = it }
            return
        }
        // A snapshot that cannot be made (its constructors reject malformed parts) is not kept; losing the
        // stored game is better than ending the app as it goes to the background.
        val text = try {
            currentSnapshot()?.serialize()
        } catch (e: RuntimeException) {
            Log.w(LOG_TAG, "game snapshot failed", e)
            null
        }
        if (text == null) {
            prefs.clearSavedGame()
        } else {
            prefs.savedGame = text
        }
    }

    /**
     * Opens the game [saveGameInProgress] stored when the app last stopped, if there is one: the game
     * screen shows at once, with its loading text, and [loadGame] rebuilds the board off the main thread.
     * A stored game that cannot be read is removed and the menu stays; when it was a zombie pursuit, it
     * counts for nothing and [zombieRestoreFailed] tells the player. The stored copy is removed when the
     * load starts (see [restoringText]); the next stop of the app stores the game again.
     */
    private fun restoreSavedGame() {
        val text = prefs.savedGame ?: return
        try {
            val saved = GameSnapshot.parse(text)
            val restoredConfig = saved?.let { configOf(it) }
            if (saved == null || restoredConfig == null) {
                prefs.clearSavedGame()
                if (GameSnapshot.mentionsZombie(text)) zombieRestoreFailed = true
                return
            }
            config = restoredConfig
            screen = Screen.GAME
            zoom = 1f
            lastRecord = null
            prefs.clearSavedGame()
            loadGame(keepBoard = false, restore = saved)
            restoringText = text
            if (saved.playerMoved && restoreMayWork(restoredConfig, saved)) {
                when (restoredConfig) {
                    is GameConfig.Zombie -> restoringZombie = restoredConfig.size
                    // Matches are not recorded.
                    is GameConfig.Match -> Unit
                    // The lives lost are known only once the moves are replayed on the board; a lost
                    // game's lives count in no total, so none are recorded.
                    else -> restoringLoss = AbandonedGame.record(
                        mode = saved.mode,
                        finishedAt = 0L,
                        timeMillis = saved.elapsedMillis,
                        livesLost = 0,
                        hintsUsed = (restoredConfig.hints - saved.hintsLeft).coerceAtLeast(0),
                    )
                }
            }
        } catch (e: RuntimeException) {
            Log.w(LOG_TAG, "stored game could not be opened", e)
            loadJob?.cancel()
            restoringText = null
            restoringZombie = null
            restoringLoss = null
            prefs.clearSavedGame()
            screen = Screen.MENU
            if (GameSnapshot.mentionsZombie(text)) zombieRestoreFailed = true
        }
    }

    /**
     * True when the stored game [saved] passes the checks [rebuildGame] makes before it builds a board
     * for [forConfig]: a known campaign level, a valid free-game spec of the config's size, a zombie
     * horde, a frozen puzzle of the config's size and tier. Only then does [restoreSavedGame] hold a
     * loss for leaving while the board loads; a stored game the rebuild is sure to drop counts for
     * nothing. The checks on the rebuilt board cannot run before it is built: a board this version
     * builds differently ([GameSnapshot.fingerprint], for example a campaign level of an earlier
     * version), moves that do not replay or a horde that does not fit. A game left while it loads
     * still counts as lost then, though the rebuild would have dropped it.
     */
    private fun restoreMayWork(forConfig: GameConfig, saved: GameSnapshot): Boolean = try {
        when (forConfig) {
            is GameConfig.Level -> {
                val mode = saved.mode as? GameMode.Level
                mode != null && Campaign.byId(mode.levelId) == forConfig.spec
            }
            is GameConfig.Free, is GameConfig.Match -> saved.freeGameSpec()?.size?.frequency == forConfig.frequency
            is GameConfig.Frozen -> {
                val mode = saved.mode as? GameMode.Frozen
                mode != null && mode.size == forConfig.size && mode.hard == forConfig.hard
            }
            is GameConfig.Zombie -> saved.zombie != null && saved.freeGameSpec()?.size == forConfig.size
        }
    } catch (e: RuntimeException) {
        false
    }

    /**
     * Config of the stored game [saved]; null for a level this version does not know. An Essence game
     * comes back as a free game; [newBoard] marks it again from its mode. A zombie pursuit comes back as
     * one.
     */
    private fun configOf(saved: GameSnapshot): GameConfig? {
        val savedMatch = saved.match
        return when (val mode = saved.mode) {
            is GameMode.Level -> Campaign.byId(mode.levelId)?.let { GameConfig.Level(it) }
            is GameMode.Free -> if (savedMatch != null) {
                GameConfig.Match(mode.size, savedMatch.movesPerTurn, savedMatch.mode)
            } else if (saved.zombie != null) {
                GameConfig.Zombie(mode.size)
            } else {
                GameConfig.Free(mode.size)
            }
            is GameMode.Frozen -> GameConfig.Frozen(mode.size, mode.hard)
        }
    }

    /** Starts the timer from 0; in the background it starts already paused, so the time there does not count. */
    private fun startTimer() {
        timerStartRealtime = SystemClock.elapsedRealtime()
        elapsedSeconds = 0L
        if (inBackground) pausedAtRealtime = timerStartRealtime else launchTicker()
    }

    private fun launchTicker() {
        tickerJob?.cancel()
        tickerJob = scope.launch {
            while (true) {
                val seconds = (SystemClock.elapsedRealtime() - timerStartRealtime) / 1000L
                if (seconds != elapsedSeconds) elapsedSeconds = seconds
                delay(TICK_MILLIS)
            }
        }
    }

    private fun stopTimer() {
        tickerJob?.cancel()
        tickerJob = null
    }

    /** Stops a running timer so that the time until [resumeTimer] does not count. */
    private fun pauseTimer() {
        if (tickerJob == null) return
        stopTimer()
        pausedAtRealtime = SystemClock.elapsedRealtime()
    }

    /** Goes on with a timer stopped by [pauseTimer], leaving the paused time out. */
    private fun resumeTimer() {
        if (pausedAtRealtime == 0L) return
        timerStartRealtime += SystemClock.elapsedRealtime() - pausedAtRealtime
        pausedAtRealtime = 0L
        launchTicker()
    }

    /**
     * The app went to the background (its activity stopped, for example on a phone call): a running
     * timer stops, and with it the horde of a zombie pursuit, so the time away does not count. A timer
     * that does not run (before the first move, after the game, or outside a game) stays as it is. The
     * pause is kept apart from the one of the feature cards ([pausedForCards]), so each one ends only
     * its own.
     *
     * A cell a hint waits to reveal is revealed now rather than after [HINT_REVEAL_DELAY_MILLIS], so the
     * hint is a whole move. Then the game in progress is stored ([saveGameInProgress]), since Android may
     * end the process while the app is in the background; the next start continues it.
     *
     * With [changingConfiguration] the activity stops only to be recreated (a rotation, for example):
     * the view model and the hint's delayed reveal live on, so the hint is not revealed early.
     */
    fun pauseInBackground(changingConfiguration: Boolean = false) {
        inBackground = true
        if (pendingHintCell >= 0 && !changingConfiguration) revealPendingHint()
        applyTimerPause()
        saveGameInProgress()
    }

    /**
     * The app came back to the foreground: a timer stopped by [pauseInBackground] goes on, unless feature
     * cards still hold it. One that a new board or the end of the game has reset meanwhile stays stopped,
     * since [resumeTimer] only resumes a paused timer.
     */
    fun resumeFromBackground() {
        inBackground = false
        applyTimerPause()
    }

    /**
     * Pauses a running timer while feature cards are open or the app is in the background, and lets a
     * paused one go on once neither holds. A timer that is not running is never started here.
     */
    private fun applyTimerPause() {
        if (pausedForCards || inBackground) pauseTimer() else resumeTimer()
    }

    /** Ends a single-player game: time, effect, best time, stars and statistics. Never runs for a match. */
    private fun finishGame(won: Boolean) {
        if (config is GameConfig.Match) return
        stopTimer()
        stopZombie()
        // A finished game is not continued after a restart of the app.
        prefs.clearSavedGame()
        highlightCell = -1
        // A game that ends while the timer is paused (a delayed hint in the background) ends at the
        // pause, and a later resume finds no paused timer to start again.
        val end = if (pausedAtRealtime != 0L) pausedAtRealtime else SystemClock.elapsedRealtime()
        pausedAtRealtime = 0L
        // At least 1 ms so that a stored best time is always a valid positive value.
        val elapsed = if (timerStartRealtime == 0L) {
            1L
        } else {
            (end - timerStartRealtime).coerceAtLeast(1L)
        }
        finalTimeMillis = elapsed
        elapsedSeconds = elapsed / 1000L
        startEffect(if (won) SphereEffect.WIN else SphereEffect.EXPLOSION, -1)
        // A game the player made no move in (the autopilot finished it) has no time of the player's own:
        // it never sets a best time.
        val timed = playerMoved
        // Only a win without a hint and without a lost life sets a best time ([GameRecord.unassisted]);
        // other wins still count as wins and in the streaks.
        val unassisted = (config.hints - hintsLeft) <= 0 && (board?.detonatedCount ?: 0) == 0
        val recordWin = won && timed && unassisted
        when (val current = config) {
            is GameConfig.Free -> if (recordWin) {
                // Each mode, hardness and walls keeps its records in a statistics row of its own;
                // recordStats below adds this game.
                val previous = bestTimeMillis(current.size, autopilotUsed, currentHardness, currentWalls)
                isNewBest = previous == null || elapsed < previous
                if (!autopilotUsed && currentHardness == 0) {
                    // The per-size record of every plain board, the one versions before the rows of
                    // walls show in their menu.
                    val size = current.size
                    val best = bestTimes[size]
                    if (best == null || elapsed < best) {
                        bestTimes[size] = elapsed
                        prefs.saveBestTime(size, elapsed)
                    }
                }
            }
            is GameConfig.Level -> recordLevel(current.spec, won, if (timed) elapsed else null)
            is GameConfig.Match -> Unit
            // Frozen puzzles keep their records in their own statistics key, apart from [bestTimes].
            is GameConfig.Frozen -> if (recordWin) {
                val previous = stats.frozenTotals(current.size, current.hard).bestTimeMillis
                if (previous == null || elapsed < previous) isNewBest = true
            }
            is GameConfig.Zombie -> recordZombie(current.size, won)
        }
        recordStats(won, elapsed, timed)
        gameResult = resultOf(won)
    }

    /**
     * Result card data of the game that has just ended, won or not ([won] has no meaning for a match):
     * its time and best time, the stars of a level ([lastRecord]) and whether the next level is open,
     * or the scores of a match.
     */
    private fun resultOf(won: Boolean): GameResult = when (val current = config) {
        is GameConfig.Free -> GameResult.Free(
            won = won,
            timeMillis = finalTimeMillis,
            newBest = isNewBest,
            bestMillis = bestTimeMillis(current.size, autopilotUsed, currentHardness, currentWalls),
            hardness = currentHardness,
        )
        is GameConfig.Level -> GameResult.Level(
            level = current.spec,
            won = won,
            record = lastRecord,
            timeMillis = finalTimeMillis,
            hasNext = nextLevel != null,
        )
        is GameConfig.Match -> GameResult.Match(
            mode = current.mode,
            leader = matchLeader,
            firstScore = matchScore(0),
            secondScore = matchScore(1),
            unownedMines = matchUnownedMines,
        )
        // A frozen puzzle shows the card of a free game, with the best time of its own statistics row.
        is GameConfig.Frozen -> GameResult.Free(
            won = won,
            timeMillis = finalTimeMillis,
            newBest = isNewBest,
            bestMillis = stats.frozenTotals(current.size, current.hard).bestTimeMillis,
        )
        is GameConfig.Zombie -> GameResult.Zombie(
            won = won,
            overrun = zombie?.isOverrun == true,
            level = zombieLevel,
            nextLevel = zombieProgress.level(current.size),
            timeMillis = finalTimeMillis,
        )
    }

    /**
     * Adds the finished game to [stats] and stores them: its mode, result, [elapsed] time, the lives it
     * lost and the hints it used (counted as in [recordLevel]). A game already recorded (same [gameId])
     * is skipped, and so is a free game without a matching [freeGameSpec] or a level unknown to
     * [Campaign], since neither can name what was played. A game that is not [timed] (the player made
     * no move, the autopilot finished it) is recorded without a time ([GameRecord.timeMillis] null): it
     * counts as played and won, but never in a best or average time.
     */
    private fun recordStats(won: Boolean, elapsed: Long, timed: Boolean) {
        val b = board ?: return
        if (statsRecordedFor == gameId) return
        val mode = statsMode() ?: return
        statsRecordedFor = gameId
        val hintsUsed = (config.hints - hintsLeft).coerceAtLeast(0)
        val record = GameRecord(
            finishedAt = System.currentTimeMillis().coerceAtLeast(0L),
            mode = mode,
            won = won,
            timeMillis = if (timed) elapsed else null,
            livesLost = b.detonatedCount,
            hintsUsed = hintsUsed,
        )
        stats = stats.add(record)
        prefs.gameStats = stats
    }

    /**
     * Statistics mode of the game on the board, from [config]: null for a match or a zombie pursuit,
     * which the statistics do not record, for a free game without a matching [freeGameSpec] or a
     * frozen puzzle without a matching [frozenSpec], and for a level unknown to [Campaign].
     */
    private fun statsMode(): GameMode? = when (val current = config) {
        is GameConfig.Free -> freeGameSpec?.takeIf { it.size == current.size }
            ?.let { GameSnapshot.modeOf(it).copy(essence = autopilotUsed) }
        is GameConfig.Level -> if (Campaign.byId(current.spec.id) == null) null else GameMode.Level(current.spec.id)
        // Matches are not recorded.
        is GameConfig.Match -> null
        // Zombie games count only in [zombieProgress].
        is GameConfig.Zombie -> null
        is GameConfig.Frozen -> frozenSpec?.takeIf { it.size == current.size && it.hard == current.hard }
            ?.let { GameMode.Frozen.of(it) }
    }

    /**
     * Counts the game on the board as lost in [stats] when the player leaves it (restart, another game,
     * another screen) while it is still in play after the first move ([AbandonedGame]), so leaving never
     * saves a record or a streak. Free games, campaign levels and frozen puzzles; a zombie pursuit counts
     * in [recordAbandonedZombie] instead and a match not at all. A campaign level loses no stars this
     * way: as with any lost game, its progress stays as it is and only the statistics of its branch
     * count the loss. Each game counts once ([statsRecordedFor]). A stored game left while it still
     * loads ([restoringLoss]) counts the same way, once.
     */
    private fun recordAbandonedGame() {
        val restoring = restoringLoss
        if (restoring != null) {
            restoringLoss = null
            stats = stats.add(restoring.copy(finishedAt = System.currentTimeMillis().coerceAtLeast(0L)))
            prefs.gameStats = stats
            return
        }
        val b = board ?: return
        val inPlay = b.status == GameStatus.PLAYING
        if (!AbandonedGame.countsAsLoss(inPlay, playerMoved, recorded = statsRecordedFor == gameId)) return
        val mode = statsMode() ?: return
        statsRecordedFor = gameId
        val elapsed = if (timerStartRealtime == 0L) {
            null
        } else {
            val end = if (pausedAtRealtime != 0L) pausedAtRealtime else SystemClock.elapsedRealtime()
            (end - timerStartRealtime).coerceAtLeast(0L)
        }
        val record = AbandonedGame.record(
            mode = mode,
            finishedAt = System.currentTimeMillis().coerceAtLeast(0L),
            timeMillis = elapsed,
            livesLost = b.detonatedCount,
            hintsUsed = (config.hints - hintsLeft).coerceAtLeast(0),
        )
        stats = stats.add(record)
        prefs.gameStats = stats
    }

    /**
     * Stores the stars of a finished level. A loss earns none and leaves the progress as it is, but
     * still yields a [RecordResult] so the result card can show the best stars so far. [timeMillis] is
     * the time of the game, null for a game without a time of the player's own, which then gets no
     * time star.
     */
    private fun recordLevel(level: LevelSpec, won: Boolean, timeMillis: Long?) {
        val b = board ?: return
        val hintsUsed = (config.hints - hintsLeft).coerceAtLeast(0)
        val result = progress.record(
            level, won, livesLost = b.detonatedCount, hintsUsed = hintsUsed, timeMillis = timeMillis,
        )
        if (result.improved) {
            progress = result.progress
            prefs.campaignProgress = result.progress.serialize()
        }
        lastRecord = result
    }

    // ---------------------------------------------------------------- zombie pursuit

    /**
     * Creates the horde for [game] when the current config is a zombie pursuit, and starts its steps;
     * clears it otherwise. The speed comes from the level of the size and the player's pace in free
     * games ([ZombiePace]), both read once here, at the start of the game. A pursuit rebuilt from a
     * stored one ([rebuildGame]) keeps its own horde, level and horde clock instead.
     */
    private fun setUpZombie(game: PreparedGame) {
        stopZombie()
        val current = config as? GameConfig.Zombie
        if (current == null) {
            zombie = null
            return
        }
        val stored = game.restored?.zombie
        val restoredTrail = game.zombie
        val trail: ZombieTrail
        if (stored != null && restoredTrail != null) {
            trail = restoredTrail
            zombieLevel = stored.level
            zombieClockMillis = stored.clockMillis
        } else {
            val level = zombieProgress.level(current.size)
            val pace = ZombiePace.secondsPerCell(stats, current.size)
            trail = ZombieTrail(game.board, game.layout.links, game.start, ZombiePace.unitsPerSecond(level, pace))
            zombieLevel = level
            zombieClockMillis = 0L
        }
        zombieGameSize = current.size
        zombie = trail
        zombieOverrunFeedback = false
        zombieSecondsLeft = trail.secondsToOverrun().toFloat()
        val forGame = gameId
        zombieJob = scope.launch {
            while (gameId == forGame && zombie === trail && zombieTick(trail)) delay(ZOMBIE_TICK_MILLIS)
        }
    }

    /**
     * One step of the horde. It runs on the game clock: it stands before the first move, while a game
     * loads and while the timer is paused (feature cards, the app in the background), and moves by the
     * clock time since its last step otherwise, at most [ZOMBIE_MAX_STEP_MILLIS] per step, so a step
     * that comes late (a frozen process) never makes it jump. When it overruns the player the board is
     * forfeited and the game ends as lost. Returns false once the game is over and the horde has nothing
     * more to do.
     */
    private fun zombieTick(trail: ZombieTrail): Boolean {
        val b = board ?: return false
        if (b.status != GameStatus.PLAYING) return false
        // Nothing on screen to update while the app is in the background.
        if (inBackground) return true
        val clockRunning = tickerJob != null && pausedAtRealtime == 0L && timerStartRealtime != 0L
        if (clockRunning && !loading && screen == Screen.GAME) {
            val clock = SystemClock.elapsedRealtime() - timerStartRealtime
            val dt = (clock - zombieClockMillis).coerceIn(0L, ZOMBIE_MAX_STEP_MILLIS)
            zombieClockMillis = clock
            if (trail.advance(dt) > 0) boardVersion++
            if (trail.isOverrun) {
                zombieSecondsLeft = 0f
                zombieOverrunFeedback = true
                cancelPendingHint()
                b.forfeit()
                boardVersion++
                finishGame(won = false)
                return false
            }
        }
        zombieSecondsLeft = trail.secondsToOverrun().toFloat()
        return true
    }

    /** Stops the steps of the horde; the horde itself stays, so its eaten cells keep showing. */
    private fun stopZombie() {
        zombieJob?.cancel()
        zombieJob = null
    }

    /**
     * Counts a zombie pursuit the player leaves (restart, another game, another screen) as lost when it
     * is still in play and the player has moved, so leaving never saves the level from dropping. A stored
     * pursuit left while it still loads ([restoringZombie]) counts the same way.
     */
    private fun recordAbandonedZombie() {
        val restoring = restoringZombie
        if (restoring != null) {
            restoringZombie = null
            recordZombie(restoring, won = false)
            return
        }
        val b = board ?: return
        if (zombie == null || b.status != GameStatus.PLAYING || !playerMoved) return
        recordZombie(zombieGameSize, won = false)
    }

    /** Moves the level of [size] after a finished zombie game; each game counts once. */
    private fun recordZombie(size: BoardSize, won: Boolean) {
        if (zombieRecordedFor == gameId) return
        zombieRecordedFor = gameId
        zombieProgress = zombieProgress.record(size, won)
        prefs.zombieProgress = zombieProgress
    }

    private fun startEffect(newEffect: SphereEffect, cell: Int) {
        effect = newEffect
        effectCell = cell
        effectStartNanos = System.nanoTime()
    }

    // Placed after every property, so all state exists before a stored game is opened.
    init {
        // Version 0.8.0 marked a pursuit in progress to count it as lost after the end of the process.
        // Pursuits are stored now, so a marker it left is dropped without counting anything.
        prefs.clearZombiePursuit()
        restoreSavedGame()
    }

    override fun onCleared() {
        scope.cancel()
        super.onCleared()
    }

    private companion object {
        /** Largest file an import reads; a backup with the full game history stays far below it. */
        const val MAX_BACKUP_BYTES = 2 * 1024 * 1024

        const val TICK_MILLIS = 100L

        /** Time between two steps of the horde of a zombie pursuit. */
        const val ZOMBIE_TICK_MILLIS = 100L

        /** Most clock time one step of the horde counts; the rest of a longer gap is dropped. */
        const val ZOMBIE_MAX_STEP_MILLIS = 250L

        const val FOCUS_MILLIS = 450f

        /**
         * How long the ball turns to the next player's view in a match; shorter than the time the
         * handoff panel ignores taps (HANDOFF_ARM_MILLIS in GameScreen.kt), so the turn ends first.
         */
        const val VIEW_TURN_MILLIS = 400f
        const val NANOS_PER_MILLI = 1_000_000f

        /** Free games and matches that fail to generate get this many fresh seeds; see [buildGame]. */
        const val LOAD_ATTEMPTS = 3

        const val LOG_TAG = "GameViewModel"

        /** How long a board kept in view may wait for the next one before the loading text replaces it. */
        const val LOADING_TEXT_DELAY_MILLIS = 300L

        /** Cells closer than this to the view centre (radians) are not worth turning the ball for. */
        const val FOCUS_MIN_ANGLE = 0.35f

        /**
         * How long a hint shows its cell before revealing it: the ball's turn to the cell
         * ([FOCUS_MILLIS], 450 ms) plus a beat of 350 ms in which the cell stands still in the middle
         * of the view. By then the first hint ring (SphereRenderer, 1.4 s in all) has nearly faded on
         * the covered cell; the rest plays on the revealed cell.
         */
        const val HINT_REVEAL_DELAY_MILLIS = 800L
    }
}
