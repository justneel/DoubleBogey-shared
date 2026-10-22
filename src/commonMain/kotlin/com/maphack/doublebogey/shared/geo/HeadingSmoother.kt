package com.maphack.doublebogey.shared.geo

import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.sin

/**
 * Smooths compass readings. A wrist swings as the player walks, so the raw heading jitters by tens of degrees. This follows the
 * readings with a low-pass filter on the direction itself, so it works across north (350 and 10 average to 0, not 180).
 */
class HeadingSmoother(private val weight: Double = 0.12) {
    private var east = 0.0
    private var north = 0.0
    private var started = false

    /** Takes in a reading in degrees and gives the smoothed heading, 0 up to 360. */
    fun add(degrees: Double): Double {
        val radians = Math.toRadians(degrees)
        if (!started) {
            east = sin(radians)
            north = cos(radians)
            started = true
        } else {
            east += weight * (sin(radians) - east)
            north += weight * (cos(radians) - north)
        }
        return (Math.toDegrees(atan2(east, north)) + 360.0) % 360.0
    }
}
