package com.justneel.golfrangefinder.shared.round

import kotlin.math.roundToInt

/** Suggests how many putts the player took on the hole they just finished. */
object PuttSuggester {
    const val FIRST_HOLE_DEFAULT = 2
    const val MIN_SUGGESTION = 1
    const val MAX_SUGGESTION = 4

    /** The average putts per hole so far in the round, rounded, or [FIRST_HOLE_DEFAULT] on the first hole. Never above [MAX_SUGGESTION]. */
    fun suggest(completedHoles: List<HoleScore>): Int {
        if (completedHoles.isEmpty()) return FIRST_HOLE_DEFAULT
        val average = completedHoles.map { it.putts }.average()
        return average.roundToInt().coerceIn(MIN_SUGGESTION, MAX_SUGGESTION)
    }
}
