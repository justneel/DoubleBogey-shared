package com.justneel.golfrangefinder.shared.exercise

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

class ExerciseAccumulatorTest {
    @Test
    fun keepsOneHeartRateSampleEveryTenSeconds() {
        val acc = ExerciseAccumulator("r1", startedAtMs = 0)
        (0..30).forEach { acc.addHeartRate(it * 1_000L, 100 + it) }
        assertEquals(listOf(0L, 10_000L, 20_000L, 30_000L), acc.summary(30_000).heartRates.map { it.timeMs })
    }

    @Test
    fun ignoresZeroHeartRate() {
        val acc = ExerciseAccumulator("r1", 0)
        acc.addHeartRate(0, 0)
        assertTrue(acc.summary(1).heartRates.isEmpty())
    }

    @Test
    fun totalsKeepTheLatestAndLeaveUnmeasuredNull() {
        val acc = ExerciseAccumulator("r1", 0)
        acc.setTotals(caloriesKcal = 50.0)
        acc.setTotals(caloriesKcal = 80.0, steps = 900)
        val summary = acc.summary(10)
        assertEquals(80.0, summary.caloriesKcal)
        assertEquals(900L, summary.steps)
        assertNull(summary.distanceMeters)
    }

    @Test
    fun roundTripsThroughJson() {
        val acc = ExerciseAccumulator("r1", 5)
        acc.addHeartRate(6, 120)
        val summary = acc.summary(100)
        assertEquals(summary, ExerciseSummary.fromJson(summary.toJson()))
    }
}
