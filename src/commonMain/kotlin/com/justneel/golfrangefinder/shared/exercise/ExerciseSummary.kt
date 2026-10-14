package com.justneel.golfrangefinder.shared.exercise

import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import kotlin.math.roundToInt

@Serializable
data class HeartRateSample(val timeMs: Long, val bpm: Int)

/**
 * What the watch measured during a round, sent to the phone, which writes it to Health Connect as a golf exercise.
 * A total the watch couldn't measure is null.
 */
@Serializable
data class ExerciseSummary(
    val roundId: String,
    val startedAtMs: Long,
    val endedAtMs: Long,
    val heartRates: List<HeartRateSample> = emptyList(),
    val caloriesKcal: Double? = null,
    val steps: Long? = null,
    val distanceMeters: Double? = null,
) {
    /** True when the watch measured anything worth showing. */
    val hasStats: Boolean get() = (steps ?: 0L) > 0 || (distanceMeters ?: 0.0) > 0.0 || (caloriesKcal ?: 0.0) > 0.0 || heartRates.isNotEmpty()

    val averageBpm: Int? get() = heartRates.takeIf { it.isNotEmpty() }?.let { samples -> samples.sumOf { it.bpm }.toDouble() / samples.size }?.roundToInt()

    val maxBpm: Int? get() = heartRates.maxOfOrNull { it.bpm }

    val distanceMiles: Double? get() = distanceMeters?.let { it / METERS_PER_MILE }

    fun toJson(): String = json.encodeToString(serializer(), this)

    companion object {
        private const val METERS_PER_MILE = 1609.344
        private val json = Json { ignoreUnknownKeys = true; encodeDefaults = true }

        fun fromJson(text: String): ExerciseSummary? = runCatching { json.decodeFromString(serializer(), text) }.getOrNull()
    }
}

/**
 * Collects what Health Services reports during a round. The watch reports heart rate about once a second, so a long
 * round would be thousands of samples. This keeps one every [minSampleGapMs].
 */
class ExerciseAccumulator(
    private val roundId: String,
    private val startedAtMs: Long,
    private val minSampleGapMs: Long = 10_000,
) {
    private val heartRates = mutableListOf<HeartRateSample>()
    private var caloriesKcal: Double? = null
    private var steps: Long? = null
    private var distanceMeters: Double? = null

    fun addHeartRate(timeMs: Long, bpm: Int) {
        if (bpm <= 0) return
        val last = heartRates.lastOrNull()
        if (last == null || timeMs - last.timeMs >= minSampleGapMs) heartRates += HeartRateSample(timeMs, bpm)
    }

    /** Totals so far. Each call replaces the last, because Health Services reports running totals. */
    fun setTotals(caloriesKcal: Double? = null, steps: Long? = null, distanceMeters: Double? = null) {
        if (caloriesKcal != null) this.caloriesKcal = caloriesKcal
        if (steps != null) this.steps = steps
        if (distanceMeters != null) this.distanceMeters = distanceMeters
    }

    fun summary(endedAtMs: Long) = ExerciseSummary(
        roundId, startedAtMs, maxOf(endedAtMs, startedAtMs), heartRates.toList(), caloriesKcal, steps, distanceMeters,
    )
}
