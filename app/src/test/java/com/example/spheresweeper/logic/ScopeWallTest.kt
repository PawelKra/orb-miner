package com.example.spheresweeper.logic

import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Scopes agree with the drawn walls. On free boards of every [BoardSize] (with rooms and walls, with
 * walls only, without walls) and on every campaign level:
 * - V1: two present geometric neighbours that are not linked are separated by a drawn wall segment;
 * - V2: no drawn wall segment separates a linked pair;
 * - V3: a cell that is neither far nor a line cell sees exactly its links, and every geometric
 *   neighbour left out of its scope is behind a drawn wall.
 * On free boards also:
 * - V5: after every safe cell is revealed, each revealed number equals the mines in the cell's scope;
 * - V6: every cell the start reveal opens, other than the start, lies in the scope of a revealed zero
 *   whose lock is open, so the flood fill spreads from zeros only.
 */
class ScopeWallTest {

    private val geometries = HashMap<Int, SphereGeometry>()

    private fun geometry(frequency: Int): SphereGeometry =
        geometries.getOrPut(frequency) { SphereGeometry.build(frequency) }

    private fun pairKey(a: Int, b: Int, n: Int): Long = minOf(a, b).toLong() * n + maxOf(a, b)

    /**
     * Cell pairs separated by a segment of [BoardLayout.walls], as the renderer draws them: each wall is
     * a chain of corner indices, and each step of the chain is the edge between two cells.
     */
    private fun drawnWallPairs(g: SphereGeometry, layout: BoardLayout, label: String): HashSet<Long> {
        val n = g.cellCount
        val edgeByPoints = HashMap<Long, Long>()
        for (cell in 0 until n) {
            val start = g.cornerStart[cell]
            val end = g.cornerStart[cell + 1]
            for (k in start until end) {
                val next = if (k + 1 < end) k + 1 else start
                edgeByPoints[pairKey(g.cornerPoint[k], g.cornerPoint[next], g.pointCount)] =
                    pairKey(cell, g.edgeNeighbor[k], n)
            }
        }
        val result = HashSet<Long>()
        for ((index, wall) in layout.walls.withIndex()) {
            for (k in 0 until wall.size - 1) {
                val p = g.cornerPoint[wall[k]]
                val q = g.cornerPoint[wall[k + 1]]
                val pair = edgeByPoints[pairKey(p, q, g.pointCount)]
                    ?: throw AssertionError("$label: wall $index segment $k joins points $p-$q, which is no cell edge")
                result.add(pair)
            }
        }
        return result
    }

    /**
     * V1, V2 and V3 for [layout]; adds a message per violation to [violations] and returns the number of
     * cell pairs separated by a drawn wall.
     */
    private fun checkScopesAndWalls(
        g: SphereGeometry, layout: BoardLayout, label: String, violations: MutableList<String>,
    ): Int {
        val n = g.cellCount
        val drawn = drawnWallPairs(g, layout, label)
        for (c in 0 until n) {
            if (!layout.isPresent(c)) continue
            val plain = !layout.isFar(c) && !layout.isLine(c)
            for (nb in g.neighbors[c]) {
                if (!layout.isPresent(nb)) continue
                val linked = layout.links[c].contains(nb)
                val isDrawn = drawn.contains(pairKey(c, nb, n))
                if (!linked && !isDrawn) violations += "V1 $label: cells $c,$nb are not linked and have no wall"
                if (linked && isDrawn) violations += "V2 $label: cells $c,$nb are linked but a wall separates them"
                if (plain && !layout.scopes[c].contains(nb) && !isDrawn) {
                    violations += "V3 $label: cell $c leaves neighbour $nb out of its scope without a wall"
                }
            }
            if (plain && !layout.scopes[c].contentEquals(layout.links[c])) {
                violations += "V3 $label: cell $c scope ${layout.scopes[c].toList()} != links ${layout.links[c].toList()}"
            }
        }
        return drawn.size
    }

    /** V6 on the board as built, then V5 after revealing every safe cell. */
    private fun checkPlay(game: PreparedFreeGame, n: Int, label: String, violations: MutableList<String>) {
        val layout = game.layout
        val board = game.board
        val reachedByZero = BooleanArray(n)
        for (z in 0 until n) {
            if (board.isRevealed(z) && board.adjacentMines(z) == 0 && board.isLockOpen(z)) {
                for (c in layout.scopes[z]) reachedByZero[c] = true
            }
        }
        for (c in 0 until n) {
            if (board.isRevealed(c) && c != game.start && !reachedByZero[c]) {
                violations += "V6 $label: start reveal opened cell $c outside the scope of every open zero"
            }
        }
        for (c in 0 until n) {
            if (layout.isPresent(c) && !board.isMine(c)) board.reveal(c)
        }
        for (c in 0 until n) {
            if (!board.isRevealed(c)) continue
            val inScope = layout.scopes[c].count { board.isMine(it) }
            if (inScope != board.adjacentMines(c)) {
                violations += "V5 $label: cell $c shows ${board.adjacentMines(c)} but its scope holds $inScope mines"
            }
        }
    }

    private fun assertNoViolations(what: String, violations: List<String>) {
        assertTrue(
            "$what: ${violations.size} violations, first ones:\n" + violations.take(MAX_SHOWN).joinToString("\n"),
            violations.isEmpty(),
        )
    }

    private fun checkFreeBoards(variantIndex: Int, variant: String, walls: Boolean, withRooms: Boolean) {
        val violations = ArrayList<String>()
        for (size in BoardSize.values()) {
            val g = geometry(size.frequency)
            val rooms = if (withRooms) size.rooms else 0
            var built = 0
            var wallPairs = 0
            for (s in 0 until SEEDS) {
                val seed = s * 7919L + size.ordinal * 1_000_003L + variantIndex
                val label = "$size seed=$seed $variant"
                val game = try {
                    FreeGame.build(FreeGameSpec(size, seed, rooms, walls), g)
                } catch (e: IllegalStateException) {
                    continue
                } catch (e: IllegalArgumentException) {
                    continue
                }
                built++
                wallPairs += checkScopesAndWalls(g, game.layout, label, violations)
                checkPlay(game, g.cellCount, label, violations)
            }
            assertTrue("$size $variant: no seed out of $SEEDS built a board", built > 0)
            if (walls && size.walls > 0) {
                assertTrue("$size $variant: no board out of $built drew a wall", wallPairs > 0)
            }
        }
        assertNoViolations("free boards $variant", violations)
    }

    @Test
    fun freeBoardsWithRoomsAndWallsMatchTheirScopes() = checkFreeBoards(0, "rooms+walls", walls = true, withRooms = true)

    @Test
    fun freeBoardsWithWallsOnlyMatchTheirScopes() = checkFreeBoards(1, "walls", walls = true, withRooms = false)

    @Test
    fun freeBoardsWithoutWallsMatchTheirScopes() = checkFreeBoards(2, "no walls", walls = false, withRooms = false)

    @Test
    fun campaignLevelsMatchTheirScopes() {
        val violations = ArrayList<String>()
        for (spec in Campaign.all) {
            val g = geometry(spec.frequency)
            val level = Campaign.buildLevel(spec, g)
            checkScopesAndWalls(g, level.layout, "level ${spec.id}", violations)
        }
        assertNoViolations("campaign", violations)
    }

    private companion object {
        /** Seeds per size and variant. */
        const val SEEDS = 20

        /** Violations listed in a failure message. */
        const val MAX_SHOWN = 10
    }
}
