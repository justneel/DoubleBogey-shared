package com.justneel.golfrangefinder.shared.watch

import com.justneel.golfrangefinder.shared.geo.Geo
import com.justneel.golfrangefinder.shared.geo.GreenDistances
import com.justneel.golfrangefinder.shared.geo.GreenGeometry
import com.justneel.golfrangefinder.shared.geo.LatLng
import com.justneel.golfrangefinder.shared.geo.LocalPoint
import com.justneel.golfrangefinder.shared.model.Hole
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

/** A point on the watch screen, in a square of [WatchScene.size] units. x is right, y is down. */
data class ScreenPoint(val x: Double, val y: Double)

/** A bunker or water hazard with the distances a player needs to clear it. */
data class HazardMarker(
    val outline: List<ScreenPoint>,
    val frontYards: Int,
    val carryYards: Int,
    /**
     * True when the hazard is within [WatchLayout.NEAR_GREEN_METERS] of the green. The green's own distances
     * already cover it, so the map can skip this hazard's labels.
     */
    val nearGreen: Boolean = false,
    /**
     * True when the far edge of the hazard is beyond the front of the green. The player doesn't need to carry it
     * to reach the green, so the map skips its labels.
     */
    val pastGreenFront: Boolean = false,
)

data class DoglegMarker(val point: ScreenPoint, val yardsFromPlayer: Int, val yardsToGreen: Int)

/**
 * Maps a position on the course to a point on the watch screen: rotated so the aim direction points up,
 * then scaled and shifted to fit. Use it to place anything else on the map, such as aerial imagery.
 */
class ScenePlacement internal constructor(
    private val player: LatLng,
    private val forwardX: Double,
    private val forwardY: Double,
    /** How many screen units one meter on the course takes. */
    val unitsPerMeter: Double,
    private val centerX: Double,
    private val midX: Double,
    private val top: Double,
    private val maxY: Double,
) {
    fun toScreen(p: LatLng): ScreenPoint {
        val local = Geo.toLocal(player, p)
        val right = local.x * forwardY - local.y * forwardX
        val forward = local.x * forwardX + local.y * forwardY
        return ScreenPoint(centerX + (right - midX) * unitsPerMeter, top + (maxY - forward) * unitsPerMeter)
    }
}

/** Everything the watch needs to draw one hole from the player's position, already rotated and scaled. */
data class WatchScene(
    val size: Double,
    val player: ScreenPoint,
    /** The line of play from the player to the green. */
    val line: List<ScreenPoint>,
    val green: List<ScreenPoint>?,
    val pin: ScreenPoint?,
    val fairways: List<List<ScreenPoint>>,
    val bunkers: List<HazardMarker>,
    val water: List<HazardMarker>,
    val doglegs: List<DoglegMarker>,
    val greenDistances: GreenDistances?,
    /** Radius of the GPS uncertainty circle around the player, in screen units. */
    val accuracyRadius: Double,
    val placement: ScenePlacement,
)

object WatchLayout {
    /** The area of the screen that holds the map, in screen units. The rest holds text. */
    private const val MAP_LEFT = 16.0
    private const val MAP_RIGHT = 184.0
    /** The default top and bottom of the map. Pass a smaller `mapBottom` to [build] to leave room for text along the bottom edge. */
    const val MAP_TOP = 46.0
    const val MAP_BOTTOM = 176.0
    private const val MAX_SCALE = 3.5

    /** A hazard this close to the green is a greenside hazard. */
    const val NEAR_GREEN_METERS = 12.0

    /** Used when the GPS doesn't report how accurate a fix is. */
    private const val DEFAULT_ACCURACY_M = 4.0

    /** Keeps the uncertainty circle visible when zoomed out and from covering the map when zoomed in. */
    private const val MIN_ACCURACY_RADIUS = 6.0
    private const val MAX_ACCURACY_RADIUS = 30.0

    /**
     * Lays out [hole] for a player at [player].
     *
     * The map is rotated so that the next target points up. The target is the first dogleg ahead,
     * or the green if there is none. Pass [aimAt] to override it.
     */
    fun build(
        hole: Hole,
        player: LatLng,
        size: Double = 200.0,
        aimAt: LatLng? = null,
        accuracyMeters: Double? = null,
        mapTop: Double = MAP_TOP,
        mapBottom: Double = MAP_BOTTOM,
    ): WatchScene {
        val remaining = remainingLine(hole, player)
        val doglegPoints = hole.doglegs().filter { it in remaining }
        val green = hole.green
        val greenCenter = green?.let { Geo.centroid(it) } ?: hole.line.last()
        val aim = aimAt ?: doglegPoints.firstOrNull() ?: greenCenter

        val toAim = Geo.toLocal(player, aim)
        val aimLength = hypot(toAim.x, toAim.y).takeIf { it > 0.0 } ?: 1.0
        val ux = toAim.x / aimLength
        val uy = toAim.y / aimLength

        /** Rotated frame: x is right of the aim direction and y is forward, in meters. */
        fun rotate(p: LatLng): LocalPoint {
            val l = Geo.toLocal(player, p)
            return LocalPoint(x = l.x * uy - l.y * ux, y = l.x * ux + l.y * uy)
        }

        val hazardsAhead = (hole.bunkers.map { it to false } + hole.water.map { it to true })
            .filter { (ring, _) ->
                val nearest = ring.minOf { Geo.distanceMeters(player, it) }
                nearest < Geo.distanceMeters(player, greenCenter) + 25.0 && ring.any { rotate(it).y > 0.0 }
            }

        val fitPoints = buildList {
            add(LocalPoint(0.0, 0.0))
            green?.forEach { add(rotate(it)) }
            remaining.forEach { add(rotate(it)) }
            hazardsAhead.forEach { (ring, _) -> ring.forEach { add(rotate(it)) } }
        }
        val minX = fitPoints.minOf { it.x }
        val maxX = fitPoints.maxOf { it.x }
        val minY = fitPoints.minOf { it.y }
        val maxY = fitPoints.maxOf { it.y }
        val w = max(maxX - minX, 1.0)
        val h = max(maxY - minY, 1.0)
        val scale = min(min((MAP_RIGHT - MAP_LEFT) / w, (mapBottom - mapTop) / h), MAX_SCALE)
        val centerX = (MAP_LEFT + MAP_RIGHT) / 2
        val top = mapTop + ((mapBottom - mapTop) - h * scale) / 2

        val placement = ScenePlacement(
            player = player,
            forwardX = ux,
            forwardY = uy,
            unitsPerMeter = scale,
            centerX = centerX,
            midX = (minX + maxX) / 2,
            top = top,
            maxY = maxY,
        )

        fun toScreen(p: LatLng): ScreenPoint = placement.toScreen(p)

        val greenDistances = green?.let { GreenGeometry.distances(player, it, hole.pin) }

        fun marker(ring: List<LatLng>): HazardMarker {
            val front = Geo.metersToYards(ring.minOf { Geo.distanceMeters(player, it) }).roundToInt()
            val carry = Geo.metersToYards(ring.maxOf { Geo.distanceMeters(player, it) }).roundToInt()
            return HazardMarker(
                outline = ring.map(::toScreen),
                frontYards = front,
                carryYards = carry,
                nearGreen = green != null && Geo.distanceBetweenPolygonsMeters(ring, green) <= NEAR_GREEN_METERS,
                pastGreenFront = greenDistances != null && carry > greenDistances.frontYards.roundToInt(),
            )
        }

        return WatchScene(
            size = size,
            player = toScreen(player),
            line = remaining.map(::toScreen),
            green = green?.map(::toScreen),
            pin = hole.pin?.let(::toScreen),
            fairways = hole.fairways.map { ring -> ring.map(::toScreen) },
            bunkers = hazardsAhead.filter { !it.second }.map { marker(it.first) },
            water = hazardsAhead.filter { it.second }.map { marker(it.first) },
            doglegs = doglegPoints.map {
                DoglegMarker(
                    point = toScreen(it),
                    yardsFromPlayer = Geo.distanceYards(player, it).roundToInt(),
                    yardsToGreen = Geo.distanceYards(it, greenCenter).roundToInt(),
                )
            },
            greenDistances = greenDistances,
            accuracyRadius = ((accuracyMeters ?: DEFAULT_ACCURACY_M) * scale).coerceIn(MIN_ACCURACY_RADIUS, MAX_ACCURACY_RADIUS),
            placement = placement,
        )
    }

    /** The player's position followed by the hole-line vertices that are still ahead. */
    private fun remainingLine(hole: Hole, player: LatLng): List<LatLng> {
        val nearestSegment = hole.line.zipWithNext().withIndex().minBy { (_, seg) ->
            Geo.distanceToPolylineMeters(player, listOf(seg.first, seg.second))
        }.index
        return listOf(player) + hole.line.drop(nearestSegment + 1)
    }
}
