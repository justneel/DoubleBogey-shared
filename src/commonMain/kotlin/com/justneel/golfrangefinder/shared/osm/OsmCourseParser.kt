package com.justneel.golfrangefinder.shared.osm

import com.justneel.golfrangefinder.shared.geo.Geo
import com.justneel.golfrangefinder.shared.geo.LatLng
import com.justneel.golfrangefinder.shared.model.Course
import com.justneel.golfrangefinder.shared.model.Hole
import kotlinx.serialization.json.Json

/** Converts an Overpass response into a [Course]. */
object OsmCourseParser {
    /** A hazard or green farther than this from a hole line isn't assigned to the hole. */
    private const val MAX_FEATURE_DISTANCE_M = 60.0

    /** How close the end of a hole line must be to a green to claim it, if the line doesn't end inside it. */
    private const val MAX_GREEN_DISTANCE_M = 40.0

    /** How close a tee box with no `ref` must be to a hole's first point to belong to it. */
    private const val MAX_TEE_DISTANCE_M = 60.0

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
                fairways = fairways.filter { it.ref == ref }.map { it.ring },
                bunkers = bunkers.nearest(ref, holeLines),
                water = water.nearest(ref, holeLines),
                par = par,
                tees = tees.filter { (teeRef, ring) -> teeBelongsTo(ref, line, teeRef, ring, holeLines) }.map { it.second },
            )
        }.sortedBy { it.ref }

        return Course(osmId = courseId, name = name, holes = holes)
    }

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
     * Reads fairways from multipolygon relations. Only the first outer ring of each relation is used,
     * and inner rings are ignored. Fairways are matched to holes by their `ref` tag.
     */
    private fun List<OverpassElement>.fairwayOutlines(): List<FairwayOutline> =
        filter { it.type == "relation" && it.tags["golf"] == "fairway" }
            .mapNotNull { rel ->
                val outer = rel.members.orEmpty().firstOrNull { it.role == "outer" && it.geometry != null }
                    ?: return@mapNotNull null
                FairwayOutline(rel.tags["ref"]?.toIntOrNull(), outer.geometry!!.map { it.toLatLng() })
            }

    private fun OverpassPoint.toLatLng() = LatLng(lat, lon)
}
