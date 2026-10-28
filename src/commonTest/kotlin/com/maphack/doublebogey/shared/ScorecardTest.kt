package com.maphack.doublebogey.shared

import com.maphack.doublebogey.shared.geo.LatLng
import com.maphack.doublebogey.shared.model.Course
import com.maphack.doublebogey.shared.model.Hole
import com.maphack.doublebogey.shared.scorecard.HoleCard
import com.maphack.doublebogey.shared.scorecard.Scorecard
import com.maphack.doublebogey.shared.scorecard.Tee
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class ScorecardTest {
    private val tees = listOf(Tee("blue", "Blue", 29.6, 83, 450), Tee("red", "Red", 28.0, 83, 300))
    private val card = Scorecard(
        courseId = 1L,
        tees = tees,
        holes = listOf(
            HoleCard(1, par = 4, yards = mapOf("blue" to 290, "red" to 200)),
            HoleCard(2, par = 3, yards = mapOf("blue" to 160, "red" to 100)),
        ),
    )

    @Test
    fun aNineHoleCourseRatingForEighteenHolesIsHalved() {
        fun nine(rating: Double?) = Scorecard(
            1L, listOf(Tee("blue", "Blue", rating, 111)),
            (1..9).map { HoleCard(it, par = if (it == 1) 5 else 4, yards = mapOf("blue" to 300)) },
        ) // par 37
        assertEquals(35.6, nine(35.6).loopRating("blue")) // already for 9 holes
        assertEquals(34.0, nine(68.0).loopRating("blue")) // for 18 holes
        assertEquals(null, nine(null).loopRating("blue"))
        assertEquals(null, nine(35.6).loopRating("red"))
        // An 18-hole card's rating is never halved.
        val eighteen = Scorecard(1L, listOf(Tee("blue", "Blue", 71.2, 125)), (1..18).map { HoleCard(it, par = 4, yards = mapOf("blue" to 300)) })
        assertEquals(71.2, eighteen.loopRating("blue"))
    }

    @Test
    fun aConsistentCardHasNoProblems() {
        assertEquals(emptyList(), card.problems())
        assertEquals(7, card.totalPar)
        assertEquals(290, card.yards("blue", 1))
    }

    @Test
    fun problemsAreReportedInPlainWords() {
        val broken = card.copy(
            tees = tees.map { if (it.id == "blue") it.copy(totalYards = 999) else it },
            holes = card.holes + HoleCard(3, par = 9, yards = mapOf("green" to 100)),
        )
        val problems = broken.problems()
        assertTrue(problems.any { "par 9" in it })
        assertTrue(problems.any { "unknown tee: green" in it })
        assertTrue(problems.any { "add up to 450, but its total is 999" in it })
    }

    @Test
    fun aCourseGivesTheCardYardageFromTheChosenTee() {
        val course = Course(1L, "Test", listOf(Hole(1, listOf(LatLng(0.0, 0.0), LatLng(0.001, 0.0))))).withScorecard(card)

        assertEquals(290, course.cardYards("blue", 1))
        assertEquals(200, course.cardYards("red", 1))
        assertEquals(null, course.cardYards("green", 1))
        assertEquals(null, course.cardYards("blue", 9))
        // With two tees and none chosen there's no telling which yardage is meant.
        assertEquals(null, course.cardYards(null, 1))
        // With one tee, that's the one.
        val oneTee = course.copy(scorecard = card.copy(tees = tees.take(1)))
        assertEquals(290, oneTee.cardYards(null, 1))
        assertEquals(null, Course(1L, "No card", course.holes).cardYards("blue", 1))
    }

    @Test
    fun parCanDifferByTee() {
        val withShortcut = card.copy(
            tees = tees.map { if (it.id == "red") it.copy(gender = "w", par = 6) else it.copy(par = 7) },
            holes = card.holes.map { if (it.hole == 1) it.copy(parByTee = mapOf("red" to 3)) else it },
        )

        assertEquals(emptyList(), withShortcut.problems())
        assertEquals(4, withShortcut.par("blue", 1))
        assertEquals(3, withShortcut.par("red", 1))
        assertEquals(7, withShortcut.totalPar("blue"))
        assertEquals(6, withShortcut.totalPar("red"))
    }

    @Test
    fun badParByTeeIsReported() {
        val broken = card.copy(
            tees = tees.map { if (it.id == "blue") it.copy(par = 9) else it },
            holes = card.holes.map { it.copy(parByTee = mapOf("green" to 3, "red" to it.par)) },
        )
        val problems = broken.problems()

        assertTrue(problems.any { "unknown tee: green" in it })
        assertTrue(problems.any { "repeats its par for the red tee" in it })
        assertTrue(problems.any { "add up to par 7, but its par is 9" in it })
    }

    @Test
    fun aCourseTakesItsParsFromTheChosenTee() {
        val line = listOf(LatLng(37.0, -122.0), LatLng(37.001, -122.0))
        val course = Course(1L, "Test", listOf(Hole(1, line), Hole(2, line), Hole(5, line)))
        val card = card.copy(holes = card.holes.map { if (it.hole == 1) it.copy(parByTee = mapOf("red" to 3)) else it })
        val withCard = course.withScorecard(card)

        assertEquals(listOf(4, 3, null), withCard.holes.map { it.par })
        assertEquals(listOf(3, 3, null), withCard.withTee("red").holes.map { it.par })
        assertEquals(listOf(4, 3, null), withCard.withTee("blue").holes.map { it.par })
        assertEquals(withCard, withCard.withTee(null))
        assertEquals(withCard, withCard.withTee("purple"))
    }

    @Test
    fun applyingACardNumbersHolesTheWayTheCourseDoes() {
        // OSM calls the second hole "7" and the first hole "4".
        val line = listOf(LatLng(37.0, -122.0), LatLng(37.001, -122.0))
        val course = Course(1L, "Test", listOf(Hole(4, line), Hole(7, line), Hole(9, line)))
        val mapped = card.copy(
            holes = listOf(
                card.holes[0].copy(osmRef = 4),
                card.holes[1].copy(osmRef = 7),
            ),
        )

        val merged = course.withScorecard(mapped)

        assertEquals(listOf(1, 2, 9), merged.holes.map { it.ref })
        assertEquals(listOf(4, 3, null), merged.holes.map { it.par })
        assertEquals(mapped, merged.scorecard)
    }
}
