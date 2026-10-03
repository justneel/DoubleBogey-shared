package com.justneel.golfrangefinder.shared

import com.justneel.golfrangefinder.shared.geo.Geo
import com.justneel.golfrangefinder.shared.geo.GreenGeometry
import com.justneel.golfrangefinder.shared.geo.LatLng
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class GeoTest {
    private val origin = LatLng(37.98, -122.06)

    /** A point [meters] north of [p]. One degree of latitude is about 111,195 m. */
    private fun north(p: LatLng, meters: Double) = LatLng(p.lat + meters / 111_195.0, p.lon)

    @Test
    fun distanceNorthIsAccurate() {
        assertEquals(100.0, Geo.distanceMeters(origin, north(origin, 100.0)), 0.5)
    }

    @Test
    fun metersConvertToYards() {
        assertEquals(109.36, Geo.metersToYards(100.0), 0.01)
    }

    @Test
    fun bearingNorthIsZeroAndEastIsNinety() {
        assertEquals(0.0, Geo.bearingDegrees(origin, north(origin, 50.0)), 0.1)
        assertEquals(90.0, Geo.bearingDegrees(origin, LatLng(origin.lat, origin.lon + 0.001)), 0.1)
    }

    @Test
    fun angleDeltaWrapsAroundNorth() {
        assertEquals(20.0, Geo.angleDeltaDegrees(350.0, 10.0), 1e-9)
        assertEquals(-20.0, Geo.angleDeltaDegrees(10.0, 350.0), 1e-9)
    }

    @Test
    fun polygonContainsPoint() {
        val square = listOf(
            LatLng(0.0, 0.0), LatLng(0.0, 0.001), LatLng(0.001, 0.001), LatLng(0.001, 0.0),
        )
        assertTrue(Geo.contains(square, LatLng(0.0005, 0.0005)))
        assertFalse(Geo.contains(square, LatLng(0.002, 0.0005)))
    }

    @Test
    fun centroidOfSquareIsItsCenter() {
        val square = listOf(
            LatLng(0.0, 0.0), LatLng(0.0, 0.001), LatLng(0.001, 0.001), LatLng(0.001, 0.0),
        )
        val c = Geo.centroid(square)
        assertEquals(0.0005, c.lat, 1e-7)
        assertEquals(0.0005, c.lon, 1e-7)
    }

    @Test
    fun greenDistancesRunFrontToBack() {
        // A green about 20 m deep, centered 100 m north of the player.
        val center = north(origin, 100.0)
        val green = listOf(
            north(center, -10.0).copy(lon = center.lon - 0.0001),
            north(center, -10.0).copy(lon = center.lon + 0.0001),
            north(center, 10.0).copy(lon = center.lon + 0.0001),
            north(center, 10.0).copy(lon = center.lon - 0.0001),
        )
        val d = GreenGeometry.distances(origin, green)
        assertEquals(90.0, d.frontMeters, 1.0)
        assertEquals(100.0, d.centerMeters, 1.0)
        assertEquals(110.0, d.backMeters, 1.0)
        assertTrue(d.frontYards < d.centerYards && d.centerYards < d.backYards)
    }

    @Test
    fun distanceToPolylineUsesNearestSegment() {
        val line = listOf(origin, north(origin, 100.0))
        val beside = LatLng(origin.lat + 50 / 111_195.0, origin.lon + 0.0002)
        assertEquals(17.7, Geo.distanceToPolylineMeters(beside, line), 0.5)
    }
}

class GeoDestinationTest {
    @Test
    fun destinationIsTheInverseOfDistanceAndBearing() {
        val start = LatLng(37.98, -122.06)
        val end = Geo.destination(start, 45.0, 250.0)
        assertEquals(250.0, Geo.distanceMeters(start, end), 0.5)
        assertEquals(45.0, Geo.bearingDegrees(start, end), 0.2)
    }

    @Test
    fun positionHistoryReturnsTheClosestFixInTime() {
        val history = com.justneel.golfrangefinder.shared.geo.PositionHistory()
        val a = LatLng(1.0, 1.0)
        val b = LatLng(2.0, 2.0)
        history.add(1_000, a)
        history.add(3_000, b)
        assertEquals(a, history.nearest(1_900))
        assertEquals(b, history.nearest(2_100))
    }
}
