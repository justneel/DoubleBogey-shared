package com.justneel.golfrangefinder.shared.round

import kotlin.math.roundToInt

/**
 * How far a shot plays once the climb or drop is counted. A shot to a green higher than the player plays longer, and one to a
 * green lower plays shorter: about a yard for every yard of height, or 1.09 yards for every meter.
 */
object PlaysLike {
    private const val YARDS_PER_METER_OF_HEIGHT = 1.0936133

    /** The yards to add to the distance for a rise of [heightChangeMeters] (negative for a drop). */
    fun adjustmentYards(heightChangeMeters: Double): Int = (heightChangeMeters * YARDS_PER_METER_OF_HEIGHT).roundToInt()

    /** [distanceYards] with the climb or drop counted. */
    fun yards(distanceYards: Int, heightChangeMeters: Double?): Int =
        distanceYards + (heightChangeMeters?.let(::adjustmentYards) ?: 0)
}
