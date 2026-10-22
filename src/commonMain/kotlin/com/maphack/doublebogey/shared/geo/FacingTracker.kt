package com.maphack.doublebogey.shared.geo

import kotlin.math.abs

/**
 * The way a player faces, for a map that turns with them. While they walk, it's the way they are going. Once they stop, the way
 * they were going stays in front of them, and a turn the compass sees from then on turns it by the same amount, but only a big
 * turn that holds still for a moment: a wrist raised to read the watch swings the compass by tens of degrees without the player
 * turning at all. So walking north, stopping, and turning a quarter turn to the right and staying there gives east, whatever way the
 * watch's own top points, because only a steady change in the compass is used, not its reading. Before the player has walked,
 * it's the compass's own reading.
 */
class FacingTracker {
    /** The way the player last walked, and the compass reading at the time. Public so a debug report can show what the map is turning by. */
    var walkedCourse: Double? = null
        private set
    var compassWhileWalking: Double? = null
        private set

    /** The turn since the player last walked that the map follows, and a newer turn that hasn't yet held still long enough. */
    private var appliedTurn = 0.0
    private var candidateTurn: Double? = null
    private var candidateSinceMs = 0L

    /** True while a turn has been seen but hasn't held still long enough to follow, so the caller should ask again after [STEADY_MS]. */
    val hasPendingTurn: Boolean get() = candidateTurn != null

    /**
     * The direction the player faces, in degrees clockwise from true north, or null when nothing says. [course] is the way they
     * are walking, or null when they stand still, and [compass] is the compass heading from true north, or null without a compass.
     * [nowMs] is the time of the reading.
     */
    fun facing(course: Double?, compass: Double?, nowMs: Long): Double? {
        if (course != null) {
            walkedCourse = course
            compassWhileWalking = compass
            appliedTurn = 0.0
            candidateTurn = null
            return course
        }
        val walked = walkedCourse ?: return compass
        val reference = compassWhileWalking
        // With no compass reading to turn by, or none when they last walked, they still face the way they walked.
        if (compass == null || reference == null) {
            if (compass != null) compassWhileWalking = compass
            return walked
        }
        val turn = Geo.angleDeltaDegrees(reference, compass)
        if (abs(Geo.angleDeltaDegrees(appliedTurn, turn)) < MIN_TURN_DEGREES) {
            candidateTurn = null
        } else {
            val candidate = candidateTurn
            if (candidate == null || abs(Geo.angleDeltaDegrees(candidate, turn)) > STEADY_DEGREES) {
                candidateTurn = turn
                candidateSinceMs = nowMs
            } else if (nowMs - candidateSinceMs >= STEADY_MS) {
                appliedTurn = turn
                candidateTurn = null
            }
        }
        return (walked + appliedTurn + 360.0) % 360.0
    }

    /** Forgets the way the player was walking, for a new walk. */
    fun reset() {
        walkedCourse = null
        compassWhileWalking = null
        appliedTurn = 0.0
        candidateTurn = null
    }

    companion object {
        /** A change in the compass smaller than this is the wrist, not the player turning. */
        const val MIN_TURN_DEGREES = 35.0

        /** A new reading has to stay within this of where the turn started... */
        const val STEADY_DEGREES = 15.0

        /** ...for this long before the map follows it. */
        const val STEADY_MS = 1_500L
    }
}
