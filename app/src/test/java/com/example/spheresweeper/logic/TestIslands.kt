package com.example.spheresweeper.logic

/**
 * Island counts the layout tests use with the other counts of a [BoardSize]: 2 to 5 on the four
 * largest sizes, 0 below. Free games have no islands ([BoardSize.islands] is 0 on every size), so
 * tests that cover islands on boards of a size take the count from here.
 */
internal val BoardSize.testIslands: Int
    get() = when (this) {
        BoardSize.HUGE -> 2
        BoardSize.GIANT -> 3
        BoardSize.MEGA -> 4
        BoardSize.GARGANTUAN -> 5
        else -> 0
    }
