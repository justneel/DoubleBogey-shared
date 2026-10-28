package com.maphack.doublebogey.shared

import com.maphack.doublebogey.shared.geo.LatLng
import com.maphack.doublebogey.shared.model.Course
import com.maphack.doublebogey.shared.model.Hole
import com.maphack.doublebogey.shared.round.HoleTracker
import com.maphack.doublebogey.shared.round.LiveRound
import com.maphack.doublebogey.shared.round.RoundEngine
import com.maphack.doublebogey.shared.round.ShotRating
import com.maphack.doublebogey.shared.settings.TrackingTuning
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

    private fun start(startingHole: Int = 1) = LiveRound(RoundEngine.start(course, startingHole, "r1", 0L))

    // The tests read the round and what the device tracked as one.
    private val LiveRound.currentHole get() = round.currentHole
    private val LiveRound.completedHoles get() = round.completedHoles
    private val LiveRound.shots get() = round.shots
    private val LiveRound.complete get() = round.complete
    private val LiveRound.discarded get() = round.discarded
    private val LiveRound.pendingSwings get() = tracking.pendingSwings
    private val LiveRound.onGreen get() = tracking.onGreen
    private val LiveRound.greenEntry get() = tracking.greenEntry
    private val LiveRound.ballAt get() = tracking.ballAt
    private val LiveRound.position get() = tracking.position

    private val card = com.maphack.doublebogey.shared.scorecard.Scorecard(
        courseId = 1,
        tees = listOf(
            com.maphack.doublebogey.shared.scorecard.Tee("blue", "Blue"),
            com.maphack.doublebogey.shared.scorecard.Tee("red", "Red", gender = "w"),
        ),
        holes = (1..3).map {
            com.maphack.doublebogey.shared.scorecard.HoleCard(
                it, par = 4, parByTee = if (it == 2) mapOf("red" to 3) else emptyMap(),
                yards = mapOf("blue" to 300, "red" to 250),
            )
        },
    )

    @Test
    fun discardingEndsTheRoundAndMarksItDiscarded() {
        val discarded = HoleTracker.discardRound(start())

        assertTrue(discarded.complete)
        assertTrue(discarded.discarded)
        assertTrue(RoundEngine.snapshot(discarded.round).discarded)
        assertTrue(RoundEngine.restore(course, RoundEngine.snapshot(discarded.round))!!.discarded)
    }

    @Test
    fun endingNormallyDoesNotMarkTheRoundDiscarded() {
        assertEquals(false, HoleTracker.endRound(start()).discarded)
    }

    @Test
    fun aRoundThatIsAlreadyOverCantBeDiscarded() {
        val ended = HoleTracker.endRound(start())
        assertEquals(ended, HoleTracker.discardRound(ended))
    }

    @Test
    fun strokesAddedToTheCountOfShotsAreScored() {
        val onGreen = HoleTracker.markOnGreen(HoleTracker.onPosition(start(), tee))

        val finished = HoleTracker.finishHole(onGreen, putts = 2, strokeAdjustment = 3)

        val score = finished.completedHoles.single()
        assertEquals(3, score.strokeAdjustment)
        assertEquals(0, score.shots.size)
        assertEquals(5, score.strokes)
    }

    @Test
    fun strokesCantTakeTheShotsBelowZero() {
        val onGreen = HoleTracker.markOnGreen(HoleTracker.onPosition(start(), tee))

        val score = HoleTracker.finishHole(onGreen, putts = 2, strokeAdjustment = -4).completedHoles.single()

        assertEquals(0, score.strokeAdjustment)
        assertEquals(2, score.strokes)
    }

    private fun atTheGreen() = HoleTracker.markOnGreen(HoleTracker.onPosition(start(), tee))

    @Test
    fun savingAHoleStartsTheNextHoleAtOnce() {
        val saved = HoleTracker.finishHole(atTheGreen(), putts = 2)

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
        val saved = HoleTracker.finishHole(HoleTracker.markOnGreen(HoleTracker.onPosition(start(), here)), putts = 2)

        assertEquals(here, saved.position)
    }

    @Test
    fun aPlayerFarFromTheTeeOfAHoleThatHasntStartedIsWalkingToIt() {
        val farAway = north(course.holes[1].tee, 150.0)
        val saved = HoleTracker.finishHole(HoleTracker.markOnGreen(HoleTracker.onPosition(start(), farAway)), putts = 2)

        assertTrue(HoleTracker.isWalkingToTee(saved))
    }

    @Test
    fun aPlayerAtTheTeeIsNotWalkingToIt() {
        val saved = HoleTracker.finishHole(atTheGreen(), putts = 2)
        val atNextTee = HoleTracker.onPosition(saved, course.holes[1].tee)

        assertEquals(false, HoleTracker.isWalkingToTee(atNextTee))
        assertEquals(false, HoleTracker.isWalkingToTee(HoleTracker.onPosition(saved, north(course.holes[1].tee, 15.0))))
        assertTrue(HoleTracker.isWalkingToTee(HoleTracker.onPosition(saved, north(course.holes[1].tee, 30.0))))
    }

    @Test
    fun aNewSwingReplacesTheOneWaiting() {
        var s = HoleTracker.onPosition(start(), tee)
        repeat(5) { s = HoleTracker.onSwingDetected(s, north(tee, it * 0.5), 1_000L + it * 20_000L) }

        assertEquals(1, s.tracking.pendingSwings.size)
        assertEquals(81_000L, s.tracking.pendingSwings.single().timestampMs)
    }

    @Test
    fun aSwingTheyTurnedDownBlocksAnotherUntilTheyMoveSixMeters() {
        var s = HoleTracker.onPosition(start(), tee)
        s = HoleTracker.discardPending(HoleTracker.onSwingDetected(s, tee, 1_000L))

        assertEquals(0, HoleTracker.onSwingDetected(s, north(tee, 5.0), 40_000L).tracking.pendingSwings.size)
        assertEquals(1, HoleTracker.onSwingDetected(s, north(tee, 7.0), 40_000L).tracking.pendingSwings.size)
    }

    @Test
    fun theShotIsPlacedWhereTheSwingWasDetectedNotWhereThePlayerStandsWhenTheyChooseTheClub() {
        var s = HoleTracker.onSwingDetected(HoleTracker.onPosition(start(), tee), tee, 1_000L)
        s = HoleTracker.onPosition(s, north(tee, 4.0))

        s = HoleTracker.confirmShot(s, "driver", ShotRating.Good)

        assertEquals(tee, s.shots.single().from)
        assertEquals(1_000L, s.shots.single().timestampMs)
    }

    @Test
    fun noSwingIsSuggestedOnceTheBallIsMarkedOrBeforeTheNextTee() {
        val shot = HoleTracker.confirmShot(HoleTracker.onSwingDetected(HoleTracker.onPosition(start(), tee), tee, 1_000L), "driver", ShotRating.Good)
        val ball = north(tee, 150.0)
        val putting = HoleTracker.markBallHere(HoleTracker.onPosition(shot, ball))
        assertEquals(0, HoleTracker.onSwingDetected(putting, ball, 60_000L).pendingSwings.size)

        val walking = HoleTracker.onPosition(HoleTracker.finishHole(HoleTracker.markOnGreen(putting), putts = 2), north(course.holes[1].tee, 100.0))
        assertEquals(0, HoleTracker.onSwingDetected(walking, north(course.holes[1].tee, 100.0), 90_000L).pendingSwings.size)
        val atTheTee = HoleTracker.onPosition(walking, course.holes[1].tee)
        assertEquals(1, HoleTracker.onSwingDetected(atTheTee, course.holes[1].tee, 90_000L).pendingSwings.size)
    }

    @Test
    fun theTuningChangesHowFarTheyMoveAfterTurningASwingDown() {
        var s = HoleTracker.onPosition(start().copy(tuning = TrackingTuning(rejectMoveMeters = 15.0)), tee)
        s = HoleTracker.discardPending(HoleTracker.onSwingDetected(s, tee, 1_000L))

        assertEquals(0, HoleTracker.onSwingDetected(s, north(tee, 10.0), 40_000L).tracking.pendingSwings.size)
        assertEquals(1, HoleTracker.onSwingDetected(s, north(tee, 16.0), 40_000L).tracking.pendingSwings.size)
    }

    @Test
    fun theTuningChangesHowCloseToTheTeeAPlayerHasToBeToSwing() {
        val atFifteenMeters = north(tee, 15.0)
        val strict = HoleTracker.onPosition(start().copy(tuning = TrackingTuning(arriveAtTeeMeters = 10.0)), atFifteenMeters)
        val loose = HoleTracker.onPosition(start().copy(tuning = TrackingTuning(arriveAtTeeMeters = 30.0)), atFifteenMeters)

        assertEquals(0, HoleTracker.onSwingDetected(strict, atFifteenMeters, 1_000L).tracking.pendingSwings.size)
        assertEquals(1, HoleTracker.onSwingDetected(loose, atFifteenMeters, 1_000L).tracking.pendingSwings.size)
    }

    @Test
    fun aWaitingSwingStaysHoweverFarThePlayerWalks() {
        val waiting = HoleTracker.onSwingDetected(HoleTracker.onPosition(start(), tee), tee, 1_000L)

        val farAway = HoleTracker.onPosition(waiting, north(tee, 120.0))

        assertEquals(1, farAway.tracking.pendingSwings.size)
        // The shot still goes where the swing was.
        assertEquals(tee, HoleTracker.confirmShot(farAway, "driver", ShotRating.Good).shots.single().from)
    }

    @Test
    fun onlyTheLastOfSeveralSwingsIsRecorded() {
        var s = HoleTracker.onPosition(start(), tee)
        s = HoleTracker.onSwingDetected(s, tee, 1_000L)
        s = HoleTracker.onSwingDetected(s, north(tee, 1.0), 6_000L)
        s = HoleTracker.onSwingDetected(s, north(tee, 2.0), 12_000L)
        assertEquals(listOf(12_000L), s.tracking.pendingSwings.map { it.timestampMs })

        val confirmed = HoleTracker.confirmShot(s, "driver", ShotRating.Good)

        assertEquals(1, confirmed.shots.size)
        assertEquals(12_000L, confirmed.shots.single().timestampMs)
        assertEquals(north(tee, 2.0), confirmed.shots.single().from)
        assertTrue(confirmed.tracking.pendingSwings.isEmpty())
    }

    @Test
    fun steppingATuningKnobStaysInItsRange() {
        val tuning = TrackingTuning()

        assertEquals(35.0, tuning.stepped(TrackingTuning.Knob.ConfirmSeconds, 1).confirmSeconds)
        assertEquals(TrackingTuning.Knob.ConfirmSeconds.min, tuning.stepped(TrackingTuning.Knob.ConfirmSeconds, -100).confirmSeconds)
        assertEquals(TrackingTuning.Knob.SwingCooldown.max, tuning.stepped(TrackingTuning.Knob.SwingCooldown, 100).swingCooldownSeconds)
        assertEquals(TrackingTuning.Knob.SwingMax.max, tuning.stepped(TrackingTuning.Knob.SwingMax, 1000).swingMaxMs)
        assertEquals(30_000L, tuning.confirmTimeoutMs)
    }

    @Test
    fun aSwingWhereTheLastShotWasHitIsIgnoredBrieflyAfterIt() {
        var s = HoleTracker.onSwingDetected(HoleTracker.onPosition(start(), tee), tee, 1_000L)
        s = HoleTracker.confirmShot(s, "driver", ShotRating.Good)

        assertEquals(0, HoleTracker.onSwingDetected(s, north(tee, 1.0), 5_000L).tracking.pendingSwings.size)
        assertEquals(1, HoleTracker.onSwingDetected(s, north(tee, 50.0), 5_000L).tracking.pendingSwings.size)
        assertEquals(1, HoleTracker.onSwingDetected(s, north(tee, 1.0), 40_000L).tracking.pendingSwings.size)
    }

    @Test
    fun aPlayerWhoHasHitAShotIsNotWalkingToTheTee() {
        val far = north(tee, 150.0)
        var s = HoleTracker.onPosition(start(), far)
        assertTrue(HoleTracker.isWalkingToTee(s))

        // A shot added by hand starts the hole wherever the player is.
        s = HoleTracker.addShot(s, "driver", ShotRating.Good, far, 1_000L)
        assertEquals(false, HoleTracker.isWalkingToTee(s))
    }

    @Test
    fun aPlayerWhoReachedTheTeeStaysAtItWhenGpsWandersOff() {
        // Hole 15 on Monday: the sensor came on at the tee, then a fix 3 s later was past 20 m and switched it off again.
        var s = HoleTracker.onPosition(start(), north(tee, 150.0))
        assertTrue(HoleTracker.isWalkingToTee(s))

        s = HoleTracker.onPosition(s, north(tee, 12.0))
        assertTrue(s.tracking.atTee)

        val wandered = HoleTracker.onPosition(s, north(tee, 35.0))
        assertEquals(false, HoleTracker.isWalkingToTee(wandered))
        assertTrue(listening(wandered))
        assertEquals(null, HoleTracker.whyIgnored(wandered, north(tee, 35.0), 5_000L))
        assertEquals(1, HoleTracker.onSwingDetected(wandered, north(tee, 35.0), 5_000L).tracking.pendingSwings.size)
    }

    @Test
    fun sayingTheyAreAtTheTeeEndsTheWalkAndTurnsSwingTrackingOn() {
        val far = north(tee, 150.0)
        val walking = HoleTracker.onPosition(start(), far)
        assertTrue(HoleTracker.isWalkingToTee(walking))
        assertFalse(listening(walking))

        val there = HoleTracker.markAtTee(walking)

        assertEquals(false, HoleTracker.isWalkingToTee(there))
        assertTrue(listening(there))
        assertEquals(1, HoleTracker.onSwingDetected(there, far, 5_000L).tracking.pendingSwings.size)
    }

    @Test
    fun sayingTheyAreAtTheTeeDoesNothingOnceTheHoleHasAShotOrTheyAreOnTheGreen() {
        val withShot = HoleTracker.addShot(HoleTracker.onPosition(start(), north(tee, 150.0)), "driver", ShotRating.Good, north(tee, 150.0), 1_000L)
        assertEquals(withShot, HoleTracker.markAtTee(withShot))
        val onGreen = HoleTracker.markOnGreen(HoleTracker.onPosition(start(), north(tee, 150.0)))
        assertEquals(onGreen, HoleTracker.markAtTee(onGreen))
    }

    @Test
    fun standingAnywhereOnALongTeeBoxCountsAsArrived() {
        // A tee box 40 m long, with the hole starting at its near end. The far end is 20+ m from its middle.
        val box = listOf(tee, north(tee, 40.0), LatLng(north(tee, 40.0).lat, tee.lon + 0.0001), LatLng(tee.lat, tee.lon + 0.0001))
        val hole = course.holes[0].copy(tees = listOf(box))
        val round = RoundEngine.start(course.copy(holes = listOf(hole) + course.holes.drop(1)), 1, "round-1", 100L)
        val farEnd = LatLng(north(tee, 39.0).lat, tee.lon + 0.00005)

        val s = HoleTracker.onPosition(LiveRound(round), farEnd)

        assertTrue(s.tracking.atTee)
        assertTrue(listening(s))
    }

    @Test
    fun aSwingFromTheTeeStillCountsThereAfterThePlayerWalksOffBeforePickingAClub() {
        val swung = HoleTracker.onSwingDetected(HoleTracker.onPosition(start(), tee), north(tee, 2.0), 1_000L)
        // The player walks 8 m off the tee (under the walk-away limit) before they pick a club.
        val walkedOff = HoleTracker.onPosition(swung, north(tee, 8.0))
        assertEquals(1, walkedOff.tracking.pendingSwings.size)

        val confirmed = HoleTracker.confirmShot(walkedOff, "driver", ShotRating.Good)

        assertEquals(north(tee, 2.0), confirmed.round.shots.single().from)
        assertEquals(1_000L, confirmed.round.shots.single().timestampMs)
    }

    @Test
    fun anUntrackedShotCountsAsAStrokeWithNoClubOrPosition() {
        var s = HoleTracker.onPosition(start(), north(tee, 150.0))
        assertTrue(HoleTracker.isWalkingToTee(s))

        s = HoleTracker.addUntrackedShot(s)
        s = HoleTracker.addUntrackedShot(s)

        assertEquals(2, s.round.untrackedShots)
        assertTrue(s.shots.isEmpty())
        // The player is playing the hole, so the walk to the tee is over.
        assertFalse(HoleTracker.isWalkingToTee(s))
        assertTrue(listening(s))

        val saved = HoleTracker.finishHole(s, putts = 2)

        val score = saved.round.completedHoles.single()
        assertEquals(2, score.strokeAdjustment)
        assertEquals(4, score.strokes)
        // And the next hole starts clean.
        assertEquals(0, saved.round.untrackedShots)
    }

    @Test
    fun theSaveScreenCanChangeTheCountThatStartsFromTheUntrackedShots() {
        var s = HoleTracker.onPosition(start(), tee)
        s = HoleTracker.confirmShot(HoleTracker.onSwingDetected(s, tee, 1_000L), "driver", ShotRating.Good)
        s = HoleTracker.addUntrackedShot(s)

        // The screen shows 1 recorded + 1 untracked = 2 shots, and the player makes it 3.
        val saved = HoleTracker.finishHole(s, putts = 2, strokeAdjustment = 3 - s.shots.size)

        assertEquals(5, saved.round.completedHoles.single().strokes)
    }

    @Test
    fun anUntrackedShotSurvivesASnapshotAndIsLimited() {
        var round = start().round
        repeat(RoundEngine.MAX_UNTRACKED_SHOTS + 5) { round = RoundEngine.addUntrackedShot(round) }

        assertEquals(RoundEngine.MAX_UNTRACKED_SHOTS, round.untrackedShots)
        assertEquals(RoundEngine.MAX_UNTRACKED_SHOTS, RoundEngine.restore(round.course, RoundEngine.snapshot(round))!!.untrackedShots)
        // A finished round takes no more.
        val done = round.copy(complete = true, untrackedShots = 0)
        assertEquals(0, RoundEngine.addUntrackedShot(done).untrackedShots)
    }

    @Test
    fun anUntrackedShotIsDroppedWhenTheRoundMovesOnWithoutScoringTheHole() {
        val s = HoleTracker.addUntrackedShot(HoleTracker.onPosition(start(), tee))

        assertEquals(0, RoundEngine.goToHole(s.round, 2).untrackedShots)
    }

    @Test
    fun aPlayerWhoNeverReachedTheTeeIsStillIgnoredFarFromIt() {
        val s = HoleTracker.onPosition(HoleTracker.onPosition(start(), north(tee, 150.0)), north(tee, 35.0))

        assertFalse(s.tracking.atTee)
        assertEquals("the player hasn't reached the tee yet", HoleTracker.whyIgnored(s, north(tee, 35.0), 5_000L))
    }

    @Test
    fun beingAtTheTeeIsForgottenOnTheNextHole() {
        val atTee = HoleTracker.onPosition(start(), tee)
        assertTrue(atTee.tracking.atTee)

        val next = HoleTracker.finishHole(HoleTracker.markOnGreen(atTee), putts = 2)

        assertFalse(next.tracking.atTee)
        assertTrue(HoleTracker.isWalkingToTee(HoleTracker.onPosition(next, north(course.holes[1].tee, 150.0))))
    }

    @Test
    fun nobodyWalksToATeeWithoutAPositionOrOnTheGreen() {
        assertEquals(false, HoleTracker.isWalkingToTee(start()))
        assertEquals(false, HoleTracker.isWalkingToTee(HoleTracker.markOnGreen(HoleTracker.onPosition(start(), north(tee, 150.0)))))
    }

    @Test
    fun noSwingStartsAHoleAfterTheLastOne() {
        val oneHole = LiveRound(RoundEngine.start(Course(1, "Test", listOf(hole(1))), 1, "r1", 0L))
        val last = HoleTracker.finishHole(HoleTracker.markOnGreen(HoleTracker.onPosition(oneHole, tee)), putts = 2)
        assertTrue(last.complete)

        assertEquals(last, HoleTracker.onSwingDetected(last, tee, 1_000L))
    }

    @Test
    fun goingToALaterHoleLeavesTheHolesBetweenUnscored() {
        val atHole3 = HoleTracker.goToHole(start(), 3)

        assertEquals(3, atHole3.currentHole.ref)
        assertFalse(atHole3.onGreen)
        assertTrue(atHole3.completedHoles.isEmpty())
    }

    @Test
    fun goingToALaterHoleDropsTheShotsOfTheOneLeft() {
        var s = HoleTracker.onSwingDetected(HoleTracker.onPosition(start(), tee), tee, 1_000L)
        s = HoleTracker.confirmShot(s, "driver", ShotRating.Good)
        s = HoleTracker.onSwingDetected(s, tee, 2_000L)

        val moved = HoleTracker.goToHole(s, 2)

        assertTrue(moved.shots.isEmpty())
        assertTrue(moved.pendingSwings.isEmpty())
    }

    @Test
    fun goingToALaterHoleKeepsTheScoresAlreadySaved() {
        val saved = HoleTracker.finishHole(atTheGreen(), putts = 2)

        val skipped = HoleTracker.goToHole(saved, 3)

        assertEquals(listOf(1), skipped.completedHoles.map { it.holeRef })
        assertEquals(3, skipped.currentHole.ref)
    }

    @Test
    fun goingToTheCurrentAnEarlierOrAnUnknownHoleChangesNothing() {
        val atHole2 = HoleTracker.finishHole(atTheGreen(), putts = 2)

        assertEquals(atHole2, HoleTracker.goToHole(atHole2, 2))
        assertEquals(atHole2, HoleTracker.goToHole(atHole2, 1))
        assertEquals(atHole2, HoleTracker.goToHole(atHole2, 99))
    }

    @Test
    fun skippingAHoleStillLetsTheRoundFinishWithFewerScores() {
        var s = HoleTracker.goToHole(start(), 3)
        s = HoleTracker.finishHole(HoleTracker.markOnGreen(HoleTracker.onPosition(s, tee)), putts = 2)

        assertTrue(s.complete)
        assertEquals(listOf(3), s.completedHoles.map { it.holeRef })
    }

    @Test
    fun editingAnEarlierHolesScoreReplacesIt() {
        var s = HoleTracker.onSwingDetected(HoleTracker.onPosition(start(), tee), tee, 1_000L)
        s = HoleTracker.confirmShot(s, "driver", ShotRating.Good)
        s = HoleTracker.finishHole(HoleTracker.markOnGreen(s), putts = 2)
        assertEquals(3, s.completedHoles.single().strokes)

        val edited = HoleTracker.editHoleScore(s, holeRef = 1, shotCount = 4, putts = 3)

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
        var s = HoleTracker.goToHole(start(), 2)
        s = HoleTracker.finishHole(HoleTracker.markOnGreen(HoleTracker.onPosition(s, tee)), putts = 2)

        val edited = HoleTracker.editHoleScore(s, holeRef = 1, shotCount = 3, putts = 2)

        assertEquals(listOf(1, 2), edited.completedHoles.map { it.holeRef })
        assertEquals(5, edited.completedHoles.first().strokes)
    }

    @Test
    fun editingCantTakeTheShotsBelowZeroAndSavesTheHoleBeingPlayed() {
        val saved = HoleTracker.finishHole(atTheGreen(), putts = 2)

        assertEquals(2, HoleTracker.editHoleScore(saved, 1, shotCount = -5, putts = 2).completedHoles.single().strokes)
        // Hole 2 is being played. Scoring it saves it and moves on, wherever the player is.
        val savedFromAnywhere = HoleTracker.editHoleScore(saved, 2, shotCount = 3, putts = 2)
        assertEquals(5, savedFromAnywhere.completedHoles.last().strokes)
        assertEquals(3, savedFromAnywhere.currentHole.ref)
        assertEquals(saved, HoleTracker.editHoleScore(saved, 99, shotCount = 3, putts = 2))
    }

    @Test
    fun anAddedShotIsOnlyInTheRoundOnceItHasAClub() {
        val atTheTee = HoleTracker.onPosition(start(), tee)
        val withOldSwing = HoleTracker.onSwingDetected(atTheTee, north(tee, 5.0), 2_000L)

        val added = HoleTracker.addShot(withOldSwing, "driver", ShotRating.Good, tee, 4_000L)

        val shot = added.shots.single()
        assertEquals("driver", shot.clubId)
        assertEquals(tee, shot.from)
        assertEquals(1, shot.strokeNumber)
        // The swing the watch detected is still waiting.
        assertEquals(listOf(2_000L), added.pendingSwings.map { it.timestampMs })
        assertEquals(5, shot.distanceYards)
    }

    @Test
    fun anAddedShotComesAfterTheShotsAlreadyTaken() {
        var s = HoleTracker.onPosition(start(), tee)
        s = HoleTracker.addShot(s, "driver", ShotRating.Good, tee, 1_000L)
        s = HoleTracker.addShot(s, "7i", ShotRating.Good, north(tee, 200.0), 2_000L)

        assertEquals(listOf(1, 2), s.shots.map { it.strokeNumber })
        assertEquals(219, s.shots.first().distanceYards)
    }

    @Test
    fun aShotCantBeAddedToAFinishedRound() {
        val over = HoleTracker.endRound(start())
        assertEquals(over, HoleTracker.addShot(over, "driver", ShotRating.Good, tee, 1_000L))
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
    fun aSavedRoundKeepsItsTeesRatingAndSlope() {
        val rated = card.copy(tees = listOf(com.maphack.doublebogey.shared.scorecard.Tee("blue", "Blue", rating = 71.2, slope = 125), card.tees[1]))
        val blue = RoundEngine.toRound(RoundEngine.start(course.withScorecard(rated), 1, "r1", 0L, teeId = "blue"), null)
        assertEquals(71.2, blue.teeRating)
        assertEquals(125, blue.teeSlope)

        val red = RoundEngine.toRound(RoundEngine.start(course.withScorecard(rated), 1, "r2", 0L, teeId = "red"), null)
        assertNull(red.teeRating)
        assertNull(red.teeSlope)
        assertNull(RoundEngine.toRound(RoundEngine.start(course, 1, "r3", 0L), null).teeRating)
        assertEquals(3, blue.courseHoleCount) // the test card has three holes
        assertEquals(18, RoundEngine.toRound(RoundEngine.start(course, 1, "r3", 0L), null).courseHoleCount)
    }

    @Test
    fun anUnknownTeeIsIgnored() {
        val s = RoundEngine.start(course.withScorecard(card), 1, "r1", 0L, teeId = "purple")
        assertNull(s.teeId)
        assertEquals(listOf(4, 4, 4), s.holes.map { it.par })
    }

    @Test
    fun startsOnTheRequestedHoleAndWrapsAround() {
        assertEquals(listOf(2, 3, 1), start(2).round.holes.map { it.ref })
        assertEquals(2, start(2).currentHole.ref)
    }

    @Test
    fun unknownStartingHoleFallsBackToFirst() {
        assertEquals(1, start(99).currentHole.ref)
    }

    @Test
    fun swingBecomesPendingThenAShot() {
        var s = start()
        s = HoleTracker.onSwingDetected(s, tee, 1_000)
        assertEquals(1, s.pendingSwings.size)
        s = HoleTracker.confirmShot(s, "driver", ShotRating.Good)
        assertEquals(0, s.pendingSwings.size)
        assertEquals(1, s.shots.single().strokeNumber)
        assertEquals("driver", s.shots.single().clubId)
    }

    @Test
    fun shotDistanceIsMeasuredToTheNextShot() {
        var s = start()
        s = HoleTracker.onSwingDetected(s, tee, 1_000)
        s = HoleTracker.confirmShot(s, "driver", ShotRating.Good)
        assertNull(s.shots[0].distanceYards)
        s = HoleTracker.onSwingDetected(s, north(tee, 200.0), 60_000)
        // The distance is known as soon as the next swing is detected, before it's confirmed.
        assertEquals(219.0, s.shots[0].distanceYards!!.toDouble(), 2.0)
        s = HoleTracker.confirmShot(s, "7i", ShotRating.Bad)
        assertEquals(2, s.shots.size)
        assertEquals(219.0, s.shots[0].distanceYards!!.toDouble(), 2.0)
    }

    @Test
    fun discardingAPracticeSwingLeavesNoShot() {
        var s = HoleTracker.onSwingDetected(start(), tee, 1_000)
        s = HoleTracker.discardPending(s)
        assertTrue(s.pendingSwings.isEmpty())
        assertTrue(s.shots.isEmpty())
    }

    @Test
    fun reachingTheGreenAfterAShotMovesToOnGreenAndMeasuresTheLastShot() {
        var s = start()
        s = HoleTracker.onSwingDetected(s, tee, 1_000)
        s = HoleTracker.confirmShot(s, "driver", ShotRating.Good)
        s = HoleTracker.onPosition(s, north(tee, 150.0))
        assertFalse(s.onGreen)
        s = HoleTracker.onPosition(s, north(tee, 307.0))
        assertTrue(s.onGreen)
        assertEquals(336.0, s.shots.single().distanceYards!!.toDouble(), 3.0)
    }

    @Test
    fun standingOnTheGreenCountsEvenWhenNoShotWasRecorded() {
        // The watch can miss every swing of a hole. Being on the green still offers Save hole.
        val s = HoleTracker.onPosition(start(), north(tee, 307.0))
        assertTrue(s.onGreen)
    }

    @Test
    fun aFixJustOffTheGreenStillCountsAsReachingItButOneFarAwayDoesnt() {
        // The green's far edge is at 315 m. GPS can put a player on it a few meters outside.
        assertTrue(HoleTracker.onPosition(start(), north(tee, 322.0)).onGreen)
        assertFalse(HoleTracker.onPosition(start(), north(tee, 335.0)).onGreen)
        assertFalse(HoleTracker.onPosition(start(), tee).onGreen)
    }

    @Test
    fun aHoleWithNoMappedGreenIsReachedNearTheEndOfItsLine() {
        val unmapped = LiveRound(RoundEngine.start(Course(1, "Test", listOf(hole(1).copy(green = null))), 1, "r1", 0L))
        assertFalse(HoleTracker.onPosition(unmapped, north(tee, 250.0)).onGreen)
        assertTrue(HoleTracker.onPosition(unmapped, north(tee, 295.0)).onGreen)
    }

    @Test
    fun sayingWhereTheBallIsCountsAsBeingOnTheGreen() {
        val shot = HoleTracker.confirmShot(HoleTracker.onSwingDetected(HoleTracker.onPosition(start(), tee), tee, 1_000L), "driver", ShotRating.Good)
        val atTheChip = HoleTracker.onPosition(shot, north(tee, 270.0))
        assertFalse(atTheChip.onGreen)

        val marked = HoleTracker.markBallHere(atTheChip)

        assertTrue(marked.onGreen)
        assertEquals(north(tee, 270.0), marked.tracking.ballAt)
    }

    private fun listening(live: LiveRound) = HoleTracker.listensForSwings(live)

    private fun afterAShot() = HoleTracker.confirmShot(HoleTracker.onSwingDetected(HoleTracker.onPosition(start(), tee), tee, 1_000L), "driver", ShotRating.Good)

    @Test
    fun theSwingSensorRunsAtTheTeeAndWhileWalkingTheHoleAfterAShot() {
        assertTrue(listening(HoleTracker.onPosition(start(), tee)))
        assertTrue(listening(HoleTracker.onPosition(afterAShot(), north(tee, 150.0))))
        // Without a position there's nothing to say a swing couldn't count.
        assertTrue(listening(start()))
    }

    @Test
    fun theSwingSensorIsOffWhileWalkingToATeeBeforeAShot() {
        assertFalse(listening(HoleTracker.onPosition(start(), north(tee, 150.0))))
        // The player gets to the tee, and it comes back on.
        assertTrue(listening(HoleTracker.onPosition(HoleTracker.onPosition(start(), north(tee, 150.0)), north(tee, 10.0))))
    }

    @Test
    fun theSwingSensorIsOffOnTheGreenAndWhilePuttingUntilTheNextTee() {
        val onGreen = HoleTracker.onPosition(afterAShot(), north(tee, 307.0))
        assertTrue(onGreen.onGreen)
        assertFalse(listening(onGreen))

        val putting = HoleTracker.markBallHere(HoleTracker.onPosition(afterAShot(), north(tee, 270.0)))
        assertFalse(listening(putting))
        // Walking to the next hole, then arriving at its tee, ready to start it without saving this one.
        assertFalse(listening(HoleTracker.onPosition(putting, north(tee, 320.0))))
        assertTrue(listening(HoleTracker.onPosition(putting, north(course.holes[1].tee, 5.0))))
    }

    @Test
    fun theSwingSensorIsOffOnTheLastHoleOnceTheBallIsMarkedAndAfterTheRound() {
        val oneHole = LiveRound(RoundEngine.start(Course(1, "Test", listOf(hole(1))), 1, "r1", 0L))
        val shot = HoleTracker.confirmShot(HoleTracker.onSwingDetected(HoleTracker.onPosition(oneHole, tee), tee, 1_000L), "driver", ShotRating.Good)
        val putting = HoleTracker.markBallHere(HoleTracker.onPosition(shot, north(tee, 270.0)))
        assertFalse(listening(putting))
        assertFalse(listening(HoleTracker.endRound(shot)))
    }

    @Test
    fun penaltyStrokesAddUpAndCountInTheScoreOfTheHole() {
        var s = afterAShot()
        s = HoleTracker.addPenaltyStrokes(s, 1)
        s = HoleTracker.addPenaltyStrokes(s, 2)
        assertEquals(3, s.round.penaltyStrokes)

        val saved = HoleTracker.finishHole(HoleTracker.markOnGreen(s), putts = 2)
        val score = saved.completedHoles.single()
        assertEquals(3, score.penalties)
        // One shot, two putts and three penalty strokes.
        assertEquals(6, score.strokes)
        // The next hole starts with none.
        assertEquals(0, saved.round.penaltyStrokes)
    }

    @Test
    fun penaltyStrokesStayWithinNoneAndTheMostAHoleTakes() {
        var s = start()
        s = HoleTracker.addPenaltyStrokes(s, -3)
        assertEquals(0, s.round.penaltyStrokes)
        s = HoleTracker.addPenaltyStrokes(s, 50)
        assertEquals(RoundEngine.MAX_PENALTY_STROKES, s.round.penaltyStrokes)
        assertEquals(0, HoleTracker.addPenaltyStrokes(HoleTracker.endRound(start()), 2).round.penaltyStrokes)
    }

    @Test
    fun theScreenThatSavesTheHoleCanSetTheirTotal() {
        val withOne = HoleTracker.addPenaltyStrokes(afterAShot(), 1)

        val kept = HoleTracker.finishHole(HoleTracker.markOnGreen(withOne), putts = 2)
        assertEquals(1, kept.completedHoles.single().penalties)

        val changed = HoleTracker.finishHole(HoleTracker.markOnGreen(withOne), putts = 2, penalties = 3)
        assertEquals(3, changed.completedHoles.single().penalties)

        val none = HoleTracker.finishHole(HoleTracker.markOnGreen(withOne), putts = 2, penalties = 0)
        assertEquals(0, none.completedHoles.single().penalties)
    }

    @Test
    fun fixingAnEarlierHolesScoreKeepsItsPenaltiesUnlessTheyAreChanged() {
        val played = HoleTracker.finishHole(HoleTracker.markOnGreen(HoleTracker.addPenaltyStrokes(afterAShot(), 2)), putts = 2)

        val sameStrokes = HoleTracker.editHoleScore(played, 1, shotCount = 2, putts = 2)
        assertEquals(2, sameStrokes.completedHoles.single { it.holeRef == 1 }.penalties)

        val changed = HoleTracker.editHoleScore(played, 1, shotCount = 2, putts = 2, penalties = 1)
        assertEquals(1, changed.completedHoles.single { it.holeRef == 1 }.penalties)
        // Shots, putts and penalties: 2 + 2 + 1.
        assertEquals(5, changed.completedHoles.single { it.holeRef == 1 }.strokes)
    }

    @Test
    fun moveToALaterHoleDropsThePenaltiesOfTheOneLeft() {
        val moved = HoleTracker.goToHole(HoleTracker.addPenaltyStrokes(start(), 2), 3)

        assertEquals(0, moved.round.penaltyStrokes)
    }

    @Test
    fun penaltyStrokesSurviveASnapshotAndMakeANewRevision() {
        val before = start().round
        val after = RoundEngine.addPenaltyStrokes(before, 2)

        val restored = RoundEngine.restore(course, RoundEngine.snapshot(after))!!
        assertEquals(2, restored.penaltyStrokes)
        assertEquals(1L, com.maphack.doublebogey.shared.round.RoundMerge.revisedIfChanged(before, after, com.maphack.doublebogey.shared.round.Device.Watch, 5L).revisionInfo.revision)
    }

    @Test
    fun swingsOnTheGreenAreIgnored() {
        val onTheGreen = north(tee, 295.0)
        var s = HoleTracker.markOnGreen(HoleTracker.onPosition(start(), onTheGreen))
        s = HoleTracker.onSwingDetected(s, onTheGreen, 5_000)
        assertTrue(s.pendingSwings.isEmpty())
    }

    @Test
    fun finishingAHoleScoresShotsPlusPutts() {
        var s = start()
        s = HoleTracker.onSwingDetected(s, tee, 1_000)
        s = HoleTracker.confirmShot(s, "driver", ShotRating.Good)
        s = HoleTracker.markOnGreen(s)
        s = HoleTracker.finishHole(s, putts = 2)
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
        val farAway = HoleTracker.onPosition(start(), north(tee, 3_000.0))

        val scored = HoleTracker.editHoleScore(farAway, holeRef = 1, shotCount = 4, putts = 2)

        assertEquals(6, scored.completedHoles.single().strokes)
        assertEquals(2, scored.currentHole.ref)
    }

    @Test
    fun swingingAtTheNextTeeAfterFinishingTrackingSavesTheHoleAndStartsTheNext() {
        val shot = HoleTracker.confirmShot(HoleTracker.onSwingDetected(HoleTracker.onPosition(start(), tee), tee, 1_000L), "driver", ShotRating.Good)
        val ball = north(tee, 280.0)
        val putting = HoleTracker.markBallHere(HoleTracker.onPosition(shot, ball))
        val nextTee = course.holes[1].tee

        // On the way, nothing is suggested and the hole isn't saved.
        val walking = HoleTracker.onPosition(putting, north(nextTee, 100.0))
        assertEquals(0, HoleTracker.onSwingDetected(walking, north(nextTee, 100.0), 120_000L).pendingSwings.size)
        assertEquals(1, walking.currentHole.ref)

        val swung = HoleTracker.onSwingDetected(HoleTracker.onPosition(walking, nextTee), nextTee, 200_000L)

        assertEquals(2, swung.currentHole.ref)
        assertEquals(1, swung.pendingSwings.size)
        assertEquals(1, swung.completedHoles.size)
        assertEquals(1, swung.completedHoles.single().shots.size)
        assertEquals(null, swung.ballAt)
    }

    @Test
    fun swingingAtTheNextTeeAfterReachingTheGreenSavesTheHoleToo() {
        val onGreen = HoleTracker.markOnGreen(HoleTracker.confirmShot(HoleTracker.onSwingDetected(HoleTracker.onPosition(start(), tee), tee, 1_000L), "driver", ShotRating.Good))
        val nextTee = course.holes[1].tee

        val swung = HoleTracker.onSwingDetected(HoleTracker.onPosition(onGreen, nextTee), nextTee, 200_000L)

        assertEquals(2, swung.currentHole.ref)
        assertEquals(1, swung.pendingSwings.size)
    }

    @Test
    fun aSwingCountsForTheHoleInPlayWhereverThePlayerStands() {
        // Hole 1's ball ends up in hole 2's fairway, and the next swing is there.
        val onHoleTwoGround = LatLng(tee.lat, tee.lon + 0.01)
        val firstShot = HoleTracker.confirmShot(HoleTracker.onSwingDetected(HoleTracker.onPosition(start(), tee), tee, 1_000L), "driver", ShotRating.Good)
        val atHoleTwo = HoleTracker.onPosition(firstShot, onHoleTwoGround)

        val swung = HoleTracker.onSwingDetected(atHoleTwo, onHoleTwoGround, 60_000L)

        assertEquals(1, swung.currentHole.ref)
        assertEquals(1, swung.pendingSwings.size)
    }

    @Test
    fun aSwingCountsForTheHoleTheRoundWasMovedTo() {
        val thirdTee = course.holes[2].tee
        val movedOn = HoleTracker.onPosition(HoleTracker.goToHole(start(), 3), thirdTee)

        val swung = HoleTracker.onSwingDetected(movedOn, thirdTee, 1_000L)

        assertEquals(3, swung.currentHole.ref)
        assertEquals(1, swung.pendingSwings.size)
    }

    @Test
    fun aHoleWithAScoreNeverTakesASwing() {
        val onHoleTwo = HoleTracker.finishHole(atTheGreen(), putts = 2)
        val backAtHoleOne = HoleTracker.onPosition(onHoleTwo, tee)

        val swung = HoleTracker.onSwingDetected(backAtHoleOne, tee, 1_000L)

        assertEquals(2, swung.currentHole.ref)
    }

    @Test
    fun aSwingOffTheGreenCountsEvenAfterTheGreenWasMarked() {
        val marked = HoleTracker.markOnGreen(HoleTracker.onPosition(start(), tee))

        val swung = HoleTracker.onSwingDetected(marked, tee, 1_000L)

        assertEquals(1, swung.pendingSwings.size)
    }

    @Test
    fun theRoundIsOverOnlyWhenEnded() {
        assertFalse(start().complete)
        assertTrue(HoleTracker.endRound(start()).complete)
    }

    @Test
    fun theBallMarkedByThePlayerEndsTheLastShotThere() {
        val firstShot = HoleTracker.confirmShot(HoleTracker.onSwingDetected(HoleTracker.onPosition(start(), tee), tee, 1_000L), "driver", ShotRating.Good)
        val ball = north(tee, 150.0)

        val marked = HoleTracker.markBallHere(HoleTracker.onPosition(firstShot, ball))

        assertEquals(164, marked.shots.single().distanceYards)
        assertEquals(ball, marked.shots.single().to)
        // A shot after it measures from its own start, and the mark was for the one before.
        val next = HoleTracker.addShot(marked, "pw", ShotRating.Good, ball, 2_000L)
        assertEquals(null, next.ballAt)
        assertEquals(164, next.shots.first().distanceYards)
    }

    @Test
    fun theBallCantBeMarkedWithoutAShotOrWithASwingWaiting() {
        assertEquals(null, HoleTracker.markBallHere(HoleTracker.onPosition(start(), tee)).ballAt)
        val waiting = HoleTracker.onSwingDetected(HoleTracker.confirmShot(HoleTracker.onSwingDetected(HoleTracker.onPosition(start(), tee), tee, 1L), "driver", ShotRating.Good), north(tee, 50.0), 2L)
        assertEquals(null, HoleTracker.markBallHere(waiting).ballAt)
    }

    @Test
    fun deletingAShotRenumbersTheRest() {
        var s = start()
        for (i in 1..3) {
            val spot = north(tee, (i - 1) * 50.0)
            s = HoleTracker.confirmShot(HoleTracker.onSwingDetected(HoleTracker.onPosition(s, spot), spot, i * 1_000L), "7i", ShotRating.Good)
        }

        val deleted = HoleTracker.deleteShot(s, strokeNumber = 2)

        assertEquals(listOf(1, 2), deleted.shots.map { it.strokeNumber })
        assertEquals(north(tee, 100.0), deleted.shots.last().from)
        assertEquals(s, HoleTracker.deleteShot(s, strokeNumber = 9))
    }

    @Test
    fun aWaitingSwingCanBeDeleted() {
        val s = HoleTracker.onSwingDetected(HoleTracker.onPosition(start(), tee), tee, 1L)
        assertEquals(listOf(1L), s.pendingSwings.map { it.timestampMs })

        assertEquals(emptyList(), HoleTracker.deletePendingSwing(s, index = 0).pendingSwings)
        assertEquals(s, HoleTracker.deletePendingSwing(s, index = 5))
    }
}

class RoundSnapshotTest {
    private val tee = LatLng(37.98, -122.06)
    private val hole = Hole(1, listOf(tee, LatLng(37.9827, -122.06)))
    private val course = Course(9L, "Snapshot Course", listOf(hole, hole.copy(ref = 2)))

    @Test
    fun aRoundSurvivesASaveAndRestore() {
        var s = RoundEngine.start(course, 2, "round-1", 100L)
        s = RoundEngine.addShot(s, "driver", ShotRating.Good, tee, 1_000)

        val json = com.maphack.doublebogey.shared.round.RoundSnapshotJson.encode(RoundEngine.snapshot(s))
        val restored = RoundEngine.restore(course, com.maphack.doublebogey.shared.round.RoundSnapshotJson.decode(json))

        assertNotNull(restored)
        assertEquals(s, restored)
    }

    @Test
    fun aSnapshotFromAnotherCourseIsRejected() {
        val snapshot = RoundEngine.snapshot(RoundEngine.start(course, 1, "r", 0L))
        assertNull(RoundEngine.restore(course.copy(osmId = 10L), snapshot))
    }
}
