package com.example.spheresweeper.logic

import org.junit.Assert.assertEquals
import org.junit.Assert.fail
import org.junit.Test

/**
 * Freezes hard free boards of the generator version [FreeGameSpec.GENERATOR_HARD_V4] for a fixed set of
 * specs, as [HardBoardGoldenTest] freezes those of [FreeGameSpec.GENERATOR_HARD].
 *
 * A version 4 board depends on the exact order of the steps of [LogicSolver] and, on the hardest level,
 * of [DeepSolver] (including its window limits), on every draw the search takes from the
 * [StableRandom] of the seed and on the version 4 tuning of [BoardSize] ([BoardSize.hardReasoningFor],
 * [BoardSize.hardDeep], [BoardSize.hardProposalsFor]). A saved game and a seed in the stats history must
 * rebuild the board that was played, so a released board must never change; after release, change it
 * only together with a version of its own.
 *
 * The specs cover every size with hard boards and every hard level, each with the size's rooms and
 * without walls, one seed each, plus the size's walls without rooms for two sizes. Each is reduced to
 * the fingerprint of [HardBoardGoldenTest.fingerprint]. To record new values on purpose, run [main] with
 * the compiled main and test classes on the class path; it prints the map in source form.
 */
class HardBoardV4GoldenTest {

    @Test
    fun everyVersion4BoardMatchesItsRecordedFingerprint() {
        val actual = fingerprints()
        val problems = ArrayList<String>()
        for ((key, value) in actual) {
            val expected = GOLDEN[key]
            when {
                expected == null -> problems.add("$key: not recorded, now $value")
                expected != value -> problems.add("$key: expected $expected, now $value")
            }
        }
        for (key in GOLDEN.keys - actual.keys) problems.add("$key: recorded but no longer built")
        if (problems.isNotEmpty()) {
            fail(
                "${problems.size} version 4 board(s) changed; saved games and seeds would rebuild other boards:\n" +
                    problems.joinToString("\n"),
            )
        }
        assertEquals(CASES.size, GOLDEN.size)
    }

    /** One pinned board: [size], [variant], hard [level] and [seed]. */
    data class Case(val size: BoardSize, val variant: HardBoardGoldenTest.Variant, val level: Int, val seed: Long) {
        val key: String get() = "${size.name}/${variant.name}/h$level/$seed"

        fun spec(): FreeGameSpec = FreeGameSpec(
            size, seed,
            rooms = if (variant == HardBoardGoldenTest.Variant.ROOMS) size.rooms else 0,
            walls = variant != HardBoardGoldenTest.Variant.NO_WALLS,
            generator = FreeGameSpec.GENERATOR_HARD_V4,
            hardness = level,
        )
    }

    companion object {
        private const val SEED = 11L

        /** Sizes that also pin their walls without rooms. */
        private val WALLS_ONLY_SIZES = listOf(BoardSize.MEDIUM, BoardSize.HUGE)

        /** Every pinned spec, in the order [fingerprints] builds them. */
        val CASES: List<Case> = buildList {
            for (size in BoardSize.values().filter { it.supportsHard }) {
                for (variant in listOf(HardBoardGoldenTest.Variant.ROOMS, HardBoardGoldenTest.Variant.NO_WALLS)) {
                    for (level in 1..BoardSize.HARD_LEVELS) add(Case(size, variant, level, SEED))
                }
                if (size in WALLS_ONLY_SIZES) {
                    for (level in 1..BoardSize.HARD_LEVELS) add(Case(size, HardBoardGoldenTest.Variant.WALLS_ONLY, level, SEED))
                }
            }
        }

        /** Expected fingerprint of every case, by [Case.key]. Regenerate with [main]. */
        private val GOLDEN: Map<String, String> = mapOf(
            "SMALL/ROOMS/h1/11" to "1c81bad2eaa39d5f",
            "SMALL/ROOMS/h2/11" to "dc3ab230222e82a8",
            "SMALL/ROOMS/h3/11" to "6afd12b3b85fba9b",
            "SMALL/NO_WALLS/h1/11" to "72ce41e972f60d40",
            "SMALL/NO_WALLS/h2/11" to "b7e1410d745da59c",
            "SMALL/NO_WALLS/h3/11" to "01fa1886eb29439e",
            "MEDIUM/ROOMS/h1/11" to "55fd8639d196d58a",
            "MEDIUM/ROOMS/h2/11" to "c8b4a06f80b32f51",
            "MEDIUM/ROOMS/h3/11" to "9265d445b93b69d0",
            "MEDIUM/NO_WALLS/h1/11" to "c005e5a278e65f43",
            "MEDIUM/NO_WALLS/h2/11" to "2191bf9be8656780",
            "MEDIUM/NO_WALLS/h3/11" to "bad22ecb5671bd83",
            "MEDIUM/WALLS_ONLY/h1/11" to "aea2017994307dc7",
            "MEDIUM/WALLS_ONLY/h2/11" to "226a89f1809d294c",
            "MEDIUM/WALLS_ONLY/h3/11" to "07d4884d1faf5415",
            "LARGE/ROOMS/h1/11" to "5b27a8c502ccf4bd",
            "LARGE/ROOMS/h2/11" to "7a316775463393f8",
            "LARGE/ROOMS/h3/11" to "1739486069e4aae6",
            "LARGE/NO_WALLS/h1/11" to "ddf49aa7d458f2f8",
            "LARGE/NO_WALLS/h2/11" to "f78527131da08c4b",
            "LARGE/NO_WALLS/h3/11" to "ab81da9dd5697fdc",
            "HUGE/ROOMS/h1/11" to "2a6be779a668106f",
            "HUGE/ROOMS/h2/11" to "0da97f5b30d17f35",
            "HUGE/ROOMS/h3/11" to "c876f4fed9b68560",
            "HUGE/NO_WALLS/h1/11" to "540e3d0155182be5",
            "HUGE/NO_WALLS/h2/11" to "292014018c920726",
            "HUGE/NO_WALLS/h3/11" to "c6e75fec4d371f1b",
            "HUGE/WALLS_ONLY/h1/11" to "3d5e227c11ca6a3e",
            "HUGE/WALLS_ONLY/h2/11" to "fdc098367dc05283",
            "HUGE/WALLS_ONLY/h3/11" to "d2bd01777689f44d",
            "GIANT/ROOMS/h1/11" to "33c4e43c1a1f12a7",
            "GIANT/ROOMS/h2/11" to "e4b7e2930b235cff",
            "GIANT/ROOMS/h3/11" to "01f68708f93692e2",
            "GIANT/NO_WALLS/h1/11" to "fe6fdd6185db49a1",
            "GIANT/NO_WALLS/h2/11" to "770627da5b251569",
            "GIANT/NO_WALLS/h3/11" to "c2e710b22f5fe2a6",
            "MEGA/ROOMS/h1/11" to "650827735fb42628",
            "MEGA/ROOMS/h2/11" to "cc62717badf3412b",
            "MEGA/ROOMS/h3/11" to "777035a40a360e2e",
            "MEGA/NO_WALLS/h1/11" to "3eb6eaeb87137d9d",
            "MEGA/NO_WALLS/h2/11" to "e3241fb1613d98c2",
            "MEGA/NO_WALLS/h3/11" to "780678f1ff141964",
            "GARGANTUAN/ROOMS/h1/11" to "382f09619267a710",
            "GARGANTUAN/ROOMS/h2/11" to "b4e8cb6ae07ad8f0",
            "GARGANTUAN/ROOMS/h3/11" to "8a26adf6898afe18",
            "GARGANTUAN/NO_WALLS/h1/11" to "8c80de843398b533",
            "GARGANTUAN/NO_WALLS/h2/11" to "1321ac55e5c02606",
            "GARGANTUAN/NO_WALLS/h3/11" to "52e99336f9e7b013",
        )

        /** Fingerprint of every case in [CASES], by [Case.key]. */
        fun fingerprints(): LinkedHashMap<String, String> {
            val geometries = HashMap<Int, SphereGeometry>()
            val result = LinkedHashMap<String, String>()
            for (case in CASES) {
                val spec = case.spec()
                val geometry = geometries.getOrPut(spec.size.frequency) { SphereGeometry.build(spec.size.frequency) }
                result[case.key] = HardBoardGoldenTest.fingerprint(FreeGame.build(spec, geometry))
            }
            return result
        }

        /** Prints [GOLDEN] in source form for the current generators. */
        @JvmStatic
        fun main(args: Array<String>) {
            println("        private val GOLDEN: Map<String, String> = mapOf(")
            for ((key, value) in fingerprints()) println("            \"$key\" to \"$value\",")
            println("        )")
        }
    }
}
