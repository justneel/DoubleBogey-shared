package com.justneel.golfrangefinder.shared.geo

/**
 * The direction a walking player is going, from where their GPS fixes have been. A watch's compass points the way the top of the
 * watch points, which on a swinging or raised wrist isn't the way the player walks, so a navigation map follows the track when
 * the player is moving, as a navigation app does, and the compass only when they stand still.
 */
object CourseOverGround {
    /** The player has to have gone at least this far, in meters, in the window for the track to say anything. GPS wanders by a few meters. */
    const val MIN_TRAVEL_METERS = 8.0

    /** How far back the fixes that make the track reach. */
    const val WINDOW_MS = 15_000L

    /** A recent fix. */
    data class Fix(val position: LatLng, val timestampMs: Long)

    /**
     * The compass bearing, from true north, from the oldest fix in the last [WINDOW_MS] to the newest, or null when the player moved
     * less than [MIN_TRAVEL_METERS] in that time (standing, or just wandering within the GPS error).
     */
    fun bearingDegrees(fixes: List<Fix>): Double? {
        val newest = fixes.lastOrNull() ?: return null
        val recent = fixes.filter { newest.timestampMs - it.timestampMs <= WINDOW_MS }
        val oldest = recent.firstOrNull() ?: return null
        if (Geo.distanceMeters(oldest.position, newest.position) < MIN_TRAVEL_METERS) return null
        return Geo.bearingDegrees(oldest.position, newest.position)
    }
}
