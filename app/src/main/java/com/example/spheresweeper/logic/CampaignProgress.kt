package com.example.spheresweeper.logic

/** Outcome of [CampaignProgress.record]. */
class RecordResult(
    /** Progress after the game; the same object as before when nothing improved. */
    val progress: CampaignProgress,
    /** Stars this game earned, 0 for a loss. */
    val earned: Int,
    /** Best stars before this game. */
    val previous: Int,
) {
    /** Best stars after this game. */
    val best: Int get() = maxOf(previous, earned)

    val improved: Boolean get() = earned > previous

    /** True when this game completed the level for the first time. */
    val firstCompletion: Boolean get() = previous == 0 && earned > 0
}

/**
 * The player's campaign progress: the best stars per level. Immutable; [record] returns a new value.
 *
 * A level is completed once it has at least one star. Unlocking:
 * - the first trunk level is always open, and every level opens when the one before it in its
 *   branch is completed;
 * - the walls, far, lines, portals and locks branches open once the whole trunk is completed;
 * - the mixed branch opens once half of each of the walls, far and lines branches (10 of 20) is
 *   completed;
 * - the islands branch opens once half of the portals branch (10 of 20) is completed, since its
 *   islands are joined by portals;
 * - a completed level stays open even if the rules above would close it.
 *
 * Stars of a win ([starsFor]): one for the win, one more without a lost life and without a hint, and
 * one more within the level's time ([LevelSpec.timeLimitSeconds]).
 *
 * [serialize] and [parse] turn progress into one String and back, for simple key-value storage. The
 * text starts with [FORMAT_TAG]; text without it was stored before the campaign got its current
 * boards and star rules, and [parse] keeps only the completion of its levels (see there).
 */
class CampaignProgress private constructor(private val best: Map<String, Int>) {

    fun stars(level: LevelSpec): Int = best[level.id] ?: 0

    fun isCompleted(level: LevelSpec): Boolean = stars(level) > 0

    fun completedCount(branch: Branch): Int = Campaign.levels(branch).count { isCompleted(it) }

    val totalStars: Int get() = best.values.sum()

    /** True when the first level of [branch] is open. */
    fun isBranchOpen(branch: Branch): Boolean = when (branch) {
        Branch.TRUNK -> true
        Branch.WALLS, Branch.FAR, Branch.LINES, Branch.PORTALS, Branch.LOCKS ->
            completedCount(Branch.TRUNK) == Campaign.levels(Branch.TRUNK).size
        Branch.MIXED -> MIXED_FEEDERS.all { completedCount(it) >= mixedUnlockCount(it) }
        Branch.ISLANDS -> completedCount(ISLANDS_FEEDER) >= islandsUnlockCount()
    }

    fun isUnlocked(level: LevelSpec): Boolean {
        if (isCompleted(level)) return true
        if (!isBranchOpen(level.branch)) return false
        if (level.index == 0) return true
        return isCompleted(Campaign.levels(level.branch)[level.index - 1])
    }

    /**
     * Records a finished game on [level]. [livesLost] is the number of mines that went off without
     * ending the game ([MinesweeperBoard.detonatedCount]), [hintsUsed] the hints the player took and
     * [timeMillis] the time of the game, null when it has none (the time star is then not given).
     * The best result is kept: a worse replay leaves the stored stars as they are.
     */
    fun record(level: LevelSpec, won: Boolean, livesLost: Int, hintsUsed: Int, timeMillis: Long? = null): RecordResult {
        val earned = starsFor(won, livesLost, hintsUsed, timeMillis, level.timeLimitSeconds)
        return withStars(level, earned)
    }

    /**
     * Keeps [count] stars for [level] when they are more than its best so far, as [record] does with
     * the stars of a game; for merging progress from elsewhere, such as a backup.
     */
    fun withStars(level: LevelSpec, count: Int): RecordResult {
        val earned = count.coerceIn(0, MAX_STARS)
        val previous = stars(level)
        if (earned <= previous) return RecordResult(this, earned, previous)
        val updated = HashMap(best)
        updated[level.id] = earned
        return RecordResult(CampaignProgress(updated), earned, previous)
    }

    /**
     * [FORMAT_TAG], then "id:stars" entries in campaign order, joined by commas; levels without stars
     * are left out. Empty progress gives an empty text.
     */
    fun serialize(): String {
        if (best.isEmpty()) return ""
        return FORMAT_TAG + Campaign.all.filter { isCompleted(it) }
            .joinToString(ENTRY_SEPARATOR) { "${it.id}$VALUE_SEPARATOR${stars(it)}" }
    }

    override fun equals(other: Any?): Boolean = other is CampaignProgress && other.best == best

    override fun hashCode(): Int = best.hashCode()

    override fun toString(): String = "CampaignProgress(${serialize()})"

    companion object {
        const val MAX_STARS = 3

        private const val ENTRY_SEPARATOR = ","
        private const val VALUE_SEPARATOR = ":"

        /**
         * Start of the text of [serialize] since the campaign got its current boards and star rules.
         * Older text has no tag.
         */
        const val FORMAT_TAG = "v2;"

        /** Stars a level keeps from text without [FORMAT_TAG]: its completion only. */
        const val LEGACY_STARS = 1

        /** Branches whose progress opens [Branch.MIXED]. */
        val MIXED_FEEDERS: List<Branch> = listOf(Branch.WALLS, Branch.FAR, Branch.LINES)

        val EMPTY = CampaignProgress(emptyMap())

        /** Completed levels of [branch] needed to open [Branch.MIXED]: half of the branch, rounded up. */
        fun mixedUnlockCount(branch: Branch): Int = (Campaign.levels(branch).size + 1) / 2

        /** Branch whose progress opens [Branch.ISLANDS]. */
        val ISLANDS_FEEDER: Branch = Branch.PORTALS

        /** Completed levels of [ISLANDS_FEEDER] needed to open [Branch.ISLANDS]: half of it, rounded up. */
        fun islandsUnlockCount(): Int = (Campaign.levels(ISLANDS_FEEDER).size + 1) / 2

        /**
         * Stars for one game: none for a loss; for a win one star, one more without losing a life and
         * without using a hint, and one more when [timeMillis] is at most [limitSeconds]. A game
         * without a time ([timeMillis] null) never gets the time star.
         */
        fun starsFor(won: Boolean, livesLost: Int, hintsUsed: Int, timeMillis: Long?, limitSeconds: Int): Int {
            if (!won) return 0
            var stars = 1
            if (livesLost <= 0 && hintsUsed <= 0) stars++
            if (timeMillis != null && timeMillis <= limitSeconds * 1000L) stars++
            return stars
        }

        /**
         * Reads the output of [serialize]. Entries with an unknown level id, a value that is not a
         * number in 1..[MAX_STARS], or a broken shape are skipped; a repeated id keeps its best value.
         * Null or empty text gives [EMPTY].
         *
         * Text without [FORMAT_TAG] holds stars earned on earlier boards of the levels under earlier
         * star rules. Its levels stay completed, so everything they opened stays open, but with
         * [LEGACY_STARS] each: their stars are earned again on the current boards.
         */
        fun parse(text: String?): CampaignProgress {
            if (text.isNullOrBlank()) return EMPTY
            val current = text.startsWith(FORMAT_TAG)
            val body = if (current) text.substring(FORMAT_TAG.length) else text
            val best = HashMap<String, Int>()
            for (entry in body.split(ENTRY_SEPARATOR)) {
                val parts = entry.split(VALUE_SEPARATOR)
                if (parts.size != 2) continue
                val id = parts[0].trim()
                val stars = parts[1].trim().toIntOrNull() ?: continue
                if (stars !in 1..MAX_STARS || Campaign.byId(id) == null) continue
                val kept = if (current) stars else minOf(stars, LEGACY_STARS)
                best[id] = maxOf(best[id] ?: 0, kept)
            }
            return CampaignProgress(best)
        }
    }
}
