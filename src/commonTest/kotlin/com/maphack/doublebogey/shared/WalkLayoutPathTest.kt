package com.maphack.doublebogey.shared

import com.maphack.doublebogey.shared.geo.Geo
import com.maphack.doublebogey.shared.geo.LatLng
import com.maphack.doublebogey.shared.geo.LocalPoint
import com.maphack.doublebogey.shared.model.Course
import com.maphack.doublebogey.shared.model.Hole
import com.maphack.doublebogey.shared.route.PathNetwork
import com.maphack.doublebogey.shared.route.WalkPathFinder
import com.maphack.doublebogey.shared.scene.MapView
import com.maphack.doublebogey.shared.scene.SceneFrame
import com.maphack.doublebogey.shared.scene.ScreenPoint
import com.maphack.doublebogey.shared.scene.WalkLayout
import kotlin.math.roundToInt
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

class WalkLayoutPathTest {
    private val origin = LatLng(37.0, -122.0)
    private fun at(x: Double, y: Double) = Geo.fromLocal(origin, LocalPoint(x, y))

    /** A cart path that runs 150 m east and then 200 m north, and a next hole whose tee box is at the end of it. */
    private val path = listOf(at(0.0, 0.0), at(150.0, 0.0), at(150.0, 200.0))
    private val tee = listOf(at(145.0, 205.0), at(155.0, 205.0), at(155.0, 215.0), at(145.0, 215.0))
    private val next = Hole(ref = 2, line = listOf(at(150.0, 210.0), at(150.0, 400.0)), tees = listOf(tee))
    private val player = at(0.0, 5.0)

    private fun route() = assertNotNull(PathNetwork(listOf(path)).route(player, WalkLayout.teePoint(next, player)))

    @Test
    fun withoutAPathTheSceneHasNoRouteAndTheDistanceIsStraight() {
        val scene = WalkLayout.build(next, player)
        assertTrue(scene.route.isEmpty())
        assertEquals(Geo.distanceYards(player, WalkLayout.teePoint(next, player)).roundToInt(), scene.yardsToTee)
    }

    @Test
    fun withAPathTheSceneRoutesAlongItAndTheDistanceIsTheWalk() {
        val path = route()
        val scene = WalkLayout.build(next, player, path = path)
        assertTrue(scene.route.size >= 3, "${scene.route.size} points")
        assertEquals(Geo.metersToYards(path.meters).roundToInt(), scene.yardsToTee)
        assertTrue(scene.yardsToTee > Geo.distanceYards(player, WalkLayout.teePoint(next, player)).roundToInt())
        assertEquals(scene.player.x, scene.route.first().x, 1e-6)
        assertEquals(scene.player.y, scene.route.first().y, 1e-6)
    }

    @Test
    fun theMapFitsTheWholeRoute() {
        val frame = SceneFrame.WatchWalk
        val scene = WalkLayout.build(next, player, path = route(), frame = frame)
        for (p in scene.route) {
            assertTrue(p.x in frame.mapLeft - 0.5..frame.mapRight + 0.5, "x ${p.x}")
            assertTrue(p.y in frame.mapTop - 0.5..frame.mapBottom + 0.5, "y ${p.y}")
        }
        // The route never needs more room than the straight line to the tee here, so the scale is no bigger than without it.
        assertTrue(scene.placement.unitsPerMeter <= WalkLayout.build(next, player, frame = frame).placement.unitsPerMeter + 1e-9)
    }

    @Test
    fun fittingSeveralPointsKeepsTheTwoPointResult() {
        val frame = SceneFrame.rectangle(200.0, 400.0)
        val player = ScreenPoint(100.0, 300.0)
        val target = ScreenPoint(140.0, 100.0)
        val two = MapView.fitting(player, target, frame, 2.0)
        val many = MapView.fitting(player, listOf(target), frame, 2.0)
        assertEquals(two, many)
    }

    @Test
    fun fittingABendZoomsOutToKeepEveryPoint() {
        val frame = SceneFrame.rectangle(200.0, 400.0)
        val player = ScreenPoint(100.0, 300.0)
        val target = ScreenPoint(100.0, 100.0)
        val straight = MapView.fitting(player, target, frame, 1.0)
        val bent = MapView.fitting(player, listOf(ScreenPoint(-150.0, 250.0), ScreenPoint(-150.0, 100.0), target), frame, 1.0)
        assertTrue(bent.zoom < straight.zoom, "bent ${bent.zoom}, straight ${straight.zoom}")
    }

    @Test
    fun theFinderBuildsTheNetworkOncePerCourseAndSkipsACourseWithNoPaths() {
        val finder = WalkPathFinder()
        val course = Course(osmId = 1, name = null, holes = listOf(next), paths = listOf(path))
        val first = finder.route(course, player, WalkLayout.teePoint(next, player))
        assertNotNull(first)
        assertEquals(first.points, finder.route(course, player, WalkLayout.teePoint(next, player))!!.points)
        assertNull(finder.route(course.copy(paths = emptyList()), player, WalkLayout.teePoint(next, player)))
    }
}
