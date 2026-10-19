package com.maphack.doublebogey.shared.settings

import kotlinx.serialization.Serializable

/**
 * The limits that decide when a detected swing counts, waits, or is dropped. The defaults are the values the apps shipped with.
 * Debug builds can change them from the phone's Settings while a round runs, to find the right values for everyone.
 * Release builds always use the defaults.
 */
@Serializable
data class TrackingTuning(
    /** A swing waiting for a club is dropped as not a shot after this many seconds. */
    val confirmSeconds: Double = 30.0,
    /** How close to a tee, in meters, counts as being at it: the walk to the tee ends, and swings count for that hole. */
    val arriveAtTeeMeters: Double = 20.0,
    /** A swing waiting for a club is dropped as not a shot when the player moves this far, in meters, from where it was detected. */
    val abandonMoveMeters: Double = 10.0,
    /** After the player turns down a swing, they have to move this far, in meters, before another swing is suggested. */
    val rejectMoveMeters: Double = 6.0,
    /** A swing within [settleMeters] of the last shot, up to this many seconds after it, is that shot's follow-through. */
    val settleSeconds: Double = 30.0,
    val settleMeters: Double = 3.0,
    /** A player this close to the green, in meters, has reached it. GPS is often off by several meters. */
    val greenReachMeters: Double = 9.144,
    /** After a swing, the watch ignores motion for this many seconds, so one swing isn't reported twice or followed by a practice swing. */
    val swingCooldownSeconds: Double = 2.5,
    /** A motion shorter than this, in milliseconds, is a tap or a knock, not a swing. */
    val swingMinMs: Double = 100.0,
    /** A motion longer than this, in milliseconds, is a gesture or a walk, not a swing. */
    val swingMaxMs: Double = 1500.0,
    /** The wrist has to be this still, in milliseconds, for a motion to count as over. */
    val swingEndQuietMs: Double = 150.0,
    /** Save the hole in play and move on when the player, having reached the green or finished tracking, walks up to the next tee. */
    val saveAtNextTee: Boolean = true,
    /** Treat a GPS fix near the green as reaching it. When off, the player says so with Finish tracking or Save score. */
    val greenFromGps: Boolean = true,
    /** The watch buzzes once when something is saved (the end of a shot marked with Finish tracking, a hole saved). */
    val buzzWhenSaved: Boolean = true,
    /** Debug builds buzz for every swing the sensor detects, even ones the round then ignores. When off, they buzz only for a swing waiting for a club. */
    val buzzOnEveryDetection: Boolean = true,
) {
    val confirmTimeoutMs: Long get() = (confirmSeconds * 1000).toLong()
    val settleMs: Long get() = (settleSeconds * 1000).toLong()
    val swingCooldownMs: Long get() = (swingCooldownSeconds * 1000).toLong()

    fun value(knob: Knob): Double = when (knob) {
        Knob.ConfirmSeconds -> confirmSeconds
        Knob.ArriveAtTee -> arriveAtTeeMeters
        Knob.AbandonMove -> abandonMoveMeters
        Knob.RejectMove -> rejectMoveMeters
        Knob.SettleSeconds -> settleSeconds
        Knob.SettleMeters -> settleMeters
        Knob.GreenReach -> greenReachMeters
        Knob.SwingCooldown -> swingCooldownSeconds
        Knob.SwingMin -> swingMinMs
        Knob.SwingMax -> swingMaxMs
        Knob.SwingEndQuiet -> swingEndQuietMs
    }

    /** This tuning with [knob] moved [steps] steps (negative moves it down), kept within its range. */
    fun stepped(knob: Knob, steps: Int): TrackingTuning {
        val v = (value(knob) + steps * knob.step).coerceIn(knob.min, knob.max)
        return when (knob) {
            Knob.ConfirmSeconds -> copy(confirmSeconds = v)
            Knob.ArriveAtTee -> copy(arriveAtTeeMeters = v)
            Knob.AbandonMove -> copy(abandonMoveMeters = v)
            Knob.RejectMove -> copy(rejectMoveMeters = v)
            Knob.SettleSeconds -> copy(settleSeconds = v)
            Knob.SettleMeters -> copy(settleMeters = v)
            Knob.GreenReach -> copy(greenReachMeters = v)
            Knob.SwingCooldown -> copy(swingCooldownSeconds = v)
            Knob.SwingMin -> copy(swingMinMs = v)
            Knob.SwingMax -> copy(swingMaxMs = v)
            Knob.SwingEndQuiet -> copy(swingEndQuietMs = v)
        }
    }

    /** One adjustable limit, with the range and step the Settings buttons use. */
    enum class Knob(val min: Double, val max: Double, val step: Double, val unit: String) {
        ConfirmSeconds(5.0, 300.0, 5.0, "s"),
        ArriveAtTee(5.0, 100.0, 5.0, "m"),
        AbandonMove(3.0, 60.0, 1.0, "m"),
        RejectMove(1.0, 30.0, 1.0, "m"),
        SettleSeconds(5.0, 120.0, 5.0, "s"),
        SettleMeters(1.0, 15.0, 1.0, "m"),
        GreenReach(3.0, 30.0, 1.0, "m"),
        SwingCooldown(0.5, 10.0, 0.5, "s"),
        SwingMin(25.0, 1000.0, 25.0, "ms"),
        SwingMax(500.0, 5000.0, 100.0, "ms"),
        SwingEndQuiet(50.0, 1000.0, 25.0, "ms"),
    }
}
