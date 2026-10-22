package com.maphack.doublebogey.shared

import com.maphack.doublebogey.shared.geo.Geo
import com.maphack.doublebogey.shared.geo.LatLng
import com.maphack.doublebogey.shared.geo.LocalPoint
import com.maphack.doublebogey.shared.route.PathNetwork
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

class PathNetworkTest {
    private val origin = LatLng(37.0, -122.0)

    /** A point [x] meters east and [y] meters north of the origin. */
    private fun at(x: Double, y: Double) = Geo.fromLocal(origin, LocalPoint(x, y))

    private fun path(vararg points: Pair<Double, Double>) = points.map { at(it.first, it.second) }

    private fun nearest(route: List<LatLng>, x: Double, y: Double) = route.minOf { Geo.distanceMeters(it, at(x, y)) }

    @Test
    fun followsAPathAroundACorner() {
        val network = PathNetwork(listOf(path(0.0 to 0.0, 100.0 to 0.0, 100.0 to 100.0)))
        val route = assertNotNull(network.route(at(0.0, 5.0), at(95.0, 100.0)))
        assertTrue(nearest(route.points, 100.0, 0.0) < 1.0, "the route goes through the corner")
        assertTrue(route.meters in 195.0..215.0, "length ${route.meters}")
    }

    @Test
    fun startsAndEndsAtTheTwoSpots() {
        val network = PathNetwork(listOf(path(0.0 to 0.0, 100.0 to 0.0, 100.0 to 100.0)))
        val route = assertNotNull(network.route(at(0.0, 5.0), at(95.0, 100.0))).points
        assertTrue(Geo.distanceMeters(route.first(), at(0.0, 5.0)) < 0.1)
        assertTrue(Geo.distanceMeters(route.last(), at(95.0, 100.0)) < 0.1)
    }

    @Test
    fun bothSpotsOnOneStretchWalkAlongIt() {
        val network = PathNetwork(listOf(path(0.0 to 0.0, 300.0 to 0.0)))
        val route = assertNotNull(network.route(at(50.0, 10.0), at(250.0, 10.0)))
        assertTrue(route.meters in 215.0..225.0, "length ${route.meters}")
        assertEquals(4, route.points.size)
    }

    @Test
    fun hasNoRouteWithoutAPathNearBothSpots() {
        val network = PathNetwork(listOf(path(0.0 to 0.0, 100.0 to 0.0)))
        assertNull(network.route(at(0.0, 5.0), at(95.0, 400.0)))
        assertNull(network.route(at(0.0, 400.0), at(95.0, 5.0)))
        assertNull(PathNetwork(emptyList()).route(at(0.0, 0.0), at(10.0, 10.0)))
    }

    @Test
    fun leavesTheStraightLineWhenThePathIsMuchLonger() {
        // A path that goes 300 m out and 300 m back to reach a spot 40 m away.
        val network = PathNetwork(listOf(path(0.0 to 0.0, 0.0 to -300.0, 40.0 to -300.0, 40.0 to 0.0)))
        assertNull(network.route(at(0.0, 5.0), at(40.0, 5.0)))
    }

    @Test
    fun joinsAPathThatEndsOnAnotherLikeATJunction() {
        val network = PathNetwork(listOf(path(0.0 to 0.0, 100.0 to 0.0), path(50.0 to 2.0, 50.0 to 100.0)))
        val route = assertNotNull(network.route(at(50.0, 95.0), at(130.0, 5.0)))
        assertTrue(nearest(route.points, 50.0, 0.0) < 2.5, "the route goes through the junction")
    }

    @Test
    fun doesNotJoinAPathThatEndsFarFromAnother() {
        val network = PathNetwork(listOf(path(0.0 to 0.0, 100.0 to 0.0), path(50.0 to 10.0, 50.0 to 100.0)))
        assertNull(network.route(at(50.0, 95.0), at(130.0, 5.0)))
    }

    @Test
    fun doesNotJoinPathsThatOnlyCross() {
        // A path can be a bridge, so two that cross without sharing a point are separate.
        val network = PathNetwork(listOf(path(0.0 to 0.0, 300.0 to 0.0), path(150.0 to -200.0, 150.0 to 200.0)))
        assertNull(network.route(at(150.0, -190.0), at(290.0, 10.0)))
    }

    @Test
    fun joinsPathsThatShareAPointInTheMiddle() {
        val network = PathNetwork(
            listOf(path(0.0 to 0.0, 150.0 to 0.0, 300.0 to 0.0), path(150.0 to -200.0, 150.0 to 0.0, 150.0 to 200.0)),
        )
        val route = assertNotNull(network.route(at(150.0, -190.0), at(290.0, 10.0)))
        assertTrue(nearest(route.points, 150.0, 0.0) < 1.0)
    }

    @Test
    fun joinsAPathToItself() {
        // A "P": the stem ends on the bottom of the loop. Without that join the only way is the long way round.
        val network = PathNetwork(
            listOf(path(0.0 to 0.0, 100.0 to 0.0, 100.0 to 100.0, 50.0 to 100.0, 50.0 to 2.0)),
        )
        val route = assertNotNull(network.route(at(0.0, 10.0), at(50.0, 90.0)))
        assertTrue(route.meters < 160.0, "length ${route.meters}")
    }

    @Test
    fun ignoresPathsWithOnePointAndBadCoordinates() {
        val network = PathNetwork(listOf(listOf(at(0.0, 0.0)), listOf(LatLng(Double.NaN, 0.0), at(1.0, 1.0))))
        assertTrue(network.isEmpty)
    }
}
