package com.justneel.golfrangefinder.shared

import com.justneel.golfrangefinder.shared.geo.LatLng
import com.justneel.golfrangefinder.shared.model.Course
import com.justneel.golfrangefinder.shared.model.Hole
import com.justneel.golfrangefinder.shared.round.Device
import com.justneel.golfrangefinder.shared.round.HolePhase
import com.justneel.golfrangefinder.shared.round.RoundEngine
import com.justneel.golfrangefinder.shared.round.RoundMerge
import com.justneel.golfrangefinder.shared.round.RoundSnapshot
import com.justneel.golfrangefinder.shared.round.RevisionInfo
import com.justneel.golfrangefinder.shared.round.RoundSnapshotJson
import com.justneel.golfrangefinder.shared.round.ShotRating
import kotlin.test.Test
import kotlin.test.assertEquals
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
        phase: HolePhase = HolePhase.Playing,
        revisionInfo: RevisionInfo = RevisionInfo(),
        roundId: String = "r1",
    ) = RoundSnapshot(
        roundId = roundId,
        courseId = course.osmId,
        startingHole = 1,
        holeIndex = holeIndex,
        phase = phase,
        shots = emptyList(),
        pendingSwings = emptyList(),
        completedHoles = emptyList(),
        greenEntry = null,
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
    fun aLaterStepOfTheSameHoleWins() {
        val playing = snapshot(phase = HolePhase.Playing, revisionInfo = RevisionInfo(revision = 9))
        val onGreen = snapshot(phase = HolePhase.OnGreen, revisionInfo = RevisionInfo(revision = 1))
        val scored = snapshot(phase = HolePhase.HoleComplete, revisionInfo = RevisionInfo(revision = 1))
        assertEitherOrder(onGreen, playing, onGreen)
        assertEitherOrder(scored, onGreen, scored)
    }

    @Test
    fun theFirstStepOfTheNextHoleBeatsTheLastStepOfThePreviousHole() {
        val scored = snapshot(holeIndex = 0, phase = HolePhase.RoundComplete)
        val nextHole = snapshot(holeIndex = 1, phase = HolePhase.Playing)
        assertEitherOrder(nextHole, scored, nextHole)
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
    fun applyRemoteTakesTheRemoteRoundWhenItWinsAndKeepsThePlayersPosition() {
        val position = tee.copy(lon = tee.lon + 0.0005)
        val local = RoundEngine.onPosition(RoundEngine.start(course, 1, "r1", 0L), position)
        val atTheGreen = RoundEngine.onSwingDetected(local, position, 1_000L)
            .let { RoundEngine.confirmShot(it, "driver", ShotRating.Good) }
            .let { RoundEngine.markOnGreen(it) }
        val remote = RoundEngine.snapshot(RoundMerge.revised(atTheGreen, Device.Watch, nowMs = 2_000L))

        val merged = RoundMerge.applyRemote(local, remote)

        assertEquals(HolePhase.OnGreen, merged.phase)
        assertEquals(1, merged.shots.size)
        assertEquals(position, merged.position)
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
    fun aChangeThatOnlyMovesThePlayerIsNotANewRevision() {
        val before = RoundMerge.revised(RoundEngine.start(course, 1, "r1", 0L), Device.Watch, nowMs = 100L)
        val after = RoundEngine.onPosition(before, tee)
        val result = RoundMerge.revisedIfChanged(before, after, Device.Watch, nowMs = 200L)
        assertEquals(before.revisionInfo, result.revisionInfo)
        assertEquals(tee, result.position)
    }

    @Test
    fun aChangeToTheRoundIsANewRevision() {
        val before = RoundMerge.revised(RoundEngine.start(course, 1, "r1", 0L), Device.Phone, nowMs = 100L)
        val after = RoundEngine.onSwingDetected(before, tee, 150L)
        val result = RoundMerge.revisedIfChanged(before, after, Device.Phone, nowMs = 200L, seenRevision = 7)
        assertEquals(RevisionInfo(revision = 8, updatedAtMs = 200L, editedBy = Device.Phone), result.revisionInfo)
        assertEquals(1, result.pendingSwings.size)
    }

    @Test
    fun endingTheRoundEarlyKeepsScoredHolesAndDropsTheHoleInProgress() {
        val atTheGreen = RoundEngine.markOnGreen(RoundEngine.onPosition(RoundEngine.start(course, 1, "r1", 0L), tee))
        val scored = RoundEngine.advanceToNextHole(RoundEngine.finishHole(atTheGreen, putts = 2))
            .let { RoundEngine.onSwingDetected(it, tee, 500L) }

        val ended = RoundEngine.endRound(scored)

        assertEquals(HolePhase.RoundComplete, ended.phase)
        assertEquals(listOf(1), ended.completedHoles.map { it.holeRef })
        assertEquals(emptyList(), ended.pendingSwings)
        assertEquals(1, RoundEngine.toRound(ended, finishedAtMs = 1L).holes.size)
        assertSame(ended, RoundEngine.endRound(ended))
    }

    @Test
    fun aScoredHoleRemembersItsPar() {
        val atTheGreen = RoundEngine.markOnGreen(RoundEngine.onPosition(RoundEngine.start(course, 1, "r1", 0L), tee))
        val scored = RoundEngine.finishHole(atTheGreen, putts = 2)

        assertEquals(course.holes.first().effectivePar, scored.completedHoles.single().par)
    }

    @Test
    fun aRoundReadsItsScoreAgainstPar() {
        val started = RoundEngine.start(course, 1, "r1", 0L)
        val onTheGreen = RoundEngine.markOnGreen(started)
        val scored = RoundEngine.finishHole(onTheGreen, putts = 6)

        val round = RoundEngine.toRound(scored, finishedAtMs = 1L)

        assertEquals(6, round.totalStrokes)
        assertEquals(course.holes.first().effectivePar, round.totalPar)
        assertEquals(6 - course.holes.first().effectivePar, round.scoreToPar)
        assertEquals(6, round.totalPutts)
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
