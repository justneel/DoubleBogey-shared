package com.justneel.golfrangefinder.shared.geo

import kotlin.math.roundToInt

/**
 * The unit the round screens show distances in. Distances are worked out and stored in yards, and converted only when
 * they're drawn.
 */
enum class DistanceUnit(val suffix: String, private val perYard: Double) {
    Yards("yd", 1.0),
    Meters("m", 0.9144),
    ;

    /** [yards] in this unit, rounded to a whole number. */
    fun fromYards(yards: Int): Int = if (this == Yards) yards else (yards * perYard).roundToInt()

    /** The number alone, such as "134". */
    fun number(yards: Int): String = fromYards(yards).toString()

    /** The number and the unit, such as "134 yd" or "123 m". */
    fun format(yards: Int): String = "${fromYards(yards)} $suffix"

    companion object {
        fun of(useMeters: Boolean): DistanceUnit = if (useMeters) Meters else Yards
    }
}
