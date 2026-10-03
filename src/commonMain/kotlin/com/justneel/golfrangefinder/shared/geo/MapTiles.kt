package com.justneel.golfrangefinder.shared.geo

import kotlin.math.PI
import kotlin.math.atan
import kotlin.math.floor
import kotlin.math.ln
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sinh
import kotlin.math.tan

/** A map tile in the standard "slippy map" scheme used by most imagery services. */
data class TileId(val z: Int, val x: Int, val y: Int)

/**
 * Map tile math: converts between positions and tile coordinates, and picks the tiles that cover an area.
 * It uses the Web Mercator projection, which imagery services use for their tiles.
 */
object MapTiles {
    const val TILE_SIZE = 256

    /** The world's width in pixels at zoom [z]. */
    fun worldPixels(z: Int): Double = TILE_SIZE * (1L shl z).toDouble()

    /** The pixel position of [p] on the whole-world image at zoom [z]. x grows east, y grows south. */
    fun pixel(p: LatLng, z: Int): Pair<Double, Double> {
        val world = worldPixels(z)
        val x = (p.lon + 180.0) / 360.0 * world
        val latRad = p.lat * PI / 180.0
        val y = (1.0 - ln(tan(latRad) + 1.0 / kotlin.math.cos(latRad)) / PI) / 2.0 * world
        return x to y
    }

    /** The position at a pixel of the whole-world image at zoom [z]. */
    fun position(x: Double, y: Double, z: Int): LatLng {
        val world = worldPixels(z)
        val lon = x / world * 360.0 - 180.0
        val lat = atan(sinh(PI * (1.0 - 2.0 * y / world))) * 180.0 / PI
        return LatLng(lat, lon)
    }

    fun tileFor(p: LatLng, z: Int): TileId {
        val (x, y) = pixel(p, z)
        val max = (1 shl z) - 1
        return TileId(z, floor(x / TILE_SIZE).toInt().coerceIn(0, max), floor(y / TILE_SIZE).toInt().coerceIn(0, max))
    }

    /** The north-west corner of [tile]. */
    fun northWest(tile: TileId): LatLng = position(tile.x * TILE_SIZE.toDouble(), tile.y * TILE_SIZE.toDouble(), tile.z)

    /** The south-east corner of [tile]. */
    fun southEast(tile: TileId): LatLng = position((tile.x + 1) * TILE_SIZE.toDouble(), (tile.y + 1) * TILE_SIZE.toDouble(), tile.z)

    /** Every tile at zoom [z] that overlaps the box between [southWest] and [northEast]. */
    fun tilesCovering(southWest: LatLng, northEast: LatLng, z: Int): List<TileId> {
        val topLeft = tileFor(LatLng(northEast.lat, southWest.lon), z)
        val bottomRight = tileFor(LatLng(southWest.lat, northEast.lon), z)
        return (topLeft.y..bottomRight.y).flatMap { y -> (topLeft.x..bottomRight.x).map { x -> TileId(z, x, y) } }
    }

    /** How many meters one pixel covers at zoom [z], at latitude [lat]. */
    fun metersPerPixel(z: Int, lat: Double): Double =
        40_075_016.686 * kotlin.math.cos(lat * PI / 180.0) / worldPixels(z)

    /** The highest zoom whose pixels are no smaller than [metersPerPixel], clamped to [minZoom]..[maxZoom]. */
    fun zoomForResolution(metersPerPixel: Double, lat: Double, minZoom: Int = 0, maxZoom: Int = 22): Int {
        var zoom = maxZoom
        while (zoom > minZoom && metersPerPixel(zoom, lat) < metersPerPixel) zoom--
        return max(minZoom, min(maxZoom, zoom))
    }
}
