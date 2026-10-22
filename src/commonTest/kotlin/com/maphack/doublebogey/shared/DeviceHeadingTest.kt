package com.maphack.doublebogey.shared

import com.maphack.doublebogey.shared.geo.DeviceHeading
import com.maphack.doublebogey.shared.geo.HeadingSmoother
import kotlin.math.cos
import kotlin.math.sin
import kotlin.test.Test
import kotlin.test.assertEquals

class DeviceHeadingTest {
    /** Rotation matrix of a watch lying flat with its top pointing [azimuth] degrees clockwise from north. */
    private fun flat(azimuth: Double): DoubleArray {
        val a = Math.toRadians(azimuth)
        // Columns are the watch's x, y and z axes in east, north, up. The top (y) points along the azimuth, the screen (z) up.
        return doubleArrayOf(cos(a), sin(a), 0.0, -sin(a), cos(a), 0.0, 0.0, 0.0, 1.0)
    }

    /**
     * Rotation matrix of a watch held upright, screen facing the player, who looks toward [azimuth]: the back of the watch points
     * that way, and the top points [pitchUp] degrees above horizontal toward the sky (90 is straight up).
     */
    private fun upright(azimuth: Double, pitchUp: Double = 90.0): DoubleArray {
        val a = Math.toRadians(azimuth)
        val p = Math.toRadians(pitchUp)
        val forward = doubleArrayOf(sin(a), cos(a), 0.0) // east, north, up of the direction the back faces
        // y (top) = up tilted toward forward by (90 - pitch); z (screen normal) = -forward tilted the same.
        val tilt = Math.toRadians(90.0) - p
        val yAxis = doubleArrayOf(forward[0] * sin(tilt), forward[1] * sin(tilt), cos(tilt))
        val zAxis = doubleArrayOf(-forward[0] * cos(tilt), -forward[1] * cos(tilt), sin(tilt))
        val xAxis = doubleArrayOf(
            yAxis[1] * zAxis[2] - yAxis[2] * zAxis[1],
            yAxis[2] * zAxis[0] - yAxis[0] * zAxis[2],
            yAxis[0] * zAxis[1] - yAxis[1] * zAxis[0],
        )
        return doubleArrayOf(xAxis[0], yAxis[0], zAxis[0], xAxis[1], yAxis[1], zAxis[1], xAxis[2], yAxis[2], zAxis[2])
    }

    @Test
    fun aFlatWatchPointsWhereItsTopPoints() {
        for (azimuth in listOf(0.0, 45.0, 180.0, 300.0)) {
            assertEquals(azimuth, DeviceHeading.degrees(flat(azimuth)), 0.001)
        }
    }

    @Test
    fun anUprightWatchPointsWhereItsBackFaces() {
        for (azimuth in listOf(0.0, 90.0, 192.0, 354.0)) {
            assertEquals(azimuth, DeviceHeading.degrees(upright(azimuth)), 0.001)
        }
    }

    @Test
    fun aWatchRaisedAtAnAngleStillPointsWhereThePlayerLooks() {
        // The player looks south and holds the watch with its top 50 degrees above horizontal (the screen tipped up toward the eyes).
        assertEquals(180.0, DeviceHeading.degrees(upright(180.0, pitchUp = 50.0)), 0.001)
        assertEquals(180.0, DeviceHeading.degrees(upright(180.0, pitchUp = 20.0)), 0.001)
    }

    @Test
    fun theTopAxisAloneWouldHaveReadHalfATurnOffForAnUprightWatchWhoseTopLeansBack() {
        // Top leaning back toward the player (pitch past vertical): the top axis points behind the player, 180 degrees from where they look.
        val matrix = upright(180.0, pitchUp = 110.0)

        assertEquals(180.0, DeviceHeading.degrees(matrix), 0.001)
    }

    @Test
    fun smoothingFollowsAHeadingAcrossNorth() {
        val smoother = HeadingSmoother()
        smoother.add(350.0)
        var last = 0.0
        repeat(60) { last = smoother.add(10.0) }

        assertEquals(10.0, last, 1.0)
        val between = HeadingSmoother().apply { add(350.0) }.add(10.0)
        // Moving from 350 toward 10 passes through north, never through 180.
        assert(between > 340.0 || between < 20.0) { "went the long way: $between" }
    }

    @Test
    fun smoothingTakesTheJitterOutOfAWristSwing() {
        val smoother = HeadingSmoother()
        var last = 0.0
        listOf(300.0, 350.0, 310.0, 345.0, 305.0, 350.0, 310.0, 345.0, 305.0, 350.0).forEach { last = smoother.add(it) }

        assert(last in 315.0..340.0) { "not settled: $last" }
    }
}
