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
     * Where the player was standing at [timestampMs], or null if they weren't standing there. The player was standing if
     * the fixes going back from the last one at or before [timestampMs] stay within [maxDriftMeters] of it for at
     * least [stanceMs], and a fix counts until the next one arrives. The answer is the average of those fixes, which
     * is steadier than any one of them, so the ball's position (and every distance measured from it) jitters less.
     */
    fun standingAt(timestampMs: Long, stanceMs: Long = STANCE_MS, maxDriftMeters: Double = MAX_DRIFT_METERS): LatLng? {
        val before = fixes.filter { it.timestampMs <= timestampMs }
        val latest = before.lastOrNull() ?: return null
        val run = before.asReversed().takeWhile { Geo.distanceMeters(it.position, latest.position) <= maxDriftMeters }
        if (timestampMs - run.last().timestampMs < stanceMs) return null
        return LatLng(run.map { it.position.lat }.average(), run.map { it.position.lon }.average())
    }

    companion object {
        /** How long the player has to have stood in one place before a swing counts. */
        const val STANCE_MS = 3_000L

        /** GPS jitters by a few meters, so this is loose enough to allow it and tight enough to rule out walking (about 1.4 m/s). */
        const val MAX_DRIFT_METERS = 4.0
    }
}
