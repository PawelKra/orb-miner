package com.example.spheresweeper.ui

import com.example.spheresweeper.logic.BoardSize
import com.example.spheresweeper.logic.Campaign
import com.example.spheresweeper.logic.MatchEngine
import com.example.spheresweeper.logic.MatchMode
import org.junit.Assert.assertEquals
import org.junit.Test

/** Leaving a game leads to the screen of its mode, never straight to the home screen. */
class ExitScreenTest {

    @Test
    fun freeGameOfEverySizeLeadsToFreePlay() {
        for (size in BoardSize.values()) {
            assertEquals(size.name, Screen.FREE_PLAY, exitScreenOf(GameConfig.Free(size)))
        }
    }

    @Test
    fun frozenPuzzleOfEitherTierLeadsToFrozen() {
        for (size in BoardSize.values()) {
            assertEquals(Screen.FROZEN, exitScreenOf(GameConfig.Frozen(size, hard = false)))
            assertEquals(Screen.FROZEN, exitScreenOf(GameConfig.Frozen(size, hard = true)))
        }
    }

    @Test
    fun zombiePursuitLeadsToZombie() {
        for (size in BoardSize.values()) {
            assertEquals(Screen.ZOMBIE, exitScreenOf(GameConfig.Zombie(size)))
        }
    }

    @Test
    fun matchOfEitherModeLeadsToMatch() {
        for (mode in MatchMode.values()) {
            val config = GameConfig.Match(BoardSize.values().first(), MatchEngine.MIN_MOVES_PER_TURN, mode)
            assertEquals(mode.name, Screen.MATCH, exitScreenOf(config))
        }
    }

    @Test
    fun campaignLevelLeadsToTheCampaignMap() {
        for (spec in Campaign.all) {
            assertEquals(spec.id, Screen.CAMPAIGN, exitScreenOf(GameConfig.Level(spec)))
        }
    }
}
