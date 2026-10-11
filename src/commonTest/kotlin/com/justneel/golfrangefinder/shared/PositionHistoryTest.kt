package com.justneel.golfrangefinder.shared

import com.justneel.golfrangefinder.shared.geo.LatLng
import com.justneel.golfrangefinder.shared.geo.PositionHistory
import kotlin.test.Test
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class PositionHistoryTest {
    private val start = LatLng(43.0, -79.0)

    /** Roughly [meters] north of [start]. */
    private fun north(meters: Double) = LatLng(start.lat + meters / 111_320.0, start.lon)

    @Test
    fun standingWithGpsJitterIsStationary() {
        val h = PositionHistory()
        listOf(0.0, 1.5, -1.0, 2.0, 0.5).forEachIndexed { i, m -> h.add(i * 1_000L, north(m)) }
        assertTrue(h.wasStationary(4_000L))
    }

    @Test
    fun walkingIsNotStationary() {
        val h = PositionHistory()
        for (i in 0..4) h.add(i * 1_000L, north(i * 1.4))
        assertFalse(h.wasStationary(4_000L))
    }

    @Test
    fun walkingBeforeTheWindowDoesNotCount() {
        val h = PositionHistory()
        for (i in 0..4) h.add(i * 1_000L, north(i * 1.4))
        for (i in 5..9) h.add(i * 1_000L, north(6.0))
        assertTrue(h.wasStationary(9_000L))
    }

    @Test
    fun withoutEnoughFixesItAllowsTheSwing() {
        assertTrue(PositionHistory().wasStationary(1_000L))
        assertTrue(PositionHistory().apply { add(0L, start) }.wasStationary(1_000L))
    }
}
