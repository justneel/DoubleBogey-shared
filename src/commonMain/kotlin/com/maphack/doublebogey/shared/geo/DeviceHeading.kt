package com.maphack.doublebogey.shared.geo

import kotlin.math.abs
import kotlin.math.atan2

/**
 * The compass direction a watch is pointing, from its rotation matrix (the 3x3 row-major matrix Android's rotation vector sensor
 * gives, which turns watch axes into east, north and up).
 *
 * The top of the watch is a fine pointer only while the watch lies flat. With the wrist raised to look at the watch, the top points
 * at the sky, its horizontal direction is nearly undefined, and the reading jumps, often by half a turn. So when the watch is upright
 * the heading is the way the back of the watch faces, which is the way the player looks when reading it.
 */
object DeviceHeading {
    /** How much of the screen's normal has to point up or down for the watch to count as lying flat. */
    const val FLAT_THRESHOLD = 0.7

    /** Degrees clockwise from magnetic north, 0 up to 360. */
    fun degrees(matrix: DoubleArray): Double {
        require(matrix.size == 9) { "A rotation matrix has 9 values" }
        val flat = abs(matrix[8]) >= FLAT_THRESHOLD
        // The watch's top axis when flat, the direction away from the screen when upright, in east and north.
        val east = if (flat) matrix[1] else -matrix[2]
        val north = if (flat) matrix[4] else -matrix[5]
        return (Math.toDegrees(atan2(east, north)) + 360.0) % 360.0
    }
}
