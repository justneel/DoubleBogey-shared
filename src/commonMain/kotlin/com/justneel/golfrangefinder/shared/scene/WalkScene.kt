package com.justneel.golfrangefinder.shared.scene

import com.justneel.golfrangefinder.shared.geo.Geo
import com.justneel.golfrangefinder.shared.geo.LatLng
import com.justneel.golfrangefinder.shared.geo.LocalPoint
import com.justneel.golfrangefinder.shared.model.Hole
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

/** The map shown while the player walks to the next tee. */
data class WalkScene(
    val width: Double,
    val height: Double,
    val player: ScreenPoint,
    /** The spot to walk to: the middle of the nearest tee box, or the start of the hole line if tee boxes aren't mapped. */
    val tee: ScreenPoint,
    /** Tee box outlines from OSM. Empty when the course doesn't map them. */
    val teeBoxes: List<List<ScreenPoint>>,
    /** The first stretch of the next hole, from the tee, so the player can see which way it plays. */
    val holeStart: List<ScreenPoint>,
    val yardsToTee: Int,
    /**
     * How far to turn from the way the player faces to point at the tee: negative is left, positive is right,
     * from -180 to 180. Null when the compass heading isn't known.
     */
    val turnDegrees: Double?,
    val accuracyRadius: Double,
    val placement: ScenePlacement,
)

object WalkLayout {
    /** How far along the next hole the map shows. */
    private const val HOLE_PREVIEW_METERS = 45.0

    private const val MAX_SCALE = 3.0
    private const val DEFAULT_ACCURACY_M = 4.0
    private const val MIN_ACCURACY_RADIUS = 6.0
    private const val MAX_ACCURACY_RADIUS = 30.0

    /**
     * Lays out the walk from [player] to the tee of [next].
     *
     * With a compass [headingDegrees] (clockwise from true north), the map is rotated so the direction the
     * player faces points up, like a navigation app. Without one, it's rotated so the tee is straight ahead.
     * The map fits inside [frame].
     */
    fun build(
        next: Hole,
        player: LatLng,
        accuracyMeters: Double? = null,
        headingDegrees: Double? = null,
        frame: SceneFrame = SceneFrame.WatchWalk,
    ): WalkScene {
        val teePoint = teePoint(next, player)
        val preview = holePreview(next)

        val toTee = Geo.toLocal(player, teePoint)
        val distance = hypot(toTee.x, toTee.y).takeIf { it > 0.0 } ?: 1.0
        // The direction that points up on the screen, as east and north components.
        val (ux, uy) = if (headingDegrees != null) {
            val radians = headingDegrees * kotlin.math.PI / 180.0
            kotlin.math.sin(radians) to kotlin.math.cos(radians)
        } else {
            toTee.x / distance to toTee.y / distance
        }
        fun rotate(p: LatLng): LocalPoint {
            val l = Geo.toLocal(player, p)
            return LocalPoint(x = l.x * uy - l.y * ux, y = l.x * ux + l.y * uy)
        }

        val fitPoints = listOf(player, teePoint) + next.tees.flatten() + preview
        val rotated = fitPoints.map(::rotate)
        val minX = rotated.minOf { it.x }
        val maxX = rotated.maxOf { it.x }
        val minY = rotated.minOf { it.y }
        val maxY = rotated.maxOf { it.y }
        val w = max(maxX - minX, 1.0)
        val h = max(maxY - minY, 1.0)
        val scale = min(min((frame.mapRight - frame.mapLeft) / w, (frame.mapBottom - frame.mapTop) / h), MAX_SCALE)
        val placement = ScenePlacement(
            player = player,
            forwardX = ux,
            forwardY = uy,
            unitsPerMeter = scale,
            centerX = (frame.mapLeft + frame.mapRight) / 2,
            midX = (minX + maxX) / 2,
            top = frame.mapTop + ((frame.mapBottom - frame.mapTop) - h * scale) / 2,
            maxY = maxY,
        )

        return WalkScene(
            width = frame.width,
            height = frame.height,
            player = placement.toScreen(player),
            tee = placement.toScreen(teePoint),
            teeBoxes = next.tees.map { ring -> ring.map(placement::toScreen) },
            holeStart = preview.map(placement::toScreen),
            yardsToTee = Geo.distanceYards(player, teePoint).roundToInt(),
            turnDegrees = headingDegrees?.let { Geo.angleDeltaDegrees(it, Geo.bearingDegrees(player, teePoint)) },
            accuracyRadius = ((accuracyMeters ?: DEFAULT_ACCURACY_M) * scale).coerceIn(MIN_ACCURACY_RADIUS, MAX_ACCURACY_RADIUS),
            placement = placement,
        )
    }

    /** The spot to walk to: the middle of the tee box nearest [player], or the start of the hole line if tee boxes aren't mapped. */
    fun teePoint(next: Hole, player: LatLng): LatLng {
        val nearestBox = next.tees.minByOrNull { Geo.distanceMeters(player, Geo.centroid(it)) }
        return nearestBox?.let { Geo.centroid(it) } ?: next.tee
    }

    /** The line of the next hole from the tee to [HOLE_PREVIEW_METERS] along it. */
    private fun holePreview(hole: Hole): List<LatLng> {
        val length = Geo.polylineLengthMeters(hole.line)
        val end = min(HOLE_PREVIEW_METERS, length)
        var walked = 0.0
        val points = mutableListOf(hole.line.first())
        for ((a, b) in hole.line.zipWithNext()) {
            walked += Geo.distanceMeters(a, b)
            if (walked >= end) break
            points += b
        }
        points += hole.pointAlong(end)
        return points
    }
}
