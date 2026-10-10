package com.justneel.golfrangefinder.shared

import com.justneel.golfrangefinder.shared.geo.LatLng
import com.justneel.golfrangefinder.shared.model.Course
import com.justneel.golfrangefinder.shared.model.Hole
import com.justneel.golfrangefinder.shared.round.Device
import com.justneel.golfrangefinder.shared.round.HoleScore
import com.justneel.golfrangefinder.shared.round.HoleTracker
import com.justneel.golfrangefinder.shared.round.LiveRound
import com.justneel.golfrangefinder.shared.round.RoundEngine
import com.justneel.golfrangefinder.shared.round.RoundMerge
import com.justneel.golfrangefinder.shared.round.RoundSnapshot
import com.justneel.golfrangefinder.shared.round.RevisionInfo
import com.justneel.golfrangefinder.shared.round.RoundSnapshotJson
import com.justneel.golfrangefinder.shared.round.ShotRating
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue
import kotlin.test.assertFailsWith
import kotlin.test.assertNotNull
import kotlin.test.assertSame

class RoundMergeTest {
    private val tee = LatLng(37.98, -122.06)
    private fun north(p: LatLng, meters: Double) = LatLng(p.lat + meters / 111_195.0, p.lon)

    private fun hole(ref: Int): Hole {
        val green = north(tee, 300.0)
        return Hole(
            ref = ref,
            line = listOf(tee, green),
            green = listOf(
                green.copy(lon = green.lon - 0.0001), green.copy(lon = green.lon + 0.0001),
                north(green, 15.0).copy(lon = green.lon + 0.0001), north(green, 15.0).copy(lon = green.lon - 0.0001),
            ),
        )
    }

    private val course = Course(1, "Test", listOf(hole(1), hole(2), hole(3)))

    private fun snapshot(
        holeIndex: Int = 0,
        scored: Int = 0,
        complete: Boolean = false,
        revisionInfo: RevisionInfo = RevisionInfo(),
        roundId: String = "r1",
    ) = RoundSnapshot(
        roundId = roundId,
        courseId = course.osmId,
        startingHole = 1,
        holeIndex = holeIndex,
        complete = complete,
        shots = emptyList(),
        completedHoles = List(scored) { HoleScore(it + 1, emptyList(), putts = 2) },
        startedAtMs = 0L,
        revisionInfo = revisionInfo,
    )

    private fun assertEitherOrder(expected: RoundSnapshot, a: RoundSnapshot, b: RoundSnapshot) {
        assertSame(expected, RoundMerge.merge(a, b), "merge(a, b)")
        assertSame(expected, RoundMerge.merge(b, a), "merge(b, a)")
    }

    @Test
    fun theCopyOnALaterHoleWinsEvenWithALowerRevision() {
        val watch = snapshot(holeIndex = 3, revisionInfo = RevisionInfo(revision = 20, updatedAtMs = 1_000, editedBy = Device.Watch))
        val phone = snapshot(holeIndex = 2, revisionInfo = RevisionInfo(revision = 90, updatedAtMs = 9_000, editedBy = Device.Phone))
        assertEitherOrder(watch, watch, phone)
    }

    @Test
    fun moreHolesScoredOnTheSameHoleWins() {
        val playing = snapshot(revisionInfo = RevisionInfo(revision = 9))
        val moreScored = snapshot(scored = 1, revisionInfo = RevisionInfo(revision = 1))
        assertEitherOrder(moreScored, playing, moreScored)
    }

    @Test
    fun aFinishedRoundBeatsACopyThatIsStillBeingPlayed() {
        val ended = snapshot(holeIndex = 1, complete = true)
        val playing = snapshot(holeIndex = 4, revisionInfo = RevisionInfo(revision = 99))
        assertEitherOrder(ended, ended, playing)
    }

    @Test
    fun atTheSamePointTheHigherRevisionWins() {
        val older = snapshot(revisionInfo = RevisionInfo(revision = 4, updatedAtMs = 9_000, editedBy = Device.Phone))
        val newer = snapshot(revisionInfo = RevisionInfo(revision = 5, updatedAtMs = 1_000, editedBy = Device.Watch))
        assertEitherOrder(newer, older, newer)
    }

    @Test
    fun withEqualRevisionsTheLaterTimeWins() {
        val earlier = snapshot(revisionInfo = RevisionInfo(revision = 5, updatedAtMs = 1_000, editedBy = Device.Phone))
        val later = snapshot(revisionInfo = RevisionInfo(revision = 5, updatedAtMs = 2_000, editedBy = Device.Watch))
        assertEitherOrder(later, earlier, later)
    }

    @Test
    fun whenEverythingElseMatchesBothDevicesPickTheSameCopy() {
        val phone = snapshot(revisionInfo = RevisionInfo(revision = 5, updatedAtMs = 1_000, editedBy = Device.Phone))
        val watch = snapshot(revisionInfo = RevisionInfo(revision = 5, updatedAtMs = 1_000, editedBy = Device.Watch))
        assertEitherOrder(watch, phone, watch)
    }

    @Test
    fun copiesOfDifferentRoundsCantBeMerged() {
        assertFailsWith<IllegalArgumentException> { RoundMerge.merge(snapshot(roundId = "a"), snapshot(roundId = "b")) }
    }

    @Test
    fun revisedRaisesTheRevisionAboveEverythingSeen() {
        val state = RoundEngine.start(course, 1, "r1", 0L)
        val first = RoundMerge.revised(state, Device.Watch, nowMs = 100L)
        assertEquals(RevisionInfo(revision = 1, updatedAtMs = 100L, editedBy = Device.Watch), first.revisionInfo)

        val second = RoundMerge.revised(first, Device.Watch, nowMs = 200L)
        assertEquals(2, second.revisionInfo.revision)

        val afterSeeingTheOtherDevice = RoundMerge.revised(second, Device.Watch, nowMs = 300L, seenRevision = 10)
        assertEquals(RevisionInfo(revision = 11, updatedAtMs = 300L, editedBy = Device.Watch), afterSeeingTheOtherDevice.revisionInfo)
    }

    @Test
    fun applyRemoteKeepsTheLocalRoundWhenItWins() {
        val local = RoundMerge.revised(RoundEngine.start(course, 1, "r1", 0L), Device.Phone, nowMs = 100L, seenRevision = 5)
        val remote = RoundEngine.snapshot(RoundMerge.revised(RoundEngine.start(course, 1, "r1", 0L), Device.Watch, nowMs = 50L))
        assertSame(local, RoundMerge.applyRemote(local, remote))
    }

    @Test
    fun applyRemoteTakesTheRemoteRoundWhenItWins() {
        val local = RoundEngine.start(course, 1, "r1", 0L)
        val withShot = RoundEngine.addShot(local, "driver", ShotRating.Good, tee, 1_000L)
        val remote = RoundEngine.snapshot(RoundMerge.revised(withShot, Device.Watch, nowMs = 2_000L))

        val merged = RoundMerge.applyRemote(local, remote)

        assertEquals(1, merged.shots.size)
        assertEquals(remote.revisionInfo, merged.revisionInfo)
    }

    @Test
    fun applyRemoteIgnoresACopyThatDoesntFitTheCourse() {
        val local = RoundEngine.start(course, 1, "r1", 0L)
        val remote = snapshot(holeIndex = 99, revisionInfo = RevisionInfo(revision = 7))
        assertSame(local, RoundMerge.applyRemote(local, remote))
    }

    @Test
    fun theRevisionInfoSurvivesSavingAndLoading() {
        val state = RoundMerge.revised(RoundEngine.start(course, 1, "r1", 0L), Device.Phone, nowMs = 500L, seenRevision = 3)
        val restored = RoundEngine.restore(course, RoundSnapshotJson.decode(RoundSnapshotJson.encode(RoundEngine.snapshot(state))))
        assertNotNull(restored)
        assertEquals(RevisionInfo(revision = 4, updatedAtMs = 500L, editedBy = Device.Phone), restored.revisionInfo)
    }

    @Test
    fun aChangeThatOnlyMovesThePlayerLeavesTheRoundAsItWas() {
        val before = RoundMerge.revised(RoundEngine.start(course, 1, "r1", 0L), Device.Watch, nowMs = 100L)
        val after = HoleTracker.onPosition(LiveRound(before), tee).round
        val result = RoundMerge.revisedIfChanged(before, after, Device.Watch, nowMs = 200L)
        assertSame(before, after)
        assertEquals(before.revisionInfo, result.revisionInfo)
    }

    @Test
    fun aChangeToTheRoundIsANewRevision() {
        val before = RoundMerge.revised(RoundEngine.start(course, 1, "r1", 0L), Device.Phone, nowMs = 100L)
        val after = RoundEngine.addShot(before, "driver", ShotRating.Good, tee, 150L)
        val result = RoundMerge.revisedIfChanged(before, after, Device.Phone, nowMs = 200L, seenRevision = 7)
        assertEquals(RevisionInfo(revision = 8, updatedAtMs = 200L, editedBy = Device.Phone), result.revisionInfo)
        assertEquals(1, result.shots.size)
    }

    @Test
    fun endingTheRoundEarlyKeepsScoredHolesAndDropsTheSwingsWaiting() {
        val atTheGreen = HoleTracker.markOnGreen(HoleTracker.onPosition(LiveRound(RoundEngine.start(course, 1, "r1", 0L)), tee))
        val scored = HoleTracker.finishHole(atTheGreen, putts = 2)
            .let { HoleTracker.onSwingDetected(it, tee, 500L) }

        val ended = HoleTracker.endRound(scored)

        assertTrue(ended.round.complete)
        assertEquals(listOf(1), ended.round.completedHoles.map { it.holeRef })
        assertEquals(emptyList(), ended.tracking.pendingSwings)
        assertEquals(1, RoundEngine.toRound(ended.round, finishedAtMs = 1L).holes.size)
        assertSame(ended, HoleTracker.endRound(ended))
    }

    /** The same course with a par on each hole, as a scorecard gives it. */
    private val parredCourse = Course(1, "Test", listOf(hole(1).copy(par = 4), hole(2).copy(par = 3), hole(3).copy(par = 5)))

    @Test
    fun aScoredHoleRemembersItsPar() {
        val atTheGreen = HoleTracker.markOnGreen(HoleTracker.onPosition(LiveRound(RoundEngine.start(parredCourse, 1, "r1", 0L)), tee))
        val scored = HoleTracker.finishHole(atTheGreen, putts = 2)

        assertEquals(4, scored.round.completedHoles.single().par)
    }

    @Test
    fun aRoundReadsItsScoreAgainstPar() {
        val started = RoundEngine.start(parredCourse, 1, "r1", 0L)
        val scored = RoundEngine.finishHole(started, putts = 6)

        val round = RoundEngine.toRound(scored, finishedAtMs = 1L)

        assertEquals(6, round.totalStrokes)
        assertEquals(4, round.totalPar)
        assertEquals(2, round.scoreToPar)
        assertEquals(6, round.totalPutts)
    }

    @Test
    fun aHoleWithAnUnknownParIsScoredWithoutOne() {
        // The course has no scorecard and OSM doesn't tag the par, so the score isn't read against a guess.
        val scored = RoundEngine.finishHole(RoundEngine.start(course, 1, "r1", 0L), putts = 6)

        assertEquals(null, scored.completedHoles.single().par)
        val round = RoundEngine.toRound(scored, finishedAtMs = 1L)
        assertEquals(6, round.totalStrokes)
        assertEquals(null, round.totalPar)
        assertEquals(null, round.scoreToPar)
    }

    @Test
    fun aRoundWithoutKnownParsHasNoScoreAgainstPar() {
        val round = com.justneel.golfrangefinder.shared.round.Round(
            id = "r", courseId = 1L, courseName = null, startedAtMs = 0L,
            holes = listOf(com.justneel.golfrangefinder.shared.round.HoleScore(1, emptyList(), putts = 2)),
        )

        assertEquals(null, round.totalPar)
        assertEquals(null, round.scoreToPar)
    }
}
