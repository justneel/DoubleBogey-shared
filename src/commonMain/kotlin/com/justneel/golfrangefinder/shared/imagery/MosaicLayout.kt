package com.justneel.golfrangefinder.shared.imagery

import com.justneel.golfrangefinder.shared.geo.LatLng
import com.justneel.golfrangefinder.shared.geo.MapTiles
import com.justneel.golfrangefinder.shared.geo.TileId
import kotlin.math.ceil
import kotlin.math.floor

/**
 * How a box of the map is cut out of a grid of tiles: which [tiles] it needs, where to crop, and where the cropped
 * image sits on the map. The apps draw the tiles themselves, so this is only the arithmetic.
 *
 * The crop is [bounds].width by [bounds].height pixels. Its top-left corner is ([cropLeft], [cropTop]) pixels into the
 * grid whose top-left tile is ([minTileX], [minTileY]).
 */
class MosaicLayout private constructor(
    val zoom: Int,
    val tiles: List<TileId>,
    val minTileX: Int,
    val minTileY: Int,
    val cropLeft: Int,
    val cropTop: Int,
    val bounds: ImageBounds,
) {
    /** Where [tile] goes in the cropped image: its top-left corner, in pixels. It can be negative, where the crop cuts into the tile. */
    fun originOf(tile: TileId): Pair<Int, Int> =
        (tile.x - minTileX) * MapTiles.TILE_SIZE - cropLeft to (tile.y - minTileY) * MapTiles.TILE_SIZE - cropTop

    companion object {
        /** The biggest side of an image, in pixels. A bigger area is drawn at a lower zoom. */
        const val MAX_SIDE_PIXELS = 4096

        /**
         * The layout of the box between [southWest] and [northEast] at [zoom], or at a lower zoom if the image would be
         * more than [maxSidePixels] on a side.
         */
        fun of(southWest: LatLng, northEast: LatLng, zoom: Int, maxSidePixels: Int = MAX_SIDE_PIXELS): MosaicLayout {
            var z = zoom.coerceAtLeast(0)
            while (z > 0 && pixelSize(southWest, northEast, z).let { (w, h) -> w > maxSidePixels || h > maxSidePixels }) z--

            val tiles = MapTiles.tilesCovering(southWest, northEast, z)
            val minTileX = tiles.minOf { it.x }
            val minTileY = tiles.minOf { it.y }
            val (westX, southY) = MapTiles.pixel(southWest, z)
            val (eastX, northY) = MapTiles.pixel(northEast, z)
            val worldLeft = floor(westX).toInt()
            val worldTop = floor(northY).toInt()
            val width = (ceil(eastX).toInt() - worldLeft).coerceAtLeast(1)
            val height = (ceil(southY).toInt() - worldTop).coerceAtLeast(1)

            // The bounds are the edges of the cropped pixels, so an app can place the image exactly.
            val nw = MapTiles.position(worldLeft.toDouble(), worldTop.toDouble(), z)
            val se = MapTiles.position((worldLeft + width).toDouble(), (worldTop + height).toDouble(), z)
            val bounds = ImageBounds(minLat = se.lat, minLon = nw.lon, maxLat = nw.lat, maxLon = se.lon, width = width, height = height)
            return MosaicLayout(z, tiles, minTileX, minTileY, worldLeft - minTileX * MapTiles.TILE_SIZE, worldTop - minTileY * MapTiles.TILE_SIZE, bounds)
        }

        private fun pixelSize(southWest: LatLng, northEast: LatLng, z: Int): Pair<Int, Int> {
            val (x0, y1) = MapTiles.pixel(southWest, z)
            val (x1, y0) = MapTiles.pixel(northEast, z)
            return ceil(x1 - x0).toInt() to ceil(y1 - y0).toInt()
        }
    }
}
