package com.example.spheresweeper.ui

/**
 * Screen a game of [config] leads back to when the player leaves it: the screen its mode is started
 * from. A free game, hard or with the autopilot of the "Esencja" mode, goes to [Screen.FREE_PLAY], a
 * frozen puzzle to [Screen.FROZEN], a zombie pursuit to [Screen.ZOMBIE], a match to [Screen.MATCH] and a
 * campaign level to the campaign map ([Screen.CAMPAIGN]). The same holds for a game started through
 * "play again" or restored after the app was closed, as both set the [config] of the game they open.
 */
internal fun exitScreenOf(config: GameConfig): Screen = when (config) {
    is GameConfig.Free -> Screen.FREE_PLAY
    is GameConfig.Frozen -> Screen.FROZEN
    is GameConfig.Zombie -> Screen.ZOMBIE
    is GameConfig.Match -> Screen.MATCH
    is GameConfig.Level -> Screen.CAMPAIGN
}
