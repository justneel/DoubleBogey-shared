package com.justneel.golfrangefinder.shared.geo

import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.asin
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin
import kotlin.math.sqrt

/** A point in a local flat frame, in meters. [x] points east and [y] points north. */
data class LocalPoint(val x: Double, val y: Double)

object Geo {
    private const val EARTH_RADIUS_M = 6_371_000.0
    private const val YARDS_PER_METER = 1.0936133

    fun metersToYards(meters: Double): Double = meters * YARDS_PER_METER

    /** Great-circle distance, using the haversine formula. */
    fun distanceMeters(a: LatLng, b: LatLng): Double {
        val dLat = (b.lat - a.lat).toRadians()
        val dLon = (b.lon - a.lon).toRadians()
        val h = sin(dLat / 2) * sin(dLat / 2) +
            cos(a.lat.toRadians()) * cos(b.lat.toRadians()) * sin(dLon / 2) * sin(dLon / 2)
        return 2 * EARTH_RADIUS_M * asin(sqrt(h))
    }

    fun distanceYards(a: LatLng, b: LatLng): Double = metersToYards(distanceMeters(a, b))

    /** Initial bearing from [from] to [to], in degrees clockwise from north (0 to 360). */
    fun bearingDegrees(from: LatLng, to: LatLng): Double {
        val lat1 = from.lat.toRadians()
        val lat2 = to.lat.toRadians()
        val dLon = (to.lon - from.lon).toRadians()
        val y = sin(dLon) * cos(lat2)
        val x = cos(lat1) * sin(lat2) - sin(lat1) * cos(lat2) * cos(dLon)
        return (atan2(y, x).toDegrees() + 360.0) % 360.0
    }

    /** The point [meters] from [from] in the direction [bearingDegrees]. */
    fun destination(from: LatLng, bearingDegrees: Double, meters: Double): LatLng {
        val bearing = bearingDegrees.toRadians()
        val angular = meters / EARTH_RADIUS_M
        val lat1 = from.lat.toRadians()
        val lon1 = from.lon.toRadians()
        val lat2 = asin(sin(lat1) * cos(angular) + cos(lat1) * sin(angular) * cos(bearing))
        val lon2 = lon1 + atan2(sin(bearing) * sin(angular) * cos(lat1), cos(angular) - sin(lat1) * sin(lat2))
        return LatLng(lat2.toDegrees(), lon2.toDegrees())
    }

    /** Smallest signed angle from bearing [a] to bearing [b], in degrees (-180 to 180). */
    fun angleDeltaDegrees(a: Double, b: Double): Double {
        val d = (b - a + 540.0) % 360.0 - 180.0
        return d
    }

    /** Projects [p] into a flat frame centered on [origin]. Accurate enough over a golf course. */
    fun toLocal(origin: LatLng, p: LatLng): LocalPoint {
        val metersPerDegree = EARTH_RADIUS_M * PI / 180.0
        return LocalPoint(
            x = (p.lon - origin.lon) * cos(origin.lat.toRadians()) * metersPerDegree,
            y = (p.lat - origin.lat) * metersPerDegree,
        )
    }

    fun fromLocal(origin: LatLng, p: LocalPoint): LatLng {
        val metersPerDegree = EARTH_RADIUS_M * PI / 180.0
        return LatLng(
            lat = origin.lat + p.y / metersPerDegree,
            lon = origin.lon + p.x / (cos(origin.lat.toRadians()) * metersPerDegree),
        )
    }

    /** Area-weighted centroid of a polygon. Falls back to the vertex average for degenerate input. */
    fun centroid(polygon: List<LatLng>): LatLng {
        require(polygon.isNotEmpty()) { "polygon must not be empty" }
        val origin = polygon.first()
        val pts = polygon.map { toLocal(origin, it) }
        var area2 = 0.0
        var cx = 0.0
        var cy = 0.0
        for (i in pts.indices) {
            val a = pts[i]
            val b = pts[(i + 1) % pts.size]
            val cross = a.x * b.y - b.x * a.y
            area2 += cross
            cx += (a.x + b.x) * cross
            cy += (a.y + b.y) * cross
        }
        if (abs(area2) < 1e-6) {
            return fromLocal(origin, LocalPoint(pts.map { it.x }.average(), pts.map { it.y }.average()))
        }
        return fromLocal(origin, LocalPoint(cx / (3 * area2), cy / (3 * area2)))
    }

    /** Ray-casting point-in-polygon test. */
    fun contains(polygon: List<LatLng>, p: LatLng): Boolean {
        var inside = false
        var j = polygon.size - 1
        for (i in polygon.indices) {
            val a = polygon[i]
            val b = polygon[j]
            if ((a.lat > p.lat) != (b.lat > p.lat) &&
                p.lon < (b.lon - a.lon) * (p.lat - a.lat) / (b.lat - a.lat) + a.lon
            ) {
                inside = !inside
            }
            j = i
        }
        return inside
    }

    fun polylineLengthMeters(line: List<LatLng>): Double =
        line.zipWithNext().sumOf { (a, b) -> distanceMeters(a, b) }

    /** Shortest distance from [p] to any segment of [line]. */
    fun distanceToPolylineMeters(p: LatLng, line: List<LatLng>): Double {
        if (line.size == 1) return distanceMeters(p, line.first())
        val pts = line.map { toLocal(p, it) }
        return pts.zipWithNext().minOf { (a, b) -> distanceToSegment(a, b) }
    }

    /** The shortest distance between two polygon outlines. Zero if either outline has a vertex inside the other. */
    fun distanceBetweenPolygonsMeters(a: List<LatLng>, b: List<LatLng>): Double {
        if (a.any { contains(b, it) } || b.any { contains(a, it) }) return 0.0
        val closedA = a + a.first()
        val closedB = b + b.first()
        return minOf(
            a.minOf { distanceToPolylineMeters(it, closedB) },
            b.minOf { distanceToPolylineMeters(it, closedA) },
        )
    }

    /**
     * [to], or, when it's farther than [maxMeters] from [from], the point [maxMeters] from [from] on the way to it.
     * Use it to keep a faraway point from stretching what a map has to fit.
     */
    fun pullToward(from: LatLng, to: LatLng, maxMeters: Double): LatLng =
        if (distanceMeters(from, to) <= maxMeters) to else destination(from, bearingDegrees(from, to), maxMeters)

    /** The point [fraction] of the way along [line], measured by distance: 0 is the first point and 1 is the last. */
    fun pointAlong(line: List<LatLng>, fraction: Double): LatLng {
        require(line.isNotEmpty()) { "A line needs at least one point." }
        if (line.size == 1) return line.first()
        val target = polylineLengthMeters(line) * fraction.coerceIn(0.0, 1.0)
        var walked = 0.0
        for ((a, b) in line.zipWithNext()) {
            val length = distanceMeters(a, b)
            if (walked + length >= target && length > 0.0) {
                val t = (target - walked) / length
                return LatLng(a.lat + (b.lat - a.lat) * t, a.lon + (b.lon - a.lon) * t)
            }
            walked += length
        }
        return line.last()
    }

    /** Points along [line] spaced about [stepMeters] apart, including the vertices. */
    fun samplePolyline(line: List<LatLng>, stepMeters: Double): List<LatLng> {
        if (line.size < 2) return line
        val out = mutableListOf(line.first())
        for ((a, b) in line.zipWithNext()) {
            val steps = max(1, (distanceMeters(a, b) / stepMeters).toInt())
            for (s in 1..steps) {
                val t = s.toDouble() / steps
                out += LatLng(a.lat + (b.lat - a.lat) * t, a.lon + (b.lon - a.lon) * t)
            }
        }
        return out
    }

    private fun distanceToSegment(a: LocalPoint, b: LocalPoint): Double {
        val dx = b.x - a.x
        val dy = b.y - a.y
        val lenSq = dx * dx + dy * dy
        val t = if (lenSq == 0.0) 0.0 else min(1.0, max(0.0, (-a.x * dx - a.y * dy) / lenSq))
        return hypot(a.x + t * dx, a.y + t * dy)
    }

    private fun Double.toRadians() = this * PI / 180.0
    private fun Double.toDegrees() = this * 180.0 / PI
}
