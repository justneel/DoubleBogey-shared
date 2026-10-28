package com.maphack.doublebogey.shared.round

import com.maphack.doublebogey.shared.geo.Geo
import com.maphack.doublebogey.shared.geo.LatLng
import com.maphack.doublebogey.shared.model.Course
import com.maphack.doublebogey.shared.model.Hole
import kotlinx.serialization.Serializable
import kotlin.math.roundToInt

/**
 * A round of golf, as the record of it: the course, the holes in the order they're played, the hole being played with
 * its shots, and the score of each hole already played. It's what the phone and the watch keep in step.
 *
 * It says nothing about where a player is standing or what a device has seen. That is [HoleTracking]. Immutable:
 * [RoundEngine] returns a new state for each change.
 */
data class RoundState(
    val roundId: String,
    val course: Course,
    /** The holes in the order they're played. */
    val holes: List<Hole>,
    val holeIndex: Int = 0,
    /** True when the round is over: the last hole is scored, or the player ended it. */
    val complete: Boolean = false,
    /** Confirmed shots on the current hole. */
    val shots: List<Shot> = emptyList(),
    val completedHoles: List<HoleScore> = emptyList(),
    val startedAtMs: Long = 0L,
    /** The scorecard tee the round is played from. [course] already has each hole's par from it. */
    val teeId: String? = null,
    /** Says which change this state is. Used to decide which copy of a round wins when two devices disagree. */
    val revisionInfo: RevisionInfo = RevisionInfo(),
    /** True when the player ended the round without saving it. Each device then drops the round instead of adding it to its history. */
    val discarded: Boolean = false,
    /** Penalty strokes added so far on the current hole. They're scored with the hole, and start over on the next one. */
    val penaltyStrokes: Int = 0,
    /**
     * Shots added on the current hole with no club and no position (a shot the player took but didn't track). They count as
     * strokes when the hole is scored, and start over on the next hole.
     */
    val untrackedShots: Int = 0,
) {
    val currentHole: Hole get() = holes[holeIndex.coerceAtMost(holes.lastIndex)]
    val nextHole: Hole? get() = holes.getOrNull(holeIndex + 1)

    /** Every confirmed shot of the round so far, on the holes saved and on the one in play. */
    val allShots: List<Shot> get() = completedHoles.flatMap { it.shots } + shots

    /** The stroke number the next confirmed shot will get. */
    val nextStrokeNumber: Int get() = shots.size + 1
    val puttSuggestion: Int get() = PuttSuggester.suggest(completedHoles)
}

/**
 * Everything in a [RoundState] except the course, which is large and unchanged. Saved while a round is
 * in progress, so the round survives the app being closed by the system, and sent to the other device.
 */
@Serializable
data class RoundSnapshot(
    val roundId: String,
    val courseId: Long,
    val startingHole: Int,
    val holeIndex: Int,
    val complete: Boolean,
    val shots: List<Shot>,
    val completedHoles: List<HoleScore>,
    val startedAtMs: Long,
    val revisionInfo: RevisionInfo = RevisionInfo(),
    val teeId: String? = null,
    val discarded: Boolean = false,
    val penaltyStrokes: Int = 0,
    val untrackedShots: Int = 0,
)

/**
 * The rules of a round: starting it, adding and removing shots, scoring a hole, moving on, and ending it. They are
 * about the game only. What a device knows about the player, such as where they stand, is [HoleTracker]'s.
 * All functions are pure so they can be tested without a device.
 */
object RoundEngine {
    fun snapshot(state: RoundState): RoundSnapshot = RoundSnapshot(
        roundId = state.roundId,
        courseId = state.course.osmId,
        startingHole = state.holes.first().ref,
        holeIndex = state.holeIndex,
        complete = state.complete,
        shots = state.shots,
        completedHoles = state.completedHoles,
        startedAtMs = state.startedAtMs,
        revisionInfo = state.revisionInfo,
        teeId = state.teeId,
        discarded = state.discarded,
        penaltyStrokes = state.penaltyStrokes,
        untrackedShots = state.untrackedShots,
    )

    /** Rebuilds a round from a snapshot. Returns null if the snapshot doesn't fit the course. */
    fun restore(course: Course, snapshot: RoundSnapshot): RoundState? {
        if (course.osmId != snapshot.courseId) return null
        val course = course.withTee(snapshot.teeId)
        val holes = HoleSequence.order(course, snapshot.startingHole)
        if (snapshot.holeIndex !in holes.indices) return null
        return RoundState(
            roundId = snapshot.roundId,
            course = course,
            holes = holes,
            holeIndex = snapshot.holeIndex,
            complete = snapshot.complete,
            shots = snapshot.shots,
            completedHoles = snapshot.completedHoles,
            startedAtMs = snapshot.startedAtMs,
            teeId = snapshot.teeId,
            revisionInfo = snapshot.revisionInfo,
            discarded = snapshot.discarded,
            penaltyStrokes = snapshot.penaltyStrokes,
            untrackedShots = snapshot.untrackedShots,
        )
    }

    /** Starts a round. With a [teeId], each hole's par is the par from that tee. */
    fun start(course: Course, startingHole: Int, roundId: String, nowMs: Long, teeId: String? = null): RoundState {
        val played = course.withTee(teeId)
        val holes = HoleSequence.order(played, startingHole)
        require(holes.isNotEmpty()) { "Course has no holes" }
        val validTee = teeId?.takeIf { id -> course.scorecard?.tees?.any { it.id == id } == true }
        return RoundState(roundId = roundId, course = played, holes = holes, startedAtMs = nowMs, teeId = validTee)
    }

    /**
     * Adds a shot with its club to the hole being played, hit from [position]. It comes after the shots already taken.
     * A shot's distance is set separately, once the end of it is known: see [withLastShotEnd].
     */
    fun addShot(state: RoundState, clubId: String, rating: ShotRating, position: LatLng, timestampMs: Long, swingId: String? = null): RoundState {
        if (state.complete) return state
        val shot = Shot(
            holeRef = state.currentHole.ref,
            strokeNumber = state.nextStrokeNumber,
            clubId = clubId,
            rating = rating,
            from = position,
            timestampMs = timestampMs,
            swingId = swingId,
        )
        return state.copy(shots = state.shots + shot)
    }

    /** Removes the confirmed shot with [strokeNumber], for a swing that wasn't a shot. The shots after it move up a number. */
    fun deleteShot(state: RoundState, strokeNumber: Int): RoundState {
        if (state.shots.none { it.strokeNumber == strokeNumber }) return state
        val kept = state.shots.filterNot { it.strokeNumber == strokeNumber }
            .mapIndexed { i, shot -> shot.copy(strokeNumber = i + 1) }
        return state.copy(shots = kept)
    }

    /**
     * Sets each shot's distance: how far it is from the start of the next shot. The last shot has no next shot, so
     * its distance is how far it is from [lastShotEnd], or unknown when that is null.
     */
    fun withLastShotEnd(state: RoundState, lastShotEnd: LatLng?): RoundState {
        val updated = state.shots.mapIndexed { i, shot ->
            val nextStart = state.shots.getOrNull(i + 1)?.from ?: lastShotEnd
            val hole = state.currentHole
            shot.copy(
                distanceYards = nextStart?.let { Geo.distanceYards(shot.from, it).roundToInt() },
                to = nextStart,
                heightChangeMeters = nextStart?.let { end -> hole.groundHeightAt(end)?.let { up -> hole.groundHeightAt(shot.from)?.let { up - it } } },
            )
        }
        return if (updated == state.shots) state else state.copy(shots = updated)
    }

    /**
     * Adds [count] penalty strokes to the hole being played. They come on top of the shots, and are scored with the hole. A
     * negative [count] takes some off, down to none.
     */
    fun addPenaltyStrokes(state: RoundState, count: Int): RoundState {
        if (state.complete) return state
        return state.copy(penaltyStrokes = (state.penaltyStrokes + count).coerceIn(0, MAX_PENALTY_STROKES))
    }

    /**
     * Adds a shot with no club and no position to the hole being played, for a shot the player took but didn't track. It counts
     * as a stroke when the hole is scored. It isn't in [RoundState.shots], so nothing else sees it.
     */
    fun addUntrackedShot(state: RoundState): RoundState {
        if (state.complete || state.untrackedShots >= MAX_UNTRACKED_SHOTS) return state
        return state.copy(untrackedShots = state.untrackedShots + 1)
    }

    /** The most untracked shots a hole takes. */
    const val MAX_UNTRACKED_SHOTS = 20

    /** The most penalty strokes a hole takes. */
    const val MAX_PENALTY_STROKES = 9

    /**
     * Scores the hole with [putts] putts. The penalty strokes are the ones added so far, unless [penalties] says how many there
     * are in all, which is what a player who sets them on the screen that saves the hole means. [strokeAdjustment] is how many
     * shots to count beyond the recorded ones, which is the untracked shots added so far unless the screen that saves the hole
     * says otherwise (it starts from them, so what it says already includes them).
     */
    fun finishHole(state: RoundState, putts: Int, strokeAdjustment: Int? = null, penalties: Int? = null): RoundState {
        if (state.complete) return state
        // The count of shots to the green can't go below zero, however many strokes are taken off.
        val adjustment = (strokeAdjustment ?: state.untrackedShots).coerceAtLeast(-state.shots.size)
        val score = HoleScore(
            state.currentHole.ref, state.shots, putts.coerceAtLeast(0),
            par = state.currentHole.par, strokeAdjustment = adjustment,
            penalties = (penalties ?: state.penaltyStrokes).coerceIn(0, MAX_PENALTY_STROKES),
        )
        val completed = state.completedHoles + score
        // The next hole starts as soon as this one is scored.
        // It is the next hole after this one without a score, so a hole the player went back to doesn't send the round backward.
        val scored = completed.map { it.holeRef }.toSet()
        val nextIndex = (state.holeIndex + 1..state.holes.lastIndex).firstOrNull { state.holes[it].ref !in scored }
        return if (nextIndex == null) {
            state.copy(completedHoles = completed, shots = emptyList(), penaltyStrokes = 0, untrackedShots = 0, complete = true)
        } else {
            state.copy(completedHoles = completed, holeIndex = nextIndex, shots = emptyList(), penaltyStrokes = 0, untrackedShots = 0)
        }
    }

    /**
     * Moves the round on to [holeRef], for a player who is on a later hole than the round thinks, such as one who didn't
     * score the hole they just left. The holes in between stay unscored, and the hole being left loses any shots it
     * had, since the player didn't finish it. It only moves forward: a hole at or before the current one, or one that
     * isn't in the round, leaves the round as it is. To change the score of an earlier hole, use [editHoleScore].
     */
    fun goToHole(state: RoundState, holeRef: Int): RoundState {
        val index = state.holes.indexOfFirst { it.ref == holeRef }
        if (state.complete || index <= state.holeIndex) return state
        return state.copy(holeIndex = index, shots = emptyList(), penaltyStrokes = 0, untrackedShots = 0)
    }

    /**
     * Sets the score of [holeRef] to [shotCount] shots and [putts] putts, replacing the score it has or adding one it
     * doesn't. For a hole other than the one being played, the player fixes a score or enters one that was skipped, and
     * the round doesn't move. For the hole being played, it saves the hole from wherever the player is, like [finishHole]
     * with [shotCount] strokes before putts. A hole that already has recorded shots keeps them, with the difference
     * to [shotCount] kept as strokes without a shot.
     */
    fun editHoleScore(state: RoundState, holeRef: Int, shotCount: Int, putts: Int, penalties: Int? = null): RoundState {
        val hole = state.holes.firstOrNull { it.ref == holeRef } ?: return state
        if (hole.ref == state.currentHole.ref && !state.complete) {
            // The hole in play is scored from wherever the player is, the same as saving it on the green.
            return finishHole(state, putts, strokeAdjustment = shotCount - state.shots.size, penalties = penalties)
        }
        val saved = state.completedHoles.firstOrNull { it.holeRef == holeRef }
        val shots = saved?.shots.orEmpty()
        val count = shotCount.coerceAtLeast(0)
        // A score fixed without saying anything about penalties keeps the ones the hole has.
        val score = HoleScore(
            holeRef, shots, putts.coerceAtLeast(0), par = hole.par, strokeAdjustment = count - shots.size,
            penalties = (penalties ?: saved?.penalties ?: 0).coerceIn(0, MAX_PENALTY_STROKES),
        )
        val order = state.holes.map { it.ref }
        val completed = (state.completedHoles.filterNot { it.holeRef == holeRef } + score).sortedBy { order.indexOf(it.holeRef) }
        return state.copy(completedHoles = completed)
    }

    /** Ends the round before the last hole. Holes already scored are kept. The hole in progress isn't scored. */
    fun endRound(state: RoundState): RoundState {
        if (state.complete) return state
        return state.copy(complete = true)
    }

    /** Ends the round and marks it to be dropped rather than saved. A round that is already over stays as it is. */
    fun discardRound(state: RoundState): RoundState {
        if (state.complete) return state
        return endRound(state).copy(discarded = true)
    }

    fun toRound(state: RoundState, finishedAtMs: Long?): Round {
        val card = state.course.scorecard
        val tee = card?.tees?.firstOrNull { it.id == state.teeId }
        return Round(
            id = state.roundId,
            courseId = state.course.osmId,
            courseName = state.course.name,
            startedAtMs = state.startedAtMs,
            finishedAtMs = finishedAtMs,
            holes = state.completedHoles,
            teeId = state.teeId,
            courseHoleCount = card?.holes?.size ?: Round.DEFAULT_COURSE_HOLES,
            teeRating = tee?.let { card.loopRating(it.id) },
            teeSlope = tee?.slope,
        )
    }
}
