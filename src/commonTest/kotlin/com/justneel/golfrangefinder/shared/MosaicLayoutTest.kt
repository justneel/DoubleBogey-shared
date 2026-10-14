package com.justneel.golfrangefinder.shared

import com.justneel.golfrangefinder.shared.geo.LatLng
import com.justneel.golfrangefinder.shared.geo.MapTiles
import com.justneel.golfrangefinder.shared.imagery.ImageryPlan
import com.justneel.golfrangefinder.shared.imagery.MosaicLayout
import com.justneel.golfrangefinder.shared.imagery.OVERVIEW_IMAGERY_REF
import com.justneel.golfrangefinder.shared.model.Course
import com.justneel.golfrangefinder.shared.model.Hole
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

class MosaicLayoutTest {
    private val southWest = LatLng(37.9795, -122.0630)
    private val northEast = LatLng(37.9815, -122.0610)

    @Test
    fun theBoundsCoverTheRequestedBoxAndMatchThePixels() {
        val layout = MosaicLayout.of(southWest, northEast, 19)
        val bounds = layout.bounds
        assertTrue(bounds.minLat <= southWest.lat && bounds.maxLat >= northEast.lat)
        assertTrue(bounds.minLon <= southWest.lon && bounds.maxLon >= northEast.lon)
        val (west, north) = MapTiles.pixel(bounds.northWest, 19)
        val (east, south) = MapTiles.pixel(LatLng(bounds.minLat, bounds.maxLon), 19)
        assertEquals(bounds.width.toDouble(), east - west, 1e-6)
        assertEquals(bounds.height.toDouble(), south - north, 1e-6)
    }

    @Test
    fun aReplayPictureReachesPastTheHolePictureOnEverySide() {
        val tee = LatLng(37.98, -122.06)
        val hole = Hole(ref = 1, line = listOf(tee, LatLng(37.9827, -122.06)))
        val normal = ImageryPlan.holeLayout(hole).bounds
        val replay = ImageryPlan.replayLayout(hole).bounds
        assertTrue(replay.minLat < normal.minLat && replay.maxLat > normal.maxLat)
        assertTrue(replay.minLon < normal.minLon && replay.maxLon > normal.maxLon)
    }

    @Test
    fun theCropFitsInsideTheTilesItNeeds() {
        val layout = MosaicLayout.of(southWest, northEast, 19)
        val gridWidth = (layout.tiles.maxOf { it.x } - layout.minTileX + 1) * MapTiles.TILE_SIZE
        val gridHeight = (layout.tiles.maxOf { it.y } - layout.minTileY + 1) * MapTiles.TILE_SIZE
        assertTrue(layout.cropLeft >= 0 && layout.cropLeft + layout.bounds.width <= gridWidth)
        assertTrue(layout.cropTop >= 0 && layout.cropTop + layout.bounds.height <= gridHeight)
    }

    @Test
    fun aTilesOriginIsItsPlaceInTheCrop() {
        val layout = MosaicLayout.of(southWest, northEast, 19)
        val first = layout.tiles.first { it.x == layout.minTileX && it.y == layout.minTileY }
        assertEquals(-layout.cropLeft to -layout.cropTop, layout.originOf(first))
    }

    @Test
    fun aBigAreaUsesALowerZoom() {
        val layout = MosaicLayout.of(LatLng(37.9, -122.2), LatLng(38.1, -121.9), 19, maxSidePixels = 1024)
        assertTrue(layout.zoom < 19)
        assertTrue(layout.bounds.width <= 1100 && layout.bounds.height <= 1100)
    }

    @Test
    fun theImagesOfARoundGoInPlayOrderWithTheOverviewAfterTheFirstHoles() {
        val course = course(1, 2, 3, 4)
        val refs = ImageryPlan.imagesInOrder(course, listOf(3, 4, 1, 2)).map { it.first }
        assertEquals(listOf(3, 4, OVERVIEW_IMAGERY_REF, 1, 2), refs)
    }

    @Test
    fun aHolesImageCoversItsFeaturesAndAMargin() {
        val hole = hole(1)
        val bounds = ImageryPlan.holeLayout(hole).bounds
        assertTrue(bounds.contains(hole.line.first()) && bounds.contains(hole.line.last()))
        assertNotNull(ImageryPlan.layout(course(1), 1))
        assertNull(ImageryPlan.layout(course(1), 7))
    }

    private fun hole(ref: Int) = Hole(ref = ref, line = listOf(LatLng(37.980 + ref * 0.001, -122.062), LatLng(37.982 + ref * 0.001, -122.061)))

    private fun course(vararg refs: Int) = Course(osmId = 1, name = "Test", holes = refs.map(::hole))
}
