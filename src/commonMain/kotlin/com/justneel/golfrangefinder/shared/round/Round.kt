package com.justneel.golfrangefinder.shared.round

import com.justneel.golfrangefinder.shared.geo.LatLng
import kotlinx.serialization.Serializable

enum class ShotRating { Good, Bad }

/**
 * One full swing, recorded where the player stood when they hit it.
 *
 * @property distanceYards How far the ball traveled, measured to where the player hit the next shot
 * (or reached the green). Null until that's known.
 */
@Serializable
data class Shot(
    val holeRef: Int,
    val strokeNumber: Int,
    val clubId: String,
    val rating: ShotRating,
    val from: LatLng,
    val timestampMs: Long,
    val distanceYards: Int? = null,
)

/** A swing the watch detected that the player hasn't confirmed yet. */
@Serializable
data class PendingSwing(val position: LatLng, val timestampMs: Long)

@Serializable
data class HoleScore(
    val holeRef: Int,
    val shots: List<Shot>,
    val putts: Int,
) {
    val strokes: Int get() = shots.size + putts
}

@Serializable
data class Round(
    val id: String,
    val courseId: Long,
    val courseName: String?,
    val startedAtMs: Long,
    val finishedAtMs: Long? = null,
    val holes: List<HoleScore>,
) {
    val totalStrokes: Int get() = holes.sumOf { it.strokes }
    val allShots: List<Shot> get() = holes.flatMap { it.shots }
}
