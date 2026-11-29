package com.example.spheresweeper.logic

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.fail
import org.junit.Test

/**
 * Freezes hard free boards ([FreeGameSpec.GENERATOR_HARD]) for a fixed set of specs.
 *
 * A hard board depends on the exact order of the steps of [LogicSolver] (its reasoning steps drive the
 * search of [NoGuessGenerator.generate]) and on every draw the search takes from the [StableRandom] of
 * the seed. A saved game is checked against the fingerprint of the board its spec rebuilds, and a seed
 * in the stats history must rebuild the board that was played, so a released hard board must never
 * change. Changes in [StableRandom], [BoardLayout], [NoGuessGenerator], [LogicSolver], [SphereGeometry]
 * or the hard tuning of [BoardSize] can all change one.
 *
 * Each spec in [CASES] is built with [FreeGame.build] and reduced to a fingerprint ([fingerprint]):
 * 64-bit FNV-1a over a canonical text ([describe]) holding the spec, the start cell, the sorted mines,
 * the walls, far cells, line cells, ocean, portals and lock thresholds. The specs cover every size with
 * hard boards and every hard level, each with the size's rooms ([Variant.ROOMS]) and without walls
 * ([Variant.NO_WALLS]); a few take the size's walls without rooms ([Variant.WALLS_ONLY]), the spec
 * [FreeGame.draw] falls back to when rooms fail. [GOLDEN] holds the expected fingerprint of every spec.
 *
 * Before release, update the values only on purpose. After release, change a hard board only together
 * with a version of its own ([FreeGameSpec.generator]) that keeps rebuilding the old boards.
 *
 * To record new values on purpose, run [main] with the compiled main and test classes on the class
 * path, e.g. `java -cp <classes>:<kotlin-stdlib.jar> com.example.spheresweeper.logic.HardBoardGoldenTest`.
 * It prints the whole map in source form, ready to replace [GOLDEN]. A failing run also lists every
 * changed key with its new value.
 */
class HardBoardGoldenTest {

    @Test
    fun everyHardBoardMatchesItsRecordedFingerprint() {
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
                "${problems.size} hard board(s) changed; saved games and seeds would rebuild other boards:\n" +
                    problems.joinToString("\n"),
            )
        }
        assertEquals(CASES.size, GOLDEN.size)
    }

    /** One small hard board written out in plain numbers, so a failure here shows what moved. */
    @Test
    fun aSmallHardBoardLooksAsRecorded() {
        val spec = Case(BoardSize.SMALL, Variant.NO_WALLS, 3, 11L).spec()
        val game = FreeGame.build(spec, SphereGeometry.build(spec.size.frequency))
        assertEquals("start", SMALL_START, game.start)
        assertArrayEquals("mines", SMALL_MINES, game.mines)
    }

    /** How the board of a [Case] gets its walls and rooms. */
    enum class Variant {
        /** The size's walls and rooms. */
        ROOMS,

        /** The size's walls without rooms, as [FreeGame.draw] tries after failed draws with rooms. */
        WALLS_ONLY,

        /** No walls and so no rooms. */
        NO_WALLS,
    }

    /** One pinned hard board: [size], [variant], hard [level] and [seed]. */
    data class Case(val size: BoardSize, val variant: Variant, val level: Int, val seed: Long) {
        val key: String get() = "${size.name}/${variant.name}/h$level/$seed"

        fun spec(): FreeGameSpec = FreeGameSpec(
            size, seed,
            rooms = if (variant == Variant.ROOMS) size.rooms else 0,
            walls = variant != Variant.NO_WALLS,
            generator = FreeGameSpec.GENERATOR_HARD,
            hardness = level,
        )
    }

    companion object {
        private const val SMALL_START = 72
        private val SMALL_MINES = intArrayOf(6, 23, 26, 27, 30, 41, 42, 43, 51, 52, 57, 66, 69, 70, 74, 80, 82)

        /** Seeds pinned for every size, variant and level. */
        private val SEEDS = longArrayOf(11L, 12L)

        /** Sizes that also pin their walls without rooms, with the first of [SEEDS]. */
        private val WALLS_ONLY_SIZES = listOf(BoardSize.MEDIUM, BoardSize.HUGE)

        /** Every pinned spec, in the order [fingerprints] builds them. */
        val CASES: List<Case> = buildList {
            for (size in BoardSize.values().filter { it.supportsHard }) {
                for (variant in listOf(Variant.ROOMS, Variant.NO_WALLS)) {
                    for (level in 1..BoardSize.HARD_LEVELS) {
                        for (seed in SEEDS) add(Case(size, variant, level, seed))
                    }
                }
                if (size in WALLS_ONLY_SIZES) {
                    for (level in 1..BoardSize.HARD_LEVELS) add(Case(size, Variant.WALLS_ONLY, level, SEEDS[0]))
                }
            }
        }

        /** Expected fingerprint of every case, by [Case.key]. Regenerate with [main]. */
        private val GOLDEN: Map<String, String> = mapOf(
            "SMALL/ROOMS/h1/11" to "b54c91af6c42c634",
            "SMALL/ROOMS/h1/12" to "2ee8b79dd117a11c",
            "SMALL/ROOMS/h2/11" to "1586b8d8b51e781b",
            "SMALL/ROOMS/h2/12" to "7f2a6ec0436a278f",
            "SMALL/ROOMS/h3/11" to "a71e1cb581d9399d",
            "SMALL/ROOMS/h3/12" to "0371a79f7103f913",
            "SMALL/NO_WALLS/h1/11" to "6b8f2fcfc3dc6463",
            "SMALL/NO_WALLS/h1/12" to "995bff3ab307a14a",
            "SMALL/NO_WALLS/h2/11" to "55dfd7e62b1c61c3",
            "SMALL/NO_WALLS/h2/12" to "ed2d5c8c403baf95",
            "SMALL/NO_WALLS/h3/11" to "38a41a35d095514d",
            "SMALL/NO_WALLS/h3/12" to "63f3d32f653f3d1f",
            "MEDIUM/ROOMS/h1/11" to "e165d0ed3f98de65",
            "MEDIUM/ROOMS/h1/12" to "04a8a0f7d96d354a",
            "MEDIUM/ROOMS/h2/11" to "319c5fd889d144ab",
            "MEDIUM/ROOMS/h2/12" to "6bbed3ad9677efd7",
            "MEDIUM/ROOMS/h3/11" to "e5dd3f500803d5d9",
            "MEDIUM/ROOMS/h3/12" to "958f042fa3075954",
            "MEDIUM/NO_WALLS/h1/11" to "9216f052887df446",
            "MEDIUM/NO_WALLS/h1/12" to "75e237bd8499abf5",
            "MEDIUM/NO_WALLS/h2/11" to "14d5c561e1f4d5be",
            "MEDIUM/NO_WALLS/h2/12" to "f80c698c4c68abeb",
            "MEDIUM/NO_WALLS/h3/11" to "4d2a85be20f1ddc3",
            "MEDIUM/NO_WALLS/h3/12" to "45f79bbcbb6a8902",
            "MEDIUM/WALLS_ONLY/h1/11" to "56bb556cd22287b6",
            "MEDIUM/WALLS_ONLY/h2/11" to "efb35dc7fcbdf9b8",
            "MEDIUM/WALLS_ONLY/h3/11" to "4df0bf1821fddeea",
            "LARGE/ROOMS/h1/11" to "7c0e3647727c31b8",
            "LARGE/ROOMS/h1/12" to "b0747d94f632a8a3",
            "LARGE/ROOMS/h2/11" to "4aa58ea322cfe0d9",
            "LARGE/ROOMS/h2/12" to "8c9b709c8482823f",
            "LARGE/ROOMS/h3/11" to "2a43270eb8446502",
            "LARGE/ROOMS/h3/12" to "417354cd132ad0dc",
            "LARGE/NO_WALLS/h1/11" to "3cb708cf038cb7fe",
            "LARGE/NO_WALLS/h1/12" to "3fc0825a5db0a6df",
            "LARGE/NO_WALLS/h2/11" to "a4ef4d6b413c34f0",
            "LARGE/NO_WALLS/h2/12" to "559ac6937976df9f",
            "LARGE/NO_WALLS/h3/11" to "a549b0bdccddb66c",
            "LARGE/NO_WALLS/h3/12" to "a6a709d94704ae65",
            "HUGE/ROOMS/h1/11" to "25665ba1bc135524",
            "HUGE/ROOMS/h1/12" to "ec1e1e5932b339d0",
            "HUGE/ROOMS/h2/11" to "fab2bda7f7b64675",
            "HUGE/ROOMS/h2/12" to "207fefd491f9040b",
            "HUGE/ROOMS/h3/11" to "08ba5fc4d1af37c4",
            "HUGE/ROOMS/h3/12" to "7b50748b34a6c862",
            "HUGE/NO_WALLS/h1/11" to "b261d9b1fefe77c0",
            "HUGE/NO_WALLS/h1/12" to "7361041e58ab98b0",
            "HUGE/NO_WALLS/h2/11" to "dfd5ad095d8f3acf",
            "HUGE/NO_WALLS/h2/12" to "0769650785a1442b",
            "HUGE/NO_WALLS/h3/11" to "71b8b991e2429aae",
            "HUGE/NO_WALLS/h3/12" to "25f7a9f04edaca5d",
            "HUGE/WALLS_ONLY/h1/11" to "09c52328ef4be345",
            "HUGE/WALLS_ONLY/h2/11" to "31d2e948ddffac01",
            "HUGE/WALLS_ONLY/h3/11" to "e590b05d354be010",
            "GIANT/ROOMS/h1/11" to "cb18b1b1c30e3db0",
            "GIANT/ROOMS/h1/12" to "ef403b91a4fff64e",
            "GIANT/ROOMS/h2/11" to "c50a85b458210c0e",
            "GIANT/ROOMS/h2/12" to "732ed3fd39f98bac",
            "GIANT/ROOMS/h3/11" to "fd5585f8ef599332",
            "GIANT/ROOMS/h3/12" to "abdf88c79a0cb0cd",
            "GIANT/NO_WALLS/h1/11" to "66a29148e1cf17e3",
            "GIANT/NO_WALLS/h1/12" to "ce2270d97fcc4427",
            "GIANT/NO_WALLS/h2/11" to "dd673366a133d163",
            "GIANT/NO_WALLS/h2/12" to "524007b8c742c0c4",
            "GIANT/NO_WALLS/h3/11" to "3c95f5ad157ce6ae",
            "GIANT/NO_WALLS/h3/12" to "ea8ee7676b76c5e6",
            "MEGA/ROOMS/h1/11" to "ef3bc3c73ce5b772",
            "MEGA/ROOMS/h1/12" to "5045790353e9a542",
            "MEGA/ROOMS/h2/11" to "21aff37ef628d200",
            "MEGA/ROOMS/h2/12" to "21d7528d175d668c",
            "MEGA/ROOMS/h3/11" to "894eb0c33452a59b",
            "MEGA/ROOMS/h3/12" to "cbb2b3c1f9795c57",
            "MEGA/NO_WALLS/h1/11" to "9247a983a1881545",
            "MEGA/NO_WALLS/h1/12" to "cbffe8928a355f13",
            "MEGA/NO_WALLS/h2/11" to "76b8f40f0f0d7b42",
            "MEGA/NO_WALLS/h2/12" to "50cdf520a1aadb01",
            "MEGA/NO_WALLS/h3/11" to "8ceaa2d9ed7c3dba",
            "MEGA/NO_WALLS/h3/12" to "e3facaf2b104a944",
            "GARGANTUAN/ROOMS/h1/11" to "ce014730fb63ef97",
            "GARGANTUAN/ROOMS/h1/12" to "c191a89b3a2e28e3",
            "GARGANTUAN/ROOMS/h2/11" to "6857fc85c84ea855",
            "GARGANTUAN/ROOMS/h2/12" to "04df990776c17d7b",
            "GARGANTUAN/ROOMS/h3/11" to "8faa8ee2aa1dd597",
            "GARGANTUAN/ROOMS/h3/12" to "368397feb510745c",
            "GARGANTUAN/NO_WALLS/h1/11" to "2d2d8cdaf921400b",
            "GARGANTUAN/NO_WALLS/h1/12" to "d27219a99196a96e",
            "GARGANTUAN/NO_WALLS/h2/11" to "9fbc8726eefb5d1a",
            "GARGANTUAN/NO_WALLS/h2/12" to "c39cbc6fe469a992",
            "GARGANTUAN/NO_WALLS/h3/11" to "8618205298393edb",
            "GARGANTUAN/NO_WALLS/h3/12" to "1dad2a560810aa65",
        )

        /** Fingerprint of every case in [CASES], by [Case.key]. */
        fun fingerprints(): LinkedHashMap<String, String> {
            val geometries = HashMap<Int, SphereGeometry>()
            val result = LinkedHashMap<String, String>()
            for (case in CASES) {
                val spec = case.spec()
                val geometry = geometries.getOrPut(spec.size.frequency) { SphereGeometry.build(spec.size.frequency) }
                result[case.key] = fingerprint(FreeGame.build(spec, geometry))
            }
            return result
        }

        fun fingerprint(game: PreparedFreeGame): String =
            fnv1a64(describe(game).toByteArray(Charsets.UTF_8)).toULong().toString(16).padStart(16, '0')

        /**
         * Canonical text of a built free game: the spec's size, seed, rooms, walls, generator version and
         * hardness, the start cell, the sorted mines, every wall as its corner indices in generator order,
         * the far cells, every line cell with its side and row, the ocean cells, the portal pairs (lower
         * cell first, in pair order) and the lock thresholds as `cell:threshold` in cell order.
         */
        fun describe(game: PreparedFreeGame): String {
            val layout = game.layout
            val spec = game.spec
            val cells = 0 until layout.scopes.size
            return buildString {
                append("size=").append(spec.size.name)
                append(";seed=").append(spec.seed)
                append(";rooms=").append(spec.rooms)
                append(";walls=").append(spec.walls)
                append(";generator=").append(spec.generator)
                append(";hardness=").append(spec.hardness)
                append(";start=").append(game.start)
                append(";mines=").append(game.mines.sorted().joinToString(","))
                append(";walls=")
                for (wall in layout.walls) append(wall.joinToString(",", "[", "]"))
                append(";far=").append(cells.filter { layout.isFar(it) }.joinToString(","))
                append(";lines=")
                append(
                    cells.filter { layout.isLine(it) }.joinToString("|") {
                        "$it:${layout.lineSide(it)}:${layout.linePath(it).joinToString(",")}"
                    },
                )
                append(";ocean=").append(cells.filter { !layout.isPresent(it) }.joinToString(","))
                append(";portals=")
                append(
                    (0 until layout.portalPairCount).joinToString("|") { pair ->
                        val pairCells = cells.filter { layout.portalPair(it) == pair }
                        "${pairCells[0]}-${pairCells[1]}"
                    },
                )
                append(";locks=")
                append(
                    cells.filter { game.board.lockThreshold(it) > 0 }
                        .joinToString("|") { "$it:${game.board.lockThreshold(it)}" },
                )
            }
        }

        /** 64-bit FNV-1a over [bytes]. */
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
