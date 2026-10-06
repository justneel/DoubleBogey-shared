package com.justneel.golfrangefinder.shared.round

import kotlin.math.roundToInt
import kotlin.math.sqrt

/** What the saved rounds say about one club. */
data class ClubReport(
    val clubId: String,
    /** Every shot hit with the club, including ones with no distance worth reporting. */
    val shotCount: Int,
    /** How many rounds had at least one shot with the club. */
    val roundCount: Int,
    /** Shots with a real distance. The averages below use these. */
    val measuredCount: Int,
    val averageYards: Int?,
    val longestYards: Int?,
    val shortestYards: Int?,
    /** How far shots typically miss the average, either way (the standard deviation). Needs three measured shots. */
    val spreadYards: Int?,
    val goodCount: Int,
    val badCount: Int,
    val goodAverageYards: Int?,
    val badAverageYards: Int?,
) {
    /** The share of shots rated good, 0 to 100. Null until the club has a shot. */
    val goodPercent: Int? get() = if (shotCount == 0) null else (goodCount * 100.0 / shotCount).roundToInt()

    companion object {
        const val MIN_SHOTS_FOR_SPREAD = 3

        fun of(clubId: String, rounds: List<Round>): ClubReport {
            val shots = rounds.flatMap { it.allShots }.filter { it.clubId == clubId }
            val distances = shots.mapNotNull { it.measuredDistanceYards }
            val good = shots.filter { it.rating == ShotRating.Good }.mapNotNull { it.measuredDistanceYards }
            val bad = shots.filter { it.rating == ShotRating.Bad }.mapNotNull { it.measuredDistanceYards }
            val mean = distances.takeIf { it.isNotEmpty() }?.average()
            return ClubReport(
                clubId = clubId,
                shotCount = shots.size,
                roundCount = rounds.count { round -> round.allShots.any { it.clubId == clubId } },
                measuredCount = distances.size,
                averageYards = mean?.roundToInt(),
                longestYards = distances.maxOrNull(),
                shortestYards = distances.minOrNull(),
                spreadYards = if (mean != null && distances.size >= MIN_SHOTS_FOR_SPREAD) {
                    sqrt(distances.sumOf { (it - mean) * (it - mean) } / distances.size).roundToInt()
                } else {
                    null
                },
                goodCount = shots.count { it.rating == ShotRating.Good },
                badCount = shots.count { it.rating == ShotRating.Bad },
                goodAverageYards = good.takeIf { it.isNotEmpty() }?.average()?.roundToInt(),
                badAverageYards = bad.takeIf { it.isNotEmpty() }?.average()?.roundToInt(),
            )
        }
    }
}
