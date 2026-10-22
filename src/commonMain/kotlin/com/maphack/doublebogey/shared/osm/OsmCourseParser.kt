package com.maphack.doublebogey.shared.osm

import com.maphack.doublebogey.shared.geo.Geo
import com.maphack.doublebogey.shared.geo.LatLng
import com.maphack.doublebogey.shared.model.Course
import com.maphack.doublebogey.shared.model.Hole
import kotlinx.serialization.json.Json

/** Converts an Overpass response into a [Course]. */
object OsmCourseParser {
    /** A hazard or green farther than this from a hole line isn't assigned to the hole. */
    private const val MAX_FEATURE_DISTANCE_M = 60.0

    /** How close the end of a hole line must be to a green to claim it, if the line doesn't end inside it. */
    private const val MAX_GREEN_DISTANCE_M = 40.0

    /** How close a tee box with no `ref` must be to a hole's first point to belong to it. */
    private const val MAX_TEE_DISTANCE_M = 60.0

    /** A fairway with no `ref` belongs to every hole whose line runs through it for at least this share of the line. */
    private const val MIN_FAIRWAY_SHARE = 0.25

    /** How far apart the points are that we test along a hole line to see how much of it a fairway covers. */
    private const val FAIRWAY_SAMPLE_M = 8.0

    /** The `highway` values that are a way to walk or ride a cart, not a road for traffic. */
    private val PATH_HIGHWAYS = setOf("path", "footway", "cycleway", "pedestrian", "steps", "service", "track")

    /** The `golf` values that mark a path. */
    private val PATH_GOLF_TAGS = setOf("cartpath", "path")

    private val json = Json { ignoreUnknownKeys = true }

    /** Parses the raw JSON text of an Overpass response (requested with `out geom`). */
    fun parse(responseJson: String, courseId: Long): Course =
        parse(json.decodeFromString(OverpassResponse.serializer(), responseJson), courseId)

    fun parse(response: OverpassResponse, courseId: Long): Course {
        val elements = response.elements
        val name = elements.firstOrNull { it.id == courseId && it.tags["leisure"] == "golf_course" }?.tags?.get("name")

        val holeWays = elements
            .filter { it.type == "way" && it.tags["golf"] == "hole" }
            .mapNotNull { way ->
                val ref = way.tags["ref"]?.toIntOrNull() ?: return@mapNotNull null
                val line = way.geometry?.map { it.toLatLng() }.orEmpty()
                if (line.size < 2) null else Triple(ref, line, way.tags["par"]?.toIntOrNull()?.takeIf { it in 3..6 })
            }
        val holeLines = holeWays.map { (ref, line, _) -> ref to line }

        val greens = elements.wayOutlines { it.tags["golf"] == "green" }
        val pins = elements.filter { it.type == "node" && it.tags["golf"] == "pin" }
            .mapNotNull { n -> if (n.lat != null && n.lon != null) LatLng(n.lat, n.lon) else null }
        val bunkers = elements.wayOutlines { it.tags["golf"] == "bunker" || it.tags["natural"] == "sand" }
        val water = elements.wayOutlines { it.tags["golf"] == "water_hazard" || it.tags["natural"] == "water" }
        val fairways = elements.fairwayOutlines()
        val tees = elements.filter { it.type == "way" && it.tags["golf"] == "tee" }
            .mapNotNull { way -> way.geometry?.map { it.toLatLng() }?.takeIf { it.size >= 3 }?.let { ring -> way.tags["ref"]?.toIntOrNull() to ring } }

        val holes = holeWays.map { (ref, line, par) ->
            val green = greens.firstOrNull { Geo.contains(it, line.last()) }
                ?: greens.minByOrNull { Geo.distanceMeters(Geo.centroid(it), line.last()) }
                    ?.takeIf { Geo.distanceMeters(Geo.centroid(it), line.last()) <= MAX_GREEN_DISTANCE_M }
            val pin = green?.let { g -> pins.firstOrNull { Geo.contains(g, it) } }
            Hole(
                ref = ref,
                line = line,
                green = green,
                pin = pin,
                fairways = fairways.filter { fairwayBelongsTo(ref, line, it, holeLines) }.map { it.ring },
                bunkers = bunkers.nearest(ref, holeLines),
                water = water.nearest(ref, holeLines),
                par = par,
                tees = tees.filter { (teeRef, ring) -> teeBelongsTo(ref, line, teeRef, ring, holeLines) }.map { it.second },
            )
        }.sortedBy { it.ref }

        return Course(osmId = courseId, name = name, holes = holes, paths = elements.pathLines())
    }

    /**
     * Every path way: `golf=cartpath` or `golf=path`, or a `highway` that people walk or ride a cart on. A way tagged
     * `access=no` or `area=yes` is left out. A path that OSM marks `access=private` is kept, because cart paths often are.
     */
    private fun List<OverpassElement>.pathLines(): List<List<LatLng>> =
        filter { it.type == "way" && isPath(it.tags) }
            .mapNotNull { way -> way.geometry?.map { it.toLatLng() }?.takeIf { it.size >= 2 } }

    private fun isPath(tags: Map<String, String>): Boolean =
        (tags["golf"] in PATH_GOLF_TAGS || tags["highway"] in PATH_HIGHWAYS) &&
            tags["access"] != "no" && tags["area"] != "yes"

    /** A tee box belongs to the hole in its `ref` tag, or else to the hole whose line starts nearest to it (within [MAX_TEE_DISTANCE_M]). */
    private fun teeBelongsTo(
        holeRef: Int,
        line: List<LatLng>,
        teeRef: Int?,
        ring: List<LatLng>,
        holeLines: List<Pair<Int, List<LatLng>>>,
    ): Boolean {
        if (teeRef != null) return teeRef == holeRef
        val center = Geo.centroid(ring)
        val nearest = holeLines.minByOrNull { (_, other) -> Geo.distanceMeters(center, other.first()) } ?: return false
        return nearest.first == holeRef && Geo.distanceMeters(center, line.first()) <= MAX_TEE_DISTANCE_M
    }

    /** Keeps the outlines whose closest hole line belongs to [ref]. */
    private fun List<List<LatLng>>.nearest(ref: Int, holeLines: List<Pair<Int, List<LatLng>>>): List<List<LatLng>> =
        filter { ring ->
            val best = holeLines.minByOrNull { (_, line) -> ring.minOf { Geo.distanceToPolylineMeters(it, line) } }
            best != null && best.first == ref &&
                ring.minOf { Geo.distanceToPolylineMeters(it, best.second) } <= MAX_FEATURE_DISTANCE_M
        }

    private fun List<OverpassElement>.wayOutlines(predicate: (OverpassElement) -> Boolean): List<List<LatLng>> =
        filter { it.type == "way" && predicate(it) }
            .mapNotNull { way -> way.geometry?.map { it.toLatLng() }?.takeIf { it.size >= 3 } }

    private class FairwayOutline(val ref: Int?, val ring: List<LatLng>)

    /**
     * Reads fairways from closed ways and from multipolygon relations. For a relation, only the first outer ring is
     * used and inner rings are ignored. Mappers rarely give a fairway a `ref`, so [fairwayBelongsTo] works out which
     * hole it belongs to from where the hole lines run.
     */
    private fun List<OverpassElement>.fairwayOutlines(): List<FairwayOutline> {
        val ways = filter { it.type == "way" && it.tags["golf"] == "fairway" }.mapNotNull { way ->
            way.geometry?.map { it.toLatLng() }?.takeIf { it.size >= 3 }?.let { FairwayOutline(way.tags["ref"]?.toIntOrNull(), it) }
        }
        val relations = filter { it.type == "relation" && it.tags["golf"] == "fairway" }.mapNotNull { rel ->
            val outer = rel.members.orEmpty().firstOrNull { it.role == "outer" && it.geometry != null } ?: return@mapNotNull null
            FairwayOutline(rel.tags["ref"]?.toIntOrNull(), outer.geometry!!.map { it.toLatLng() }.takeIf { it.size >= 3 } ?: return@mapNotNull null)
        }
        return ways + relations
    }

    /**
     * A fairway belongs to the hole in its `ref` tag. Without one, it belongs to each hole whose line runs through it
     * for at least [MIN_FAIRWAY_SHARE] of its length. If no hole's line does (a fairway beside the line, or a short hole
     * that only clips it), it goes to the nearest hole line, as hazards do.
     */
    private fun fairwayBelongsTo(
        holeRef: Int,
        line: List<LatLng>,
        fairway: FairwayOutline,
        holeLines: List<Pair<Int, List<LatLng>>>,
    ): Boolean {
        if (fairway.ref != null) return fairway.ref == holeRef
        if (insideShare(line, fairway.ring) >= MIN_FAIRWAY_SHARE) return true
        val anyHoleRunsThrough = holeLines.any { (_, other) -> insideShare(other, fairway.ring) >= MIN_FAIRWAY_SHARE }
        return !anyHoleRunsThrough && listOf(fairway.ring).nearest(holeRef, holeLines).isNotEmpty()
    }

    /** The share (0 to 1) of [line], tested every [FAIRWAY_SAMPLE_M], that lies inside [ring]. */
    private fun insideShare(line: List<LatLng>, ring: List<LatLng>): Double {
        var tested = 0
        var inside = 0
        for ((a, b) in line.zipWithNext()) {
            val steps = maxOf(1, (Geo.distanceMeters(a, b) / FAIRWAY_SAMPLE_M).toInt())
            for (i in 0 until steps) {
                val t = i.toDouble() / steps
                tested++
                if (Geo.contains(ring, LatLng(a.lat + (b.lat - a.lat) * t, a.lon + (b.lon - a.lon) * t))) inside++
            }
        }
        return if (tested == 0) 0.0 else inside.toDouble() / tested
    }

    private fun OverpassPoint.toLatLng() = LatLng(lat, lon)
}
