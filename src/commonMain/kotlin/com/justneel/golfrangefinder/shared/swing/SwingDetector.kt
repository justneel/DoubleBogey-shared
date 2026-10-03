package com.justneel.golfrangefinder.shared.swing

/** One reading from the watch's gyroscope. */
data class MotionSample(
    val timestampMs: Long,
    /** Rotation speed in degrees per second, from the gyroscope's three axes combined. */
    val rotationDegPerSec: Double,
)

data class SwingEvent(
    /** When rotation speed peaked. This is close to the moment of impact. */
    val timestampMs: Long,
    val peakDegPerSec: Double,
    val durationMs: Long,
)

/**
 * Finds golf swings in a stream of gyroscope samples.
 *
 * A swing shows up as a short burst of fast wrist rotation. The detector starts tracking a burst when
 * rotation passes [startThresholdDegPerSec], and reports a swing if the burst peaks above
 * [peakThresholdDegPerSec] and lasts between [minDurationMs] and [maxDurationMs]. After a swing it ignores
 * input for [refractoryMs], so one swing isn't reported twice.
 *
 * The defaults are a starting point. Tune them with recordings from real rounds.
 */
class SwingDetector(
    private val startThresholdDegPerSec: Double = 250.0,
    private val endThresholdDegPerSec: Double = 120.0,
    private val peakThresholdDegPerSec: Double = 600.0,
    private val minDurationMs: Long = 150,
    private val maxDurationMs: Long = 1500,
    private val refractoryMs: Long = 2500,
    private val endQuietMs: Long = 100,
) {
    private var burstStartMs: Long? = null
    private var peak = 0.0
    private var peakAtMs = 0L
    private var quietSinceMs: Long? = null
    private var ignoreUntilMs = Long.MIN_VALUE

    /** Set after a burst runs too long, so its tail isn't mistaken for the start of a new swing. */
    private var waitingForQuiet = false

    /** Feeds one sample. Returns a [SwingEvent] when the sample completes a swing. */
    fun onSample(sample: MotionSample): SwingEvent? {
        val t = sample.timestampMs
        if (t < ignoreUntilMs) return null
        val rate = sample.rotationDegPerSec

        if (waitingForQuiet) {
            if (rate < endThresholdDegPerSec) waitingForQuiet = false
            return null
        }

        val start = burstStartMs
        if (start == null) {
            if (rate >= startThresholdDegPerSec) {
                burstStartMs = t
                peak = rate
                peakAtMs = t
                quietSinceMs = null
            }
            return null
        }

        if (rate > peak) {
            peak = rate
            peakAtMs = t
        }
        if (t - start > maxDurationMs) {
            reset()
            waitingForQuiet = true
            return null
        }
        if (rate < endThresholdDegPerSec) {
            val quietSince = quietSinceMs ?: t.also { quietSinceMs = it }
            if (t - quietSince >= endQuietMs) return finishBurst(start, quietSince)
        } else {
            quietSinceMs = null
        }
        return null
    }

    private fun finishBurst(start: Long, end: Long): SwingEvent? {
        val duration = end - start
        val event = if (peak >= peakThresholdDegPerSec && duration in minDurationMs..maxDurationMs) {
            ignoreUntilMs = end + refractoryMs
            SwingEvent(timestampMs = peakAtMs, peakDegPerSec = peak, durationMs = duration)
        } else {
            null
        }
        reset()
        return event
    }

    private fun reset() {
        burstStartMs = null
        quietSinceMs = null
        peak = 0.0
    }
}
