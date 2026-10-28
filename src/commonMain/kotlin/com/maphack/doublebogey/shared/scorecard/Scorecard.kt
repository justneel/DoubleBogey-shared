package com.maphack.doublebogey.shared.scorecard

import kotlinx.serialization.Serializable

/**
 * One set of tees on a course.
 *
 * @property id A short, stable key, such as "blue" or "red-w". Hole yardages refer to tees by this key.
 * @property gender "m" or "w" when the card rates the tees for one gender, otherwise null.
 * @property par The par printed for the whole course from these tees. Compare with [Scorecard.totalPar].
 */
@Serializable
data class Tee(
    val id: String,
    val name: String,
    val rating: Double? = null,
    val slope: Int? = null,
    /** The yardage printed for the whole course from these tees. */
    val totalYards: Int? = null,
    val gender: String? = null,
    val par: Int? = null,
)

/**
 * One hole on the scorecard.
 *
 * @property hole The hole number as the course prints it.
 * @property osmRef The `ref` of the matching hole in OpenStreetMap, when it differs from [hole].
 * Mappers sometimes number holes differently from the course.
 * @property par The par for most tees.
 * @property parByTee The par from tees where it differs from [par], keyed by [Tee.id]. A short hole can play
 * as a par 3 from the forward tees and a par 4 from the rest.
 * @property yards Yardage from each tee, keyed by [Tee.id].
 */
@Serializable
data class HoleCard(
    val hole: Int,
    val par: Int,
    val handicap: Int? = null,
    val osmRef: Int? = null,
    val parByTee: Map<String, Int> = emptyMap(),
    val yards: Map<String, Int> = emptyMap(),
)

/** A rating this many times the 9-hole par is for 18 holes. Ratings run within a few strokes of par, so 1.5 times it is well clear of both. */
private const val EIGHTEEN_HOLE_RATING_RATIO = 1.5

/** What the course's printed scorecard says: tees, then par and yardage for each hole. */
@Serializable
data class Scorecard(
    val courseId: Long,
    val tees: List<Tee>,
    val holes: List<HoleCard>,
) {
    val totalPar: Int get() = holes.sumOf { it.par }

    /** The par of [holeNumber] from the tee with [teeId]. */
    fun par(teeId: String, holeNumber: Int): Int? = hole(holeNumber)?.let { it.parByTee[teeId] ?: it.par }

    /** The par for the whole course from one tee, counting holes that play differently from it. */
    fun totalPar(teeId: String): Int = holes.sumOf { it.parByTee[teeId] ?: it.par }

    /**
     * The rating of the tee with [teeId] for one round over this card's holes, or null when the tee has no rating.
     * A 9-hole course's card gives either the rating for its 9 holes (a number near the par) or the rating for playing
     * it twice, as 18 holes (a number near twice the par). The second is halved, so the result is for the holes played once.
     */
    fun loopRating(teeId: String): Double? {
        val rating = tees.firstOrNull { it.id == teeId }?.rating ?: return null
        val par = totalPar(teeId)
        return if (holes.size == 9 && par > 0 && rating > par * EIGHTEEN_HOLE_RATING_RATIO) rating / 2 else rating
    }

    fun hole(number: Int): HoleCard? = holes.firstOrNull { it.hole == number }

    /** The yardage of [holeNumber] from the tee with [teeId], or null if the card doesn't list it. */
    fun yards(teeId: String, holeNumber: Int): Int? = hole(holeNumber)?.yards?.get(teeId)

    /** The yardages added up for one tee. */
    fun summedYards(teeId: String): Int = holes.sumOf { it.yards[teeId] ?: 0 }

    /**
     * Problems in the card, as messages for a person to read. An empty list means the card is consistent.
     * It checks that every hole has a sensible par from every tee, that yardages refer to real tees, and that each
     * tee's hole yardages and pars add up to its printed totals.
     */
    fun problems(): List<String> = buildList {
        val teeIds = tees.map { it.id }.toSet()
        if (holes.map { it.hole }.toSet().size != holes.size) add("Hole numbers repeat.")
        holes.forEach { hole ->
            if (hole.par !in 3..6) add("Hole ${hole.hole} has par ${hole.par}.")
            hole.parByTee.forEach { (teeId, par) ->
                if (teeId !in teeIds) add("Hole ${hole.hole} lists a par for an unknown tee: $teeId.")
                if (par !in 3..6) add("Hole ${hole.hole} has par $par from the $teeId tee.")
                if (par == hole.par) add("Hole ${hole.hole} repeats its par for the $teeId tee.")
            }
            (hole.yards.keys - teeIds).forEach { add("Hole ${hole.hole} lists yardage for an unknown tee: $it.") }
            (teeIds - hole.yards.keys).forEach { add("Hole ${hole.hole} has no yardage for the $it tee.") }
        }
        val osmRefs = holes.mapNotNull { it.osmRef }
        if (osmRefs.toSet().size != osmRefs.size) add("Two holes point at the same OSM hole.")
        tees.forEach { tee ->
            val total = tee.totalYards
            if (total != null && summedYards(tee.id) != total) {
                add("The ${tee.id} tee's holes add up to ${summedYards(tee.id)}, but its total is $total.")
            }
            val par = tee.par
            if (par != null && totalPar(tee.id) != par) {
                add("The ${tee.id} tee's holes add up to par ${totalPar(tee.id)}, but its par is $par.")
            }
        }
    }
}
