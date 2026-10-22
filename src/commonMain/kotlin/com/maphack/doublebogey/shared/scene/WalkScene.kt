package com.maphack.doublebogey.shared.scene

import com.maphack.doublebogey.shared.geo.Geo
import com.maphack.doublebogey.shared.geo.LatLng
import com.maphack.doublebogey.shared.geo.LocalPoint
import com.maphack.doublebogey.shared.model.Hole
import kotlin.math.abs
import kotlin.math.hypot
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
     * The way the player faces, as an angle from the top of the map (where the tee is): 0 is toward the tee, positive is
     * clockwise, from -180 to 180. Null when the direction isn't known.
     */
    val facingDegrees: Double?,
    val accuracyRadius: Double,
    val placement: ScenePlacement,
)

object WalkLayout {
    /** How far along the next hole the map shows. */
    private const val HOLE_PREVIEW_METERS = 45.0

    private const val MAX_SCALE = 3.0
    private const val MIN_SCALE = 0.05

    /** The player stands this far down the map area, so most of it shows what is ahead. */
    private const val PLAYER_HEIGHT_FRACTION = 0.8

    /** The tee is kept this far inside the edge of the map, so its marker and distance fit. */
    private const val TEE_ROOM = 0.85
    private const val DEFAULT_ACCURACY_M = 4.0
    private const val MIN_ACCURACY_RADIUS = 6.0
    private const val MAX_ACCURACY_RADIUS = 30.0

    /**
     * Lays out the walk from [player] to the tee of [next].
     *
     * The map is always rotated so the tee is straight up. The way the player faces, [headingDegrees] (clockwise from true
     * north), doesn't turn the map: it only sets [WalkScene.facingDegrees], which the map shows as a cone around the player.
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
        // The direction that points up on the screen, as east and north components: toward the tee.
        val ux = toTee.x / distance
        val uy = toTee.y / distance
        fun rotate(p: LatLng): LocalPoint {
            val l = Geo.toLocal(player, p)
            return LocalPoint(x = l.x * uy - l.y * ux, y = l.x * ux + l.y * uy)
        }

        // Like a navigation app, the player stays low on the screen and the map shows what is ahead. The scale is the
        // biggest one that still keeps the tee on the map, so the walk fills the screen without leaving it.
        val anchorX = (frame.mapLeft + frame.mapRight) / 2
        val anchorY = frame.mapTop + (frame.mapBottom - frame.mapTop) * PLAYER_HEIGHT_FRACTION
        val tee = rotate(teePoint)
        val limits = listOf(
            if (tee.y > 0.0) (anchorY - frame.mapTop) / tee.y else (frame.mapBottom - anchorY) / -tee.y,
            if (tee.x != 0.0) (frame.mapRight - frame.mapLeft) / 2 / abs(tee.x) else Double.MAX_VALUE,
        ).map { if (it.isNaN() || it < 0.0) Double.MAX_VALUE else it }
        val scale = (limits.min() * TEE_ROOM).coerceIn(MIN_SCALE, MAX_SCALE)
        // The player is the origin of the rotated frame, so the placement puts that origin at the anchor.
        val placement = ScenePlacement(
            player = player,
            forwardX = ux,
            forwardY = uy,
            unitsPerMeter = scale,
            centerX = anchorX,
            midX = 0.0,
            top = anchorY,
            maxY = 0.0,
        )

        return WalkScene(
            width = frame.width,
            height = frame.height,
            player = placement.toScreen(player),
            tee = placement.toScreen(teePoint),
            teeBoxes = next.tees.map { ring -> ring.map(placement::toScreen) },
            holeStart = preview.map(placement::toScreen),
            yardsToTee = Geo.distanceYards(player, teePoint).roundToInt(),
            facingDegrees = headingDegrees?.let { Geo.angleDeltaDegrees(Geo.bearingDegrees(player, teePoint), it) },
            accuracyRadius = ((accuracyMeters ?: DEFAULT_ACCURACY_M) * scale).coerceIn(MIN_ACCURACY_RADIUS, MAX_ACCURACY_RADIUS),
            placement = placement,
        )
    }

    /**
     * How far [player] is from the tee of [next], for deciding whether they have arrived: 0 inside a tee box, otherwise the distance
     * to the edge of the nearest box. Tee boxes are big (some are 15 by 38 m) and the player can stand anywhere on one, so the middle
     * of a box says little about whether they are at it. Without mapped tee boxes it is the distance to the start of the hole line.
     */
    fun distanceToTeeMeters(next: Hole, player: LatLng): Double {
        if (next.tees.isEmpty()) return Geo.distanceMeters(player, next.tee)
        return next.tees.minOf { box ->
            if (Geo.contains(box, player)) 0.0 else Geo.distanceToPolylineMeters(player, box + box.first())
        }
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
