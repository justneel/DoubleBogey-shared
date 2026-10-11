package com.justneel.golfrangefinder.shared

import com.justneel.golfrangefinder.shared.geo.Geo
import com.justneel.golfrangefinder.shared.geo.LatLng
import com.justneel.golfrangefinder.shared.geo.PositionHistory
import kotlin.test.Test
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

class PositionHistoryTest {
    private val start = LatLng(43.0, -79.0)

    /** Roughly [meters] north of [start]. */
    private fun north(meters: Double) = LatLng(start.lat + meters / 111_320.0, start.lon)

    @Test
    fun standingWithGpsJitterGivesTheAveragePosition() {
        val h = PositionHistory()
        listOf(0.0, 2.0, -2.0, 2.0, -2.0, 0.0).forEachIndexed { i, m -> h.add(i * 1_000L, north(m)) }
        val at = h.standingAt(5_000L)!!
        assertTrue(Geo.distanceMeters(at, start) < 0.5)
    }

    @Test
    fun walkingIsNotStanding() {
        val h = PositionHistory()
        for (i in 0..8) h.add(i * 1_000L, north(i * 1.4))
        assertNull(h.standingAt(8_000L))
    }

    @Test
    fun walkingBeforeTheStanceDoesNotCount() {
        val h = PositionHistory()
        for (i in 0..4) h.add(i * 1_000L, north(i * 1.4))
        for (i in 5..9) h.add(i * 1_000L, north(20.0))
        val at = h.standingAt(9_000L)!!
        assertTrue(Geo.distanceMeters(at, north(20.0)) < 0.5)
    }

    @Test
    fun aStanceShorterThanThreeSecondsIsNotEnough() {
        val h = PositionHistory()
        for (i in 0..4) h.add(i * 1_000L, north(i * 10.0))
        h.add(5_000L, north(100.0))
        h.add(6_000L, north(100.0))
        assertNull(h.standingAt(7_000L))
        assertNotNull(h.standingAt(8_100L))
    }

    @Test
    fun aFixLastsUntilTheNextOneArrives() {
        val h = PositionHistory().apply { add(0L, start) }
        assertNotNull(h.standingAt(5_000L))
        assertNull(h.standingAt(1_000L))
    }

    @Test
    fun withoutFixesThereIsNoPosition() {
        assertNull(PositionHistory().standingAt(1_000L))
    }
}
