package com.justneel.golfrangefinder.shared

import com.justneel.golfrangefinder.shared.geo.LatLng
import com.justneel.golfrangefinder.shared.model.Course
import com.justneel.golfrangefinder.shared.model.Hole
import com.justneel.golfrangefinder.shared.round.RoundEngine
import com.justneel.golfrangefinder.shared.round.ShotRating
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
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
    fun discardingEndsTheRoundAndMarksItDiscarded() {
        val discarded = RoundEngine.discardRound(start())

        assertTrue(discarded.complete)
        assertTrue(discarded.discarded)
        assertTrue(RoundEngine.snapshot(discarded).discarded)
        assertTrue(RoundEngine.restore(course, RoundEngine.snapshot(discarded))!!.discarded)
    }

    @Test
    fun endingNormallyDoesNotMarkTheRoundDiscarded() {
        assertEquals(false, RoundEngine.endRound(start()).discarded)
    }

    @Test
    fun aRoundThatIsAlreadyOverCantBeDiscarded() {
        val ended = RoundEngine.endRound(start())
        assertEquals(ended, RoundEngine.discardRound(ended))
    }

    @Test
    fun strokesAddedToTheCountOfShotsAreScored() {
        val onGreen = RoundEngine.markOnGreen(RoundEngine.onPosition(start(), tee))

        val finished = RoundEngine.finishHole(onGreen, putts = 2, strokeAdjustment = 3)

        val score = finished.completedHoles.single()
        assertEquals(3, score.strokeAdjustment)
        assertEquals(0, score.shots.size)
        assertEquals(5, score.strokes)
    }

    @Test
    fun strokesCantTakeTheShotsBelowZero() {
        val onGreen = RoundEngine.markOnGreen(RoundEngine.onPosition(start(), tee))

        val score = RoundEngine.finishHole(onGreen, putts = 2, strokeAdjustment = -4).completedHoles.single()

        assertEquals(0, score.strokeAdjustment)
        assertEquals(2, score.strokes)
    }

    private fun atTheGreen() = RoundEngine.markOnGreen(RoundEngine.onPosition(start(), tee))

    @Test
    fun savingAHoleStartsTheNextHoleAtOnce() {
        val saved = RoundEngine.finishHole(atTheGreen(), putts = 2)

        assertFalse(saved.onGreen)
        assertEquals(2, saved.currentHole.ref)
        assertEquals(1, saved.completedHoles.size)
        assertTrue(saved.shots.isEmpty())
        assertTrue(saved.pendingSwings.isEmpty())
        assertNull(saved.greenEntry)
    }

    @Test
    fun theNextHoleKeepsThePlayersPosition() {
        val here = north(tee, 280.0)
        val saved = RoundEngine.finishHole(RoundEngine.markOnGreen(RoundEngine.onPosition(start(), here)), putts = 2)

        assertEquals(here, saved.position)
    }

    @Test
    fun aPlayerFarFromTheTeeOfAHoleThatHasntStartedIsWalkingToIt() {
        val farAway = north(course.holes[1].tee, 150.0)
        val saved = RoundEngine.finishHole(RoundEngine.markOnGreen(RoundEngine.onPosition(start(), farAway)), putts = 2)

        assertTrue(RoundEngine.isWalkingToTee(saved))
    }

    @Test
    fun aPlayerAtTheTeeIsNotWalkingToIt() {
        val saved = RoundEngine.finishHole(atTheGreen(), putts = 2)
        val atNextTee = RoundEngine.onPosition(saved, course.holes[1].tee)

        assertEquals(false, RoundEngine.isWalkingToTee(atNextTee))
        assertEquals(false, RoundEngine.isWalkingToTee(RoundEngine.onPosition(saved, north(course.holes[1].tee, 15.0))))
        assertTrue(RoundEngine.isWalkingToTee(RoundEngine.onPosition(saved, north(course.holes[1].tee, 30.0))))
    }

    @Test
    fun aPlayerWhoHasHitAShotIsNotWalkingToTheTee() {
        val far = north(tee, 150.0)
        var s = RoundEngine.onPosition(start(), far)
        assertTrue(RoundEngine.isWalkingToTee(s))

        s = RoundEngine.onSwingDetected(s, far, 1_000L)
        assertEquals(false, RoundEngine.isWalkingToTee(s))

        s = RoundEngine.confirmShot(s, "driver", ShotRating.Good)
        assertEquals(false, RoundEngine.isWalkingToTee(s))
    }

    @Test
    fun nobodyWalksToATeeWithoutAPositionOrOnTheGreen() {
        assertEquals(false, RoundEngine.isWalkingToTee(start()))
        assertEquals(false, RoundEngine.isWalkingToTee(RoundEngine.markOnGreen(RoundEngine.onPosition(start(), north(tee, 150.0)))))
    }

    @Test
    fun noSwingStartsAHoleAfterTheLastOne() {
        val oneHole = RoundEngine.start(Course(1, "Test", listOf(hole(1))), 1, "r1", 0L)
        val last = RoundEngine.finishHole(RoundEngine.markOnGreen(RoundEngine.onPosition(oneHole, tee)), putts = 2)
        assertTrue(last.complete)

        assertEquals(last, RoundEngine.onSwingDetected(last, tee, 1_000L))
    }

    @Test
    fun goingToALaterHoleLeavesTheHolesBetweenUnscored() {
        val atHole3 = RoundEngine.goToHole(start(), 3)

        assertEquals(3, atHole3.currentHole.ref)
        assertFalse(atHole3.onGreen)
        assertTrue(atHole3.completedHoles.isEmpty())
    }

    @Test
    fun goingToALaterHoleDropsTheShotsOfTheOneLeft() {
        var s = RoundEngine.onSwingDetected(RoundEngine.onPosition(start(), tee), tee, 1_000L)
        s = RoundEngine.confirmShot(s, "driver", ShotRating.Good)
        s = RoundEngine.onSwingDetected(s, tee, 2_000L)

        val moved = RoundEngine.goToHole(s, 2)

        assertTrue(moved.shots.isEmpty())
        assertTrue(moved.pendingSwings.isEmpty())
    }

    @Test
    fun goingToALaterHoleKeepsTheScoresAlreadySaved() {
        val saved = RoundEngine.finishHole(atTheGreen(), putts = 2)

        val skipped = RoundEngine.goToHole(saved, 3)

        assertEquals(listOf(1), skipped.completedHoles.map { it.holeRef })
        assertEquals(3, skipped.currentHole.ref)
    }

    @Test
    fun goingToTheCurrentAnEarlierOrAnUnknownHoleChangesNothing() {
        val atHole2 = RoundEngine.finishHole(atTheGreen(), putts = 2)

        assertEquals(atHole2, RoundEngine.goToHole(atHole2, 2))
        assertEquals(atHole2, RoundEngine.goToHole(atHole2, 1))
        assertEquals(atHole2, RoundEngine.goToHole(atHole2, 99))
    }

    @Test
    fun skippingAHoleStillLetsTheRoundFinishWithFewerScores() {
        var s = RoundEngine.goToHole(start(), 3)
        s = RoundEngine.finishHole(RoundEngine.markOnGreen(RoundEngine.onPosition(s, tee)), putts = 2)

        assertTrue(s.complete)
        assertEquals(listOf(3), s.completedHoles.map { it.holeRef })
    }

    @Test
    fun editingAnEarlierHolesScoreReplacesIt() {
        var s = RoundEngine.onSwingDetected(RoundEngine.onPosition(start(), tee), tee, 1_000L)
        s = RoundEngine.confirmShot(s, "driver", ShotRating.Good)
        s = RoundEngine.finishHole(RoundEngine.markOnGreen(s), putts = 2)
        assertEquals(3, s.completedHoles.single().strokes)

        val edited = RoundEngine.editHoleScore(s, holeRef = 1, shotCount = 4, putts = 3)

        val score = edited.completedHoles.single()
        assertEquals(7, score.strokes)
        assertEquals(1, score.shots.size)
        assertEquals(3, score.strokeAdjustment)
        // The round itself didn't move.
        assertEquals(s.currentHole.ref, edited.currentHole.ref)
        assertEquals(s.onGreen, edited.onGreen)
    }

    @Test
    fun editingASkippedHoleAddsItsScoreInPlayOrder() {
        var s = RoundEngine.goToHole(start(), 2)
        s = RoundEngine.finishHole(RoundEngine.markOnGreen(RoundEngine.onPosition(s, tee)), putts = 2)

        val edited = RoundEngine.editHoleScore(s, holeRef = 1, shotCount = 3, putts = 2)

        assertEquals(listOf(1, 2), edited.completedHoles.map { it.holeRef })
        assertEquals(5, edited.completedHoles.first().strokes)
    }

    @Test
    fun editingCantTakeTheShotsBelowZeroAndSavesTheHoleBeingPlayed() {
        val saved = RoundEngine.finishHole(atTheGreen(), putts = 2)

        assertEquals(2, RoundEngine.editHoleScore(saved, 1, shotCount = -5, putts = 2).completedHoles.single().strokes)
        // Hole 2 is being played. Scoring it saves it and moves on, wherever the player is.
        val savedFromAnywhere = RoundEngine.editHoleScore(saved, 2, shotCount = 3, putts = 2)
        assertEquals(5, savedFromAnywhere.completedHoles.last().strokes)
        assertEquals(3, savedFromAnywhere.currentHole.ref)
        assertEquals(saved, RoundEngine.editHoleScore(saved, 99, shotCount = 3, putts = 2))
    }

    @Test
    fun aManualShotComesBeforeSwingsSetAsideEarlier() {
        val atTheTee = RoundEngine.onPosition(start(), tee)
        val withOldSwing = RoundEngine.onSwingDetected(atTheTee, north(tee, 250.0), 2_000L)
        val standingBack = RoundEngine.onPosition(withOldSwing, tee)

        val added = RoundEngine.addManualShot(standingBack, 4_000L)

        assertEquals(listOf(4_000L, 2_000L), added.pendingSwings.map { it.timestampMs })
        assertEquals(tee, added.pendingSwings.first().position)
        // Confirming takes the shot just added.
        assertEquals(tee, RoundEngine.confirmShot(added, "driver", ShotRating.Good).shots.single().from)
    }

    @Test
    fun aManualShotNeedsAPositionAndAHoleInPlay() {
        assertEquals(emptyList(), RoundEngine.addManualShot(start(), 1_000L).pendingSwings)
    }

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
        assertFalse(s.onGreen)
        s = RoundEngine.onPosition(s, north(tee, 307.0))
        assertTrue(s.onGreen)
        assertEquals(336.0, s.shots.single().distanceYards!!.toDouble(), 3.0)
    }

    @Test
    fun standingOnTheGreenBeforeHittingDoesNotCompleteTheHole() {
        val s = RoundEngine.onPosition(start(), north(tee, 307.0))
        assertFalse(s.onGreen)
    }

    @Test
    fun swingsOnTheGreenAreIgnored() {
        val onTheGreen = north(tee, 295.0)
        var s = RoundEngine.markOnGreen(RoundEngine.onPosition(start(), onTheGreen))
        s = RoundEngine.onSwingDetected(s, onTheGreen, 5_000)
        assertTrue(s.pendingSwings.isEmpty())
    }

    @Test
    fun finishingAHoleScoresShotsPlusPutts() {
        var s = start()
        s = RoundEngine.onSwingDetected(s, tee, 1_000)
        s = RoundEngine.confirmShot(s, "driver", ShotRating.Good)
        s = RoundEngine.markOnGreen(s)
        s = RoundEngine.finishHole(s, putts = 2)
        assertFalse(s.onGreen)
        assertEquals(3, s.completedHoles.single().strokes)
    }

    @Test
    fun finishingTheLastHoleCompletesTheRound() {
        var s = RoundEngine.start(course, 1, "r", 0L)
        repeat(3) { s = RoundEngine.finishHole(s, 2) }
        assertTrue(s.complete)
        assertEquals(3, s.completedHoles.size)
        assertNotNull(RoundEngine.toRound(s, 10L).finishedAtMs)
    }

    @Test
    fun puttSuggestionStartsAtTwoAndFollowsTheRoundAverageCappedAtFour() {
        var s = RoundEngine.start(course, 1, "r", 0L)
        assertEquals(2, s.puttSuggestion)
        s = RoundEngine.finishHole(s, 6)
        assertEquals(4, s.puttSuggestion)
        s = RoundEngine.finishHole(s, 1)
        assertEquals(4, s.puttSuggestion) // (6 + 1) / 2 = 3.5, rounds to 4
    }

    @Test
    fun theHoleBeingPlayedCanBeScoredFromAnywhere() {
        val farAway = RoundEngine.onPosition(start(), north(tee, 3_000.0))

        val scored = RoundEngine.editHoleScore(farAway, holeRef = 1, shotCount = 4, putts = 2)

        assertEquals(6, scored.completedHoles.single().strokes)
        assertEquals(2, scored.currentHole.ref)
    }

    @Test
    fun aSwingCountsForTheHoleInPlayWhereverThePlayerStands() {
        // Hole 1's ball ends up in hole 2's fairway, and the next swing is there.
        val onHoleTwoGround = LatLng(tee.lat, tee.lon + 0.01)
        val atHoleTwo = RoundEngine.onPosition(start(), onHoleTwoGround)

        val swung = RoundEngine.onSwingDetected(atHoleTwo, onHoleTwoGround, 1_000L)

        assertEquals(1, swung.currentHole.ref)
        assertEquals(1, swung.pendingSwings.size)
    }

    @Test
    fun aSwingCountsForTheHoleTheRoundWasMovedTo() {
        val movedOn = RoundEngine.onPosition(RoundEngine.goToHole(start(), 3), tee)

        val swung = RoundEngine.onSwingDetected(movedOn, tee, 1_000L)

        assertEquals(3, swung.currentHole.ref)
        assertEquals(1, swung.pendingSwings.size)
    }

    @Test
    fun aHoleWithAScoreNeverTakesASwing() {
        val onHoleTwo = RoundEngine.finishHole(atTheGreen(), putts = 2)
        val backAtHoleOne = RoundEngine.onPosition(onHoleTwo, tee)

        val swung = RoundEngine.onSwingDetected(backAtHoleOne, tee, 1_000L)

        assertEquals(2, swung.currentHole.ref)
    }

    @Test
    fun aSwingOffTheGreenCountsEvenAfterTheGreenWasMarked() {
        val marked = RoundEngine.markOnGreen(RoundEngine.onPosition(start(), tee))

        val swung = RoundEngine.onSwingDetected(marked, tee, 1_000L)

        assertEquals(1, swung.pendingSwings.size)
    }

    @Test
    fun theRoundIsOverOnlyWhenEnded() {
        assertFalse(start().complete)
        assertTrue(RoundEngine.endRound(start()).complete)
    }

    @Test
    fun theBallMarkedByThePlayerEndsTheLastShotThere() {
        val firstShot = RoundEngine.confirmShot(RoundEngine.onSwingDetected(RoundEngine.onPosition(start(), tee), tee, 1_000L), "driver", ShotRating.Good)
        val ball = north(tee, 150.0)

        val marked = RoundEngine.markBallHere(RoundEngine.onPosition(firstShot, ball))

        assertEquals(164, marked.shots.single().distanceYards)
        // A shot after it measures from its own start, and the mark was for the one before.
        val next = RoundEngine.confirmShot(RoundEngine.onSwingDetected(marked, ball, 2_000L), "pw", ShotRating.Good)
        assertEquals(null, next.ballAt)
        assertEquals(164, next.shots.first().distanceYards)
    }

    @Test
    fun theBallCantBeMarkedWithoutAShotOrWithASwingWaiting() {
        assertEquals(null, RoundEngine.markBallHere(RoundEngine.onPosition(start(), tee)).ballAt)
        val waiting = RoundEngine.onSwingDetected(RoundEngine.confirmShot(RoundEngine.onSwingDetected(RoundEngine.onPosition(start(), tee), tee, 1L), "driver", ShotRating.Good), tee, 2L)
        assertEquals(null, RoundEngine.markBallHere(waiting).ballAt)
    }

    @Test
    fun deletingAShotRenumbersTheRest() {
        var s = RoundEngine.onPosition(start(), tee)
        for (i in 1..3) s = RoundEngine.confirmShot(RoundEngine.onSwingDetected(s, north(tee, i * 50.0), i * 1_000L), "7i", ShotRating.Good)

        val deleted = RoundEngine.deleteShot(s, strokeNumber = 2)

        assertEquals(listOf(1, 2), deleted.shots.map { it.strokeNumber })
        assertEquals(north(tee, 150.0), deleted.shots.last().from)
        assertEquals(s, RoundEngine.deleteShot(s, strokeNumber = 9))
    }

    @Test
    fun aWaitingSwingCanBeDeleted() {
        val s = RoundEngine.onSwingDetected(RoundEngine.onSwingDetected(RoundEngine.onPosition(start(), tee), tee, 1L), tee, 2L)

        val deleted = RoundEngine.deletePendingSwing(s, index = 1)

        assertEquals(listOf(1L), deleted.pendingSwings.map { it.timestampMs })
        assertEquals(s, RoundEngine.deletePendingSwing(s, index = 5))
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
