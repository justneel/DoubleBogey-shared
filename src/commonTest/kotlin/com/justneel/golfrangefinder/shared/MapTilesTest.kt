package com.justneel.golfrangefinder.shared

import com.justneel.golfrangefinder.shared.geo.LatLng
import com.justneel.golfrangefinder.shared.geo.TileId
import com.justneel.golfrangefinder.shared.geo.MapTiles
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class MapTilesTest {
    private val buchanan = LatLng(37.98, -122.0623)

    @Test
    fun findsTheKnownTile() {
        // These are the tile numbers the USGS tile service uses for this spot at zoom 16.
        assertEquals(TileId(16, 10547, 25283), MapTiles.tileFor(buchanan, 16))
    }

    @Test
    fun pixelsAndPositionsAreInverses() {
        val (x, y) = MapTiles.pixel(buchanan, 19)
        val back = MapTiles.position(x, y, 19)
        assertEquals(buchanan.lat, back.lat, 1e-9)
        assertEquals(buchanan.lon, back.lon, 1e-9)
    }

    @Test
    fun tileCornersBracketTheirContents() {
        val tile = MapTiles.tileFor(buchanan, 18)
        val nw = MapTiles.northWest(tile)
        val se = MapTiles.southEast(tile)
        assertTrue(nw.lat > buchanan.lat && se.lat < buchanan.lat)
        assertTrue(nw.lon < buchanan.lon && se.lon > buchanan.lon)
    }

    @Test
    fun coveringTilesIncludeEveryCorner() {
        val sw = LatLng(37.977, -122.065)
        val ne = LatLng(37.983, -122.059)
        val tiles = MapTiles.tilesCovering(sw, ne, 18)
        assertTrue(MapTiles.tileFor(sw, 18) in tiles)
        assertTrue(MapTiles.tileFor(ne, 18) in tiles)
        assertTrue(MapTiles.tileFor(LatLng(sw.lat, ne.lon), 18) in tiles)
    }

    @Test
    fun resolutionMatchesTheKnownFigure() {
        // About 0.47 m per pixel at zoom 18 and 38 degrees north.
        assertEquals(0.47, MapTiles.metersPerPixel(18, 38.0), 0.01)
    }
}
