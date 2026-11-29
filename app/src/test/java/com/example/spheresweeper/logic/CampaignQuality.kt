package com.example.spheresweeper.logic

/**
 * Measures of a built campaign level for the quality rules of [Campaign]: the opening, the reasoning
 * steps and which features the board needs. Used by CampaignQualityTest and by the search that picked
 * the pinned seed variants.
 *
 * A feature is needed when [LogicSolver] cannot clear the board while it may not read the numbers of
 * the feature's cells ([featureCells]). An ignored cell gets a lock that never opens, so its number is
 * never used; cells showing 0 are never ignored, because in the game they spread on their own and
 * need no reading.
 */
object CampaignQuality {

    /** Features whose numbers a level may need. */
    enum class Need {
        /** Plain cells beside a free wall (inside one region) with a mine behind it. */
        WALLS,

        /** Plain cells beside a wall between two rooms with a mine behind it. */
        ROOMS,

        FAR,
        LINES,
        PORTALS,
        LOCKS,
    }

    class Measure(
        /** Safe present cells. */
        val safe: Int,
        /** Safe cells revealed by the start alone. */
        val opening: Int,
        /** [LogicSolver.reasoningSteps] of the full solve. */
        val reasoning: Int,
        val solved: Boolean,
        /** Features whose numbers the board needs. */
        val needs: Set<Need>,
    ) {
        val openingShare: Double get() = opening.toDouble() / safe

        /** Safe cells left to work out after the start ([LevelSpec.work]). */
        val work: Int get() = safe - opening
    }

    fun measure(level: PreparedLevel, geometry: SphereGeometry): Measure {
        val layout = level.layout
        val solver = LogicSolver(layout.scopes, layout.presentMask())
        solver.load(mineMask(level), lockThresholds(level), level.lockRegions)
        solver.reveal(level.start)
        val opening = solver.revealedCount
        val solved = solver.run()
        val needs = LinkedHashSet<Need>()
        for (need in Need.values()) {
            val cells = featureCells(level, geometry, need)
            if (cells.any { it } && !solvesIgnoring(level, cells)) needs.add(need)
        }
        return Measure(layout.presentCount - level.mines.size, opening, solver.reasoningSteps, solved, needs)
    }

    /** Features [spec] must need, and how many of them at least. */
    fun required(spec: LevelSpec): Pair<Set<Need>, Int> = when (spec.branch) {
        Branch.TRUNK -> emptySet<Need>() to 0
        Branch.WALLS -> setOf(Need.WALLS) to 1
        Branch.FAR -> setOf(Need.FAR) to 1
        Branch.LINES -> setOf(Need.LINES) to 1
        Branch.PORTALS, Branch.ISLANDS -> setOf(Need.PORTALS) to 1
        Branch.LOCKS ->
            if (spec.number in Campaign.ROOMS_ONLY_LEVELS) setOf(Need.ROOMS) to 1 else setOf(Need.LOCKS) to 1
        Branch.MIXED -> setOf(Need.WALLS, Need.FAR, Need.LINES) to
            if (spec.number >= Campaign.MIXED_ALL_FEATURES_FROM) 3 else 2
    }

    /** True when [measure] meets the feature rule of [spec]. */
    fun meetsFeatureRule(spec: LevelSpec, measure: Measure): Boolean {
        val (features, count) = required(spec)
        return features.count { it in measure.needs } >= count
    }

    /** Cells whose numbers make up [need] on [level] and show more than 0. */
    fun featureCells(level: PreparedLevel, geometry: SphereGeometry, need: Need): BooleanArray {
        val layout = level.layout
        val cellCount = layout.scopes.size
        val mines = mineMask(level)
        val result = BooleanArray(cellCount)
        for (cell in 0 until cellCount) {
            if (!layout.isPresent(cell) || mines[cell] || number(layout, mines, cell) == 0) continue
            result[cell] = when (need) {
                Need.WALLS, Need.ROOMS -> {
                    if (layout.isFar(cell) || layout.isLine(cell)) {
                        false
                    } else {
                        val links = layout.links[cell]
                        geometry.neighbors[cell].any { nb ->
                            layout.isPresent(nb) && mines[nb] && links.binarySearch(nb) < 0 &&
                                (layout.regionOf(nb) == layout.regionOf(cell)) == (need == Need.WALLS)
                        }
                    }
                }
                Need.FAR -> layout.isFar(cell)
                Need.LINES -> layout.isLine(cell)
                Need.PORTALS -> layout.isPortal(cell)
                Need.LOCKS -> level.board.lockThreshold(cell) > 0
            }
        }
        return result
    }

    /** True when the solver clears [level] from its start without reading the numbers of [ignored] cells. */
    fun solvesIgnoring(level: PreparedLevel, ignored: BooleanArray): Boolean {
        val layout = level.layout
        val cellCount = layout.scopes.size
        val thresholds = lockThresholds(level)
        val given = level.lockRegions
        var regions = given
        if (given != null && (0 until cellCount).any { ignored[it] && given[it] < 0 }) {
            // An ignored cell outside every lock region counts in a region of its own, which never fills.
            val spare = (given.maxOrNull() ?: -1) + 1
            regions = IntArray(cellCount) { if (ignored[it] && given[it] < 0) spare else given[it] }
        }
        for (cell in 0 until cellCount) if (ignored[cell]) thresholds[cell] = cellCount + 1
        val solver = LogicSolver(layout.scopes, layout.presentMask())
        solver.load(mineMask(level), thresholds, regions)
        solver.reveal(level.start)
        return solver.run()
    }

    fun mineMask(level: PreparedLevel): BooleanArray {
        val mask = BooleanArray(level.layout.scopes.size)
        for (cell in level.mines) mask[cell] = true
        return mask
    }

    fun lockThresholds(level: PreparedLevel): IntArray =
        IntArray(level.layout.scopes.size) { level.board.lockThreshold(it) }

    private fun number(layout: BoardLayout, mines: BooleanArray, cell: Int): Int =
        layout.scopes[cell].count { mines[it] }
}
