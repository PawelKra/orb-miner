package com.example.spheresweeper.logic

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Test

/**
 * The last game of the home screen's "Zagraj ponownie": every kind survives its text form, text this
 * version would never write reads as null, and the one-line description lists the right parts.
 */
class LastGameTest {

    private val level: LevelSpec = Campaign.levels(Branch.WALLS)[2]

    private val samples: List<LastGame> = listOf(
        LastGame.free(BoardSize.LARGE, 2, walls = true, essence = false),
        LastGame.free(BoardSize.MEDIUM, 0, walls = false, essence = true),
        LastGame.free(BoardSize.TINY, 0, walls = true, essence = false),
        LastGame.Frozen(BoardSize.SMALL, hard = true, walls = false),
        LastGame.Frozen(BoardSize.GARGANTUAN, hard = false, walls = true),
        LastGame.Zombie(BoardSize.HUGE, walls = true),
        LastGame.Match(BoardSize.SMALL, MatchMode.TERRITORY, 3, walls = true),
        LastGame.Match(BoardSize.GIANT, MatchMode.WAR, MatchEngine.MIN_MOVES_PER_TURN, walls = false),
        LastGame.Level(level),
    )

    @Test
    fun everyKindSurvivesItsTextForm() {
        for (game in samples) {
            assertEquals(game.serialize(), game, LastGame.parse(game.serialize()))
        }
    }

    @Test
    fun textFormIsStable() {
        assertEquals("free,LARGE,2,1,0", LastGame.free(BoardSize.LARGE, 2, walls = true, essence = false).serialize())
        assertEquals("frozen,SMALL,1,0", LastGame.Frozen(BoardSize.SMALL, hard = true, walls = false).serialize())
        assertEquals("zombie,HUGE,1", LastGame.Zombie(BoardSize.HUGE, walls = true).serialize())
        assertEquals("match,SMALL,WAR,1,1", LastGame.Match(BoardSize.SMALL, MatchMode.WAR, 1, walls = true).serialize())
        assertEquals("level,${level.id}", LastGame.Level(level).serialize())
    }

    @Test
    fun freeGameKeepsOnlyWhatTheSizeHas() {
        assertEquals(BoardSize.TINY.supportsHard, false)
        val tiny = LastGame.free(BoardSize.TINY, 3, walls = true, essence = true)
        assertEquals(0, tiny.hardness)
        assertEquals(EssenceGame.supports(BoardSize.TINY), tiny.essence)
        assertEquals(0, LastGame.free(BoardSize.LARGE, BoardSize.HARD_LEVELS + 1, walls = true, essence = false).hardness)
        assertEquals(0, LastGame.free(BoardSize.LARGE, -1, walls = true, essence = false).hardness)
    }

    @Test
    fun unreadableTextGivesNull() {
        val bad = listOf(
            null,
            "",
            "free",
            "free,LARGE,2,1",
            "free,LARGE,2,1,0,9",
            "free,NOPE,2,1,0",
            "free,LARGE,x,1,0",
            "free,LARGE,${BoardSize.HARD_LEVELS + 1},1,0",
            "free,TINY,1,1,0",
            "free,LARGE,2,yes,0",
            "frozen,SMALL,2,1",
            "frozen,SMALL,1",
            "zombie,SMALL",
            "zombie,BIG,1",
            "match,SMALL,PEACE,3,1",
            "match,SMALL,TERRITORY,${MatchEngine.MAX_MOVES_PER_TURN + 1},1",
            "match,SMALL,TERRITORY,0,1",
            "level,no-such-level",
            "level",
            "solo,SMALL",
        )
        for (text in bad) assertNull(text, LastGame.parse(text))
        if (!EssenceGame.supports(BoardSize.TINY)) assertNull(LastGame.parse("free,TINY,0,1,1"))
    }

    @Test
    fun freeSummaryListsTheSettings() {
        val progress = ZombieProgress.parse(null)
        assertEquals(
            listOf(SummaryPart.Size(BoardSize.LARGE), SummaryPart.Hardness(2), SummaryPart.Walls(true)),
            LastGame.free(BoardSize.LARGE, 2, walls = true, essence = false).summary(progress),
        )
        assertEquals(
            listOf(SummaryPart.Size(BoardSize.MEDIUM), SummaryPart.Walls(false), SummaryPart.Essence),
            LastGame.free(BoardSize.MEDIUM, 0, walls = false, essence = true).summary(progress),
        )
    }

    @Test
    fun otherSummariesStartWithTheMode() {
        val progress = ZombieProgress.parse(null).record(BoardSize.SMALL, won = true)
        assertEquals(
            listOf(
                SummaryPart.Mode(GameKind.FROZEN),
                SummaryPart.Size(BoardSize.SMALL),
                SummaryPart.FrozenTier(true),
                SummaryPart.Walls(false),
            ),
            LastGame.Frozen(BoardSize.SMALL, hard = true, walls = false).summary(progress),
        )
        assertEquals(
            listOf(
                SummaryPart.Mode(GameKind.ZOMBIE),
                SummaryPart.Size(BoardSize.SMALL),
                SummaryPart.ZombieLevel(progress.level(BoardSize.SMALL)),
                SummaryPart.Walls(true),
            ),
            LastGame.Zombie(BoardSize.SMALL, walls = true).summary(progress),
        )
        assertEquals(ZombieProgress.START_LEVEL + 1, progress.level(BoardSize.SMALL))
        assertEquals(
            listOf(
                SummaryPart.Mode(GameKind.MATCH),
                SummaryPart.MatchKind(MatchMode.TERRITORY),
                SummaryPart.Size(BoardSize.SMALL),
                SummaryPart.Moves(3),
                SummaryPart.Walls(true),
            ),
            LastGame.Match(BoardSize.SMALL, MatchMode.TERRITORY, 3, walls = true).summary(progress),
        )
        assertEquals(
            listOf(
                SummaryPart.Mode(GameKind.MATCH),
                SummaryPart.MatchKind(MatchMode.WAR),
                SummaryPart.Size(BoardSize.SMALL),
                SummaryPart.Walls(true),
            ),
            LastGame.Match(BoardSize.SMALL, MatchMode.WAR, 1, walls = true).summary(progress),
        )
        val levelSummary = LastGame.Level(level).summary(progress)
        assertEquals(
            listOf(
                SummaryPart.Mode(GameKind.CAMPAIGN),
                SummaryPart.CampaignLevel(Branch.WALLS, 3, Campaign.levels(Branch.WALLS).size),
            ),
            levelSummary,
        )
        assertNotNull(LastGame.parse(LastGame.Level(Campaign.all.last()).serialize()))
    }
}
