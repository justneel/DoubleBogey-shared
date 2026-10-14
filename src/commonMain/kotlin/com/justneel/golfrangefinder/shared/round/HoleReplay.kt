package com.justneel.golfrangefinder.shared.round

import com.justneel.golfrangefinder.shared.geo.Geo
import com.justneel.golfrangefinder.shared.geo.LatLng
import com.justneel.golfrangefinder.shared.model.Hole

/** One shot of a replay: the ball goes from [from] to [to]. */
data class ReplayLeg(val shot: Shot, val from: LatLng, val to: LatLng)

/**
 * A saved hole, played back. Progress runs from 0 to [length], one unit for each shot: the ball flies in the first
 * part of a unit and rests where it landed for the rest, so each shot can be read before the next one starts.
 */
class HoleReplay(val legs: List<ReplayLeg>) {
    /** The progress at the end of the hole. */
    val length: Double get() = legs.size.toDouble()

    /** The shot under way at [progress], or the last one once the hole is over. Null for a hole with no shots. */
    fun legIndexAt(progress: Double): Int? =
        if (legs.isEmpty()) null else progress.coerceIn(0.0, length).toInt().coerceAtMost(legs.lastIndex)

    /** How many shots have been hit by [progress]: the one under way counts. */
    fun shotsHitAt(progress: Double): Int = legIndexAt(progress)?.plus(1) ?: 0

    /** Where the ball is at [progress]. Null for a hole with no shots. */
    fun ballAt(progress: Double): LatLng? {
        val index = legIndexAt(progress) ?: return null
        val leg = legs[index]
        val t = (progress.coerceIn(0.0, length) - index).coerceIn(0.0, 1.0)
        val flown = smooth((t / FLIGHT_FRACTION).coerceAtMost(1.0))
        return LatLng(leg.from.lat + (leg.to.lat - leg.from.lat) * flown, leg.from.lon + (leg.to.lon - leg.from.lon) * flown)
    }

    companion object {
        /** The part of each shot's time the ball is in the air. */
        const val FLIGHT_FRACTION = 0.7

        private fun smooth(t: Double) = t * t * (3 - 2 * t)

        /**
         * The shots of [score] as legs. A shot ends where the player hit the next one. The last one ends where the player
         * said it ended, or at the pin or the middle of the green when a round saved before that was recorded.
         */
        fun of(hole: Hole, score: HoleScore): HoleReplay {
            val finish = hole.pin ?: hole.green?.let(Geo::centroid) ?: hole.line.last()
            val shots = score.shots.sortedBy { it.strokeNumber }
            return HoleReplay(
                shots.mapIndexed { i, shot -> ReplayLeg(shot, shot.from, shot.to ?: shots.getOrNull(i + 1)?.from ?: finish) },
            )
        }
    }
}
