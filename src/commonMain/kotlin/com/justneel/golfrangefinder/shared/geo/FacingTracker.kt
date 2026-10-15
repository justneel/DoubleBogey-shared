package com.justneel.golfrangefinder.shared.geo

/**
 * The way a player faces, for a map that turns with them. While they walk, it's the way they are going. Once they stop, the way
 * they were going stays in front of them, and a turn the compass sees from then on turns it by the same amount. So walking north,
 * stopping, and turning a quarter turn to the right gives east, whatever way the watch's own top points, because only the
 * change in the compass is used, not its reading. Before the player has walked, it's the compass's own reading.
 */
class FacingTracker {
    /** The way the player last walked, and the compass reading at the time. Public so a debug report can show what the map is turning by. */
    var walkedCourse: Double? = null
        private set
    var compassWhileWalking: Double? = null
        private set

    /**
     * The direction the player faces, in degrees clockwise from true north, or null when nothing says. [course] is the way they
     * are walking, or null when they stand still, and [compass] is the compass heading from true north, or null without a compass.
     */
    fun facing(course: Double?, compass: Double?): Double? {
        if (course != null) {
            walkedCourse = course
            compassWhileWalking = compass
            return course
        }
        val walked = walkedCourse ?: return compass
        val reference = compassWhileWalking
        // With no compass reading to turn by, or none when they last walked, they still face the way they walked.
        if (compass == null || reference == null) {
            if (compass != null) compassWhileWalking = compass
            return walked
        }
        return (walked + Geo.angleDeltaDegrees(reference, compass) + 360.0) % 360.0
    }

    /** Forgets the way the player was walking, for a new walk. */
    fun reset() {
        walkedCourse = null
        compassWhileWalking = null
    }
}
