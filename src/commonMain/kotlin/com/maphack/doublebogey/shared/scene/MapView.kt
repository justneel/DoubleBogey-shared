package com.maphack.doublebogey.shared.scene

import kotlin.math.pow

/**
 * How far a hole map is zoomed and moved by the player. Zooming turns around an anchor, which the map makes the
 * player's own spot, so a zoomed-in map keeps following the player as they walk. The pan moves the zoomed map, both in
 * pixels. The identity view, [MapView]`()`, shows the map as laid out.
 */
data class MapView(val zoom: Double = 1.0, val panX: Double = 0.0, val panY: Double = 0.0) {
    /**
     * The view after a pinch or drag. [centroidX] and [centroidY] are where the fingers are, [panDx] and [panDy] how
     * far they moved, and [zoomChange] how much they spread (above 1) or closed (below 1). The point of the map under
     * the fingers stays under them while the map zooms. [anchorX] and [anchorY] are where the unzoomed map keeps its
     * anchor, the spot that doesn't move when the zoom changes with no pan. The view stops at the zoom limits, and
     * the pan keeps part of the map on screen. [width] and [height] are the screen's size in pixels.
     */
    fun transformed(
        centroidX: Double, centroidY: Double,
        panDx: Double, panDy: Double,
        zoomChange: Double,
        anchorX: Double, anchorY: Double,
        width: Double, height: Double,
    ): MapView {
        val centerX = anchorX
        val centerY = anchorY
        val newZoom = (zoom * zoomChange).coerceIn(MIN_ZOOM, MAX_ZOOM)
        val ratio = newZoom / zoom
        val newPanX = centroidX + panDx - centerX - (centroidX - centerX - panX) * ratio
        val newPanY = centroidY + panDy - centerY - (centroidY - centerY - panY) * ratio
        val limitX = width * newZoom * PAN_LIMIT
        val limitY = height * newZoom * PAN_LIMIT
        return MapView(newZoom, newPanX.coerceIn(-limitX, limitX), newPanY.coerceIn(-limitY, limitY))
    }

    /** The view [fraction] of the way from this one to [other]. The zoom changes by the same ratio at every step. */
    fun lerp(other: MapView, fraction: Double): MapView = MapView(
        zoom = zoom * (other.zoom / zoom).pow(fraction),
        panX = panX + (other.panX - panX) * fraction,
        panY = panY + (other.panY - panY) * fraction,
    )

    companion object {
        /**
         * The view that zooms in so [player] and [target], points of a scene, fill [frame]'s map area, with a little room
         * around them. The scene is drawn with the player as the anchor, so the player's spot only moves by the pan.
         * [pixelsPerUnit] turns scene units into the pixels the pan is in.
         */
        fun fitting(player: ScreenPoint, target: ScreenPoint, frame: SceneFrame, pixelsPerUnit: Double): MapView =
            fitting(player, listOf(target), frame, pixelsPerUnit)

        /** The same for a walk that bends: [player] and every one of [points], such as the points of a route along paths, fill the map area. */
        fun fitting(player: ScreenPoint, points: List<ScreenPoint>, frame: SceneFrame, pixelsPerUnit: Double): MapView {
            val width = frame.mapRight - frame.mapLeft
            val height = frame.mapBottom - frame.mapTop
            val all = points + player
            val minX = all.minOf { it.x }
            val maxX = all.maxOf { it.x }
            val minY = all.minOf { it.y }
            val maxY = all.maxOf { it.y }
            val zoom = minOf(width / maxOf(maxX - minX, 1.0), height / maxOf(maxY - minY, 1.0))
                .times(FIT_ROOM).coerceIn(1.0, MAX_ZOOM)
            val centerX = (frame.mapLeft + frame.mapRight) / 2
            val centerY = (frame.mapTop + frame.mapBottom) / 2
            // The middle of the box the points fill goes to the middle of the map area, and the scene zooms around the player.
            return MapView(
                zoom = zoom,
                panX = (centerX - player.x - ((minX + maxX) / 2 - player.x) * zoom) * pixelsPerUnit,
                panY = (centerY - player.y - ((minY + maxY) / 2 - player.y) * zoom) * pixelsPerUnit,
            )
        }

        /** How much of the map area the walk fills, so the player and the tee aren't at the very edge. */
        private const val FIT_ROOM = 0.8

        const val MIN_ZOOM = 0.6
        const val MAX_ZOOM = 6.0

        /** The pan never moves the map farther than this many screens from the middle. */
        private const val PAN_LIMIT = 0.6
    }
}
