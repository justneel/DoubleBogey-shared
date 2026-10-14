package com.justneel.golfrangefinder.shared

import com.justneel.golfrangefinder.shared.geo.CourseOverGround
import com.justneel.golfrangefinder.shared.geo.CourseOverGround.Fix
import com.justneel.golfrangefinder.shared.geo.LatLng
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class CourseOverGroundTest {
    private val start = LatLng(37.98, -122.06)
    private fun north(meters: Double) = LatLng(start.lat + meters / 111_195.0, start.lon)
    private fun east(meters: Double) = LatLng(start.lat, start.lon + meters / (111_195.0 * kotlin.math.cos(Math.toRadians(start.lat))))

    @Test
    fun aWalkingPlayersTrackGivesTheBearing() {
        val fixes = listOf(Fix(start, 0L), Fix(north(6.0), 4_000L), Fix(north(12.0), 8_000L))

        assertEquals(0.0, CourseOverGround.bearingDegrees(fixes)!!, 1.0)
        assertEquals(90.0, CourseOverGround.bearingDegrees(listOf(Fix(start, 0L), Fix(east(12.0), 8_000L)))!!, 1.0)
    }

    @Test
    fun aPlayerWhoHasntMovedFarHasNoBearing() {
        assertNull(CourseOverGround.bearingDegrees(listOf(Fix(start, 0L), Fix(north(3.0), 8_000L))))
        assertNull(CourseOverGround.bearingDegrees(emptyList()))
    }

    @Test
    fun onlyTheRecentFixesCount() {
        // The player walked north a minute ago and has since stood still: no bearing now.
        val fixes = listOf(Fix(start, 0L), Fix(north(30.0), 10_000L), Fix(north(30.0), 70_000L), Fix(north(31.0), 80_000L))

        assertNull(CourseOverGround.bearingDegrees(fixes))
    }
}
