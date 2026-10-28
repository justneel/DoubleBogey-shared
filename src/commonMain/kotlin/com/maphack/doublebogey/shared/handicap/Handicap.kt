package com.maphack.doublebogey.shared.handicap

import com.maphack.doublebogey.shared.round.HoleScore
import com.maphack.doublebogey.shared.round.Round
import kotlin.math.floor

/**
 * A handicap index worked out from saved rounds, after the World Handicap System: the average of the best differentials
 * among the last 20 rounds. It's an estimate for the player's own use, not an official index.
 *
 * Players may enter any score on a hole. When the score is used here it's capped at par plus [maxOverPar] strokes.
 * That cap is a plain number of strokes over par, so it needs no handicap to apply (the WHS caps at net double bogey).
 *
 * A round of every hole of a 9-hole course counts too, with the tee's 9-hole rating. Its 9-hole differential is made
 * into an 18-hole one the way the WHS does: while there's an index, the expected differential for the other nine
 * holes is added ([expectedNineHoleDifferential]); before that, two 9-hole rounds in a row are added together.
 *
 * Left out: the playing conditions adjustment, the soft and hard caps on a rising index, and 9 holes played on an
 * 18-hole course (its 9-hole rating isn't on the scorecard).
 */
object Handicap {
    /** The default cap: double bogey. */
    const val DEFAULT_MAX_OVER_PAR = 2
    const val MIN_MAX_OVER_PAR = 1
    const val MAX_MAX_OVER_PAR = 6

    /** Rounds needed before there's an index. */
    const val MIN_ROUNDS = 3

    /** The most recent rounds that count. */
    const val ROUNDS_CONSIDERED = 20
    const val MAX_INDEX = 54.0
    const val HOLES_PER_ROUND = 18
    const val NINE_HOLES = 9
    private const val NEUTRAL_SLOPE = 113.0

    /** The strokes that count on [hole]: its score, but no more than par plus [maxOverPar]. A hole with no known par isn't capped. */
    fun adjustedStrokes(hole: HoleScore, maxOverPar: Int = DEFAULT_MAX_OVER_PAR): Int {
        val par = hole.par ?: return hole.strokes
        return minOf(hole.strokes, par + maxOverPar)
    }

    /** The round's score with every hole capped. This is the number a handicap uses. */
    fun adjustedGross(round: Round, maxOverPar: Int = DEFAULT_MAX_OVER_PAR): Int =
        round.holes.sumOf { adjustedStrokes(it, maxOverPar) }

    /** How many strokes the cap took off the round. */
    fun strokesCapped(round: Round, maxOverPar: Int = DEFAULT_MAX_OVER_PAR): Int = round.totalStrokes - adjustedGross(round, maxOverPar)

    /**
     * Whether the round can count: it covers every hole of an 18-hole or a 9-hole course, each hole is scored with a
     * par, and the tee's rating and slope were known. Without every par the cap can't be applied honestly.
     */
    fun counts(round: Round): Boolean =
        round.courseHoleCount.let { it == HOLES_PER_ROUND || it == NINE_HOLES } &&
            round.holes.size == round.courseHoleCount &&
            round.holes.map { it.holeRef }.toSet().size == round.courseHoleCount &&
            round.holes.all { it.par != null } &&
            round.teeRating != null && (round.teeSlope ?: 0) > 0

    /** Whether the round is a 9-hole round that [counts], so its differential covers nine holes. */
    fun isNineHole(round: Round): Boolean = counts(round) && round.courseHoleCount == NINE_HOLES

    /** The round's score differential, to a tenth, or null when the round doesn't [counts]. For a 9-hole round it's the 9-hole differential. */
    fun differential(round: Round, maxOverPar: Int = DEFAULT_MAX_OVER_PAR): Double? {
        if (!counts(round)) return null
        val rating = round.teeRating ?: return null
        val slope = round.teeSlope ?: return null
        return roundToTenth(NEUTRAL_SLOPE / slope * (adjustedGross(round, maxOverPar) - rating))
    }

    /** What the WHS expects for the 9 holes not played: 0.52 of the index plus 1.2. */
    fun expectedNineHoleDifferential(index: Double): Double = 0.52 * index + 1.2

    /**
     * The index from [rounds], or null with fewer than [MIN_ROUNDS] differentials. It takes the most recent
     * [ROUNDS_CONSIDERED], averages the best few (see [DifferentialRule]), and adds the rule's adjustment while there
     * are few rounds. Rounds are taken oldest first, so a 9-hole round is made into an 18-hole differential with the
     * index the player had before it.
     */
    fun index(rounds: List<Round>, maxOverPar: Int = DEFAULT_MAX_OVER_PAR): HandicapIndex? =
        indexOf(differentials(rounds, maxOverPar))

    /** How many differentials the rounds make. A 9-hole round waiting for a partner and an index makes none yet. */
    fun differentialCount(rounds: List<Round>, maxOverPar: Int = DEFAULT_MAX_OVER_PAR): Int = differentials(rounds, maxOverPar).size

    /** One 18-hole differential, from one round, or from two 9-hole rounds added together. */
    private class Entry(val roundIds: List<String>, val startedAtMs: Long, val differential: Double)

    private fun differentials(rounds: List<Round>, maxOverPar: Int): List<Entry> {
        val entries = mutableListOf<Entry>()
        var waiting: Pair<Round, Double>? = null

        fun useWaiting(index: HandicapIndex) {
            val (round, nine) = waiting ?: return
            entries += Entry(listOf(round.id), round.startedAtMs, roundToTenth(nine + expectedNineHoleDifferential(index.value)))
            waiting = null
        }

        rounds.filter(::counts).sortedBy { it.startedAtMs }.forEach { round ->
            val differential = differential(round, maxOverPar) ?: return@forEach
            if (!isNineHole(round)) {
                entries += Entry(listOf(round.id), round.startedAtMs, differential)
            } else {
                val index = indexOf(entries)
                val partner = waiting
                when {
                    index != null -> entries += Entry(listOf(round.id), round.startedAtMs, roundToTenth(differential + expectedNineHoleDifferential(index.value)))
                    partner != null -> {
                        entries += Entry(listOf(partner.first.id, round.id), round.startedAtMs, roundToTenth(partner.second + differential))
                        waiting = null
                    }
                    else -> waiting = round to differential
                }
            }
            // A 9-hole round that waited can use the index once later rounds have made one.
            indexOf(entries)?.let(::useWaiting)
        }
        return entries
    }

    private fun indexOf(entries: List<Entry>): HandicapIndex? {
        val recent = entries.sortedByDescending { it.startedAtMs }.take(ROUNDS_CONSIDERED)
        val rule = DifferentialRule.forRounds(recent.size) ?: return null
        val best = recent.sortedBy { it.differential }.take(rule.used)
        val value = roundToTenth(best.map { it.differential }.average() + rule.adjustment).coerceAtMost(MAX_INDEX)
        return HandicapIndex(
            value = value,
            roundsConsidered = recent.size,
            roundsUsed = rule.used,
            usedRoundIds = best.flatMap { it.roundIds }.toSet(),
        )
    }

    private fun roundToTenth(value: Double): Double = floor(value * 10 + 0.5) / 10
}

/**
 * @property value The index, to a tenth. Negative for a player better than scratch (shown "+2.1").
 * @property roundsConsidered How many recent rounds were looked at.
 * @property roundsUsed How many of the best differentials were averaged.
 * @property usedRoundIds The rounds whose differentials were averaged.
 */
data class HandicapIndex(
    val value: Double,
    val roundsConsidered: Int,
    val roundsUsed: Int,
    val usedRoundIds: Set<String>,
)

/** How many of the best differentials count for a number of rounds, and the adjustment for having few. From the WHS table. */
data class DifferentialRule(val used: Int, val adjustment: Double) {
    companion object {
        fun forRounds(count: Int): DifferentialRule? = when {
            count < Handicap.MIN_ROUNDS -> null
            count == 3 -> DifferentialRule(1, -2.0)
            count == 4 -> DifferentialRule(1, -1.0)
            count == 5 -> DifferentialRule(1, 0.0)
            count == 6 -> DifferentialRule(2, -1.0)
            count <= 8 -> DifferentialRule(2, 0.0)
            count <= 11 -> DifferentialRule(3, 0.0)
            count <= 14 -> DifferentialRule(4, 0.0)
            count <= 16 -> DifferentialRule(5, 0.0)
            count <= 18 -> DifferentialRule(6, 0.0)
            count == 19 -> DifferentialRule(7, 0.0)
            else -> DifferentialRule(8, 0.0)
        }
    }
}
