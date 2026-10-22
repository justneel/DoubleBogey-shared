package com.maphack.doublebogey.shared

import com.maphack.doublebogey.shared.geo.Geo
import com.maphack.doublebogey.shared.geo.LatLng
import com.maphack.doublebogey.shared.model.Hole
import com.maphack.doublebogey.shared.scene.HoleLayout
import com.maphack.doublebogey.shared.scene.SceneFrame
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
        assertEquals(100.0, com.maphack.doublebogey.shared.geo.Geo.distanceMeters(tee, p), 0.5)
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
    fun theTeeAndGreenPointsStayOnTheirPlaceOnTheCourseWhereverThePlayerStands() {
        val hole = Hole(1, listOf(tee, north(tee, 300.0)))
        val early = HoleLayout.build(hole, north(tee, 20.0))
        val late = HoleLayout.build(hole, north(tee, 200.0))

        for (scene in listOf(early, late)) {
            val teeBack = scene.placement.toLatLng(scene.teePoint)
            val greenBack = scene.placement.toLatLng(scene.greenPoint)
            assertTrue(Geo.distanceMeters(teeBack, hole.line.first()) < 0.5)
            assertTrue(Geo.distanceMeters(greenBack, hole.line.last()) < 0.5)
        }
    }

    @Test
    fun aBunkerBesideTheGreenIsFlaggedAndADistantOneIsNot() {
        val greenside = box(east(north(tee, 246.0), 12.0), 6.0, 6.0)   // 4 m from the green's edge
        val fairway = box(east(north(tee, 150.0), 10.0), 6.0, 6.0)     // 100 m short of the green
        val hole = Hole(1, listOf(tee, greenCenter), green = green, bunkers = listOf(greenside, fairway))

        val bunkers = HoleLayout.build(hole, tee).bunkers

        assertEquals(listOf(true, false), bunkers.map { it.nearGreen })
    }

    @Test
    fun aHazardBesideThePlayerIsFlaggedButOneFarAheadAndOffToTheSideIsNot() {
        val beside = box(east(north(tee, 5.0), 35.0), 6.0, 6.0)      // off to the right, level with the player
        val farOffSide = box(east(north(tee, 150.0), 60.0), 6.0, 6.0) // far ahead and 60 m to the right: about 21 degrees out
        val ahead = box(east(north(tee, 40.0), 15.0), 6.0, 6.0)      // ahead and slightly right
        val hole = Hole(1, listOf(tee, greenCenter), green = green, bunkers = listOf(beside, farOffSide, ahead))

        val bunkers = HoleLayout.build(hole, tee).bunkers

        assertEquals(listOf(true, false, false), bunkers.map { it.outsideForwardView })
    }

    @Test
    fun distanceBetweenPolygonsIsZeroWhenTheyOverlap() {
        val a = box(tee, 10.0, 10.0)
        val b = box(east(tee, 5.0), 10.0, 10.0)
        assertEquals(0.0, com.maphack.doublebogey.shared.geo.Geo.distanceBetweenPolygonsMeters(a, b), 1e-9)
    }
}

class ParTest {
    private val tee = LatLng(37.98, -122.06)
    private fun holeOfYards(yards: Double, par: Int? = null) =
        Hole(1, listOf(tee, LatLng(tee.lat + yards / 1.0936133 / 111_195.0, tee.lon)), par = par)

    @Test
    fun aHoleHasNoParUnlessTheCardOrTheMapGivesOne() {
        // A short hole could be a par 3 here and a par 4 elsewhere, so the length alone never makes a par.
        assertEquals(null, holeOfYards(150.0).par)
        assertEquals(null, holeOfYards(540.0).par)
        assertEquals(4, holeOfYards(150.0, par = 4).par)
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
        val scene = com.maphack.doublebogey.shared.scene.WalkLayout.build(next, player)
        assertEquals(scene.player.x, scene.tee.x, 1.0)
        assertTrue(scene.tee.y < scene.player.y)
        assertEquals(com.maphack.doublebogey.shared.geo.Geo.distanceYards(player, teeSpot).toInt().toDouble(), scene.yardsToTee.toDouble(), 1.0)
    }

    @Test
    fun aMappedTeeBoxIsUsedAsTheDestination() {
        val box = listOf(
            east(north(player, 100.0), 40.0), east(north(player, 100.0), 46.0),
            east(north(player, 106.0), 46.0), east(north(player, 106.0), 40.0),
        )
        val withBox = com.maphack.doublebogey.shared.scene.WalkLayout.build(next.copy(tees = listOf(box)), player)
        assertEquals(1, withBox.teeBoxes.size)
        // The box is farther away than the start of the hole line, so the distance grows.
        assertTrue(withBox.yardsToTee > com.maphack.doublebogey.shared.scene.WalkLayout.build(next, player).yardsToTee)
    }

    @Test
    fun arrivingIsMeasuredFromTheEdgeOfTheTeeBoxNotItsMiddle() {
        // A long tee box: 40 m from end to end, so its ends are 20 m from the middle.
        val box = listOf(player, north(player, 40.0), east(north(player, 40.0), 10.0), east(player, 10.0))
        val hole = next.copy(tees = listOf(box))
        val layout = com.maphack.doublebogey.shared.scene.WalkLayout

        // Inside the box, at its far end, 20 m from the middle: it counts as at the tee.
        assertEquals(0.0, layout.distanceToTeeMeters(hole, east(north(player, 38.0), 5.0)), 0.01)
        // Beside the box, 15 m from its edge.
        assertEquals(15.0, layout.distanceToTeeMeters(hole, east(north(player, 20.0), 25.0)), 0.5)
        // Past the end of the box.
        assertEquals(30.0, layout.distanceToTeeMeters(hole, north(player, 70.0)), 0.5)
    }

    @Test
    fun theNearestOfSeveralTeeBoxesCounts() {
        fun box(at: LatLng) = listOf(at, east(at, 8.0), east(north(at, 8.0), 8.0), north(at, 8.0))
        val hole = next.copy(tees = listOf(box(north(player, 200.0)), box(player)))

        assertEquals(0.0, com.maphack.doublebogey.shared.scene.WalkLayout.distanceToTeeMeters(hole, east(player, 4.0)), 0.01)
    }

    @Test
    fun withoutMappedTeeBoxesItIsTheDistanceToTheStartOfTheHoleLine() {
        assertEquals(60.0, com.maphack.doublebogey.shared.scene.WalkLayout.distanceToTeeMeters(next.copy(tees = emptyList()), north(teeSpot, 60.0)), 0.5)
    }

    @Test
    fun theTeeStaysUpAndTheCompassOnlyTurnsTheCone() {
        // The tee is north of the player. Facing east, the map doesn't turn: the tee is still straight up, and the cone points right.
        val scene = com.maphack.doublebogey.shared.scene.WalkLayout.build(next.copy(line = listOf(north(player, 80.0), north(player, 200.0))), player, headingDegrees = 90.0)
        assertEquals(scene.player.x, scene.tee.x, 1.0)
        assertTrue(scene.tee.y < scene.player.y)
        assertEquals(90.0, scene.facingDegrees!!, 1.0)
    }

    @Test
    fun theConeIsRelativeToTheWayToTheTee() {
        // The tee is north-east of the player. Facing north, the cone is 40-odd degrees left of up. Facing the tee, it points up.
        val toTee = com.maphack.doublebogey.shared.geo.Geo.bearingDegrees(player, teeSpot)
        val facingNorth = com.maphack.doublebogey.shared.scene.WalkLayout.build(next, player, headingDegrees = 0.0)
        assertEquals(-toTee, facingNorth.facingDegrees!!, 0.5)
        val facingTee = com.maphack.doublebogey.shared.scene.WalkLayout.build(next, player, headingDegrees = toTee)
        assertEquals(0.0, facingTee.facingDegrees!!, 0.5)
        // Facing away from the tee is half a turn, whichever way it is measured.
        val away = com.maphack.doublebogey.shared.scene.WalkLayout.build(next, player, headingDegrees = (toTee + 180.0) % 360.0)
        assertEquals(180.0, kotlin.math.abs(away.facingDegrees!!), 0.5)
    }

    @Test
    fun thePlayerStaysLowOnTheMapAndTheTeeIsAheadOfThem() {
        val frame = com.maphack.doublebogey.shared.scene.SceneFrame.WatchWalk
        val far = next.copy(line = listOf(north(player, 300.0), north(player, 420.0)))
        val near = next.copy(line = listOf(north(player, 25.0), north(player, 140.0)))

        for (hole in listOf(far, near)) {
            val scene = com.maphack.doublebogey.shared.scene.WalkLayout.build(hole, player, headingDegrees = 0.0)
            // The player is on the line down the middle of the map, in its lower part, with the tee above them and on the map.
            assertEquals((frame.mapLeft + frame.mapRight) / 2, scene.player.x, 0.01)
            assertTrue(scene.player.y > frame.mapTop + (frame.mapBottom - frame.mapTop) * 0.7)
            assertTrue(scene.tee.y < scene.player.y)
            assertTrue(scene.tee.y >= frame.mapTop)
        }
    }

    @Test
    fun theMapIsTheSameWhateverWayThePlayerFaces() {
        val frame = com.maphack.doublebogey.shared.scene.SceneFrame.WatchWalk
        val hole = next.copy(line = listOf(north(player, 80.0), north(player, 200.0)))

        for (heading in listOf(0.0, 90.0, 180.0, 270.0)) {
            val scene = com.maphack.doublebogey.shared.scene.WalkLayout.build(hole, player, headingDegrees = heading)
            assertTrue(scene.tee.x in frame.mapLeft..frame.mapRight, "x at $heading")
            assertTrue(scene.tee.y in frame.mapTop..frame.mapBottom, "y at $heading")
            val facingNorth = com.maphack.doublebogey.shared.scene.WalkLayout.build(hole, player, headingDegrees = 0.0)
            assertEquals(facingNorth.tee, scene.tee)
            assertEquals(facingNorth.player, scene.player)
        }
    }

    @Test
    fun withoutACompassThereIsNoCone() {
        assertEquals(null, com.maphack.doublebogey.shared.scene.WalkLayout.build(next, player).facingDegrees)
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
        val scene = HoleLayout.build(hole, player, frame = com.maphack.doublebogey.shared.scene.SceneFrame.rectangle(200.0, 420.0))
        listOf(tee, east(north(tee, 90.0), 12.0), green, east(north(tee, 220.0), -30.0)).forEach { p ->
            val back = scene.placement.toLatLng(scene.placement.toScreen(p))
            assertEquals(0.0, com.maphack.doublebogey.shared.geo.Geo.distanceMeters(p, back), 0.05)
        }
    }

    @Test
    fun theMapMakesRoomForPointsBehindThePlayer() {
        val player = north(tee, 100.0)
        val behind = tee
        val frame = com.maphack.doublebogey.shared.scene.SceneFrame.rectangle(200.0, 420.0)

        val without = HoleLayout.build(hole, player, frame = frame)
        val with = HoleLayout.build(hole, player, frame = frame, alsoShow = listOf(behind))

        // Without it, the point falls off the bottom of the map. With it, the point is inside the frame.
        val a = without.placement.toScreen(behind).y
        val b = with.placement.toScreen(behind).y
        assertTrue(a > frame.mapBottom, "without: $a, frame bottom ${frame.mapBottom}")
        assertTrue(b <= frame.mapBottom + 0.5, "with: $b, frame bottom ${frame.mapBottom}")
    }

    @Test
    fun theMapKeepsZoomingInAsThePlayerWalksTowardTheGreenEvenWithAShotBehind() {
        val frame = com.maphack.doublebogey.shared.scene.SceneFrame.rectangle(200.0, 420.0)
        val shot = north(tee, 20.0)
        // A straight hole, so the height of what has to fit sets the scale, not its width.
        val straight = Hole(
            1, listOf(tee, green),
            green = listOf(east(green, -8.0), east(green, 8.0), east(north(green, 15.0), 8.0), east(north(green, 15.0), -8.0)),
        )
        fun scaleAt(meters: Double): Double {
            val player = north(tee, meters)
            val behind = com.maphack.doublebogey.shared.geo.Geo.pullToward(player, shot, 25.0)
            return HoleLayout.build(straight, player, frame = frame, alsoShow = listOf(behind)).placement.unitsPerMeter
        }

        assertTrue(scaleAt(120.0) > scaleAt(60.0), "closer to the green should be more zoomed in")
        assertTrue(scaleAt(180.0) > scaleAt(120.0), "closer to the green should be more zoomed in")
    }

    @Test
    fun thePlayersOwnSpotOnTheMapIsThePlayersPosition() {
        val player = north(tee, 40.0)
        val scene = HoleLayout.build(hole, player)
        val back = scene.placement.toLatLng(scene.player)
        assertEquals(0.0, com.maphack.doublebogey.shared.geo.Geo.distanceMeters(player, back), 0.05)
    }

    private val screenW = 1000.0
    private val screenH = 2000.0

    @Test
    fun pinchingZoomsAndStopsAtTheLimits() {
        val view = com.maphack.doublebogey.shared.scene.MapView()
        val zoomedIn = view.transformed(500.0, 1000.0, 0.0, 0.0, 2.0, 500.0, 1000.0, screenW, screenH)
        assertEquals(2.0, zoomedIn.zoom, 1e-9)
        assertEquals(com.maphack.doublebogey.shared.scene.MapView.MAX_ZOOM, view.transformed(500.0, 1000.0, 0.0, 0.0, 100.0, 500.0, 1000.0, screenW, screenH).zoom, 1e-9)
        assertEquals(com.maphack.doublebogey.shared.scene.MapView.MIN_ZOOM, view.transformed(500.0, 1000.0, 0.0, 0.0, 0.001, 500.0, 1000.0, screenW, screenH).zoom, 1e-9)
    }

    @Test
    fun theMapUnderTheFingersStaysThereWhileZooming() {
        // A point of the unzoomed map under the fingers at (800, 300).
        val view = com.maphack.doublebogey.shared.scene.MapView()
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
        val view = com.maphack.doublebogey.shared.scene.MapView()
        val zoomed = view.transformed(300.0, 300.0, 0.0, 0.0, 1.0, 450.0, 1700.0, screenW, screenH)
            .transformed(450.0, 1700.0, 0.0, 0.0, 4.0, 450.0, 1700.0, screenW, screenH)
        assertEquals(450.0 + (450.0 - 450.0) * zoomed.zoom + zoomed.panX, 450.0 + zoomed.panX, 1e-9)
        assertEquals(0.0, zoomed.panX, 1e-6)
        assertEquals(0.0, zoomed.panY, 1e-6)
    }

    @Test
    fun draggingMovesTheMapWithTheFingers() {
        val moved = com.maphack.doublebogey.shared.scene.MapView().transformed(400.0, 400.0, 30.0, -20.0, 1.0, 450.0, 1700.0, screenW, screenH)
        assertEquals(30.0, moved.panX, 1e-9)
        assertEquals(-20.0, moved.panY, 1e-9)
        assertEquals(1.0, moved.zoom, 1e-9)
    }

    @Test
    fun theMapCantBeDraggedFarOffScreen() {
        val moved = com.maphack.doublebogey.shared.scene.MapView().transformed(400.0, 400.0, 1_000_000.0, 0.0, 1.0, 450.0, 1700.0, screenW, screenH)
        assertEquals(screenW * 0.6, moved.panX, 1e-9)
    }
}

class DoglegRouteTest {
    private val tee = LatLng(37.98, -122.06)
    private fun north(p: LatLng, meters: Double) = LatLng(p.lat + meters / 111_195.0, p.lon)
    private fun east(p: LatLng, meters: Double) = LatLng(p.lat, p.lon + meters / (111_195.0 * kotlin.math.cos(Math.toRadians(p.lat))))

    private fun greenAt(center: LatLng) = listOf(
        east(center, -8.0), east(center, 8.0), east(north(center, 15.0), 8.0), east(north(center, 15.0), -8.0),
    )

    @Test
    fun aStraightHoleHasNoRouteAndAStraightLineToTheGreen() {
        val green = north(tee, 300.0)
        val hole = Hole(1, listOf(tee, north(tee, 150.0), green), green = greenAt(green))

        val scene = HoleLayout.build(hole, tee)

        assertEquals(null, scene.doglegRoute)
        kotlin.test.assertNotNull(scene.aim)
    }

    @Test
    fun aBigDoglegGetsARouteThroughTheBendWithTheLengthOfEachLeg() {
        // North 150 m, then 150 m to the east and a little north: the bend is far off the straight line.
        val bend = north(tee, 150.0)
        val green = east(north(bend, 40.0), 150.0)
        val hole = Hole(1, listOf(tee, bend, green), green = greenAt(green))

        val scene = HoleLayout.build(hole, tee)

        val route = kotlin.test.assertNotNull(scene.doglegRoute)
        assertEquals(3, route.points.size)
        assertEquals(2, route.legYards.size)
        assertEquals(com.maphack.doublebogey.shared.geo.Geo.distanceYards(tee, bend).toInt().toDouble(), route.legYards[0].toDouble(), 1.0)
        assertEquals(com.maphack.doublebogey.shared.geo.Geo.distanceYards(bend, com.maphack.doublebogey.shared.geo.Geo.centroid(greenAt(green))).toInt().toDouble(), route.legYards[1].toDouble(), 2.0)
        // The route starts at the player and ends at the same spot as the straight line.
        assertEquals(scene.player, route.points.first())
        assertEquals(scene.aim, route.points.last())
    }

    @Test
    fun aBendTooSmallForARouteDoesNotTurnTheMapAwayFromTheGreen() {
        // The line turns about 24 degrees, over the angle that makes a bend, but the bend is only 15 m off the straight line to the green.
        val green = north(tee, 150.0)
        val bend = east(north(tee, 55.0), 15.0)
        val hole = Hole(1, listOf(tee, bend, green), green = greenAt(green))
        val player = north(tee, 20.0)

        assertEquals(1, hole.doglegs().size)
        assertEquals(null, HoleLayout.build(hole, player).doglegRoute)
        assertEquals(com.maphack.doublebogey.shared.geo.Geo.bearingDegrees(player, com.maphack.doublebogey.shared.geo.Geo.centroid(greenAt(green))), HoleLayout.upBearing(hole, player), 0.001)
    }

    @Test
    fun aBigBendTurnsTheMapToFaceTheBend() {
        val bend = north(tee, 150.0)
        val green = east(north(bend, 40.0), 150.0)
        val hole = Hole(1, listOf(tee, bend, green), green = greenAt(green))

        assertEquals(com.maphack.doublebogey.shared.geo.Geo.bearingDegrees(tee, bend), HoleLayout.upBearing(hole, tee), 0.001)
    }

    @Test
    fun aSmallBendDoesNotGetARoute() {
        // The bend is only about 10 m off the straight line to the green.
        val green = north(tee, 300.0)
        val bend = east(north(tee, 150.0), 10.0)
        val hole = Hole(1, listOf(tee, bend, green), green = greenAt(green))

        assertEquals(null, HoleLayout.build(hole, tee).doglegRoute)
    }

    @Test
    fun theStraightLineEndsAtThePinWhenThereIsOne() {
        val green = north(tee, 300.0)
        val pin = east(green, 5.0)
        val hole = Hole(1, listOf(tee, green), green = greenAt(green), pin = pin)

        val scene = HoleLayout.build(hole, tee)

        assertEquals(scene.pin, scene.aim)
    }

    @Test
    fun aBendAlreadyPassedIsLeftOutOfTheRoute() {
        val bend = north(tee, 150.0)
        val green = east(north(bend, 40.0), 150.0)
        val hole = Hole(1, listOf(tee, bend, green), green = greenAt(green))
        // Standing past the bend, the way to the green is straight.
        val scene = HoleLayout.build(hole, east(north(bend, 10.0), 60.0))

        assertEquals(null, scene.doglegRoute)
    }
}

class HoldDirectionNearGreenTest {
    private val tee = LatLng(37.98, -122.06)
    private fun north(p: LatLng, meters: Double) = LatLng(p.lat + meters / 111_195.0, p.lon)
    private fun east(p: LatLng, meters: Double) = LatLng(p.lat, p.lon + meters / (111_195.0 * kotlin.math.cos(Math.toRadians(p.lat))))
    private val greenCenter = north(tee, 300.0)
    private val hole = Hole(
        1, listOf(tee, greenCenter),
        green = listOf(east(greenCenter, -8.0), east(greenCenter, 8.0), east(north(greenCenter, 15.0), 8.0), east(north(greenCenter, 15.0), -8.0)),
    )
    private val holeBearing = com.maphack.doublebogey.shared.geo.Geo.bearingDegrees(tee, com.maphack.doublebogey.shared.geo.Geo.centroid(hole.green!!))

    private fun up(player: LatLng, hold: Boolean) = HoleLayout.upBearing(hole, player, holdDirectionNearGreen = hold)

    /** How far apart two bearings are, in degrees, so 359 and 1 are 2 apart. */
    private fun apart(a: Double, b: Double) = kotlin.math.abs(com.maphack.doublebogey.shared.geo.Geo.angleDeltaDegrees(a, b))

    @Test
    fun farFromTheGreenTheMapFacesTheGreenEitherWay() {
        val player = east(north(tee, 100.0), 60.0)
        assertEquals(up(player, hold = false), up(player, hold = true), 1e-9)
    }

    @Test
    fun closeToTheGreenAPlayerToTheSideSeesTheHoleTheWayItLies() {
        val player = east(com.maphack.doublebogey.shared.geo.Geo.centroid(hole.green!!), 30.0)

        // Facing the green, west is up. Holding the hole's direction, the tee is at the bottom and north is up.
        assertEquals(0.0, apart(270.0, up(player, hold = false)), 0.5)
        assertEquals(0.0, apart(holeBearing, up(player, hold = true)), 0.5)
    }

    @Test
    fun theGreenIsToTheSideOfThePlayerOnTheMapWhenTheDirectionIsHeld() {
        val frame = com.maphack.doublebogey.shared.scene.SceneFrame.rectangle(200.0, 420.0)
        val player = east(com.maphack.doublebogey.shared.geo.Geo.centroid(hole.green!!), 30.0)

        val facing = HoleLayout.build(hole, player, frame = frame)
        val holding = HoleLayout.build(hole, player, frame = frame, holdDirectionNearGreen = true)

        assertEquals(facing.player.x, facing.aim!!.x, 1.0)
        assertTrue(holding.aim!!.x < holding.player.x - 10.0, "the green is to the left of a player standing east of it")
    }

    @Test
    fun theMapTurnsBackGraduallyBetweenTheTwoDistances() {
        val green = com.maphack.doublebogey.shared.geo.Geo.centroid(hole.green!!)
        // The same side of the green, at three distances.
        fun bearingAt(meters: Double) = up(east(green, meters), hold = true)

        val start = bearingAt(HoleLayout.HOLD_DIRECTION_START_METERS)
        val middle = bearingAt((HoleLayout.HOLD_DIRECTION_START_METERS + HoleLayout.HOLD_DIRECTION_FULL_METERS) / 2)
        val full = bearingAt(HoleLayout.HOLD_DIRECTION_FULL_METERS)

        assertEquals(0.0, apart(270.0, start), 0.5)
        assertEquals(0.0, apart(holeBearing, full), 0.5)
        // Halfway between 270 (facing the green) and 360 (the hole's direction), going the short way round.
        assertEquals(0.0, apart(315.0, middle), 1.0)
    }

    @Test
    fun anExplicitAimIsNeverOverridden() {
        val player = east(com.maphack.doublebogey.shared.geo.Geo.centroid(hole.green!!), 30.0)
        val aim = north(player, 100.0)
        assertEquals(0.0, apart(0.0, HoleLayout.upBearing(hole, player, aimAt = aim, holdDirectionNearGreen = true)), 0.5)
    }
}

class UpBearingOverrideTest {
    private val tee = LatLng(37.98, -122.06)
    private fun north(p: LatLng, meters: Double) = LatLng(p.lat + meters / 111_195.0, p.lon)
    private fun east(p: LatLng, meters: Double) = LatLng(p.lat, p.lon + meters / (111_195.0 * kotlin.math.cos(Math.toRadians(p.lat))))
    private val green = north(tee, 300.0)
    private val hole = Hole(1, listOf(tee, green), green = listOf(east(green, -8.0), east(green, 8.0), east(north(green, 15.0), 8.0), east(north(green, 15.0), -8.0)))
    private val frame = com.maphack.doublebogey.shared.scene.SceneFrame.rectangle(200.0, 420.0)

    @Test
    fun theDirectionCanBeSetDirectlyForAMapThatTurns() {
        val player = north(tee, 100.0)

        val northUp = HoleLayout.build(hole, player, frame = frame, upBearing = 0.0)
        val eastUp = HoleLayout.build(hole, player, frame = frame, upBearing = 90.0)

        // North is up, and the green, to the north, is straight above the player.
        assertEquals(northUp.player.x, northUp.aim!!.x, 1.0)
        assertTrue(northUp.aim!!.y < northUp.player.y)
        // With east up, north is to the left.
        assertTrue(eastUp.aim!!.x < eastUp.player.x - 20.0)
    }

    @Test
    fun aDirectionEqualToTheUsualOneChangesNothing() {
        val player = east(north(tee, 100.0), 40.0)
        val usual = HoleLayout.build(hole, player, frame = frame)
        val same = HoleLayout.build(hole, player, frame = frame, upBearing = HoleLayout.upBearing(hole, player))

        assertEquals(usual.aim!!.x, same.aim!!.x, 1e-6)
        assertEquals(usual.aim!!.y, same.aim!!.y, 1e-6)
    }
}

class DistanceFromPlayTest {
    private val tee = LatLng(37.98, -122.06)
    private fun north(p: LatLng, meters: Double) = LatLng(p.lat + meters / 111_195.0, p.lon)
    private fun east(p: LatLng, meters: Double) = LatLng(p.lat, p.lon + meters / (111_195.0 * kotlin.math.cos(Math.toRadians(p.lat))))
    private fun box(center: LatLng, half: Double) = listOf(
        east(north(center, -half), -half), east(north(center, -half), half), east(north(center, half), half), east(north(center, half), -half),
    )
    private val green = north(tee, 300.0)
    private val fairway = box(east(north(tee, 150.0), 0.0), 80.0).let { listOf(east(north(tee, 20.0), -20.0), east(north(tee, 20.0), 20.0), east(north(tee, 280.0), 20.0), east(north(tee, 280.0), -20.0)) }
    private val bunker = box(east(north(tee, 200.0), 60.0), 8.0)
    private val hole = Hole(1, listOf(tee, green), green = box(green, 10.0), fairways = listOf(fairway), bunkers = listOf(bunker))

    @Test
    fun theLineOfPlayAndTheInsideOfAFairwayAreZeroAway() {
        assertEquals(0.0, hole.distanceFromPlayMeters(north(tee, 100.0)), 0.5)
        assertEquals(0.0, hole.distanceFromPlayMeters(east(north(tee, 100.0), 15.0)), 0.5)
    }

    @Test
    fun insideAHazardAwayFromTheLineIsZeroAway() {
        assertEquals(0.0, hole.distanceFromPlayMeters(east(north(tee, 200.0), 60.0)), 0.5)
    }

    @Test
    fun theRoughBesideTheFairwayIsMeasuredFromItsEdge() {
        // The fairway is 20 m either side of the line, so 45 m out is 25 m from its edge.
        assertEquals(25.0, hole.distanceFromPlayMeters(east(north(tee, 100.0), 45.0)), 1.0)
    }

    @Test
    fun aHoleWithOnlyALineIsMeasuredFromTheLine() {
        val bare = Hole(1, listOf(tee, green))
        assertEquals(30.0, bare.distanceFromPlayMeters(east(north(tee, 100.0), 30.0)), 1.0)
    }
}

class OffFairwayTest {
    private val tee = LatLng(37.98, -122.06)
    private fun north(p: LatLng, meters: Double) = LatLng(p.lat + meters / 111_195.0, p.lon)
    private fun east(p: LatLng, meters: Double) = LatLng(p.lat, p.lon + meters / (111_195.0 * kotlin.math.cos(Math.toRadians(p.lat))))
    private val green = north(tee, 300.0)
    private val fairway = listOf(east(north(tee, 20.0), -20.0), east(north(tee, 20.0), 20.0), east(north(tee, 280.0), 20.0), east(north(tee, 280.0), -20.0))
    private val greenRing = listOf(east(green, -8.0), east(green, 8.0), east(north(green, 15.0), 8.0), east(north(green, 15.0), -8.0))
    private val hole = Hole(1, listOf(tee, green), green = greenRing, fairways = listOf(fairway))

    @Test
    fun aPlayerOnTheFairwayIsNotOffIt() {
        assertEquals(false, HoleLayout.build(hole, north(tee, 100.0)).playerOffFairway)
    }

    @Test
    fun aPlayerInTheRoughBesideTheFairwayIsOffIt() {
        assertTrue(HoleLayout.build(hole, east(north(tee, 100.0), 45.0)).playerOffFairway)
    }

    @Test
    fun aPlayerOnTheGreenIsNotOffTheFairway() {
        assertEquals(false, HoleLayout.build(hole, east(green, 2.0)).playerOffFairway)
    }

    @Test
    fun aPlayerOnATeeBoxIsNotOffTheFairway() {
        val box = listOf(east(north(tee, -5.0), -6.0), east(north(tee, -5.0), 6.0), east(north(tee, 5.0), 6.0), east(north(tee, 5.0), -6.0))
        assertEquals(false, HoleLayout.build(hole.copy(tees = listOf(box)), tee).playerOffFairway)
    }

    @Test
    fun aHoleWithNoMappedFairwayNeverCountsAsOffTheFairway() {
        assertEquals(false, HoleLayout.build(hole.copy(fairways = emptyList()), east(north(tee, 100.0), 45.0)).playerOffFairway)
    }
}
