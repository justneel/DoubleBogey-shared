package com.maphack.doublebogey.shared.round

import com.maphack.doublebogey.shared.geo.LatLng
import kotlinx.serialization.Serializable

enum class ShotRating { Good, Bad }

/**
 * One full swing, recorded where the player stood when they hit it.
 *
 * @property distanceYards How far the ball traveled, measured to where the player hit the next shot
 * (or reached the green). Null until that's known.
 * @property to Where the ball ended up. Together with [from], it's what a replay of the round draws.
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
    /** Where the ball ended: where the player hit the next shot, or where they said the last shot ended or first stood on the green. Null until that's known. */
    val to: LatLng? = null,
    /** Which of the club's swings it was (see `Swing`), or null for a full swing and for a club with no swings. */
    val swingId: String? = null,
    /**
     * How much higher the ball ended than it started, in meters (negative for a drop), from the hole's heights. Null when the hole
     * has none, or the end of the shot isn't known. It lets a shot hit uphill count as a longer one in [ClubStats].
     */
    val heightChangeMeters: Double? = null,
) {
    /**
     * [distanceYards] when it's a real shot distance, otherwise null. A shot that went almost nowhere, such as one
     * added by hand where the player stood, has no distance worth reporting or averaging.
     */
    val measuredDistanceYards: Int? get() = distanceYards?.takeIf { it >= MIN_MEASURED_YARDS }

    /** [measuredDistanceYards] as if the shot had been hit on the flat: longer for a shot up a slope, shorter for one down it. Null when there's no measured distance. */
    val playsLikeYards: Int? get() = measuredDistanceYards?.let { PlaysLike.yards(it, heightChangeMeters) }

    companion object {
        /** Below this, the player is still standing at the spot they hit from. */
        const val MIN_MEASURED_YARDS = 10
    }
}

/** A swing the watch detected that the player hasn't confirmed yet. */
@Serializable
data class PendingSwing(val position: LatLng, val timestampMs: Long)

@Serializable
data class HoleScore(
    val holeRef: Int,
    val shots: List<Shot>,
    val putts: Int,
    /** The hole's par when it was played, so a score can be read against par without the course. Null if it wasn't known. */
    val par: Int? = null,
    /**
     * Strokes the player added or took off the count of shots to the green, for shots that weren't recorded or were
     * recorded by mistake. They're part of the score, but there is no [Shot] for them.
     */
    val strokeAdjustment: Int = 0,
    /** Penalty strokes the player added on the hole, such as for a ball in the water. They count in [strokes]. */
    val penalties: Int = 0,
) {
    val strokes: Int get() = shots.size + strokeAdjustment + putts + penalties
}

@Serializable
data class Round(
    val id: String,
    val courseId: Long,
    val courseName: String?,
    val startedAtMs: Long,
    val finishedAtMs: Long? = null,
    val holes: List<HoleScore>,
    /** The tee the round was played from, as a scorecard tee id. Null when the player didn't choose one. */
    val teeId: String? = null,
    /** How many holes the course has (its scorecard's count), so a 9-hole round at a 9-hole course can be told from half a round at an 18-hole one. */
    val courseHoleCount: Int = DEFAULT_COURSE_HOLES,
    /** The course rating of that tee for one round over the course's holes, kept so a handicap needs no course. Null when the card didn't give one. */
    val teeRating: Double? = null,
    /** The slope rating of that tee, kept with [teeRating]. */
    val teeSlope: Int? = null,
) {
    val totalStrokes: Int get() = holes.sumOf { it.strokes }

    /** The par of the holes played, or null if any hole's par isn't known. */
    val totalPar: Int? get() = holes.map { it.par }.takeIf { pars -> pars.isNotEmpty() && pars.all { it != null } }?.sumOf { it!! }

    /** Strokes over par (negative when under), or null if the par isn't known. */
    val scoreToPar: Int? get() = totalPar?.let { totalStrokes - it }

    val totalPutts: Int get() = holes.sumOf { it.putts }
    val allShots: List<Shot> get() = holes.flatMap { it.shots }

    companion object {
        const val DEFAULT_COURSE_HOLES = 18
    }
}
