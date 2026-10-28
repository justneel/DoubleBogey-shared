package com.maphack.doublebogey.shared.weather

import com.maphack.doublebogey.shared.geo.DistanceUnit
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.roundToInt
import kotlin.math.sin

/**
 * The wind over a course, as a weather model reports it for the area (10 m above the ground, a grid cell several km wide). It's a hint
 * at which way and how hard the wind blows, not a reading at the hole, so nothing adjusts a distance by it.
 *
 * @property fromDegrees Where the wind blows from, in degrees clockwise from true north.
 */
@Serializable
data class Wind(
    val speedMetersPerSecond: Double,
    val fromDegrees: Double,
    val gustMetersPerSecond: Double? = null,
    /** When the model says the wind was this, in milliseconds since 1970. */
    val observedAtMillis: Long = 0,
) {
    val isCalm: Boolean get() = speedMetersPerSecond < CALM_BELOW_METERS_PER_SECOND

    /** The speed in whole miles per hour. */
    val mph: Int get() = (speedMetersPerSecond * MPH_PER_METER_PER_SECOND).roundToInt()

    /** The speed in whole kilometers per hour. */
    val kmh: Int get() = (speedMetersPerSecond * 3.6).roundToInt()

    /** The speed with its unit, in miles per hour for yards and kilometers per hour for meters: "9 mph" or "14 km/h". */
    fun speedText(unit: DistanceUnit): String = if (unit == DistanceUnit.Yards) "$mph mph" else "$kmh km/h"

    /** How the wind meets a player who is looking along [bearingDegrees]. */
    fun relativeTo(bearingDegrees: Double): WindOnLine {
        val angle = Math.toRadians(fromDegrees - bearingDegrees)
        val head = speedMetersPerSecond * cos(angle)
        val cross = speedMetersPerSecond * sin(angle)
        return WindOnLine(head, cross, speedMetersPerSecond, isCalm, towardDegrees = (fromDegrees - bearingDegrees + 180.0 + 720.0) % 360.0)
    }

    fun toJson(): String = json.encodeToString(serializer(), this)

    companion object {
        /** Under 1 m/s (2 mph) the model's direction is little better than a guess, and nobody feels it. */
        const val CALM_BELOW_METERS_PER_SECOND = 1.0
        private const val MPH_PER_METER_PER_SECOND = 2.2369362920544
        private val json = Json { ignoreUnknownKeys = true; encodeDefaults = true }

        fun fromJson(text: String): Wind? = runCatching { json.decodeFromString(serializer(), text) }.getOrNull()
    }
}

/** Which way the wind blows across a line of play, as the player sees it. */
enum class WindKind { Calm, Headwind, Tailwind, FromLeft, FromRight }

/**
 * The wind along and across a line of play. [headMetersPerSecond] is positive for a headwind and negative for a tailwind;
 * [crossMetersPerSecond] is positive when the wind comes from the player's right.
 */
data class WindOnLine(
    val headMetersPerSecond: Double,
    val crossMetersPerSecond: Double,
    val speedMetersPerSecond: Double,
    val calm: Boolean,
    /** Which way the wind blows, in degrees clockwise from straight ahead: 0 pushes the ball toward the pin (a tailwind), 180 against it. */
    val towardDegrees: Double = 0.0,
) {
    /** The part of the wind that matters most for the shot: along the line, or across it when that part is bigger. */
    val kind: WindKind
        get() = when {
            calm -> WindKind.Calm
            abs(headMetersPerSecond) >= abs(crossMetersPerSecond) -> if (headMetersPerSecond > 0) WindKind.Headwind else WindKind.Tailwind
            crossMetersPerSecond > 0 -> WindKind.FromRight
            else -> WindKind.FromLeft
        }
}
