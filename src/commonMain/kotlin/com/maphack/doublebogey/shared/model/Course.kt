package com.maphack.doublebogey.shared.model

import com.maphack.doublebogey.shared.geo.Geo
import com.maphack.doublebogey.shared.geo.LatLng
import com.maphack.doublebogey.shared.scorecard.Scorecard
import kotlinx.serialization.Serializable
import kotlin.math.abs

@Serializable
data class Course(
    val osmId: Long,
    val name: String?,
    val holes: List<Hole>,
    /**
     * Cart paths and walking paths inside the course, as open lines of points (`golf=cartpath`, and `highway` of path,
     * footway, cycleway, pedestrian, steps, service or track). They belong to the course, not a hole, because a path
     * links one hole to the next. Ways tagged `access=no` and areas are left out. Empty when OSM maps none.
     */
    val paths: List<List<LatLng>> = emptyList(),
    /** The course's printed scorecard, when the server has one. */
    val scorecard: Scorecard? = null,
) {
    /**
     * This course with [card] applied. Each hole gets the card's par, and holes are numbered the way the card
     * numbers them. A card hole's `osmRef` says which mapped hole it is. Mapped holes the card doesn't mention are
     * kept, with their own numbers and no par.
     */
    fun withScorecard(card: Scorecard): Course {
        val byRef = holes.associateBy { it.ref }
        val claimed = mutableSetOf<Int>()
        val fromCard = card.holes.mapNotNull { entry ->
            val ref = entry.osmRef ?: entry.hole
            val mapped = byRef[ref] ?: return@mapNotNull null
            claimed += ref
            mapped.copy(ref = entry.hole, par = entry.par)
        }
        val unmatched = holes.filter { it.ref !in claimed }
        return copy(holes = (fromCard + unmatched).sortedBy { it.ref }, scorecard = card)
    }

    /**
     * This course with each hole's par taken from the tee with [teeId]. A hole can play as a par 3 from the forward
     * tees and a par 4 from the rest. Holes the card doesn't list keep their par. A null or unknown [teeId] changes nothing.
     * Call this after [withScorecard], because it looks holes up by the card's hole numbers.
     */
    fun withTee(teeId: String?): Course {
        val card = scorecard ?: return this
        if (teeId == null || card.tees.none { it.id == teeId }) return this
        return copy(holes = holes.map { hole -> card.par(teeId, hole.ref)?.let { hole.copy(par = it) } ?: hole })
    }

    /**
     * The yardage the scorecard prints for [holeRef] from the tee with [teeId]. A course whose card has a single tee
     * needs no [teeId]. Null when there is no card, the tee isn't known, or the card doesn't list the hole.
     */
    fun cardYards(teeId: String?, holeRef: Int): Int? {
        val card = scorecard ?: return null
        val tee = teeId ?: card.tees.singleOrNull()?.id ?: return null
        return card.yards(tee, holeRef)
    }
}

/**
 * One hole, built from OpenStreetMap data. Only [ref] and [line] are required.
 * Every other feature can be missing, because OSM coverage varies by course.
 *
 * @property line The hole line from the tee (first point) to the green (last point).
 * @property green The green outline, or null if the green isn't mapped.
 * @property pin The pin position, or null if not mapped.
 * @property fairways Fairway outlines (outer rings).
 * @property bunkers Bunker outlines.
 * @property water Water hazard outlines.
 * @property tees Tee box outlines, when the course maps them.
 * @property elevation Ground height at the line's points, the green and the pin.
 */
@Serializable
data class Hole(
    val ref: Int,
    val line: List<LatLng>,
    val green: List<LatLng>? = null,
    val pin: LatLng? = null,
    val fairways: List<List<LatLng>> = emptyList(),
    val bunkers: List<List<LatLng>> = emptyList(),
    val water: List<List<LatLng>> = emptyList(),
    /**
     * The hole's par, from the scorecard or, failing that, the hole's OSM `par` tag. Null when neither says. The par isn't
     * worked out from the length, because the same hole is a par 4 on one course and a par 5 on another.
     */
    val par: Int? = null,
    /** Tee box outlines from OSM `golf=tee` areas. Many courses don't map them. */
    val tees: List<List<LatLng>> = emptyList(),
    /** The ground height along the hole, or null when the server has none for it. */
    val elevation: HoleElevation? = null,
) {
    /**
     * How far [p] is from the part of the course this hole uses: zero on the line of play or inside the fairway, green,
     * a bunker, water, or a tee box, and otherwise the distance to the nearest of them, in meters.
     */
    fun distanceFromPlayMeters(p: LatLng): Double {
        val outlines = fairways + bunkers + water + tees + listOfNotNull(green)
        val outlineDistance = outlines.filter { it.size >= 3 }.minOfOrNull { ring ->
            if (Geo.contains(ring, p)) 0.0 else Geo.distanceToPolylineMeters(p, ring + ring.first())
        }
        val lineDistance = Geo.distanceToPolylineMeters(p, line)
        return minOf(lineDistance, outlineDistance ?: Double.MAX_VALUE)
    }

    /** How far [p] is from the nearest bunker, in meters: zero inside one. Null when the hole has no mapped bunkers. */
    fun distanceToBunkerMeters(p: LatLng): Double? = bunkers.filter { it.size >= 3 }.minOfOrNull { ring ->
        if (Geo.contains(ring, p)) 0.0 else Geo.distanceToPolylineMeters(p, ring + ring.first())
    }

    /** True when [p] is in a bunker or within [withinMeters] of one. */
    fun isNearBunker(p: LatLng, withinMeters: Double): Boolean = distanceToBunkerMeters(p)?.let { it <= withinMeters } == true

    /**
     * The height of the ground at [p], in meters above sea level. It comes from the heights along the hole line: the point of the
     * line nearest [p], with the height between two points of the line worked out in proportion. A player a little off the line
     * gets the height of the line beside them. Null when the hole has no heights, they don't fit the line, or the terrain model
     * was too coarse to trust ([HoleElevation.isReliable]).
     */
    fun groundHeightAt(p: LatLng): Double? {
        val heights = elevation?.takeIf { it.isReliable && line.size >= 2 && it.line.size == line.size }?.line ?: return null
        val points = line.map { Geo.toLocal(p, it) }
        var bestDistance = Double.MAX_VALUE
        var height = heights.first()
        for (i in 0 until points.size - 1) {
            val a = points[i]
            val b = points[i + 1]
            val dx = b.x - a.x
            val dy = b.y - a.y
            val lengthSquared = dx * dx + dy * dy
            val t = if (lengthSquared == 0.0) 0.0 else ((-a.x * dx - a.y * dy) / lengthSquared).coerceIn(0.0, 1.0)
            val distance = kotlin.math.hypot(a.x + t * dx, a.y + t * dy)
            if (distance < bestDistance) {
                bestDistance = distance
                height = heights[i] + (heights[i + 1] - heights[i]) * t
            }
        }
        return height
    }

    /** The height of the ground at the pin, or at the middle of the green when the pin isn't mapped, or at the end of the line. Null when [groundHeightAt] would be. */
    val aimHeight: Double?
        get() {
            val e = elevation?.takeIf { it.isReliable && line.size >= 2 && it.line.size == line.size } ?: return null
            return e.pin ?: e.green ?: e.line.last()
        }

    /** How much higher the pin is than [from], in meters: positive uphill, negative downhill. Null when the hole has no usable heights. */
    fun heightChangeToAim(from: LatLng): Double? {
        val aim = aimHeight ?: return null
        val here = groundHeightAt(from) ?: return null
        return aim - here
    }

    /** OSM has no tee features at some courses, so the start of the hole line stands in for the tee. */
    val tee: LatLng get() = line.first()

    val lengthYards: Double get() = Geo.metersToYards(Geo.polylineLengthMeters(line))

    /**
     * True if [p] is on the green, allowing [bufferMeters] for GPS error.
     * Always false if the green isn't mapped.
     */
    fun isOnGreen(p: LatLng, bufferMeters: Double = 5.0): Boolean {
        val outline = green ?: return false
        return Geo.contains(outline, p) ||
            Geo.distanceToPolylineMeters(p, outline + outline.first()) <= bufferMeters
    }

    /**
     * True when a tap at [spot] could be a request to measure from [player]: on or near the hole's ground
     * ([MEASURE_MAX_OFF_COURSE_METERS]), and not well behind the player, away from the green ([MEASURE_MAX_BEHIND_METERS]).
     * A tap in the trees well past the edge of the fairway isn't a request to measure there.
     */
    fun isWorthMeasuringTo(player: LatLng, spot: LatLng): Boolean {
        if (distanceFromPlayMeters(spot) > MEASURE_MAX_OFF_COURSE_METERS) return false
        // "Behind" is away from the green, measured along the line from the player to it.
        val green = pin ?: green?.let(Geo::centroid) ?: line.last()
        val toGreen = Geo.toLocal(player, green)
        val toSpot = Geo.toLocal(player, spot)
        val length = kotlin.math.hypot(toGreen.x, toGreen.y)
        if (length < 1.0) return true
        val along = (toSpot.x * toGreen.x + toSpot.y * toGreen.y) / length
        return along >= -MEASURE_MAX_BEHIND_METERS
    }

    /**
     * How far [p] is from the green, in meters: zero on it. With no mapped green, it's the distance to the end of the
     * hole line, which stands in for the green.
     */
    fun distanceToGreenMeters(p: LatLng): Double {
        val outline = green ?: return Geo.distanceMeters(p, line.last())
        return if (Geo.contains(outline, p)) 0.0 else Geo.distanceToPolylineMeters(p, outline + outline.first())
    }

    /** The point [meters] along the hole line from the tee. Returns the green end if [meters] exceeds the length. */
    fun pointAlong(meters: Double): LatLng {
        var remaining = meters
        for ((a, b) in line.zipWithNext()) {
            val segment = Geo.distanceMeters(a, b)
            if (remaining <= segment) {
                val t = if (segment == 0.0) 0.0 else remaining / segment
                return LatLng(a.lat + (b.lat - a.lat) * t, a.lon + (b.lon - a.lon) * t)
            }
            remaining -= segment
        }
        return line.last()
    }

    /** Interior line vertices where the direction changes by more than [thresholdDegrees]. */
    fun doglegs(thresholdDegrees: Double = 20.0): List<LatLng> {
        if (line.size < 3) return emptyList()
        return (1 until line.lastIndex).filter { i ->
            val inBearing = Geo.bearingDegrees(line[i - 1], line[i])
            val outBearing = Geo.bearingDegrees(line[i], line[i + 1])
            abs(Geo.angleDeltaDegrees(inBearing, outBearing)) > thresholdDegrees
        }.map { line[it] }
    }

    companion object {
        /** A tap farther than this from the hole's own ground, meaning its line of play, fairways, green, hazards, and tees, isn't a place to measure to. */
        const val MEASURE_MAX_OFF_COURSE_METERS = 25.0

        /** A tap farther than this behind the player, away from the green, isn't a place to measure to. */
        const val MEASURE_MAX_BEHIND_METERS = 30.0
    }
}
