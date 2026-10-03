package com.justneel.golfrangefinder.shared

import com.justneel.golfrangefinder.shared.swing.MotionSample
import com.justneel.golfrangefinder.shared.swing.SwingDetector
import com.justneel.golfrangefinder.shared.swing.SwingEvent
import kotlin.math.PI
import kotlin.math.sin
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertTrue

class SwingDetectorTest {
    private val stepMs = 10L

    /** A half-sine burst of rotation that peaks at [peak] and lasts [durationMs], preceded and followed by stillness. */
    private fun burst(startMs: Long, peak: Double, durationMs: Long, quietAfterMs: Long = 400): List<MotionSample> {
        val samples = mutableListOf<MotionSample>()
        var t = startMs
        while (t < startMs + durationMs) {
            val phase = (t - startMs).toDouble() / durationMs
            samples += MotionSample(t, 20.0 + (peak - 20.0) * sin(PI * phase))
            t += stepMs
        }
        while (t < startMs + durationMs + quietAfterMs) {
            samples += MotionSample(t, 20.0)
            t += stepMs
        }
        return samples
    }

    private fun run(samples: List<MotionSample>): List<SwingEvent> {
        val detector = SwingDetector()
        return samples.mapNotNull { detector.onSample(it) }
    }

    @Test
    fun detectsAFullSwing() {
        val events = run(burst(startMs = 1_000, peak = 1_000.0, durationMs = 800))
        assertEquals(1, events.size)
        assertTrue(events.single().peakDegPerSec >= 990.0)
    }

    @Test
    fun reportsTheTimeOfThePeak() {
        val event = run(burst(startMs = 1_000, peak = 1_000.0, durationMs = 800)).single()
        // A half-sine peaks in the middle of the burst.
        assertEquals(1_400.0, event.timestampMs.toDouble(), 30.0)
    }

    @Test
    fun ignoresWalkingAndGentleArmMotion() {
        assertTrue(run(burst(startMs = 0, peak = 200.0, durationMs = 600)).isEmpty())
        assertTrue(run(burst(startMs = 0, peak = 500.0, durationMs = 600)).isEmpty())
    }

    @Test
    fun ignoresABriefJolt() {
        // A bump of the wrist is fast but very short.
        assertTrue(run(burst(startMs = 0, peak = 1_200.0, durationMs = 60)).isEmpty())
    }

    @Test
    fun ignoresAMotionThatLastsTooLong() {
        assertTrue(run(burst(startMs = 0, peak = 900.0, durationMs = 2_500)).isEmpty())
    }

    @Test
    fun reportsOnlyOneSwingForARapidFollowUp() {
        val events = run(burst(1_000, 1_000.0, 800, quietAfterMs = 300) + burst(2_600, 1_000.0, 800))
        assertEquals(1, events.size)
    }

    @Test
    fun reportsTwoSwingsFarApart() {
        val events = run(burst(1_000, 1_000.0, 800) + burst(8_000, 900.0, 700))
        assertEquals(2, events.size)
        assertNotNull(events.last())
    }
}
