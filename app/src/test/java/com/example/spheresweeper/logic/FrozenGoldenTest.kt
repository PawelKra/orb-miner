package com.example.spheresweeper.logic

import org.junit.Assert.assertEquals
import org.junit.Assert.fail
import org.junit.Test

/**
 * Freezes frozen puzzles for a fixed set of specs of every generation and tier, as
 * [HardBoardV4GoldenTest] freezes hard free boards.
 *
 * A frozen puzzle depends on the layout and the mines of its seed, on the exact order of the steps of
 * [LogicSolver] and, in the hard tier, of [DeepSolver], on the batches of [FrozenPuzzle.reduceClues] and,
 * from [FrozenSpec.GENERATION_TIERS] on, on [FrozenPuzzle.REDUCTIONS], [FrozenPuzzle.hardReductions] and
 * [FrozenPuzzle.hardDeepSteps]. A saved game and a seed in the stats history must rebuild the puzzle
 * that was played, so a released puzzle must never change; after release, change it only together with
 * a generation of its own.
 *
 * The [FrozenSpec.GENERATION_ORIGINAL] values were recorded with the code from before the generation
 * field existed, so they also show that the original puzzles are built bit for bit as before. To record
 * new values on purpose, run [main] with the compiled main and test classes on the class path; it
 * prints the map in source form.
 */
class FrozenGoldenTest {

    @Test
    fun everyFrozenPuzzleMatchesItsRecordedFingerprint() {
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
                "${problems.size} frozen puzzle(s) changed; saved games and seeds would rebuild other puzzles:\n" +
                    problems.joinToString("\n"),
            )
        }
        assertEquals(CASES.size, GOLDEN.size)
    }

    companion object {
        /** Seeds of TINY whose original puzzle single numbers and the mine counter clear alone. */
        val TINY_WITHOUT_PAIR: List<Long> = listOf(21L, 22L, 24L)

        /** The first seed from 21 on of each size whose hard puzzle builds. */
        val HARD_SEEDS: List<Pair<BoardSize, Long>> = listOf(
            BoardSize.TINY to 21L, BoardSize.SMALL to 21L, BoardSize.MEDIUM to 21L, BoardSize.LARGE to 21L,
            BoardSize.HUGE to 23L, BoardSize.GIANT to 21L, BoardSize.MEGA to 21L, BoardSize.GARGANTUAN to 21L,
        )

        /** Every pinned spec, in the order [fingerprints] builds them. */
        val CASES: List<FrozenSpec> = buildList {
            for (size in BoardSize.values()) {
                for (walls in listOf(true, false)) add(FrozenSpec(size, 21L, walls))
            }
            for (size in BoardSize.values()) {
                add(FrozenSpec(size, 21L, walls = true, generation = FrozenSpec.GENERATION_TIERS))
            }
            // Seeds whose original puzzle needs no pair step, so the new generation takes another clue order.
            for (seed in TINY_WITHOUT_PAIR) {
                add(FrozenSpec(BoardSize.TINY, seed, walls = false, generation = FrozenSpec.GENERATION_TIERS))
            }
            for ((size, seed) in HARD_SEEDS) {
                add(FrozenSpec(size, seed, walls = size.ordinal % 2 == 0, generation = FrozenSpec.GENERATION_TIERS, hard = true))
            }
        }

        fun key(spec: FrozenSpec): String =
            "${spec.size.name}/${if (spec.walls) "walls" else "open"}/g${spec.generation}${if (spec.hard) "/hard" else ""}/${spec.seed}"

        /** Expected fingerprint of every case, by [key]. Regenerate with [main]. */
        private val GOLDEN: Map<String, String> = mapOf(
            "TINY/walls/g1/21" to "4ef92b52e7d5ac6d",
            "TINY/open/g1/21" to "f17b708f45eda644",
            "SMALL/walls/g1/21" to "00579e150dc4a00d",
            "SMALL/open/g1/21" to "116ca4e957e66b1b",
            "MEDIUM/walls/g1/21" to "2b7e1aa3cc283702",
            "MEDIUM/open/g1/21" to "e7ffa785564be195",
            "LARGE/walls/g1/21" to "f0674a075590ae95",
            "LARGE/open/g1/21" to "8db214871a3793c0",
            "HUGE/walls/g1/21" to "5ffe3010e4894ddb",
            "HUGE/open/g1/21" to "b0735e7cf35d17e3",
            "GIANT/walls/g1/21" to "dc3c635afabb9221",
            "GIANT/open/g1/21" to "cbfe3351b8d8a405",
            "MEGA/walls/g1/21" to "b63a924a4588b7cb",
            "MEGA/open/g1/21" to "4ef3ccbbacac5a33",
            "GARGANTUAN/walls/g1/21" to "adc1f977fb4c9487",
            "GARGANTUAN/open/g1/21" to "9a313cf9d64e0428",
            "TINY/walls/g2/21" to "7d3a5ee33db45dc2",
            "SMALL/walls/g2/21" to "191f11e7f9689555",
            "MEDIUM/walls/g2/21" to "2b7e1aa3cc283702",
            "LARGE/walls/g2/21" to "f0674a075590ae95",
            "HUGE/walls/g2/21" to "5ffe3010e4894ddb",
            "GIANT/walls/g2/21" to "dc3c635afabb9221",
            "MEGA/walls/g2/21" to "b63a924a4588b7cb",
            "GARGANTUAN/walls/g2/21" to "adc1f977fb4c9487",
            "TINY/open/g2/21" to "badd93015eabe74f",
            "TINY/open/g2/22" to "0b580c1a03e16510",
            "TINY/open/g2/24" to "625d86b8cd0fcb90",
            "TINY/walls/g2/hard/21" to "f2d36ffd12ffcd9c",
            "SMALL/open/g2/hard/21" to "b61875ffaf56a974",
            "MEDIUM/walls/g2/hard/21" to "7592422b56633a0b",
            "LARGE/open/g2/hard/21" to "154cfc32fd2e3c82",
            "HUGE/walls/g2/hard/23" to "3783e688af937c69",
            "GIANT/open/g2/hard/21" to "45525dfdc6cefa7c",
            "MEGA/walls/g2/hard/21" to "488212601ef7cc22",
            "GARGANTUAN/open/g2/hard/21" to "6afed08b67f61ead",
        )

        /** Fingerprint of every case in [CASES], by [key]. */
        fun fingerprints(): LinkedHashMap<String, String> {
            val geometries = HashMap<Int, SphereGeometry>()
            val result = LinkedHashMap<String, String>()
            for (spec in CASES) {
                val geometry = geometries.getOrPut(spec.size.frequency) { SphereGeometry.build(spec.size.frequency) }
                result[key(spec)] = fingerprint(FrozenPuzzle.build(spec, geometry))
            }
            return result
        }

        fun fingerprint(puzzle: PreparedFrozenPuzzle): String =
            fnv1a64(describe(puzzle).toByteArray(Charsets.UTF_8)).toULong().toString(16).padStart(16, '0')

        /**
         * Canonical text of a built puzzle: the spec's size, seed and walls, the focus cell, the sorted
         * mines, the sorted clues and every wall as its corner indices in generator order. The generation
         * and the tier are left out, so the text of an original puzzle reads as before they existed.
         */
        fun describe(puzzle: PreparedFrozenPuzzle): String = buildString {
            append("size=").append(puzzle.spec.size.name)
            append(";seed=").append(puzzle.spec.seed)
            append(";walls=").append(puzzle.spec.walls)
            append(";focus=").append(puzzle.focus)
            append(";mines=").append(puzzle.mines.joinToString(","))
            append(";clues=").append(puzzle.clues.joinToString(","))
            append(";layoutWalls=")
            for (wall in puzzle.layout.walls) append(wall.joinToString(",", "[", "]"))
        }

        private fun fnv1a64(bytes: ByteArray): Long {
            var hash = 0xcbf29ce484222325uL.toLong()
            for (b in bytes) {
                hash = hash xor (b.toLong() and 0xFF)
                hash *= 0x100000001b3L
            }
            return hash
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
