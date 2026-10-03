package com.justneel.golfrangefinder.shared.round

import com.justneel.golfrangefinder.shared.club.ClubBag
import kotlin.math.roundToInt

/** Distances for one club, kept separate for good and bad hits. */
data class ClubStats(
    val clubId: String,
    val goodCount: Int,
    val goodAverageYards: Int?,
    val badCount: Int,
    val badAverageYards: Int?,
) {
    companion object {
        /** Builds stats for every club that has at least one measured shot. */
        fun compute(shots: List<Shot>): Map<String, ClubStats> =
            shots.filter { it.distanceYards != null }.groupBy { it.clubId }.mapValues { (id, clubShots) ->
                val good = clubShots.filter { it.rating == ShotRating.Good }.map { it.distanceYards!! }
                val bad = clubShots.filter { it.rating == ShotRating.Bad }.map { it.distanceYards!! }
                ClubStats(
                    clubId = id,
                    goodCount = good.size,
                    goodAverageYards = good.takeIf { it.isNotEmpty() }?.average()?.roundToInt(),
                    badCount = bad.size,
                    badAverageYards = bad.takeIf { it.isNotEmpty() }?.average()?.roundToInt(),
                )
            }
    }
}
