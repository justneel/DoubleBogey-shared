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
}
