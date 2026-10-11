package com.justneel.golfrangefinder.shared.geo

/**
 * A short memory of recent GPS fixes. A swing is detected a moment after it happens,
 * so this finds where the player stood at that time.
 */
class PositionHistory(private val maxEntries: Int = 30) {
    private data class Fix(val timestampMs: Long, val position: LatLng)

    private val fixes = ArrayDeque<Fix>()

    fun add(timestampMs: Long, position: LatLng) {
        fixes.addLast(Fix(timestampMs, position))
        while (fixes.size > maxEntries) fixes.removeFirst()
    }

    /** The fix closest in time to [timestampMs], or null if there are none. */
    fun nearest(timestampMs: Long): LatLng? =
        fixes.minByOrNull { kotlin.math.abs(it.timestampMs - timestampMs) }?.position

    /**
     * Whether the player stood still for the [windowMs] before [timestampMs]: no fix in that window is more than
     * [maxDriftMeters] from the fix closest to the swing. A swing is taken from a stance, so a motion made while
     * walking isn't one. With fewer than two fixes in the window there's nothing to judge by, so it returns true.
     */
    fun wasStationary(timestampMs: Long, windowMs: Long = STILL_WINDOW_MS, maxDriftMeters: Double = MAX_DRIFT_METERS): Boolean {
        val here = nearest(timestampMs) ?: return true
        val recent = fixes.filter { it.timestampMs in (timestampMs - windowMs)..timestampMs }
        if (recent.size < 2) return true
        return recent.all { Geo.distanceMeters(it.position, here) <= maxDriftMeters }
    }

    companion object {
        /** How long before a swing the player has to have been standing still. */
        const val STILL_WINDOW_MS = 3_000L

        /** GPS jitters by a few meters, so this is loose enough to allow it and tight enough to rule out walking (about 1.4 m/s). */
        const val MAX_DRIFT_METERS = 4.0
    }
}
