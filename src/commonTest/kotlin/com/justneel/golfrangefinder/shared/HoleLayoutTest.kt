package com.justneel.golfrangefinder.shared

import com.justneel.golfrangefinder.shared.geo.LatLng
import com.justneel.golfrangefinder.shared.model.Hole
import com.justneel.golfrangefinder.shared.scene.HoleLayout
import com.justneel.golfrangefinder.shared.scene.SceneFrame
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class HoleLayoutTest {
    private val tee = LatLng(37.98, -122.06)

    private fun north(p: LatLng, meters: Double) = LatLng(p.lat + meters / 111_195.0, p.lon)

    private val green = listOf(
        north(tee, 190.0).copy(lon = tee.lon - 0.0001),
        north(tee, 190.0).copy(lon = tee.lon + 0.0001),
        north(tee, 210.0).copy(lon = tee.lon + 0.0001),
        north(tee, 210.0).copy(lon = tee.lon - 0.0001),
    )

    private val straightHole = Hole(ref = 1, line = listOf(tee, north(tee, 200.0)), green = green)

    @Test
    fun theSceneTakesItsSizeFromTheFrame() {
        val watch = HoleLayout.build(straightHole, tee)
        assertEquals(200.0, watch.width)
        assertEquals(200.0, watch.height)

        val phone = HoleLayout.build(straightHole, tee, frame = SceneFrame.rectangle(width = 200.0, height = 420.0))
        assertEquals(200.0, phone.width)
        assertEquals(420.0, phone.height)
    }

    @Test
    fun aTallFrameZoomsInOnALongHole() {
        val watch = HoleLayout.build(straightHole, tee).placement.unitsPerMeter
        val phone = HoleLayout.build(straightHole, tee, frame = SceneFrame.rectangle(width = 200.0, height = 420.0)).placement.unitsPerMeter
        assertTrue(phone > watch, "phone scale $phone should exceed watch scale $watch")
    }

    @Test
    fun theMapStaysInsideTheMapAreaOfARectangularFrame() {
        val frame = SceneFrame.rectangle(width = 200.0, height = 420.0, margin = 8.0)
        val scene = HoleLayout.build(straightHole, tee, frame = frame)
        val points = scene.line + scene.green!! + scene.player
        assertTrue(points.all { it.x in frame.mapLeft..frame.mapRight }, "x outside the map area")
        assertTrue(points.all { it.y in frame.mapTop..frame.mapBottom }, "y outside the map area")
    }

    @Test
    fun greenAppearsAbovePlayerWhenHoleRunsNorth() {
        val scene = HoleLayout.build(straightHole, tee)
        assertTrue(scene.green!!.all { it.y < scene.player.y })
    }

    @Test
    fun mapRotatesSoGreenIsUpWhateverTheCompassDirection() {
        // The same hole laid out due east instead of due north.
        val east = Hole(
            ref = 1,
            line = listOf(tee, LatLng(tee.lat, tee.lon + 0.00227)),
            green = green.map { LatLng(it.lat - 0.0017, it.lon + 0.00227 - 0.00001) },
        )
        val scene = HoleLayout.build(east, tee)
        assertTrue(scene.green!!.all { it.y < scene.player.y })
    }

    @Test
    fun reportsGreenDistancesFromPlayer() {
        val scene = HoleLayout.build(straightHole, tee)
        assertEquals(200.0 * 1.0936, scene.greenDistances!!.centerYards, 2.0)
    }

    @Test
    fun doglegIsTheTargetAndReportsBothLegs() {
        val bend = north(tee, 100.0)
        val finish = LatLng(bend.lat + 100.0 / 111_195.0, bend.lon + 0.0013)
        val hole = Hole(ref = 2, line = listOf(tee, bend, finish), green = listOf(finish, finish, finish))
        val scene = HoleLayout.build(hole, tee)
        val dogleg = scene.doglegs.single()
        assertEquals(109.0, dogleg.yardsFromPlayer.toDouble(), 2.0)
        // The bend is the aim point, so it sits straight above the player.
        assertEquals(scene.player.x, dogleg.point.x, 0.5)
        assertTrue(dogleg.point.y < scene.player.y)
    }

    @Test
    fun doglegIsDroppedOncePlayerHasPassedIt() {
        val bend = north(tee, 100.0)
        val finish = LatLng(bend.lat + 100.0 / 111_195.0, bend.lon + 0.0013)
        val hole = Hole(ref = 2, line = listOf(tee, bend, finish), green = listOf(finish, finish, finish))
        val scene = HoleLayout.build(hole, north(tee, 130.0).copy(lon = tee.lon + 0.0003))
        assertTrue(scene.doglegs.isEmpty())
    }

    @Test
    fun pointAlongWalksTheHoleLine() {
        val p = straightHole.pointAlong(100.0)
        assertEquals(100.0, com.justneel.golfrangefinder.shared.geo.Geo.distanceMeters(tee, p), 0.5)
    }

    @Test
    fun accuracyCircleGrowsWithGpsError() {
        val sharp = HoleLayout.build(straightHole, tee, accuracyMeters = 3.0).accuracyRadius
        val loose = HoleLayout.build(straightHole, tee, accuracyMeters = 40.0).accuracyRadius
        assertTrue(loose > sharp)
    }
}

class ScenePlacementTest {
    private val tee = LatLng(37.98, -122.06)
    private fun north(p: LatLng, meters: Double) = LatLng(p.lat + meters / 111_195.0, p.lon)
    private val hole = Hole(1, listOf(tee, north(tee, 200.0)), green = listOf(north(tee, 195.0), north(tee, 205.0), north(tee, 200.0)))

    @Test
    fun placementAgreesWithTheSceneItBuilt() {
        val scene = HoleLayout.build(hole, tee)
        val player = scene.placement.toScreen(tee)
        assertEquals(scene.player.x, player.x, 1e-6)
        assertEquals(scene.player.y, player.y, 1e-6)
        val green = scene.placement.toScreen(north(tee, 200.0))
        assertTrue(green.y < player.y)
    }

    @Test
    fun placementHandlesPositionsOutsideTheMap() {
        val scene = HoleLayout.build(hole, tee)
        // A point well behind the player lands below the map area, which is what imagery needs.
        assertTrue(scene.placement.toScreen(north(tee, -100.0)).y > scene.player.y)
    }
}

class GreensideHazardTest {
    private val tee = LatLng(37.98, -122.06)
    private fun north(p: LatLng, meters: Double) = LatLng(p.lat + meters / 111_195.0, p.lon)
    private fun east(p: LatLng, meters: Double) = LatLng(p.lat, p.lon + meters / (111_195.0 * kotlin.math.cos(Math.toRadians(p.lat))))

    private fun box(sw: LatLng, widthM: Double, heightM: Double) =
        listOf(sw, east(sw, widthM), north(east(sw, widthM), heightM), north(sw, heightM))

    private val greenCenter = north(tee, 250.0)
    private val green = box(east(north(tee, 245.0), -8.0), 16.0, 10.0)

    @Test
    fun aBunkerBesideTheGreenIsFlaggedAndADistantOneIsNot() {
        val greenside = box(east(north(tee, 246.0), 12.0), 6.0, 6.0)   // 4 m from the green's edge
        val fairway = box(east(north(tee, 150.0), 10.0), 6.0, 6.0)     // 100 m short of the green
        val hole = Hole(1, listOf(tee, greenCenter), green = green, bunkers = listOf(greenside, fairway))

        val bunkers = HoleLayout.build(hole, tee).bunkers

        assertEquals(listOf(true, false), bunkers.map { it.nearGreen })
    }

    @Test
    fun distanceBetweenPolygonsIsZeroWhenTheyOverlap() {
        val a = box(tee, 10.0, 10.0)
        val b = box(east(tee, 5.0), 10.0, 10.0)
        assertEquals(0.0, com.justneel.golfrangefinder.shared.geo.Geo.distanceBetweenPolygonsMeters(a, b), 1e-9)
    }
}

class ParTest {
    private val tee = LatLng(37.98, -122.06)
    private fun holeOfYards(yards: Double, par: Int? = null) =
        Hole(1, listOf(tee, LatLng(tee.lat + yards / 1.0936133 / 111_195.0, tee.lon)), par = par)

    @Test
    fun estimatesParFromLength() {
        assertEquals(3, holeOfYards(150.0).estimatedPar)
        assertEquals(4, holeOfYards(329.0).estimatedPar)
        assertEquals(5, holeOfYards(540.0).estimatedPar)
    }

    @Test
    fun aMappedParWinsOverTheEstimate() {
        val hole = holeOfYards(150.0, par = 4)
        assertEquals(4, hole.effectivePar)
        assertEquals(false, hole.parIsEstimated)
        assertTrue(holeOfYards(150.0).parIsEstimated)
    }
}

class PastGreenFrontTest {
    private val tee = LatLng(37.98, -122.06)
    private fun north(p: LatLng, meters: Double) = LatLng(p.lat + meters / 111_195.0, p.lon)
    private fun east(p: LatLng, meters: Double) = LatLng(p.lat, p.lon + meters / (111_195.0 * kotlin.math.cos(Math.toRadians(p.lat))))
    private fun box(sw: LatLng, widthM: Double, heightM: Double) =
        listOf(sw, east(sw, widthM), north(east(sw, widthM), heightM), north(sw, heightM))

    private val green = box(east(north(tee, 245.0), -8.0), 16.0, 10.0)   // front edge about 245 m out
    private val line = listOf(tee, north(tee, 250.0))

    @Test
    fun waterThatEndsBeforeTheGreenIsLabeled() {
        val pond = box(east(north(tee, 150.0), 20.0), 15.0, 20.0)         // ends 170 m out
        val scene = HoleLayout.build(Hole(1, line, green = green, water = listOf(pond)), tee)
        assertEquals(false, scene.water.single().pastGreenFront)
    }

    @Test
    fun waterThatRunsPastTheFrontOfTheGreenIsNot() {
        val pond = box(east(north(tee, 200.0), 25.0), 15.0, 90.0)         // ends 290 m out, past the green's front
        val scene = HoleLayout.build(Hole(1, line, green = green, water = listOf(pond)), tee)
        assertEquals(true, scene.water.single().pastGreenFront)
    }
}

class WalkLayoutTest {
    private val player = LatLng(37.98, -122.06)
    private fun north(p: LatLng, meters: Double) = LatLng(p.lat + meters / 111_195.0, p.lon)
    private fun east(p: LatLng, meters: Double) = LatLng(p.lat, p.lon + meters / (111_195.0 * kotlin.math.cos(Math.toRadians(p.lat))))
    private val teeSpot = east(north(player, 60.0), 40.0)
    private val next = Hole(2, listOf(teeSpot, north(teeSpot, 150.0)))

    @Test
    fun theTeeIsStraightAheadOfThePlayer() {
        val scene = com.justneel.golfrangefinder.shared.scene.WalkLayout.build(next, player)
        assertEquals(scene.player.x, scene.tee.x, 1.0)
        assertTrue(scene.tee.y < scene.player.y)
        assertEquals(com.justneel.golfrangefinder.shared.geo.Geo.distanceYards(player, teeSpot).toInt().toDouble(), scene.yardsToTee.toDouble(), 1.0)
    }

    @Test
    fun aMappedTeeBoxIsUsedAsTheDestination() {
        val box = listOf(
            east(north(player, 100.0), 40.0), east(north(player, 100.0), 46.0),
            east(north(player, 106.0), 46.0), east(north(player, 106.0), 40.0),
        )
        val withBox = com.justneel.golfrangefinder.shared.scene.WalkLayout.build(next.copy(tees = listOf(box)), player)
        assertEquals(1, withBox.teeBoxes.size)
        // The box is farther away than the start of the hole line, so the distance grows.
        assertTrue(withBox.yardsToTee > com.justneel.golfrangefinder.shared.scene.WalkLayout.build(next, player).yardsToTee)
    }

    @Test
    fun withACompassTheMapPointsTheWayThePlayerFaces() {
        // The tee is north of the player. Facing east, it's off to the left.
        val scene = com.justneel.golfrangefinder.shared.scene.WalkLayout.build(next.copy(line = listOf(north(player, 80.0), north(player, 200.0))), player, headingDegrees = 90.0)
        assertTrue(scene.tee.x < scene.player.x)
        assertEquals(-90.0, scene.turnDegrees!!, 1.0)
    }

    @Test
    fun facingTheTeeMeansNoTurn() {
        val scene = com.justneel.golfrangefinder.shared.scene.WalkLayout.build(next.copy(line = listOf(north(player, 80.0), north(player, 200.0))), player, headingDegrees = 0.0)
        assertEquals(0.0, scene.turnDegrees!!, 1.0)
        assertEquals(scene.player.x, scene.tee.x, 1.0)
    }

    @Test
    fun withoutACompassThereIsNoTurnAdvice() {
        assertEquals(null, com.justneel.golfrangefinder.shared.scene.WalkLayout.build(next, player).turnDegrees)
    }
}

class MapPlacementAndViewTest {
    private val tee = LatLng(37.98, -122.06)
    private fun north(p: LatLng, meters: Double) = LatLng(p.lat + meters / 111_195.0, p.lon)
    private fun east(p: LatLng, meters: Double) = LatLng(p.lat, p.lon + meters / (111_195.0 * kotlin.math.cos(Math.toRadians(p.lat))))
    private val green = north(tee, 300.0)
    private val hole = Hole(
        1, listOf(tee, north(tee, 150.0), east(north(tee, 200.0), 60.0), east(green, 60.0)),
        green = listOf(east(green, 55.0), east(green, 65.0), east(north(green, 15.0), 65.0), east(north(green, 15.0), 55.0)),
    )

    @Test
    fun aPointOnTheMapBecomesTheSamePositionAgain() {
        val player = north(tee, 40.0)
        val scene = HoleLayout.build(hole, player, frame = com.justneel.golfrangefinder.shared.scene.SceneFrame.rectangle(200.0, 420.0))
        listOf(tee, east(north(tee, 90.0), 12.0), green, east(north(tee, 220.0), -30.0)).forEach { p ->
            val back = scene.placement.toLatLng(scene.placement.toScreen(p))
            assertEquals(0.0, com.justneel.golfrangefinder.shared.geo.Geo.distanceMeters(p, back), 0.05)
        }
    }

    @Test
    fun theMapMakesRoomForPointsBehindThePlayer() {
        val player = north(tee, 100.0)
        val behind = tee
        val frame = com.justneel.golfrangefinder.shared.scene.SceneFrame.rectangle(200.0, 420.0)

        val without = HoleLayout.build(hole, player, frame = frame)
        val with = HoleLayout.build(hole, player, frame = frame, alsoShow = listOf(behind))

        // Without it, the point falls off the bottom of the map. With it, the point is inside the frame.
        val a = without.placement.toScreen(behind).y
        val b = with.placement.toScreen(behind).y
        assertTrue(a > frame.mapBottom, "without: $a, frame bottom ${frame.mapBottom}")
        assertTrue(b <= frame.mapBottom + 0.5, "with: $b, frame bottom ${frame.mapBottom}")
    }

    @Test
    fun thePlayersOwnSpotOnTheMapIsThePlayersPosition() {
        val player = north(tee, 40.0)
        val scene = HoleLayout.build(hole, player)
        val back = scene.placement.toLatLng(scene.player)
        assertEquals(0.0, com.justneel.golfrangefinder.shared.geo.Geo.distanceMeters(player, back), 0.05)
    }

    private val screenW = 1000.0
    private val screenH = 2000.0

    @Test
    fun pinchingZoomsAndStopsAtTheLimits() {
        val view = com.justneel.golfrangefinder.shared.scene.MapView()
        val zoomedIn = view.transformed(500.0, 1000.0, 0.0, 0.0, 2.0, 500.0, 1000.0, screenW, screenH)
        assertEquals(2.0, zoomedIn.zoom, 1e-9)
        assertEquals(com.justneel.golfrangefinder.shared.scene.MapView.MAX_ZOOM, view.transformed(500.0, 1000.0, 0.0, 0.0, 100.0, 500.0, 1000.0, screenW, screenH).zoom, 1e-9)
        assertEquals(com.justneel.golfrangefinder.shared.scene.MapView.MIN_ZOOM, view.transformed(500.0, 1000.0, 0.0, 0.0, 0.001, 500.0, 1000.0, screenW, screenH).zoom, 1e-9)
    }

    @Test
    fun theMapUnderTheFingersStaysThereWhileZooming() {
        // A point of the unzoomed map under the fingers at (800, 300).
        val view = com.justneel.golfrangefinder.shared.scene.MapView()
        val zoomed = view.transformed(800.0, 300.0, 0.0, 0.0, 3.0, 450.0, 1700.0, screenW, screenH)
        // The same map point, after zooming: anchor + (point - anchor) * zoom + pan.
        val x = 450.0 + (800.0 - 450.0) * zoomed.zoom + zoomed.panX
        val y = 1700.0 + (300.0 - 1700.0) * zoomed.zoom + zoomed.panY
        assertEquals(800.0, x, 1e-6)
        assertEquals(300.0, y, 1e-6)
    }

    @Test
    fun theAnchorStaysPutWhileZooming() {
        // The player's spot, at the bottom of the screen, doesn't move however far the map is zoomed.
        val view = com.justneel.golfrangefinder.shared.scene.MapView()
        val zoomed = view.transformed(300.0, 300.0, 0.0, 0.0, 1.0, 450.0, 1700.0, screenW, screenH)
            .transformed(450.0, 1700.0, 0.0, 0.0, 4.0, 450.0, 1700.0, screenW, screenH)
        assertEquals(450.0 + (450.0 - 450.0) * zoomed.zoom + zoomed.panX, 450.0 + zoomed.panX, 1e-9)
        assertEquals(0.0, zoomed.panX, 1e-6)
        assertEquals(0.0, zoomed.panY, 1e-6)
    }

    @Test
    fun draggingMovesTheMapWithTheFingers() {
        val moved = com.justneel.golfrangefinder.shared.scene.MapView().transformed(400.0, 400.0, 30.0, -20.0, 1.0, 450.0, 1700.0, screenW, screenH)
        assertEquals(30.0, moved.panX, 1e-9)
        assertEquals(-20.0, moved.panY, 1e-9)
        assertEquals(1.0, moved.zoom, 1e-9)
    }

    @Test
    fun theMapCantBeDraggedFarOffScreen() {
        val moved = com.justneel.golfrangefinder.shared.scene.MapView().transformed(400.0, 400.0, 1_000_000.0, 0.0, 1.0, 450.0, 1700.0, screenW, screenH)
        assertEquals(screenW * 0.6, moved.panX, 1e-9)
    }
}
