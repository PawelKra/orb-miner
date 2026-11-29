package com.example.spheresweeper.logic

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.fail
import org.junit.Test

/**
 * Freezes the boards of all campaign levels.
 *
 * Each level is built with [Campaign.buildLevel] and reduced to a fingerprint: 64-bit FNV-1a over the
 * UTF-8 bytes of a canonical text ([describe]) holding the id, the frequency, the start cell, the
 * sorted mines, every wall as its corner indices in generator order, the sorted far cells and every
 * line cell with its side and row (walls between rooms are part of the walls). Levels with rooms,
 * ocean, portals or locks also list the room count, the ocean cells, the portal pairs and the lock
 * thresholds; levels without them keep the shorter text, so their fingerprints do not depend on these
 * features. [GOLDEN] holds the expected fingerprint of every level.
 *
 * A changed fingerprint means players get a different board for that level: progress and stars they
 * earned would then belong to a board they never saw. Changes in [StableRandom], [BoardLayout],
 * [NoGuessGenerator] (its search towards a reasoning target included), [LogicSolver], [SphereGeometry],
 * the campaign tuning or the pinned seed variants can all cause it. Before release, update the values only on purpose. After release, change a level's board
 * only together with a plan for existing progress.
 *
 * To record new values on purpose, run [main] with the compiled main and test classes on the class
 * path, e.g. `java -cp <classes>:<kotlin-stdlib.jar> com.example.spheresweeper.logic.CampaignGoldenTest`.
 * It prints the whole map in source form, ready to replace [GOLDEN]. A failing run also lists every
 * changed id with its new value.
 */
class CampaignGoldenTest {

    @Test
    fun everyLevelMatchesItsRecordedFingerprint() {
        val actual = fingerprints()
        val problems = ArrayList<String>()
        for ((id, value) in actual) {
            val expected = GOLDEN[id]
            when {
                expected == null -> problems.add("$id: not recorded, now $value")
                expected != value -> problems.add("$id: expected $expected, now $value")
            }
        }
        for (id in GOLDEN.keys - actual.keys) problems.add("$id: recorded but no longer in the campaign")
        if (problems.isNotEmpty()) {
            fail(
                "${problems.size} campaign level(s) changed; players would get different boards:\n" +
                    problems.joinToString("\n"),
            )
        }
        assertEquals(150, GOLDEN.size)
    }

    /** A few levels written out in plain numbers, so a failure here shows what moved. */
    @Test
    fun firstLevelsLookAsRecorded() {
        val trunk = build("trunk-01")
        assertEquals("trunk-01 start", TRUNK_01_START, trunk.start)
        assertArrayEquals("trunk-01 mines", TRUNK_01_MINES, trunk.mines)

        val walls = build("walls-01")
        assertEquals("walls-01 start", WALLS_01_START, walls.start)
        assertArrayEquals("walls-01 first mines", WALLS_01_FIRST_MINES, walls.mines.copyOf(WALLS_01_FIRST_MINES.size))
        assertEquals("walls-01 wall count", WALLS_01_WALLS.size, walls.layout.walls.size)
        for (w in WALLS_01_WALLS.indices) {
            assertArrayEquals("walls-01 wall $w", WALLS_01_WALLS[w], walls.layout.walls[w])
        }

        val lines = build("lines-01")
        assertEquals("lines-01 start", LINES_01_START, lines.start)
        val lineCells = (0 until lines.layout.scopes.size)
            .filter { lines.layout.isLine(it) }
            .map { "$it:${lines.layout.lineSide(it)}" }
        assertEquals("lines-01 line cells", LINES_01_LINE_CELLS, lineCells)
    }

    companion object {
        private const val TRUNK_01_START = 10
        private val TRUNK_01_MINES = intArrayOf(2, 3, 18, 27, 37)
        private const val WALLS_01_START = 0
        private val WALLS_01_FIRST_MINES = intArrayOf(10, 14, 21, 26, 32)
        private val WALLS_01_WALLS = arrayOf(
            intArrayOf(466, 465, 525, 526, 527, 473),
            intArrayOf(478, 477, 537, 538),
            intArrayOf(235, 169, 164, 442, 441, 440),
        )
        private const val LINES_01_START = 57

        /** Line cells of lines-01 as "cell:side". */
        private val LINES_01_LINE_CELLS = listOf("45:5", "85:0", "88:3")

        /** Expected fingerprint of every campaign level, by id. Regenerate with [main]. */
        private val GOLDEN: Map<String, String> = mapOf(
            "trunk-01" to "1fd608ca9ee1184c",
            "trunk-02" to "c250c39d79081bec",
            "trunk-03" to "4bc23fd5e196b148",
            "trunk-04" to "01192e81ea84eb00",
            "trunk-05" to "cebbb48344e240e7",
            "trunk-06" to "7b50650a9bf66924",
            "trunk-07" to "3105e709bb52d04e",
            "trunk-08" to "bd1cf3036b9e6cd0",
            "trunk-09" to "9e0b455496f011cf",
            "trunk-10" to "cd6d0b960f0908da",
            "walls-01" to "24725b40d2e105e6",
            "walls-02" to "9e97990232815d53",
            "walls-03" to "4a3c030ad9cd2af3",
            "walls-04" to "4a277036f0d2253a",
            "walls-05" to "505be905a174e76d",
            "walls-06" to "b123021c172e1396",
            "walls-07" to "a1eb980bef04edbf",
            "walls-08" to "37fba9002c475269",
            "walls-09" to "a3de92908c128045",
            "walls-10" to "7a18cf8046e8c56f",
            "walls-11" to "8a21e3248821525e",
            "walls-12" to "ac3c56c9e2fa6b1c",
            "walls-13" to "a574eb55fbb0adb3",
            "walls-14" to "fc2eaf4d809e07fc",
            "walls-15" to "82675a6dbefa14d0",
            "walls-16" to "dacb13b138aaf31e",
            "walls-17" to "f9587a7ce48b336d",
            "walls-18" to "6ecc50bbc111a758",
            "walls-19" to "de3737d6ae55b7c7",
            "walls-20" to "fc50479403d7955c",
            "far-01" to "8f64d84722ac25f5",
            "far-02" to "fccca58de3bfb471",
            "far-03" to "b9a1645ffe8dbab8",
            "far-04" to "3f0f831bd364e596",
            "far-05" to "55a9356c2468e696",
            "far-06" to "37dea1ae36993ba8",
            "far-07" to "b87fb5addd403165",
            "far-08" to "b3825f3154a22b4d",
            "far-09" to "75fc1d119c95f036",
            "far-10" to "205fc87a9c62e64d",
            "far-11" to "ad3d19ab97b1892b",
            "far-12" to "9b9ccfee32394d9f",
            "far-13" to "88e966b0bbc8ece2",
            "far-14" to "8a35f53b4ed806f3",
            "far-15" to "382eecfc41e1a26f",
            "far-16" to "d0b047c79066e546",
            "far-17" to "2aba4981cf04f21d",
            "far-18" to "4f2bb51ce4cca7be",
            "far-19" to "4ee65cf1e7d5aa5d",
            "far-20" to "f8636c6299adec67",
            "lines-01" to "7171572579eb6a50",
            "lines-02" to "3612e8f85d7beb4b",
            "lines-03" to "c6ec87c11646c7e0",
            "lines-04" to "958c33a31794c01e",
            "lines-05" to "830ab3f7481ccdba",
            "lines-06" to "d9c4cd5a83a3a003",
            "lines-07" to "ad9bbaae4ad03293",
            "lines-08" to "1cf9f33c6f439c9b",
            "lines-09" to "6523a00140087f0a",
            "lines-10" to "c7676f41fa3b2035",
            "lines-11" to "da41069d20bfc909",
            "lines-12" to "4ff3dd25a8959d52",
            "lines-13" to "a2ee85c4759e7a3d",
            "lines-14" to "480dec5fa6e36a3e",
            "lines-15" to "3b8f080b9c44810c",
            "lines-16" to "806bad90244c77b1",
            "lines-17" to "b93ad53a7338eda7",
            "lines-18" to "35f48776e17d0fd1",
            "lines-19" to "2231ddc55c771949",
            "lines-20" to "dd6d328c450e590d",
            "mixed-01" to "c28de0269e29abab",
            "mixed-02" to "57d6721a3b3fba30",
            "mixed-03" to "d11b29e156cab7d6",
            "mixed-04" to "2bda8380480add12",
            "mixed-05" to "422410526235f3ab",
            "mixed-06" to "a4fd57e0b0bb054c",
            "mixed-07" to "c87249a6ab6df179",
            "mixed-08" to "a9411831b4af17ed",
            "mixed-09" to "08815eefc8ba5a26",
            "mixed-10" to "77cb4b61ddc78929",
            "mixed-11" to "d2609644bc03d0bd",
            "mixed-12" to "0dd106eb63973ef6",
            "mixed-13" to "3692764761133e7c",
            "mixed-14" to "eb4f768a9cd24c30",
            "mixed-15" to "813edd2a9979941b",
            "mixed-16" to "3cd808516ef01c6e",
            "mixed-17" to "5d65aa3386ad925f",
            "mixed-18" to "6c8fe8a5ea4282f8",
            "mixed-19" to "24a109b443c54c3e",
            "mixed-20" to "909cdd2a5cdc3cfb",
            "portals-01" to "d509212ece27c362",
            "portals-02" to "3f5b72de82776167",
            "portals-03" to "bdb60b9e0c57b3ae",
            "portals-04" to "776542084e3f9d77",
            "portals-05" to "6a87bb045369b3e8",
            "portals-06" to "2b064599e7cea397",
            "portals-07" to "fa868b374f318b2f",
            "portals-08" to "3e64567eb463cc69",
            "portals-09" to "4be6301e8e729acd",
            "portals-10" to "1990aaaf5cc7d55b",
            "portals-11" to "aaffe34e9dd0fb22",
            "portals-12" to "18ea7361c216d240",
            "portals-13" to "8c4d7618fa582717",
            "portals-14" to "6c32db757bca73c8",
            "portals-15" to "58b0280df99c3e30",
            "portals-16" to "9ef7c57986e708d4",
            "portals-17" to "458fb5e1b9535192",
            "portals-18" to "b3595e1ee09a02af",
            "portals-19" to "0b0e0326ea2e6bbe",
            "portals-20" to "fb53d5ed1a8fbd90",
            "locks-01" to "7f09a3a963c61603",
            "locks-02" to "8241508090143e62",
            "locks-03" to "a20e38ce517e16d3",
            "locks-04" to "b03ed363739c8340",
            "locks-05" to "96cb48624e16c381",
            "locks-06" to "862b6cc6ed0b2701",
            "locks-07" to "b1caa71f4824e224",
            "locks-08" to "3901691eea1e15d9",
            "locks-09" to "2d0faf2305a41af0",
            "locks-10" to "6712f4e6e555a4c9",
            "locks-11" to "a18daef56260163c",
            "locks-12" to "4cc871af641c454e",
            "locks-13" to "bcf0b26b9fdd92e1",
            "locks-14" to "c7919e5d731a2850",
            "locks-15" to "15faeee4f338708b",
            "locks-16" to "1297ba18d9fdf0d1",
            "locks-17" to "6f4b8add6b774a3c",
            "locks-18" to "51fb5141dff70b02",
            "locks-19" to "d237f7a8b02427ad",
            "locks-20" to "734d58e87ae2dc40",
            "islands-01" to "6db2dbb7a4988374",
            "islands-02" to "fe113b79129ef23f",
            "islands-03" to "1f58549b58fa51a4",
            "islands-04" to "9100836f44883c27",
            "islands-05" to "812c0f79424d36b2",
            "islands-06" to "cceeadeff0235a7d",
            "islands-07" to "dfd0beeb715518f4",
            "islands-08" to "be8bbf63888e1845",
            "islands-09" to "b51f7016a6362466",
            "islands-10" to "2aacd340497a4cf1",
            "islands-11" to "a4eb665677732c83",
            "islands-12" to "d3553758723e1770",
            "islands-13" to "751d2832b06f6e30",
            "islands-14" to "b097fa699e1938a5",
            "islands-15" to "845f09b0f27a5d62",
            "islands-16" to "d0d4fd7d273f9d61",
            "islands-17" to "c8834d7fda2418f0",
            "islands-18" to "7dc1e40db52b3881",
            "islands-19" to "dcfa548eb70d1bbc",
            "islands-20" to "d47c9b23fb418852",
        )

        private fun build(id: String): PreparedLevel {
            val spec = Campaign.byId(id) ?: error("no level $id")
            return Campaign.buildLevel(spec, SphereGeometry.build(spec.frequency))
        }

        /** Fingerprint of every level in [Campaign.all] order. */
        fun fingerprints(): LinkedHashMap<String, String> {
            val geometries = HashMap<Int, SphereGeometry>()
            val result = LinkedHashMap<String, String>()
            for (spec in Campaign.all) {
                val geometry = geometries.getOrPut(spec.frequency) { SphereGeometry.build(spec.frequency) }
                result[spec.id] = fingerprint(Campaign.buildLevel(spec, geometry))
            }
            return result
        }

        fun fingerprint(level: PreparedLevel): String =
            fnv1a64(describe(level).toByteArray(Charsets.UTF_8)).toULong().toString(16).padStart(16, '0')

        /**
         * Canonical text of a built level, for example
         * `id=walls-01;f=3;start=40;mines=2,17;walls=[5,6,7][...];far=;lines=12:3:13,14,15|...`.
         * Walls keep the order and direction the generator gives them, far and line cells are sorted.
         *
         * A level with rooms has `;rooms=` with its [LevelSpec.rooms] right after the frequency; levels
         * without rooms leave it out.
         *
         * Only when the level has them, three parts follow: `;ocean=` with the sorted ocean cells,
         * `;portals=` with every pair as `a-b` (lower cell first) in pair order, and `;locks=` with
         * every lock as `cell:threshold` in cell order.
         */
        fun describe(level: PreparedLevel): String {
            val layout = level.layout
            val cells = 0 until layout.scopes.size
            return buildString {
                append("id=").append(level.spec.id)
                append(";f=").append(level.spec.frequency)
                if (level.spec.rooms > 0) append(";rooms=").append(level.spec.rooms)
                append(";start=").append(level.start)
                append(";mines=").append(level.mines.sorted().joinToString(","))
                append(";walls=")
                for (wall in layout.walls) append(wall.joinToString(",", "[", "]"))
                append(";far=").append(cells.filter { layout.isFar(it) }.joinToString(","))
                append(";lines=")
                append(
                    cells.filter { layout.isLine(it) }.joinToString("|") {
                        "$it:${layout.lineSide(it)}:${layout.linePath(it).joinToString(",")}"
                    },
                )
                val ocean = cells.filter { !layout.isPresent(it) }
                if (ocean.isNotEmpty()) append(";ocean=").append(ocean.joinToString(","))
                if (layout.portalPairCount > 0) {
                    append(";portals=")
                    append(
                        (0 until layout.portalPairCount).joinToString("|") { pair ->
                            val pairCells = cells.filter { layout.portalPair(it) == pair }
                            "${pairCells[0]}-${pairCells[1]}"
                        },
                    )
                }
                val locks = cells.filter { level.board.lockThreshold(it) > 0 }
                if (locks.isNotEmpty()) {
                    append(";locks=").append(locks.joinToString("|") { "$it:${level.board.lockThreshold(it)}" })
                }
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
            for ((id, value) in fingerprints()) println("            \"$id\" to \"$value\",")
            println("        )")
        }
    }
}
