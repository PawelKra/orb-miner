package com.example.spheresweeper.logic

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.random.Random

class BoardFeaturesTest {

    private val geometries = HashMap<Int, SphereGeometry>()

    private fun geometry(frequency: Int): SphereGeometry =
        geometries.getOrPut(frequency) { SphereGeometry.build(frequency) }

    private fun featuresOf(branch: Branch): Set<BoardFeature> {
        val spec = Campaign.levels(branch).first()
        val level = Campaign.buildLevel(spec, geometry(spec.frequency))
        return BoardFeatures.of(level.layout, level.board)
    }

    @Test
    fun trunkLevelHasNoFeatures() {
        assertEquals(emptySet<BoardFeature>(), featuresOf(Branch.TRUNK))
    }

    /** The locks branch starts with rooms alone, which show the walls between them, and nothing else. */
    @Test
    fun firstLevelOfEachBranchShowsItsOwnFeature() {
        assertEquals(setOf(BoardFeature.WALLS), featuresOf(Branch.WALLS))
        assertEquals(setOf(BoardFeature.FAR), featuresOf(Branch.FAR))
        assertEquals(setOf(BoardFeature.LINES), featuresOf(Branch.LINES))
        assertEquals(setOf(BoardFeature.PORTALS), featuresOf(Branch.PORTALS))
        assertEquals(setOf(BoardFeature.WALLS, BoardFeature.ROOMS), featuresOf(Branch.LOCKS))
    }

    @Test
    fun locksJoinTheRoomsAfterTheRoomsOnlyLevels() {
        val spec = Campaign.levels(Branch.LOCKS)[Campaign.ROOMS_ONLY_LEVELS.last]
        val level = Campaign.buildLevel(spec, geometry(spec.frequency))
        assertEquals(
            listOf(BoardFeature.WALLS, BoardFeature.ROOMS, BoardFeature.LOCKS),
            BoardFeatures.of(level.layout, level.board).toList(),
        )
    }

    @Test
    fun islandsComeWithThePortalsThatJoinThem() {
        assertEquals(listOf(BoardFeature.PORTALS, BoardFeature.ISLANDS), featuresOf(Branch.ISLANDS).toList())
    }

    @Test
    fun roomsBringTheirWalls() {
        val g = geometry(BoardSize.SMALL.frequency)
        val layout = BoardLayout.generate(g, 0, 0, 0, 0, Random(7), roomCount = 3)
        val board = MinesweeperBoard(layout.scopes, 5, present = layout.presentMask())
        assertTrue(layout.hasRooms)
        assertEquals(listOf(BoardFeature.WALLS, BoardFeature.ROOMS), BoardFeatures.of(layout, board).toList())
    }

    @Test
    fun classicLayoutHasNoFeatures() {
        val layout = BoardLayout.classic(geometry(3))
        val board = MinesweeperBoard(layout.scopes, 10)
        assertEquals(emptySet<BoardFeature>(), BoardFeatures.of(layout, board))
    }

    @Test
    fun featuresComeInDeclarationOrder() {
        val spec = Campaign.levels(Branch.MIXED).last()
        val level = Campaign.buildLevel(spec, geometry(spec.frequency))
        val features = BoardFeatures.of(level.layout, level.board).toList()
        assertEquals(listOf(BoardFeature.WALLS, BoardFeature.FAR, BoardFeature.LINES), features)
    }
}
