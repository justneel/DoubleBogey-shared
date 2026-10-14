package com.justneel.golfrangefinder.shared.imagery

import com.justneel.golfrangefinder.shared.geo.Geo
import com.justneel.golfrangefinder.shared.geo.LatLng
import com.justneel.golfrangefinder.shared.geo.TileId
import com.justneel.golfrangefinder.shared.model.Course
import com.justneel.golfrangefinder.shared.model.Hole
import kotlin.math.cos

/**
 * Which part of the map each aerial image covers, and so which tiles a course needs.
 *
 * A hole's image is the finest zoom ([HOLE_IMAGERY_ZOOM]) over the hole's features plus a margin. The image of the whole
 * course ([OVERVIEW_IMAGERY_REF]) is coarser, and lies under the hole images so a walk between holes has a map.
 */
object ImageryPlan {
    /**
     * Context around a hole's outermost feature. It fills the screen when the map is turned to point at the green,
     * and it covers the walk to the tee from the hole before.
     */
    const val HOLE_MARGIN_METERS = 100.0

    /** Context around the whole course. */
    const val OVERVIEW_MARGIN_METERS = 150.0

    /** The layout of the image of [hole]. */
    fun holeLayout(hole: Hole): MosaicLayout {
        val (southWest, northEast) = boxAround(listOf(hole), HOLE_MARGIN_METERS)
        return MosaicLayout.of(southWest, northEast, HOLE_IMAGERY_ZOOM)
    }

    /**
     * The layout of the image a replay of [hole] draws. The replay shows the whole hole on a screen turned to the hole's own
     * direction, so the picture reaches well past the hole: a margin of [REPLAY_MARGIN_PER_METER] of the hole's length on
     * every side, and at least [HOLE_MARGIN_METERS]. The edge of the picture is then off the screen, whichever way the hole runs.
     */
    fun replayLayout(hole: Hole): MosaicLayout {
        val margin = maxOf(HOLE_MARGIN_METERS, Geo.polylineLengthMeters(hole.line) * REPLAY_MARGIN_PER_METER)
        val (southWest, northEast) = boxAround(listOf(hole), margin)
        return MosaicLayout.of(southWest, northEast, HOLE_IMAGERY_ZOOM)
    }

    /** The layout of the image of the whole course, or null for a course with no holes. */
    fun overviewLayout(course: Course): MosaicLayout? {
        if (course.holes.isEmpty()) return null
        val (southWest, northEast) = boxAround(course.holes, OVERVIEW_MARGIN_METERS)
        return MosaicLayout.of(southWest, northEast, OVERVIEW_IMAGERY_ZOOM)
    }

    /** The layout of the image saved under [ref]: a hole's number, or [OVERVIEW_IMAGERY_REF] for the whole course. Null if the course has no such image. */
    fun layout(course: Course, ref: Int): MosaicLayout? =
        if (ref == OVERVIEW_IMAGERY_REF) overviewLayout(course) else course.holes.firstOrNull { it.ref == ref }?.let(::holeLayout)

    /** The south-west and north-east corners of the box around every feature of every hole in [holes], with [marginMeters] around it. */
    fun boxAround(holes: List<Hole>, marginMeters: Double): Pair<LatLng, LatLng> {
        val points = holes.flatMap { h ->
            h.line + (h.green ?: emptyList()) + h.fairways.flatten() + h.bunkers.flatten() + h.water.flatten() + h.tees.flatten()
        }
        val dLat = marginMeters / METERS_PER_DEGREE
        val centerLat = points.map { it.lat }.average()
        val dLon = marginMeters / (METERS_PER_DEGREE * cos(centerLat * kotlin.math.PI / 180.0))
        return LatLng(points.minOf { it.lat } - dLat, points.minOf { it.lon } - dLon) to
            LatLng(points.maxOf { it.lat } + dLat, points.maxOf { it.lon } + dLon)
    }

    /**
     * Every image a round needs, in the order to download them: the first two holes in [holeOrder] so the first maps are
     * ready at once, then the whole course, then the rest of the holes. Each is its ref and the tiles it's cut from.
     */
    fun imagesInOrder(course: Course, holeOrder: List<Int>): List<Pair<Int, List<TileId>>> {
        val refs = holeOrder.take(FIRST_HOLES) + OVERVIEW_IMAGERY_REF + holeOrder.drop(FIRST_HOLES)
        return refs.mapNotNull { ref -> layout(course, ref)?.let { ref to it.tiles } }
    }

    /** How much of a hole's length a replay's picture reaches past the hole on each side. */
    const val REPLAY_MARGIN_PER_METER = 0.45

    private const val FIRST_HOLES = 2
    private const val METERS_PER_DEGREE = 111_195.0
}
