package com.justneel.golfrangefinder.shared.scene

import com.justneel.golfrangefinder.shared.geo.Geo
import com.justneel.golfrangefinder.shared.geo.GreenDistances
import com.justneel.golfrangefinder.shared.geo.GreenGeometry
import com.justneel.golfrangefinder.shared.geo.LatLng
import com.justneel.golfrangefinder.shared.geo.LocalPoint
import com.justneel.golfrangefinder.shared.model.Hole
import kotlin.math.abs
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt
import kotlin.math.tan

/** A point in a scene, in the scene's own units. x is right, y is down. */
data class ScreenPoint(val x: Double, val y: Double)

/** A bunker or water hazard with the distances a player needs to clear it. */
data class HazardMarker(
    val outline: List<ScreenPoint>,
    val frontYards: Int,
    val carryYards: Int,
    /**
     * True when the hazard is within [HoleLayout.NEAR_GREEN_METERS] of the green. The green's own distances
     * already cover it, so the map can skip this hazard's labels.
     */
    val nearGreen: Boolean = false,
    /**
     * True when the far edge of the hazard is beyond the front of the green. The player doesn't need to carry it
     * to reach the green, so the map skips its labels.
     */
    val pastGreenFront: Boolean = false,
    /**
     * True when no part of the hazard is inside the wedge that opens [HoleLayout.FORWARD_CONE_DEGREES] to each side of
     * the way the map faces, from the player. A bunker beside the player is of no use, while one far ahead and well off to
     * the side still is. The map skips the labels of a hazard that is outside the wedge.
     */
    val outsideForwardView: Boolean = false,
)

data class DoglegMarker(val point: ScreenPoint, val yardsFromPlayer: Int, val yardsToGreen: Int)

/**
 * Maps a position on the course to a point in the scene: rotated so the aim direction points up,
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

    /** The position on the course at a point of the scene. It undoes [toScreen], so a tap on the map can become a position. */
    fun toLatLng(point: ScreenPoint): LatLng {
        val right = (point.x - centerX) / unitsPerMeter + midX
        val forward = maxY - (point.y - top) / unitsPerMeter
        return Geo.fromLocal(player, LocalPoint(x = right * forwardY + forward * forwardX, y = forward * forwardY - right * forwardX))
    }
}

/**
 * The rectangle a hole map is laid out in, in scene units, and the part of it that holds the map. The rest
 * of the rectangle is free for text.
 */
data class SceneFrame(
    val width: Double,
    val height: Double,
    val mapLeft: Double,
    val mapTop: Double,
    val mapRight: Double,
    val mapBottom: Double,
) {
    companion object {
        /**
         * The round watch screen: a 200-unit square. The map sits to the right, with room on the left for a short list
         * (the hole, the par, the shot), and room at the top for the time and at the bottom for the dots that show the page.
         */
        val Watch = SceneFrame(width = 200.0, height = 200.0, mapLeft = 62.0, mapTop = 34.0, mapRight = 190.0, mapBottom = 176.0)

        /** The watch's walk to the next tee: like [Watch], with more room at the bottom for the advice on where to turn. */
        val WatchWalk = SceneFrame(width = 200.0, height = 200.0, mapLeft = 64.0, mapTop = 40.0, mapRight = 188.0, mapBottom = 164.0)

        /**
         * A rectangular screen with the map filling all of it except a [margin] around the edge. Keep [width] at 200
         * and scale [height] with the screen's shape, so label sizes and the GPS circle look the same as on the watch.
         */
        fun rectangle(width: Double, height: Double, margin: Double = 8.0) =
            SceneFrame(width, height, margin, margin, width - margin, height - margin)
    }
}

/**
 * The way around a dogleg: from the player through each bend that is still ahead to the green, with the length of each
 * leg in yards. [points] starts at the player and ends at the same spot as [HoleScene.aim], so there is one more point
 * than there are legs.
 */
data class DoglegRoute(val points: List<ScreenPoint>, val legYards: List<Int>)

/** Everything a hole map needs to draw one hole from the player's position, already rotated and scaled to a [width] by [height] area. */
data class HoleScene(
    val width: Double,
    val height: Double,
    val player: ScreenPoint,
    /** The line of play from the player to the green. */
    val line: List<ScreenPoint>,
    /** Where the hole starts and ends, wherever the player is. They're fixed to the course, so something laid out from them, such as mowing stripes, stays put as the player walks. */
    val teePoint: ScreenPoint,
    val greenPoint: ScreenPoint,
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
    /** Where a straight line from the player ends: the pin, or the middle of the green, or the end of the line of play. */
    val aim: ScreenPoint? = null,
    /** The way around the hole's bends, when it bends enough that the straight line to the green isn't the way to play it. Otherwise null. */
    val doglegRoute: DoglegRoute? = null,
    /**
     * True when the player is on the hole but off the fairway: the fairways are mapped and the player isn't on one, or the
     * green, or a tee box. The map then lights up more ground around the player and toward the green.
     */
    val playerOffFairway: Boolean = false,
)

object HoleLayout {
    private const val MAX_SCALE = 3.5

    /** A dogleg has to take the route at least this far from the straight line to the green to get a route of its own. */
    const val DOGLEG_ROUTE_MIN_METERS = 20.0

    /** A hazard this close to the green is a greenside hazard. */
    const val NEAR_GREEN_METERS = 12.0

    /** How far to each side of the way the player aims a hazard can lie and still get distances. Beside or behind the player is outside it. */
    const val FORWARD_CONE_DEGREES = 60.0

    /** Used when the GPS doesn't report how accurate a fix is. */
    private const val DEFAULT_ACCURACY_M = 4.0

    /** Keeps the uncertainty circle visible when zoomed out and from covering the map when zoomed in. */
    private const val MIN_ACCURACY_RADIUS = 6.0
    private const val MAX_ACCURACY_RADIUS = 30.0

    /** Within this distance of the green, a map that holds the hole's direction starts to turn back to it. */
    const val HOLD_DIRECTION_START_METERS = 80.0

    /** Within this distance of the green, a map that holds the hole's direction is fully back to it. */
    const val HOLD_DIRECTION_FULL_METERS = 40.0

    /**
     * The compass bearing that is straight up on the map for a player at [player]: toward the first dogleg ahead, or the
     * green if there is none, or toward [aimAt] when it's given. Screen directions on the map can be turned into compass
     * directions with it.
     *
     * With [holdDirectionNearGreen], the map stops turning toward the green as the player nears it. From
     * [HOLD_DIRECTION_START_METERS] to [HOLD_DIRECTION_FULL_METERS] it turns gradually back to the hole's own
     * direction, with the tee at the bottom and the green at the top, so a player who comes at the green from the side
     * still sees the hole the way it lies.
     */
    fun upBearing(hole: Hole, player: LatLng, aimAt: LatLng? = null, holdDirectionNearGreen: Boolean = false): Double {
        val remaining = remainingLine(hole, player)
        val greenCenter = hole.green?.let { Geo.centroid(it) } ?: hole.line.last()
        val aim = aimAt ?: routeBends(hole, player, remaining).firstOrNull() ?: greenCenter
        val holeBearing = Geo.bearingDegrees(hole.tee, greenCenter)
        val towardAim = if (Geo.distanceMeters(player, aim) > 0.01) Geo.bearingDegrees(player, aim) else holeBearing
        if (aimAt != null || !holdDirectionNearGreen) return towardAim
        val toGreen = Geo.distanceMeters(player, greenCenter)
        val held = ((HOLD_DIRECTION_START_METERS - toGreen) / (HOLD_DIRECTION_START_METERS - HOLD_DIRECTION_FULL_METERS)).coerceIn(0.0, 1.0)
        return towardAim + Geo.angleDeltaDegrees(towardAim, holeBearing) * held
    }

    /**
     * The bends of the hole ahead of [player] that count as a dogleg: all of them, if at least one takes the route
     * [DOGLEG_ROUTE_MIN_METERS] or more from the straight line to the pin or green, and none otherwise. The map draws a
     * route through them and turns to face the first one. A hole that bends only a little is played as a straight line
     * to the green, and the map faces the green.
     */
    private fun routeBends(hole: Hole, player: LatLng, remaining: List<LatLng>): List<LatLng> {
        val bends = hole.doglegs().filter { it in remaining }
        val aimSpot = hole.pin ?: hole.green?.let { Geo.centroid(it) } ?: hole.line.last()
        val significant = bends.any { Geo.distanceToPolylineMeters(it, listOf(player, aimSpot)) >= DOGLEG_ROUTE_MIN_METERS }
        return if (significant) bends else emptyList()
    }

    /**
     * Lays out [hole] for a player at [player].
     *
     * The map is rotated so that the next target points up. The target is the first dogleg ahead,
     * or the green if there is none. Pass [aimAt] to override it, or [holdDirectionNearGreen] to stop the map turning
     * toward the green once the player is close to it (see [upBearing]). Pass [upBearing] to set the direction directly,
     * for a map that turns smoothly from one direction to another. The map fits inside [frame], with room for the points in
     * [alsoShow], such as shots hit from behind the player.
     */
    fun build(
        hole: Hole,
        player: LatLng,
        frame: SceneFrame = SceneFrame.Watch,
        aimAt: LatLng? = null,
        accuracyMeters: Double? = null,
        alsoShow: List<LatLng> = emptyList(),
        holdDirectionNearGreen: Boolean = false,
        upBearing: Double? = null,
    ): HoleScene {
        val remaining = remainingLine(hole, player)
        val doglegPoints = hole.doglegs().filter { it in remaining }
        val green = hole.green
        val greenCenter = green?.let { Geo.centroid(it) } ?: hole.line.last()
        val routeBends = routeBends(hole, player, remaining)
        val aim = aimAt ?: routeBends.firstOrNull() ?: greenCenter

        // The direction that is up on the map, as east and north components.
        val upRadians = Math.toRadians(upBearing ?: upBearing(hole, player, aimAt, holdDirectionNearGreen))
        val ux = kotlin.math.sin(upRadians)
        val uy = kotlin.math.cos(upRadians)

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
            alsoShow.forEach { add(rotate(it)) }
            hazardsAhead.forEach { (ring, _) -> ring.forEach { add(rotate(it)) } }
        }
        val minX = fitPoints.minOf { it.x }
        val maxX = fitPoints.maxOf { it.x }
        val minY = fitPoints.minOf { it.y }
        val maxY = fitPoints.maxOf { it.y }
        val w = max(maxX - minX, 1.0)
        val h = max(maxY - minY, 1.0)
        val scale = min(min((frame.mapRight - frame.mapLeft) / w, (frame.mapBottom - frame.mapTop) / h), MAX_SCALE)
        val centerX = (frame.mapLeft + frame.mapRight) / 2
        val top = frame.mapTop + ((frame.mapBottom - frame.mapTop) - h * scale) / 2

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

        // The straight line from the player ends at the pin, or at the middle of the green. A dogleg that bends well away
        // from that line gets a second route through its bends.
        val aimSpot = hole.pin ?: greenCenter
        val doglegRoute = if (routeBends.isEmpty()) {
            null
        } else {
            val route = listOf(player) + routeBends + aimSpot
            DoglegRoute(
                points = route.map(::toScreen),
                legYards = route.zipWithNext().map { (a, b) -> Geo.distanceYards(a, b).roundToInt() },
            )
        }

        fun marker(ring: List<LatLng>): HazardMarker {
            val front = Geo.metersToYards(ring.minOf { Geo.distanceMeters(player, it) }).roundToInt()
            val carry = Geo.metersToYards(ring.maxOf { Geo.distanceMeters(player, it) }).roundToInt()
            return HazardMarker(
                outline = ring.map(::toScreen),
                frontYards = front,
                carryYards = carry,
                nearGreen = green != null && Geo.distanceBetweenPolygonsMeters(ring, green) <= NEAR_GREEN_METERS,
                pastGreenFront = greenDistances != null && carry > greenDistances.frontYards.roundToInt(),
                outsideForwardView = ring.none {
                    val p = rotate(it)
                    p.y > 0.0 && abs(p.x) <= p.y * tan(Math.toRadians(FORWARD_CONE_DEGREES))
                },
            )
        }

        return HoleScene(
            width = frame.width,
            height = frame.height,
            player = toScreen(player),
            line = remaining.map(::toScreen),
            teePoint = toScreen(hole.line.first()),
            greenPoint = toScreen(hole.line.last()),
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
            aim = toScreen(aimSpot),
            doglegRoute = doglegRoute,
            playerOffFairway = hole.fairways.isNotEmpty() &&
                (hole.fairways + hole.tees + listOfNotNull(green)).none { it.size >= 3 && Geo.contains(it, player) },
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
