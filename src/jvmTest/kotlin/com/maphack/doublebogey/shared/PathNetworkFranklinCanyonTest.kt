package com.maphack.doublebogey.shared

import com.maphack.doublebogey.shared.geo.Geo
import com.maphack.doublebogey.shared.model.CourseJson
import com.maphack.doublebogey.shared.route.PathNetwork
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

/**
 * Routes between the holes of Franklin Canyon (Oct 2026), a real course whose cart paths are mapped in OSM, as they stood when
 * the paths were fetched. The walk is from the middle of one green to the middle of the next hole's first tee box.
 */
class PathNetworkFranklinCanyonTest {
    private val course = CourseJson.decode(
        checkNotNull(javaClass.getResourceAsStream("/franklin-canyon-paths.json")).bufferedReader().use { it.readText() },
    )
    private val network = PathNetwork(course.paths)

    private fun green(hole: Int) = Geo.centroid(course.holes.first { it.ref == hole }.green!!)

    private fun firstTee(hole: Int) = Geo.centroid(course.holes.first { it.ref == hole }.tees.first())

    @Test
    fun hasThePathsOfTheCourse() {
        assertEquals(29, course.paths.size)
    }

    @Test
    fun leadsTheLongWalkFromTheNinthGreenToTheTenthTeeAlongThePath() {
        val route = assertNotNull(network.route(green(9), firstTee(10)))
        val straight = Geo.distanceMeters(green(9), firstTee(10))
        assertTrue(route.onPathMeters > 50.0, "${route.onPathMeters} m on a path")
        assertTrue(route.meters <= straight * 1.6 + 30.0, "${route.meters} m for a ${straight.toInt()} m walk")
        assertTrue(Geo.distanceMeters(route.points.first(), green(9)) < 0.1)
        assertTrue(Geo.distanceMeters(route.points.last(), firstTee(10)) < 0.1)
    }

    @Test
    fun routesTheWalksWhoseEndsAreBothWithinReachOfPathsThatConnect() {
        for (hole in listOf(6, 7, 8, 9, 11, 14)) {
            val route = assertNotNull(network.route(green(hole), firstTee(hole + 1)), "hole $hole to ${hole + 1}")
            val straight = Geo.distanceMeters(green(hole), firstTee(hole + 1))
            assertTrue(route.onPathMeters >= 15.0)
            assertTrue(route.meters <= straight * 1.6 + 30.0, "hole $hole: ${route.meters} m for a ${straight.toInt()} m walk")
        }
    }

    @Test
    fun leavesTheOtherWalksStraightBecauseThePathIsAlongsideOnlyShortStretchesOfThem() {
        // Greens and tees here sit 20 to 40 m from the nearest path and most walks are under 90 m, so a path adds little.
        for (hole in listOf(1, 2, 3, 4, 5, 10, 12, 15, 16, 17)) {
            assertNull(network.route(green(hole), firstTee(hole + 1)), "hole $hole to ${hole + 1}")
        }
    }

    @Test
    fun hasNoPathNearTheFourteenthTee() {
        assertNull(network.route(green(13), firstTee(14)))
    }
}
