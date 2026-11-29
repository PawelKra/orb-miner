package com.example.spheresweeper.logic

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class SaveBackupTest {

    private val trunk = Campaign.levels(Branch.TRUNK)

    private fun progress(vararg stars: Pair<LevelSpec, Int>): CampaignProgress =
        stars.fold(CampaignProgress.EMPTY) { p, (level, count) ->
            p.record(level, won = true, livesLost = if (count >= 2) 0 else 1, hintsUsed = if (count >= 3) 0 else 1).progress
        }

    private fun stats(freeGames: Int, levelGames: Int = 0): GameStats {
        var s = GameStats.EMPTY
        repeat(freeGames) { s = s.add(GameRecord(1L + it, GameMode.Free(BoardSize.SMALL, 7L, 0, false), it % 2 == 0, 1000L + it, 0, 0)) }
        repeat(levelGames) { s = s.add(GameRecord(100L + it, GameMode.Level(trunk[0].id), true, 2000L, 1, 2)) }
        return s
    }

    private fun full(): SaveBackup = SaveBackup(
        bestTimes = mapOf(BoardSize.SMALL to 83_412L, BoardSize.GARGANTUAN to 1_234_567L),
        campaignProgress = progress(trunk[0] to 3, trunk[1] to 2).serialize(),
        gameStats = stats(freeGames = 3, levelGames = 2).serialize(),
        themeId = "nebula",
        flagByLongPress = true,
        hapticsEnabled = false,
        randomWalls = false,
        matchSize = BoardSize.MEDIUM,
        matchMovesPerTurn = 4,
        matchMode = MatchMode.WAR,
    )

    private fun decoded(text: String): SaveBackup {
        val backup = SaveBackup.decode(text)
        assertTrue("decode gave null for: $text", backup != null)
        return backup!!
    }

    // ---------------------------------------------------------------- round trip

    @Test
    fun fullBackupSurvivesRoundTrip() {
        val backup = full()
        assertEquals(backup, SaveBackup.decode(backup.encode()))
    }

    @Test
    fun emptyBackupSurvivesRoundTrip() {
        val backup = SaveBackup()
        assertEquals(backup, SaveBackup.decode(backup.encode()))
    }

    @Test
    fun encodedTextStartsWithHeaderAndVersion() {
        val lines = full().encode().lines()
        assertEquals(SaveBackup.HEADER, lines[0])
        assertEquals("version=${SaveBackup.VERSION}", lines[1])
        assertTrue(lines.contains("best.SMALL=83412"))
        assertTrue(lines.contains("matchMode=WAR"))
    }

    @Test
    fun statsAndCampaignTextsComeBackUnchanged() {
        val backup = decoded(full().encode())
        assertEquals(stats(freeGames = 3, levelGames = 2), GameStats.parse(backup.gameStats))
        assertEquals(progress(trunk[0] to 3, trunk[1] to 2), CampaignProgress.parse(backup.campaignProgress))
    }

    @Test
    fun valuesWithSeparatorsAndLineBreaksSurvive() {
        val odd = "a=b;c,d:e\nversion=2\r\n%41%\u0000 tail łódź 😀"
        val backup = SaveBackup(themeId = odd, gameStats = odd, campaignProgress = "x=y\nbest.SMALL=1")
        val text = backup.encode()
        assertEquals("every value stays on one line", 2 + 3, text.trimEnd('\n').split('\n').size)
        assertEquals(backup, SaveBackup.decode(text))
    }

    @Test
    fun escapeAndUnescapeAreInverse() {
        val raw = "100% sure\n\t\r\u007f="
        val escaped = SaveBackup.escape(raw)
        assertFalse(escaped.contains('\n'))
        assertEquals("100%25 sure%0A%09%0D%7F=", escaped)
        assertEquals(raw, SaveBackup.unescape(escaped))
        assertEquals("lower-case hex digits are read too", "\n", SaveBackup.unescape("%0a"))
    }

    // ---------------------------------------------------------------- decode: bad input

    @Test
    fun garbageGivesNull() {
        assertNull(SaveBackup.decode(null))
        assertNull(SaveBackup.decode(""))
        assertNull(SaveBackup.decode("   \n\n"))
        assertNull(SaveBackup.decode("hello world"))
        assertNull(SaveBackup.decode("\u0000\u0001ÿ%%%=\n=\n"))
        assertNull(SaveBackup.decode("version=1\n${SaveBackup.HEADER}\n"))
        assertNull(SaveBackup.decode(stats(3).serialize()))
    }

    @Test
    fun unknownOrMissingVersionGivesNull() {
        assertNull(SaveBackup.decode("${SaveBackup.HEADER}\nversion=2\ntheme=a\n"))
        assertNull(SaveBackup.decode("${SaveBackup.HEADER}\nversion=x\n"))
        assertNull(SaveBackup.decode("${SaveBackup.HEADER}\ntheme=a\n"))
        assertNull(SaveBackup.decode("${SaveBackup.HEADER}\nversion=%ZZ\n"))
    }

    @Test
    fun missingFieldsStayNull() {
        val backup = decoded("${SaveBackup.HEADER}\nversion=1\nhaptics=false\n")
        assertEquals(SaveBackup(hapticsEnabled = false), backup)
    }

    @Test
    fun brokenFieldsAreSkipped() {
        val text = listOf(
            SaveBackup.HEADER,
            "version=1",
            "best.SMALL=abc",
            "best.MEDIUM=0",
            "best.LARGE=-5",
            "best.NO_SUCH_SIZE=100",
            "best.HUGE=900",
            "theme=",
            "flagByLongPress=yes",
            "haptics=true",
            "randomWalls=%G1",
            "matchSize=NO_SUCH_SIZE",
            "matchMovesPerTurn=many",
            "matchMode=CHESS",
            "no separator here",
            "=value without key",
            "futureField=whatever",
        ).joinToString("\n")
        val backup = decoded(text)
        assertEquals(SaveBackup(bestTimes = mapOf(BoardSize.HUGE to 900L), hapticsEnabled = true), backup)
    }

    @Test
    fun windowsLineEndsLeadingBlankLinesAndByteOrderMarkAreAccepted() {
        val text = "﻿\r\n${SaveBackup.HEADER}\r\nversion=1\r\nbest.TINY=5\r\nmatchMode=TERRITORY\r\n"
        assertEquals(SaveBackup(bestTimes = mapOf(BoardSize.TINY to 5L), matchMode = MatchMode.TERRITORY), decoded(text))
    }

    @Test
    fun repeatedKeyKeepsLastValue() {
        val backup = decoded("${SaveBackup.HEADER}\nversion=1\ntheme=a\ntheme=b\nbest.SMALL=9\nbest.SMALL=7\n")
        assertEquals("b", backup.themeId)
        assertEquals(7L, backup.bestTimes[BoardSize.SMALL])
    }

    // ---------------------------------------------------------------- merge

    @Test
    fun mergeKeepsShorterBestTimePerSize() {
        val current = SaveBackup(bestTimes = mapOf(BoardSize.SMALL to 5000L, BoardSize.MEDIUM to 9000L))
        val imported = SaveBackup(bestTimes = mapOf(BoardSize.SMALL to 6000L, BoardSize.MEDIUM to 8000L, BoardSize.HUGE to 70000L))
        val merged = SaveBackup.merge(current, imported)
        assertEquals(
            mapOf(BoardSize.SMALL to 5000L, BoardSize.MEDIUM to 8000L, BoardSize.HUGE to 70000L),
            merged.bestTimes,
        )
    }

    @Test
    fun mergeKeepsMoreStarsPerLevel() {
        val current = SaveBackup(campaignProgress = progress(trunk[0] to 3, trunk[1] to 1).serialize())
        val imported = SaveBackup(campaignProgress = progress(trunk[0] to 1, trunk[1] to 3, trunk[2] to 2).serialize())
        val merged = CampaignProgress.parse(SaveBackup.merge(current, imported).campaignProgress)
        assertEquals(3, merged.stars(trunk[0]))
        assertEquals(3, merged.stars(trunk[1]))
        assertEquals(2, merged.stars(trunk[2]))
        assertEquals(0, merged.stars(trunk[3]))
    }

    @Test
    fun mergeCampaignWithOneSideMissing() {
        val text = progress(trunk[0] to 2).serialize()
        assertEquals(text, SaveBackup.merge(SaveBackup(campaignProgress = text), SaveBackup()).campaignProgress)
        assertEquals(text, SaveBackup.merge(SaveBackup(), SaveBackup(campaignProgress = text)).campaignProgress)
        assertNull(SaveBackup.merge(SaveBackup(), SaveBackup()).campaignProgress)
    }

    @Test
    fun mergeKeepsStatsWithMoreGamesPlayed() {
        val few = stats(freeGames = 2).serialize()
        val many = stats(freeGames = 1, levelGames = 3).serialize()
        assertEquals(many, SaveBackup.merge(SaveBackup(gameStats = few), SaveBackup(gameStats = many)).gameStats)
        assertEquals(many, SaveBackup.merge(SaveBackup(gameStats = many), SaveBackup(gameStats = few)).gameStats)
    }

    @Test
    fun mergeKeepsCurrentStatsOnTieOrMissingImport() {
        val current = stats(freeGames = 2).serialize()
        val other = stats(freeGames = 0, levelGames = 2).serialize()
        assertEquals(current, SaveBackup.merge(SaveBackup(gameStats = current), SaveBackup(gameStats = other)).gameStats)
        assertEquals(current, SaveBackup.merge(SaveBackup(gameStats = current), SaveBackup()).gameStats)
        assertEquals(current, SaveBackup.merge(SaveBackup(gameStats = current), SaveBackup(gameStats = "garbage")).gameStats)
        assertEquals(other, SaveBackup.merge(SaveBackup(), SaveBackup(gameStats = other)).gameStats)
    }

    @Test
    fun mergeLowersKeptStatsBestTimeToMergedBestTime() {
        // The imported statistics win on games played; their SMALL best time is 1000, the device's menu record 800.
        val importedStats = stats(freeGames = 3)
        val current = SaveBackup(bestTimes = mapOf(BoardSize.SMALL to 800L), gameStats = stats(freeGames = 1).serialize())
        val imported = SaveBackup(bestTimes = mapOf(BoardSize.SMALL to 1000L), gameStats = importedStats.serialize())
        val merged = SaveBackup.merge(current, imported)
        assertEquals(800L, merged.bestTimes[BoardSize.SMALL])
        val mergedStats = GameStats.parse(merged.gameStats)
        val before = importedStats.totals(BoardSize.SMALL)
        assertEquals(before.copy(bestTimeMillis = 800L), mergedStats.totals(BoardSize.SMALL))
        assertEquals(importedStats.history, mergedStats.history)
        assertEquals(importedStats.totals(Branch.TRUNK), mergedStats.totals(Branch.TRUNK))
    }

    @Test
    fun mergeLeavesStatsTextWhenItsBestTimesAreShorter() {
        val text = stats(freeGames = 3).serialize()
        val current = SaveBackup(bestTimes = mapOf(BoardSize.SMALL to 5000L, BoardSize.HUGE to 100L), gameStats = text)
        assertEquals(text, SaveBackup.merge(current, SaveBackup()).gameStats)
    }

    @Test
    fun mergeGivesNoBestTimeToSizeWithoutWin() {
        val lossOnly = GameStats.EMPTY.add(GameRecord(5L, GameMode.Free(BoardSize.MEDIUM, 3L, 0, false), false, 400L, 1, 0))
        val text = lossOnly.serialize()
        val merged = SaveBackup.merge(
            SaveBackup(gameStats = text),
            SaveBackup(bestTimes = mapOf(BoardSize.MEDIUM to 300L)),
        )
        assertEquals(text, merged.gameStats)
        assertNull(GameStats.parse(merged.gameStats).totals(BoardSize.MEDIUM).bestTimeMillis)
        assertEquals(300L, merged.bestTimes[BoardSize.MEDIUM])
    }

    @Test
    fun withBestTimesAtMostKeepsInstanceWhenNothingDrops() {
        val s = stats(freeGames = 3)
        assertTrue(s === s.withBestTimesAtMost(mapOf(BoardSize.SMALL to 1000L, BoardSize.LARGE to 1L)))
        assertTrue(s === s.withBestTimesAtMost(emptyMap()))
        val lowered = s.withBestTimesAtMost(mapOf(BoardSize.SMALL to 999L))
        assertEquals(999L, lowered.totals(BoardSize.SMALL).bestTimeMillis)
        assertEquals("lowered totals survive a round trip", lowered, GameStats.parse(lowered.serialize()))
    }

    @Test
    fun mergeTakesImportedSettings() {
        val current = SaveBackup(
            themeId = "classic", flagByLongPress = false, hapticsEnabled = true, randomWalls = true,
            matchSize = BoardSize.SMALL, matchMovesPerTurn = 2, matchMode = MatchMode.TERRITORY,
        )
        val imported = SaveBackup(
            themeId = "nebula", flagByLongPress = true, hapticsEnabled = false, randomWalls = false,
            matchSize = BoardSize.LARGE, matchMovesPerTurn = 5, matchMode = MatchMode.WAR,
        )
        assertEquals(imported, SaveBackup.merge(current, imported))
    }

    @Test
    fun mergeKeepsCurrentSettingsTheBackupLacks() {
        val current = SaveBackup(
            themeId = "classic", flagByLongPress = true, hapticsEnabled = false, randomWalls = false,
            matchSize = BoardSize.SMALL, matchMovesPerTurn = 2, matchMode = MatchMode.WAR,
        )
        assertEquals(current, SaveBackup.merge(current, SaveBackup()))
    }

    // ---------------------------------------------------------------- board hardness and Essence

    @Test
    fun boardHardnessAndEssenceSurviveRoundTrip() {
        for (hardness in 0..BoardSize.HARD_LEVELS) {
            for (essence in listOf(true, false)) {
                val backup = full().copy(boardHardness = hardness, essence = essence)
                val text = backup.encode()
                assertTrue(text, text.lines().contains("boardHardness=$hardness"))
                assertTrue(text, text.lines().contains("essence=$essence"))
                assertEquals(backup, SaveBackup.decode(text))
                assertEquals(backup, SaveBackup.merge(SaveBackup(), decoded(text)))
            }
        }
    }

    @Test
    fun anOldBackupWithoutBoardHardnessOrEssenceKeepsTheStoredChoices() {
        // A backup of an app version from before these choices.
        val old = decoded(SaveBackup(randomWalls = false, themeId = "nebula").encode())
        assertFalse(SaveBackup(randomWalls = false).encode().contains("boardHardness"))
        assertNull(old.boardHardness)
        assertNull(old.essence)
        val current = SaveBackup(boardHardness = 2, essence = true)
        val merged = SaveBackup.merge(current, old)
        assertEquals(2, merged.boardHardness)
        assertEquals(true, merged.essence)
        assertEquals(false, merged.randomWalls)
        // On a new install nothing is stored, and the defaults stay.
        val fresh = SaveBackup.merge(SaveBackup(), old)
        assertNull(fresh.boardHardness)
        assertNull(fresh.essence)
    }

    @Test
    fun importedBoardHardnessAndEssenceReplaceTheStoredOnes() {
        val current = SaveBackup(boardHardness = 3, essence = true)
        val imported = SaveBackup(boardHardness = 0, essence = false)
        val merged = SaveBackup.merge(current, imported)
        assertEquals(0, merged.boardHardness)
        assertEquals(false, merged.essence)
    }

    @Test
    fun brokenBoardHardnessOrEssenceIsSkipped() {
        val head = "${SaveBackup.HEADER}\nversion=${SaveBackup.VERSION}\n"
        for (value in listOf("-1", "${BoardSize.HARD_LEVELS + 1}", "x", "")) {
            assertNull(value, decoded("${head}boardHardness=$value\n").boardHardness)
        }
        assertEquals(2, decoded("${head}boardHardness= 2 \n").boardHardness)
        for (value in listOf("1", "yes", "")) {
            assertNull(value, decoded("${head}essence=$value\n").essence)
        }
    }

    @Test
    fun mergeOfDecodedFullBackupIntoEmptyDeviceRestoresEverything() {
        val backup = full()
        val merged = SaveBackup.merge(SaveBackup(), decoded(backup.encode()))
        assertEquals(backup, merged)
    }
}
