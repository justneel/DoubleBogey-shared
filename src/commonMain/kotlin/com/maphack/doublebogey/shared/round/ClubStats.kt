package com.maphack.doublebogey.shared.round

import com.maphack.doublebogey.shared.club.ClubBag
import kotlinx.serialization.Serializable
import kotlin.math.roundToInt

/**
 * Distances for one club, kept separate for good and bad hits. For a club with swings, each swing has stats of its own, and the
 * club's own are for its full swings only, so a half swing doesn't pull down what a full swing goes.
 */
@Serializable
data class ClubStats(
    val clubId: String,
    /** The swing these are for, or null for the club's full swing, which is every shot of a club with no swings. */
    val swingId: String?,
    val goodCount: Int,
    val goodAverageYards: Int?,
    val badCount: Int,
    val badAverageYards: Int?,
) {
    companion object {
        /** The key of [compute]'s map for a club's full swing ([swingId] null) or one of its swings. */
        fun key(clubId: String, swingId: String? = null): String = if (swingId == null) clubId else "$clubId:$swingId"

        /**
         * Builds stats for every club and swing that has at least one measured shot. Shots that went almost nowhere don't count.
         * With [playsLike], each distance is what the shot would have gone on the flat (see [Shot.playsLikeYards]), so a shot up a
         * hill doesn't make a club look short.
         */
        fun compute(shots: List<Shot>, playsLike: Boolean = false): Map<String, ClubStats> =
            shots.filter { it.measuredDistanceYards != null }.groupBy { key(it.clubId, it.swingId) }.mapValues { (_, clubShots) ->
                val id = clubShots.first().clubId
                fun distance(shot: Shot) = (if (playsLike) shot.playsLikeYards else shot.measuredDistanceYards)!!
                val good = clubShots.filter { it.rating == ShotRating.Good }.map(::distance)
                val bad = clubShots.filter { it.rating == ShotRating.Bad }.map(::distance)
                ClubStats(
                    clubId = id,
                    swingId = clubShots.first().swingId,
                    goodCount = good.size,
                    goodAverageYards = good.takeIf { it.isNotEmpty() }?.average()?.roundToInt(),
                    badCount = bad.size,
                    badAverageYards = bad.takeIf { it.isNotEmpty() }?.average()?.roundToInt(),
                )
            }
    }
}
