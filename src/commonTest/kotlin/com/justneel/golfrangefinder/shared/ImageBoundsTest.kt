package com.justneel.golfrangefinder.shared

import com.justneel.golfrangefinder.shared.geo.LatLng
import com.justneel.golfrangefinder.shared.imagery.ImageBounds
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class ImageBoundsTest {
    private val json = """{"minLat": 37.97, "minLon": -122.07, "maxLat": 37.98, "maxLon": -122.06, "width": 731, "height": 1473}"""

    @Test
    fun readsTheFileTheImageryToolWrites() {
        val bounds = ImageBounds.decode(json)
        assertEquals(731, bounds.width)
        assertEquals(LatLng(37.98, -122.07), bounds.northWest)
        assertEquals(LatLng(37.98, -122.06), bounds.northEast)
        assertEquals(LatLng(37.97, -122.07), bounds.southWest)
    }

    @Test
    fun knowsWhichPositionsItCovers() {
        val bounds = ImageBounds.decode(json)
        assertTrue(bounds.contains(LatLng(37.975, -122.065)))
        assertFalse(bounds.contains(LatLng(37.99, -122.065)))
    }
}
