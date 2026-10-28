package com.maphack.doublebogey.shared.handicap

import com.maphack.doublebogey.shared.round.HoleScore
import com.maphack.doublebogey.shared.round.Round
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

class HandicapTest {
    private fun hole(ref: Int, strokes: Int, par: Int? = 5) = HoleScore(ref, shots = emptyList(), putts = strokes, par = par)

    /** An 18-hole round of par 5s with [gross] strokes spread evenly, on a tee with slope 113, so the differential is gross minus rating. */
    private fun round(
        id: String,
        gross: Int,
        startedAtMs: Long = 0L,
        rating: Double? = 70.0,
        slope: Int? = 113,
    ) = Round(
        id, 1L, "Course", startedAtMs,
        holes = (1..18).map { hole(it, gross / 18 + if (it <= gross % 18) 1 else 0) },
        teeId = "blue", teeRating = rating, teeSlope = slope,
    )

    @Test
    fun aHoleIsCappedAtParPlusTheLimit() {
        assertEquals(6, Handicap.adjustedStrokes(hole(1, 9, par = 4), maxOverPar = 2))
        assertEquals(7, Handicap.adjustedStrokes(hole(1, 9, par = 4), maxOverPar = 3))
        assertEquals(5, Handicap.adjustedStrokes(hole(1, 5, par = 4), maxOverPar = 2))
        assertEquals(6, Handicap.adjustedStrokes(hole(1, 6, par = 4)))
    }

    @Test
    fun aHoleWithNoKnownParIsNotCapped() {
        assertEquals(12, Handicap.adjustedStrokes(hole(1, 12, par = null)))
    }

    @Test
    fun theLimitDefaultsToDoubleBogey() {
        assertEquals(2, Handicap.DEFAULT_MAX_OVER_PAR)
    }

    @Test
    fun theCapCountsPenaltyStrokesAndUntrackedShots() {
        val score = HoleScore(1, shots = emptyList(), putts = 2, par = 4, strokeAdjustment = 5, penalties = 2)
        assertEquals(9, score.strokes)
        assertEquals(6, Handicap.adjustedStrokes(score))
    }

    @Test
    fun aBlowUpHoleCostsNoMoreThanTheLimit() {
        val holes = (1..18).map { hole(it, if (it == 7) 13 else 5, par = 5) }
        val r = Round("r", 1L, "Course", 0L, holes = holes)
        assertEquals(17 * 5 + 13, r.totalStrokes)
        assertEquals(17 * 5 + 7, Handicap.adjustedGross(r))
        assertEquals(6, Handicap.strokesCapped(r))
        assertEquals(17 * 5 + 9, Handicap.adjustedGross(r, maxOverPar = 4))
        assertEquals(0, Handicap.strokesCapped(round("a", 90)))
    }

    @Test
    fun theDifferentialUsesRatingAndSlope() {
        // 5 holes of 6 and 13 of 5 make 95. (113 / 125) * (95 - 71.2) = 21.5.
        val r = Round(
            "r", 1L, "Course", 0L,
            holes = (1..18).map { hole(it, if (it <= 5) 6 else 5) },
            teeRating = 71.2, teeSlope = 125,
        )
        assertEquals(95, r.totalStrokes)
        assertEquals(21.5, Handicap.differential(r))
    }

    @Test
    fun theDifferentialUsesTheCappedScore() {
        val holes = (1..18).map { hole(it, if (it == 1) 14 else 5, par = 5) }
        val r = Round("r", 1L, "Course", 0L, holes = holes, teeRating = 70.0, teeSlope = 113)
        // 14 counts as 7, so the gross is 7 + 85 = 92.
        assertEquals(22.0, Handicap.differential(r))
        assertEquals(23.0, Handicap.differential(r, maxOverPar = 3))
    }

    @Test
    fun aRoundThatCantBeRatedHasNoDifferential() {
        assertNull(Handicap.differential(round("a", 90, rating = null)))
        assertNull(Handicap.differential(round("a", 90, slope = null)))
        assertNull(Handicap.differential(round("a", 90, slope = 0)))
        assertNull(Handicap.differential(round("a", 90).copy(holes = round("a", 90).holes.take(9))))
        assertNull(Handicap.differential(round("a", 90).copy(holes = round("a", 90).holes.let { it.dropLast(1) + it.last().copy(par = null) })))
        assertFalse(Handicap.counts(round("a", 90).copy(holes = List(18) { hole(1, 5) })))
        assertTrue(Handicap.counts(round("a", 90)))
    }

    @Test
    fun noIndexUntilThreeRoundsCount() {
        assertNull(Handicap.index(emptyList()))
        assertNull(Handicap.index(listOf(round("a", 90), round("b", 92))))
        assertNull(Handicap.index(listOf(round("a", 90), round("b", 92), round("c", 95, rating = null))))
    }

    @Test
    fun threeRoundsTakeTheBestAndSubtractTwo() {
        val index = Handicap.index(listOf(round("a", 90), round("b", 92), round("c", 100)))!!
        assertEquals(18.0, index.value) // 20 - 2
        assertEquals(1, index.roundsUsed)
        assertEquals(3, index.roundsConsidered)
        assertEquals(setOf("a"), index.usedRoundIds)
    }

    @Test
    fun fewRoundsGetTheTablesAdjustment() {
        fun valueOf(count: Int) = Handicap.index((1..count).map { round("r$it", 89 + it, startedAtMs = it.toLong()) })!!.value
        // Differentials are 20, 21, 22, and so on.
        assertEquals(19.0, valueOf(4)) // best 1 (20) - 1
        assertEquals(20.0, valueOf(5)) // best 1
        assertEquals(19.5, valueOf(6)) // best 2 (20, 21) average 20.5 - 1
        assertEquals(20.5, valueOf(7)) // best 2
        assertEquals(21.0, valueOf(9)) // best 3
    }

    @Test
    fun withManyRoundsTheBestEightOfTheLastTwentyCount() {
        // The oldest round was the best, but it's the 21st back. The rest score 96 to 100.
        val rounds = listOf(round("old", 72, startedAtMs = 0L)) + (1..20).map { round("r$it", 100 - it % 5, startedAtMs = it.toLong()) }
        val index = Handicap.index(rounds)!!
        assertEquals(20, index.roundsConsidered)
        assertEquals(8, index.roundsUsed)
        assertFalse("old" in index.usedRoundIds)
        // Four rounds of 96 and four of 97 are the best eight: differentials of 26 and 27.
        assertEquals(26.5, index.value)
    }

    @Test
    fun theLimitChangesTheIndex() {
        val rounds = listOf(
            Round("a", 1L, "C", 1L, holes = (1..18).map { hole(it, if (it == 1) 15 else 5) }, teeRating = 70.0, teeSlope = 113),
            round("b", 100, 2L), round("c", 100, 3L),
        )
        // Round a is 100 strokes. Capped at par + 2 it's 92 (differential 22), at par + 6 it's 96 (26).
        assertEquals(20.0, Handicap.index(rounds, maxOverPar = 2)!!.value)
        assertEquals(24.0, Handicap.index(rounds, maxOverPar = 6)!!.value)
    }

    @Test
    fun anIndexNeverPassesTheMaximum() {
        // Differentials of 66 would make an index of 64.
        val rounds = (1..3).map { round("r$it", 126, startedAtMs = it.toLong(), rating = 60.0) }
        assertEquals(54.0, Handicap.index(rounds)!!.value)
    }

    /** A round of every hole of a 9-hole course (par 5s), with [gross] strokes spread evenly, on a slope of 113, so the 9-hole differential is gross minus rating. */
    private fun nineHoleRound(id: String, gross: Int, startedAtMs: Long = 0L, rating: Double? = 35.0) = Round(
        id, 2L, "Short Course", startedAtMs,
        holes = (1..9).map { hole(it, gross / 9 + if (it <= gross % 9) 1 else 0) },
        teeId = "blue", teeRating = rating, teeSlope = 113, courseHoleCount = 9,
    )

    @Test
    fun aRoundOfAllTheHolesOfANineHoleCourseCounts() {
        val r = nineHoleRound("n", 45)
        assertTrue(Handicap.counts(r))
        assertTrue(Handicap.isNineHole(r))
        assertFalse(Handicap.isNineHole(round("a", 90)))
        assertEquals(10.0, Handicap.differential(r))
    }

    @Test
    fun nineHolesOnAnEighteenHoleCourseDontCount() {
        assertFalse(Handicap.counts(nineHoleRound("n", 45).copy(courseHoleCount = 18)))
        assertFalse(Handicap.counts(nineHoleRound("n", 45).copy(holes = nineHoleRound("n", 45).holes.take(8))))
        assertFalse(Handicap.counts(nineHoleRound("n", 45).copy(courseHoleCount = 27)))
    }

    @Test
    fun theCapAppliesToNineHoleRoundsToo() {
        // 9 on the first hole counts as 7 at par 5 + 2, so 7 + 8 * 5 = 47.
        val r = nineHoleRound("n", 45).copy(holes = (1..9).map { hole(it, if (it == 1) 13 else 5) })
        assertEquals(47, Handicap.adjustedGross(r))
        assertEquals(12.0, Handicap.differential(r))
    }

    @Test
    fun twoNineHoleRoundsMakeOneRoundWhileThereIsNoIndex() {
        val rounds = listOf(
            round("a", 90, 1L), round("b", 92, 2L), // 20 and 22
            nineHoleRound("n1", 45, 3L), nineHoleRound("n2", 47, 4L), // 10 + 12 = 22
        )
        val index = Handicap.index(rounds)!!
        assertEquals(3, index.roundsConsidered)
        assertEquals(18.0, index.value) // best of 20, 22, 22 is 20, less 2
        assertEquals(3, Handicap.differentialCount(rounds))
        assertNull(Handicap.index(rounds.take(3)))
        assertEquals(2, Handicap.differentialCount(rounds.take(3)))
    }

    @Test
    fun aNineHoleRoundAddsTheExpectedDifferentialOnceThereIsAnIndex() {
        val rounds = listOf(round("a", 90, 1L), round("b", 92, 2L), round("c", 100, 3L), nineHoleRound("n", 43, 4L))
        // The index before the 9-hole round is 18.0 (best 20, less 2). The nine's differential is 8.0, and
        // 8.0 + (0.52 * 18.0 + 1.2) = 18.56, or 18.6. Four rounds: the best is 18.6, less 1.0.
        assertEquals(10.56, Handicap.expectedNineHoleDifferential(18.0) - 0.0, 0.001)
        val index = Handicap.index(rounds)!!
        assertEquals(4, index.roundsConsidered)
        assertEquals(17.6, index.value)
        assertEquals(setOf("n"), index.usedRoundIds)
    }

    @Test
    fun aLoneNineHoleRoundWaitsForAnIndexOrAPartner() {
        assertNull(Handicap.index(listOf(nineHoleRound("n", 45))))
        assertEquals(0, Handicap.differentialCount(listOf(nineHoleRound("n", 45))))
        // Rounds that come later make an index, and the waiting round then counts with it.
        val rounds = listOf(nineHoleRound("n", 43, 1L), round("a", 90, 2L), round("b", 92, 3L), round("c", 100, 4L))
        val index = Handicap.index(rounds)!!
        assertEquals(4, index.roundsConsidered)
    }

    @Test
    fun nineHolePairsAreUsedTogether() {
        val rounds = (1..3).map { round("r$it", 100, it.toLong()) } + listOf(nineHoleRound("n1", 40, 4L), nineHoleRound("n2", 40, 5L))
        // The first nine is made into 18 holes with the index 28.0 (30 less 2): 5.0 + 15.76 = 20.76, or 20.8.
        // The second uses the index of four rounds (best 20.8 less 1.0 = 19.8): 5.0 + 11.496 = 16.496, or 16.5.
        val index = Handicap.index(rounds)!!
        assertEquals(5, index.roundsConsidered)
        assertEquals(16.5, index.value) // best 1 of 5, no adjustment
        assertEquals(setOf("n2"), index.usedRoundIds)
    }
}
