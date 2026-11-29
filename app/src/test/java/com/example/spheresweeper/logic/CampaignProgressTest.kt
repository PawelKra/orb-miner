package com.example.spheresweeper.logic

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test

class CampaignProgressTest {

    private val trunk = Campaign.levels(Branch.TRUNK)
    private val feeders = listOf(Branch.WALLS, Branch.FAR, Branch.LINES)

    /** A win worth [stars]: 1 with a lost life and no time, 2 clean and without a time, 3 clean and in time. */
    private fun win(progress: CampaignProgress, level: LevelSpec, stars: Int = 1): CampaignProgress {
        val clean = stars >= 2
        val time = if (stars >= 3) level.timeLimitSeconds * 1000L else null
        return progress.record(
            level, won = true, livesLost = if (clean) 0 else 1, hintsUsed = 0, timeMillis = time,
        ).progress
    }

    private fun winAll(progress: CampaignProgress, levels: List<LevelSpec>): CampaignProgress =
        levels.fold(progress) { p, level -> win(p, level) }

    @Test
    fun starsForCountsWinCleanRunAndTime() {
        val limit = 60
        assertEquals(0, CampaignProgress.starsFor(won = false, livesLost = 0, hintsUsed = 0, timeMillis = 1000L, limitSeconds = limit))
        assertEquals(1, CampaignProgress.starsFor(won = true, livesLost = 2, hintsUsed = 1, timeMillis = null, limitSeconds = limit))
        // A lost life or a hint alone costs the second star.
        assertEquals(1, CampaignProgress.starsFor(won = true, livesLost = 0, hintsUsed = 1, timeMillis = 90_000L, limitSeconds = limit))
        assertEquals(1, CampaignProgress.starsFor(won = true, livesLost = 1, hintsUsed = 0, timeMillis = 90_000L, limitSeconds = limit))
        assertEquals(2, CampaignProgress.starsFor(won = true, livesLost = 0, hintsUsed = 0, timeMillis = 90_000L, limitSeconds = limit))
        // The time star does not depend on the clean run; the limit itself still counts.
        assertEquals(2, CampaignProgress.starsFor(won = true, livesLost = 1, hintsUsed = 1, timeMillis = 60_000L, limitSeconds = limit))
        assertEquals(1, CampaignProgress.starsFor(won = true, livesLost = 1, hintsUsed = 1, timeMillis = 60_001L, limitSeconds = limit))
        assertEquals(3, CampaignProgress.starsFor(won = true, livesLost = 0, hintsUsed = 0, timeMillis = 59_000L, limitSeconds = limit))
        // A game without a time never gets the time star.
        assertEquals(2, CampaignProgress.starsFor(won = true, livesLost = 0, hintsUsed = 0, timeMillis = null, limitSeconds = limit))
    }

    @Test
    fun recordUsesTheLevelsStarTime() {
        val level = trunk.first()
        val limit = level.timeLimitSeconds * 1000L
        assertEquals(3, CampaignProgress.EMPTY.record(level, true, 0, 0, timeMillis = limit).earned)
        assertEquals(2, CampaignProgress.EMPTY.record(level, true, 0, 0, timeMillis = limit + 1).earned)
        assertEquals(2, CampaignProgress.EMPTY.record(level, true, 0, 0).earned)
    }

    @Test
    fun onlyFirstTrunkLevelIsOpenAtStart() {
        val progress = CampaignProgress.EMPTY
        for (level in Campaign.all) {
            assertEquals(level.id, level == trunk.first(), progress.isUnlocked(level))
            assertEquals(0, progress.stars(level))
        }
        assertEquals(0, progress.totalStars)
    }

    @Test
    fun trunkOpensOneLevelAtATime() {
        var progress = CampaignProgress.EMPTY
        for (i in trunk.indices) {
            assertTrue(trunk[i].id, progress.isUnlocked(trunk[i]))
            if (i + 1 < trunk.size) assertFalse(trunk[i + 1].id, progress.isUnlocked(trunk[i + 1]))
            // A loss does not open anything.
            progress = progress.record(trunk[i], won = false, livesLost = 1, hintsUsed = 0, timeMillis = 1000L).progress
            if (i + 1 < trunk.size) assertFalse(trunk[i + 1].id, progress.isUnlocked(trunk[i + 1]))
            progress = win(progress, trunk[i])
        }
        assertEquals(trunk.size, progress.completedCount(Branch.TRUNK))
    }

    @Test
    fun sideBranchesOpenOnlyAfterTheWholeTrunk() {
        val almost = winAll(CampaignProgress.EMPTY, trunk.dropLast(1))
        for (branch in feeders + Branch.MIXED) {
            assertFalse("$branch", almost.isBranchOpen(branch))
            assertFalse("$branch", almost.isUnlocked(Campaign.levels(branch).first()))
        }
        val done = win(almost, trunk.last())
        for (branch in feeders) {
            val levels = Campaign.levels(branch)
            assertTrue("$branch", done.isUnlocked(levels[0]))
            assertFalse("$branch", done.isUnlocked(levels[1]))
            val next = win(done, levels[0])
            assertTrue("$branch", next.isUnlocked(levels[1]))
            assertFalse("$branch", next.isUnlocked(levels[2]))
        }
        assertFalse(done.isBranchOpen(Branch.MIXED))
    }

    @Test
    fun mixedOpensAfterHalfOfEachOtherBranch() {
        for (branch in feeders) assertEquals(10, CampaignProgress.mixedUnlockCount(branch))
        var progress = winAll(CampaignProgress.EMPTY, trunk)
        progress = winAll(progress, Campaign.levels(Branch.WALLS))
        progress = winAll(progress, Campaign.levels(Branch.FAR).take(10))
        progress = winAll(progress, Campaign.levels(Branch.LINES).take(9))
        val mixed = Campaign.levels(Branch.MIXED)
        assertFalse(progress.isBranchOpen(Branch.MIXED))
        assertFalse(progress.isUnlocked(mixed[0]))
        progress = win(progress, Campaign.levels(Branch.LINES)[9])
        assertEquals(10, progress.completedCount(Branch.LINES))
        assertTrue(progress.isUnlocked(mixed[0]))
        assertFalse(progress.isUnlocked(mixed[1]))
    }

    @Test
    fun portalsAndLocksOpenAfterTheWholeTrunkAndIslandsDoNot() {
        val newBranches = listOf(Branch.PORTALS, Branch.LOCKS)
        val almost = winAll(CampaignProgress.EMPTY, trunk.dropLast(1))
        for (branch in newBranches + Branch.ISLANDS) {
            assertFalse("$branch", almost.isBranchOpen(branch))
            assertFalse("$branch", almost.isUnlocked(Campaign.levels(branch).first()))
        }
        val done = win(almost, trunk.last())
        for (branch in newBranches) {
            val levels = Campaign.levels(branch)
            assertTrue("$branch", done.isBranchOpen(branch))
            assertTrue("$branch", done.isUnlocked(levels[0]))
            assertFalse("$branch", done.isUnlocked(levels[1]))
            val next = win(done, levels[0])
            assertTrue("$branch", next.isUnlocked(levels[1]))
            assertFalse("$branch", next.isUnlocked(levels[2]))
        }
        assertFalse(done.isBranchOpen(Branch.ISLANDS))
        assertFalse(done.isUnlocked(Campaign.levels(Branch.ISLANDS).first()))
    }

    @Test
    fun islandsOpenAfterHalfOfThePortalsBranch() {
        assertEquals(Branch.PORTALS, CampaignProgress.ISLANDS_FEEDER)
        assertEquals(10, CampaignProgress.islandsUnlockCount())
        val portals = Campaign.levels(Branch.PORTALS)
        val islands = Campaign.levels(Branch.ISLANDS)
        var progress = winAll(CampaignProgress.EMPTY, trunk)
        // Other branches do not count towards the islands.
        for (branch in listOf(Branch.WALLS, Branch.FAR, Branch.LINES, Branch.LOCKS)) {
            progress = winAll(progress, Campaign.levels(branch))
        }
        progress = winAll(progress, portals.take(9))
        assertFalse(progress.isBranchOpen(Branch.ISLANDS))
        assertFalse(progress.isUnlocked(islands[0]))
        progress = win(progress, portals[9])
        assertEquals(10, progress.completedCount(Branch.PORTALS))
        assertTrue(progress.isBranchOpen(Branch.ISLANDS))
        assertTrue(progress.isUnlocked(islands[0]))
        assertFalse(progress.isUnlocked(islands[1]))
        progress = win(progress, islands[0])
        assertTrue(progress.isUnlocked(islands[1]))
        assertFalse(progress.isUnlocked(islands[2]))
    }

    @Test
    fun portalsAndLocksDoNotOpenMixed() {
        var progress = winAll(CampaignProgress.EMPTY, trunk)
        progress = winAll(progress, Campaign.levels(Branch.PORTALS))
        progress = winAll(progress, Campaign.levels(Branch.LOCKS))
        progress = winAll(progress, Campaign.levels(Branch.ISLANDS))
        assertFalse(progress.isBranchOpen(Branch.MIXED))
        assertEquals(listOf(Branch.WALLS, Branch.FAR, Branch.LINES), CampaignProgress.MIXED_FEEDERS)
    }

    @Test
    fun completedLevelStaysOpenWithoutItsPrerequisites() {
        val walls = Campaign.levels(Branch.WALLS)
        val progress = CampaignProgress.parse("${CampaignProgress.FORMAT_TAG}${walls[4].id}:2")
        assertTrue(progress.isUnlocked(walls[4]))
        assertFalse(progress.isUnlocked(walls[5]))
        assertFalse(progress.isUnlocked(walls[3]))
    }

    @Test
    fun bestStarsNeverDrop() {
        val level = trunk.first()
        val fast = level.timeLimitSeconds * 1000L
        val first = CampaignProgress.EMPTY.record(level, won = true, livesLost = 0, hintsUsed = 0, timeMillis = fast)
        assertEquals(3, first.earned)
        assertEquals(0, first.previous)
        assertTrue(first.improved)
        assertTrue(first.firstCompletion)
        assertEquals(3, first.progress.stars(level))

        val worse = first.progress.record(level, won = true, livesLost = 1, hintsUsed = 1)
        assertEquals(1, worse.earned)
        assertEquals(3, worse.best)
        assertFalse(worse.improved)
        assertFalse(worse.firstCompletion)
        assertSame(first.progress, worse.progress)

        val lost = first.progress.record(level, won = false, livesLost = 1, hintsUsed = 0)
        assertEquals(0, lost.earned)
        assertEquals(3, lost.progress.stars(level))

        val low = CampaignProgress.EMPTY.record(level, won = true, livesLost = 1, hintsUsed = 0, timeMillis = fast)
        val better = low.progress.record(level, won = true, livesLost = 0, hintsUsed = 0, timeMillis = fast)
        assertEquals(2, low.earned)
        assertTrue(better.improved)
        assertFalse(better.firstCompletion)
        assertEquals(3, better.progress.stars(level))
        assertEquals(3, better.progress.totalStars)
    }

    @Test
    fun withStarsKeepsTheBest() {
        val level = trunk[2]
        val two = CampaignProgress.EMPTY.withStars(level, 2)
        assertTrue(two.improved)
        assertEquals(2, two.progress.stars(level))
        val one = two.progress.withStars(level, 1)
        assertSame(two.progress, one.progress)
        assertEquals(2, one.best)
        assertEquals(3, two.progress.withStars(level, 7).progress.stars(level))
        assertSame(CampaignProgress.EMPTY, CampaignProgress.EMPTY.withStars(level, 0).progress)
    }

    @Test
    fun serializationRoundTrips() {
        assertEquals("", CampaignProgress.EMPTY.serialize())
        assertEquals(CampaignProgress.EMPTY, CampaignProgress.parse(""))
        assertEquals(CampaignProgress.EMPTY, CampaignProgress.parse(null))

        var progress = winAll(CampaignProgress.EMPTY, trunk)
        progress = win(progress, trunk[3], stars = 3)
        progress = win(progress, Campaign.levels(Branch.FAR)[0], stars = 2)
        val text = progress.serialize()
        assertTrue(text, text.startsWith(CampaignProgress.FORMAT_TAG))
        val restored = CampaignProgress.parse(text)
        assertEquals(progress, restored)
        assertEquals(text, restored.serialize())
        // One star per trunk level, two more on trunk[3], two on the far level.
        assertEquals(trunk.size + 2 + 2, restored.totalStars)
        assertEquals(1, restored.completedCount(Branch.FAR))
        assertEquals(3, restored.stars(trunk[3]))
    }

    @Test
    fun parseSkipsBrokenAndUnknownEntries() {
        val text = CampaignProgress.FORMAT_TAG +
            "trunk-01:3,bogus-01:2,trunk-02:x,trunk-03:9,trunk-04:0,::,trunk-05,walls-01:2:1," +
            " trunk-06 : 2 ,trunk-01:1,,far-99:3,trunk-07:-1"
        val progress = CampaignProgress.parse(text)
        assertEquals(3, progress.stars(trunk[0]))
        assertEquals(2, progress.stars(trunk[5]))
        assertEquals(5, progress.totalStars)
        for (i in listOf(1, 2, 3, 4, 6)) assertEquals(trunk[i].id, 0, progress.stars(trunk[i]))
        assertEquals(0, progress.stars(Campaign.levels(Branch.WALLS)[0]))

        for (garbage in listOf("%%%", ",,,", ":", "trunk-01", "\u0000\n\t", "x".repeat(1000), CampaignProgress.FORMAT_TAG)) {
            assertEquals(garbage, CampaignProgress.EMPTY, CampaignProgress.parse(garbage))
        }
    }

    /**
     * Text from before the current boards and star rules has no format tag. Its levels stay completed
     * with one star each, so whatever they opened stays open.
     */
    @Test
    fun legacyTextKeepsOnlyCompletion() {
        val walls = Campaign.levels(Branch.WALLS)
        val legacy = trunk.joinToString(",") { "${it.id}:3" } + ",${walls[0].id}:2,${walls[1].id}:1,bogus-01:3"
        val progress = CampaignProgress.parse(legacy)
        for (level in trunk) assertEquals(level.id, 1, progress.stars(level))
        assertEquals(1, progress.stars(walls[0]))
        assertEquals(1, progress.stars(walls[1]))
        assertEquals(trunk.size + 2, progress.totalStars)
        assertTrue(progress.isBranchOpen(Branch.FAR))
        assertTrue(progress.isUnlocked(walls[2]))
        assertFalse(progress.isUnlocked(walls[3]))
        // Stored again, the progress carries the tag and keeps its stars.
        val again = CampaignProgress.parse(progress.serialize())
        assertEquals(progress, again)
        // Better results on the current boards replace the legacy star.
        assertEquals(3, win(progress, trunk[0], stars = 3).stars(trunk[0]))
    }
}
