package com.justneel.golfrangefinder.shared

import com.justneel.golfrangefinder.shared.geo.LatLng
import com.justneel.golfrangefinder.shared.model.Course
import com.justneel.golfrangefinder.shared.model.Hole
import com.justneel.golfrangefinder.shared.round.HolePhase
import com.justneel.golfrangefinder.shared.round.RoundEngine
import com.justneel.golfrangefinder.shared.round.ShotRating
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

class RoundEngineTest {
    private val tee = LatLng(37.98, -122.06)
    private fun north(p: LatLng, meters: Double) = LatLng(p.lat + meters / 111_195.0, p.lon)

    private fun hole(ref: Int, offsetEastDegrees: Double = 0.0): Hole {
        val t = tee.copy(lon = tee.lon + offsetEastDegrees)
        val green = north(t, 300.0)
        return Hole(
            ref = ref,
            line = listOf(t, green),
            green = listOf(
                green.copy(lon = green.lon - 0.0001), green.copy(lon = green.lon + 0.0001),
                north(green, 15.0).copy(lon = green.lon + 0.0001), north(green, 15.0).copy(lon = green.lon - 0.0001),
            ),
        )
    }

    private val course = Course(1, "Test", listOf(hole(1), hole(2, 0.01), hole(3, 0.02)))

    private fun start(startingHole: Int = 1) = RoundEngine.start(course, startingHole, "r1", 0L)

    private val card = com.justneel.golfrangefinder.shared.scorecard.Scorecard(
        courseId = 1,
        tees = listOf(
            com.justneel.golfrangefinder.shared.scorecard.Tee("blue", "Blue"),
            com.justneel.golfrangefinder.shared.scorecard.Tee("red", "Red", gender = "w"),
        ),
        holes = (1..3).map {
            com.justneel.golfrangefinder.shared.scorecard.HoleCard(
                it, par = 4, parByTee = if (it == 2) mapOf("red" to 3) else emptyMap(),
                yards = mapOf("blue" to 300, "red" to 250),
            )
        },
    )

    @Test
    fun aRoundFromAForwardTeeScoresAgainstThatTeesPar() {
        val withCard = course.withScorecard(card)
        var s = RoundEngine.start(withCard, 2, "r1", 0L, teeId = "red")
        assertEquals("red", s.teeId)
        assertEquals(3, s.currentHole.par)

        s = RoundEngine.finishHole(s, putts = 2)
        assertEquals(3, s.completedHoles.single().par)

        val restored = RoundEngine.restore(withCard, RoundEngine.snapshot(s))!!
        assertEquals("red", restored.teeId)
        assertEquals(listOf(3, 4, 4), restored.holes.map { it.par })
        assertEquals("red", RoundEngine.toRound(restored, null).teeId)
    }

    @Test
    fun anUnknownTeeIsIgnored() {
        val s = RoundEngine.start(course.withScorecard(card), 1, "r1", 0L, teeId = "purple")
        assertNull(s.teeId)
        assertEquals(listOf(4, 4, 4), s.holes.map { it.par })
    }

    @Test
    fun startsOnTheRequestedHoleAndWrapsAround() {
        assertEquals(listOf(2, 3, 1), start(2).holes.map { it.ref })
        assertEquals(2, start(2).currentHole.ref)
    }

    @Test
    fun unknownStartingHoleFallsBackToFirst() {
        assertEquals(1, start(99).currentHole.ref)
    }

    @Test
    fun swingBecomesPendingThenAShot() {
        var s = start()
        s = RoundEngine.onSwingDetected(s, tee, 1_000)
        assertEquals(1, s.pendingSwings.size)
        s = RoundEngine.confirmShot(s, "driver", ShotRating.Good)
        assertEquals(0, s.pendingSwings.size)
        assertEquals(1, s.shots.single().strokeNumber)
        assertEquals("driver", s.shots.single().clubId)
    }

    @Test
    fun shotDistanceIsMeasuredToTheNextShot() {
        var s = start()
        s = RoundEngine.onSwingDetected(s, tee, 1_000)
        s = RoundEngine.confirmShot(s, "driver", ShotRating.Good)
        assertNull(s.shots[0].distanceYards)
        s = RoundEngine.onSwingDetected(s, north(tee, 200.0), 60_000)
        // The distance is known as soon as the next swing is detected, before it's confirmed.
        assertEquals(219.0, s.shots[0].distanceYards!!.toDouble(), 2.0)
        s = RoundEngine.confirmShot(s, "7i", ShotRating.Bad)
        assertEquals(2, s.shots.size)
        assertEquals(219.0, s.shots[0].distanceYards!!.toDouble(), 2.0)
    }

    @Test
    fun discardingAPracticeSwingLeavesNoShot() {
        var s = RoundEngine.onSwingDetected(start(), tee, 1_000)
        s = RoundEngine.discardPending(s)
        assertTrue(s.pendingSwings.isEmpty())
        assertTrue(s.shots.isEmpty())
    }

    @Test
    fun reachingTheGreenAfterAShotMovesToOnGreenAndMeasuresTheLastShot() {
        var s = start()
        s = RoundEngine.onSwingDetected(s, tee, 1_000)
        s = RoundEngine.confirmShot(s, "driver", ShotRating.Good)
        s = RoundEngine.onPosition(s, north(tee, 150.0))
        assertEquals(HolePhase.Playing, s.phase)
        s = RoundEngine.onPosition(s, north(tee, 307.0))
        assertEquals(HolePhase.OnGreen, s.phase)
        assertEquals(336.0, s.shots.single().distanceYards!!.toDouble(), 3.0)
    }

    @Test
    fun standingOnTheGreenBeforeHittingDoesNotCompleteTheHole() {
        val s = RoundEngine.onPosition(start(), north(tee, 307.0))
        assertEquals(HolePhase.Playing, s.phase)
    }

    @Test
    fun swingsOnTheGreenAreIgnored() {
        var s = RoundEngine.markOnGreen(RoundEngine.onPosition(start(), tee))
        s = RoundEngine.onSwingDetected(s, tee, 5_000)
        assertTrue(s.pendingSwings.isEmpty())
    }

    @Test
    fun finishingAHoleScoresShotsPlusPutts() {
        var s = start()
        s = RoundEngine.onSwingDetected(s, tee, 1_000)
        s = RoundEngine.confirmShot(s, "driver", ShotRating.Good)
        s = RoundEngine.markOnGreen(s)
        s = RoundEngine.finishHole(s, putts = 2)
        assertEquals(HolePhase.HoleComplete, s.phase)
        assertEquals(3, s.completedHoles.single().strokes)
    }

    @Test
    fun advancingStartsTheNextHoleWithCleanState() {
        var s = RoundEngine.finishHole(RoundEngine.start(course, 1, "r", 0L), 2)
        s = RoundEngine.advanceToNextHole(s)
        assertEquals(2, s.currentHole.ref)
        assertEquals(HolePhase.Playing, s.phase)
        assertTrue(s.shots.isEmpty())
    }

    @Test
    fun finishingTheLastHoleCompletesTheRound() {
        var s = RoundEngine.start(course, 1, "r", 0L)
        repeat(3) {
            s = RoundEngine.finishHole(s, 2)
            if (s.phase == HolePhase.HoleComplete) s = RoundEngine.advanceToNextHole(s)
        }
        assertEquals(HolePhase.RoundComplete, s.phase)
        assertEquals(3, s.completedHoles.size)
        assertNotNull(RoundEngine.toRound(s, 10L).finishedAtMs)
    }

    @Test
    fun puttSuggestionStartsAtTwoAndFollowsTheRoundAverageCappedAtFour() {
        var s = RoundEngine.start(course, 1, "r", 0L)
        assertEquals(2, s.puttSuggestion)
        s = RoundEngine.advanceToNextHole(RoundEngine.finishHole(s, 6))
        assertEquals(4, s.puttSuggestion)
        s = RoundEngine.advanceToNextHole(RoundEngine.finishHole(s, 1))
        assertEquals(4, s.puttSuggestion) // (6 + 1) / 2 = 3.5, rounds to 4
    }
}

class RoundSnapshotTest {
    private val tee = LatLng(37.98, -122.06)
    private val hole = Hole(1, listOf(tee, LatLng(37.9827, -122.06)))
    private val course = Course(9L, "Snapshot Course", listOf(hole, hole.copy(ref = 2)))

    @Test
    fun aRoundSurvivesASaveAndRestore() {
        var s = RoundEngine.start(course, 2, "round-1", 100L)
        s = RoundEngine.onSwingDetected(s, tee, 1_000)
        s = RoundEngine.confirmShot(s, "driver", ShotRating.Good)
        s = RoundEngine.onSwingDetected(s, tee, 2_000)

        val json = com.justneel.golfrangefinder.shared.round.RoundSnapshotJson.encode(RoundEngine.snapshot(s))
        val restored = RoundEngine.restore(course, com.justneel.golfrangefinder.shared.round.RoundSnapshotJson.decode(json))

        assertNotNull(restored)
        assertEquals(s.copy(position = null), restored)
    }

    @Test
    fun aSnapshotFromAnotherCourseIsRejected() {
        val snapshot = RoundEngine.snapshot(RoundEngine.start(course, 1, "r", 0L))
        assertNull(RoundEngine.restore(course.copy(osmId = 10L), snapshot))
    }
}
