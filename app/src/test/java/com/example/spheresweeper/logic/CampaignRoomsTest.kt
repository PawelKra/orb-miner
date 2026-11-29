package com.example.spheresweeper.logic

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Levels with rooms: only the locks branch has them. Its first levels ([Campaign.ROOMS_ONLY_LEVELS])
 * have rooms alone, so the player meets rooms before any other feature joins them; the locks follow.
 * With rooms, locks stand only at passages, so a built level may have fewer than [LevelSpec.locks].
 * These tests check that the placed locks still teach the feature and grow along the branch, and that
 * every level builds fast enough to be generated on the device.
 */
class CampaignRoomsTest {

    private val geometries = HashMap<Int, SphereGeometry>()

    private fun geometry(frequency: Int): SphereGeometry =
        geometries.getOrPut(frequency) { SphereGeometry.build(frequency) }

    @Test
    fun onlyTheLocksBranchHasRoomsAndTheyFit() {
        for (spec in Campaign.all) {
            if (spec.branch == Branch.LOCKS) {
                assertTrue("${spec.id} rooms ${spec.rooms}", spec.rooms >= 2)
                assertTrue("${spec.id} rooms fit", spec.rooms <= BoardLayout.maxRoomCount(geometry(spec.frequency)))
            } else {
                assertEquals("${spec.id} rooms", 0, spec.rooms)
            }
        }
        val levels = Campaign.levels(Branch.LOCKS)
        for (i in 1 until levels.size) {
            assertTrue("${levels[i].id} rooms never drop", levels[i].rooms >= levels[i - 1].rooms)
        }
        assertEquals(3, levels.first().rooms)
        assertEquals(8, levels.last().rooms)
    }

    /**
     * Rooms-only levels have no lock; every later level has at least one, never more than asked for,
     * and the placed count falls by at most [MAX_DROP] from one level to the next.
     */
    @Test
    fun placedLocksStayPresentAndGrowAlongTheBranch() {
        var previous = -1
        val counts = ArrayList<Int>()
        for (spec in Campaign.levels(Branch.LOCKS)) {
            val level = Campaign.buildLevel(spec, geometry(spec.frequency))
            assertTrue("${spec.id} has rooms", level.layout.hasRooms)
            assertEquals("${spec.id} room count", spec.rooms, level.layout.regionCount)
            val count = level.board.lockCount
            if (spec.number in Campaign.ROOMS_ONLY_LEVELS) {
                assertEquals("${spec.id} locks", 0, count)
                continue
            }
            assertTrue("${spec.id} placed $count of ${spec.locks}", count in 1..spec.locks)
            if (previous >= 0) assertTrue("${spec.id} placed $count after $previous", count >= previous - MAX_DROP)
            previous = count
            counts.add(count)
        }
        assertTrue("locks grow from ${counts.first()} to ${counts.last()}", counts.last() > counts.first())
    }

    /** All 150 levels build within [MAX_TOTAL_MILLIS] together, each with few redrawn layouts. */
    @Test
    fun levelsBuildQuickly() {
        for (spec in Campaign.all) geometry(spec.frequency)
        val startNanos = System.nanoTime()
        var slowest = 0L
        var slowestId = ""
        for (spec in Campaign.all) {
            val levelStart = System.nanoTime()
            val level = Campaign.buildLevel(spec, geometry(spec.frequency))
            val millis = (System.nanoTime() - levelStart) / 1_000_000
            if (millis > slowest) {
                slowest = millis
                slowestId = spec.id
            }
            assertTrue("${spec.id} redraws ${level.redraws}", level.redraws < MAX_REDRAWS)
        }
        val millis = (System.nanoTime() - startNanos) / 1_000_000
        assertTrue("150 levels took $millis ms, slowest $slowestId $slowest ms", millis < MAX_TOTAL_MILLIS)
        assertTrue("$slowestId took $slowest ms", slowest < MAX_LEVEL_MILLIS)
    }

    private companion object {
        const val MAX_DROP = 2
        const val MAX_REDRAWS = 50
        const val MAX_TOTAL_MILLIS = 20_000L

        /** One level on a desktop JVM; a phone is several times slower and still well under a second. */
        const val MAX_LEVEL_MILLIS = 1_500L
    }
}
