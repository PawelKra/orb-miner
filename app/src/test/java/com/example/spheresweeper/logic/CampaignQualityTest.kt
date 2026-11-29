package com.example.spheresweeper.logic

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The quality rules of [Campaign] on the pinned boards: every level of a feature branch needs its
 * feature, needs at least its reasoning target, leaves most of its safe cells to work out after the
 * start, and does not open much more or less than its neighbours. The pinned measures
 * ([LevelSpec.work], [LevelSpec.steps]) that set the star time match the built boards.
 */
class CampaignQualityTest {

    private val geometries = HashMap<Int, SphereGeometry>()

    private fun geometry(frequency: Int): SphereGeometry =
        geometries.getOrPut(frequency) { SphereGeometry.build(frequency) }

    private val measures: Map<String, CampaignQuality.Measure> by lazy {
        Campaign.all.associate { spec ->
            spec.id to CampaignQuality.measure(Campaign.buildLevel(spec, geometry(spec.frequency)), geometry(spec.frequency))
        }
    }

    @Test
    fun everyLevelNeedsItsFeature() {
        val problems = ArrayList<String>()
        for (spec in Campaign.all) {
            val m = measures.getValue(spec.id)
            if (!m.solved) problems.add("${spec.id} not solved")
            if (!CampaignQuality.meetsFeatureRule(spec, m)) {
                problems.add("${spec.id} needs ${m.needs}, asked ${CampaignQuality.required(spec)}")
            }
        }
        assertTrue(problems.joinToString("\n"), problems.isEmpty())
    }

    @Test
    fun mixedLevelsNeedSeveralFeatures() {
        for (spec in Campaign.levels(Branch.MIXED)) {
            val needs = measures.getValue(spec.id).needs
            val count = listOf(CampaignQuality.Need.WALLS, CampaignQuality.Need.FAR, CampaignQuality.Need.LINES)
                .count { it in needs }
            assertTrue("${spec.id} needs $needs", count >= 2)
            if (spec.number >= Campaign.MIXED_ALL_FEATURES_FROM) assertEquals("${spec.id} needs $needs", 3, count)
        }
    }

    @Test
    fun reasoningMeetsTheTargetAndThePinsMatch() {
        for (spec in Campaign.all) {
            val m = measures.getValue(spec.id)
            assertTrue("${spec.id} reasoning ${m.reasoning} < ${spec.reasoning}", m.reasoning >= spec.reasoning)
            assertEquals("${spec.id} pinned steps", m.reasoning, spec.steps)
            assertEquals("${spec.id} pinned work", m.work, spec.work)
        }
        // Only the first trunk levels, which teach the rules, may be cleared by single numbers alone.
        val withoutReasoning = Campaign.all.filter { measures.getValue(it.id).reasoning == 0 }.map { it.id }
        assertTrue("$withoutReasoning", withoutReasoning.all { it.startsWith("trunk-") })
        assertTrue("$withoutReasoning", withoutReasoning.size <= 3)
    }

    @Test
    fun openingLeavesWorkAndChangesSmoothly() {
        for (branch in Branch.values()) {
            var previous: Double? = null
            for (spec in Campaign.levels(branch)) {
                val share = measures.getValue(spec.id).openingShare
                assertTrue("${spec.id} opening $share", share >= Campaign.MIN_OPENING && share <= Campaign.MAX_OPENING)
                if (previous != null) {
                    assertTrue(
                        "${spec.id} opening $share after $previous",
                        Math.abs(share - previous) <= Campaign.MAX_OPENING_JUMP,
                    )
                }
                previous = share
            }
        }
    }

    /** Star times grow from the first to the last level of every branch and stay within [MAX_STAR_SECONDS]. */
    @Test
    fun starTimesGrowAlongEveryBranch() {
        for (branch in Branch.values()) {
            val levels = Campaign.levels(branch)
            assertTrue("$branch", levels.first().timeLimitSeconds < levels.last().timeLimitSeconds)
            for (level in levels) assertTrue("${level.id} ${level.timeLimitSeconds}", level.timeLimitSeconds <= MAX_STAR_SECONDS)
        }
    }

    companion object {
        /** Longest star time of any level: 15 minutes. */
        private const val MAX_STAR_SECONDS = 900

        /** Variants the search of [main] tries per level before it gives up. */
        private const val MAX_VARIANTS = 3000

        /**
         * Searches the pinned variants of [Campaign] anew for the current tuning and prints them in
         * source form, ready to replace its PINS table. Run it like the main function of
         * CampaignGoldenTest. A level without a fitting variant is printed as a comment.
         */
        @JvmStatic
        fun main(args: Array<String>) {
            val geometries = HashMap<Int, SphereGeometry>()
            println("    private val PINS: Map<Branch, List<LevelPin>> = mapOf(")
            for (branch in Branch.values()) {
                println("        Branch.$branch to listOf(")
                var previous: Double? = null
                for (base in Campaign.levels(branch)) {
                    val g = geometries.getOrPut(base.frequency) { SphereGeometry.build(base.frequency) }
                    var found: String? = null
                    for (variant in 0 until MAX_VARIANTS) {
                        val spec = base.copy(variant = variant, seed = Campaign.seedFor(base.id, variant))
                        val level = try {
                            Campaign.buildLevel(spec, g)
                        } catch (e: IllegalStateException) {
                            continue
                        } catch (e: IllegalArgumentException) {
                            continue
                        }
                        val m = CampaignQuality.measure(level, g)
                        val share = m.openingShare
                        val fits = m.solved && m.reasoning >= spec.reasoning &&
                            (spec.rooms < 2 || level.layout.regionCount == spec.rooms) &&
                            CampaignQuality.meetsFeatureRule(spec, m) &&
                            share >= Campaign.MIN_OPENING && share <= Campaign.MAX_OPENING &&
                            (previous == null || Math.abs(share - previous) <= Campaign.MAX_OPENING_JUMP)
                        if (!fits) continue
                        found = "LevelPin($variant, ${m.work}, ${m.reasoning}),"
                        previous = share
                        break
                    }
                    println("            " + (found ?: "// ${base.id}: no variant fits"))
                }
                println("        ),")
            }
            println("    )")
        }
    }
}
