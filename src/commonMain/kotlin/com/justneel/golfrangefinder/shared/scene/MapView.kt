package com.justneel.golfrangefinder.shared.scene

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

    companion object {
        const val MIN_ZOOM = 0.6
        const val MAX_ZOOM = 6.0

        /** The pan never moves the map farther than this many screens from the middle. */
        private const val PAN_LIMIT = 0.6
    }
}
