package com.justneel.golfrangefinder.shared.round

import com.justneel.golfrangefinder.shared.geo.Geo
import com.justneel.golfrangefinder.shared.geo.LatLng
import com.justneel.golfrangefinder.shared.model.Course
import com.justneel.golfrangefinder.shared.model.Hole
import com.justneel.golfrangefinder.shared.scene.WalkLayout
import kotlinx.serialization.Serializable
import kotlin.math.roundToInt

@Serializable
enum class HolePhase {
    /** On the tee or the way to the green. Swings are tracked. */
    Playing,

    /** On the green. The player enters putts. */
    OnGreen,

    /** Every hole is scored. */
    RoundComplete,
}

/** Everything the round knows. Immutable: [RoundEngine] returns a new state for each change. */
data class RoundState(
    val roundId: String,
    val course: Course,
    /** The holes in the order they're played. */
    val holes: List<Hole>,
    val holeIndex: Int = 0,
    val phase: HolePhase = HolePhase.Playing,
    /** Confirmed shots on the current hole. */
    val shots: List<Shot> = emptyList(),
    /** Detected swings waiting for the player to confirm, oldest first. */
    val pendingSwings: List<PendingSwing> = emptyList(),
    val completedHoles: List<HoleScore> = emptyList(),
    val position: LatLng? = null,
    /** Where the player first stood on the green. Used to measure the last shot. */
    val greenEntry: LatLng? = null,
    val startedAtMs: Long = 0L,
    /** The scorecard tee the round is played from. [course] already has each hole's par from it. */
    val teeId: String? = null,
    /** Says which change this state is. Used to decide which copy of a round wins when two devices disagree. */
    val revisionInfo: RevisionInfo = RevisionInfo(),
    /** True when the player ended the round without saving it. Each device then drops the round instead of adding it to its history. */
    val discarded: Boolean = false,
) {
    val currentHole: Hole get() = holes[holeIndex.coerceAtMost(holes.lastIndex)]
    val nextHole: Hole? get() = holes.getOrNull(holeIndex + 1)

    /** The stroke number the next confirmed shot will get. */
    val nextStrokeNumber: Int get() = shots.size + 1
    val puttSuggestion: Int get() = PuttSuggester.suggest(completedHoles)
}

/**
 * Everything in a [RoundState] except the course, which is large and unchanged. Saved while a round is
 * in progress, so the round survives the app being closed by the system.
 */
@Serializable
data class RoundSnapshot(
    val roundId: String,
    val courseId: Long,
    val startingHole: Int,
    val holeIndex: Int,
    val phase: HolePhase,
    val shots: List<Shot>,
    val pendingSwings: List<PendingSwing>,
    val completedHoles: List<HoleScore>,
    val greenEntry: LatLng?,
    val startedAtMs: Long,
    val revisionInfo: RevisionInfo = RevisionInfo(),
    val teeId: String? = null,
    val discarded: Boolean = false,
)

/**
 * The rules of a round: what happens when the player moves, swings, confirms a shot, or finishes a hole.
 * All functions are pure so they can be tested without a device.
 */
object RoundEngine {
    fun snapshot(state: RoundState): RoundSnapshot = RoundSnapshot(
        roundId = state.roundId,
        courseId = state.course.osmId,
        startingHole = state.holes.first().ref,
        holeIndex = state.holeIndex,
        phase = state.phase,
        shots = state.shots,
        pendingSwings = state.pendingSwings,
        completedHoles = state.completedHoles,
        greenEntry = state.greenEntry,
        startedAtMs = state.startedAtMs,
        revisionInfo = state.revisionInfo,
        teeId = state.teeId,
        discarded = state.discarded,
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
            phase = snapshot.phase,
            shots = snapshot.shots,
            pendingSwings = snapshot.pendingSwings,
            completedHoles = snapshot.completedHoles,
            greenEntry = snapshot.greenEntry,
            startedAtMs = snapshot.startedAtMs,
            teeId = snapshot.teeId,
            revisionInfo = snapshot.revisionInfo,
            discarded = snapshot.discarded,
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

    /** Records the player's position. Moves to [HolePhase.OnGreen] when the player reaches the green after hitting at least one shot. */
    fun onPosition(state: RoundState, position: LatLng): RoundState {
        val moved = state.copy(position = position)
        val reachedGreen = state.phase == HolePhase.Playing &&
            (state.shots.isNotEmpty() || state.pendingSwings.isNotEmpty()) &&
            state.currentHole.isOnGreen(position)
        return if (reachedGreen) enterGreen(moved, position) else moved
    }

    /** Moves to the green by hand, for holes where the green isn't mapped or GPS missed it. */
    fun markOnGreen(state: RoundState): RoundState {
        if (state.phase != HolePhase.Playing) return state
        val here = state.position ?: state.currentHole.line.last()
        return enterGreen(state, here)
    }

    /**
     * Queues a detected swing for confirmation. Swings on the green are ignored, because putts are counted instead.
     */
    fun onSwingDetected(state: RoundState, position: LatLng, timestampMs: Long): RoundState {
        if (state.phase != HolePhase.Playing) return state
        return recomputeDistances(state.copy(pendingSwings = state.pendingSwings + PendingSwing(position, timestampMs)))
    }

    /**
     * Adds a swing the watch missed, at the player's current position. It goes to the front of the queue, because the
     * player added it to confirm it now. Swings that were set aside earlier wait behind it, so the club suggestion
     * is for where the player is standing, not for an old swing from somewhere else on the hole.
     */
    fun addManualShot(state: RoundState, timestampMs: Long): RoundState {
        if (state.phase != HolePhase.Playing) return state
        val here = state.position ?: return state
        return recomputeDistances(state.copy(pendingSwings = listOf(PendingSwing(here, timestampMs)) + state.pendingSwings))
    }

    /** Confirms the oldest pending swing as a shot. */
    fun confirmShot(state: RoundState, clubId: String, rating: ShotRating): RoundState {
        val swing = state.pendingSwings.firstOrNull() ?: return state
        val shot = Shot(
            holeRef = state.currentHole.ref,
            strokeNumber = state.nextStrokeNumber,
            clubId = clubId,
            rating = rating,
            from = swing.position,
            timestampMs = swing.timestampMs,
        )
        return recomputeDistances(state.copy(shots = state.shots + shot, pendingSwings = state.pendingSwings.drop(1)))
    }

    /** Drops the oldest pending swing, for practice swings. */
    fun discardPending(state: RoundState): RoundState =
        recomputeDistances(state.copy(pendingSwings = state.pendingSwings.drop(1)))

    /** Scores the hole with [putts] putts. */
    fun finishHole(state: RoundState, putts: Int, strokeAdjustment: Int = 0): RoundState {
        if (state.phase != HolePhase.Playing && state.phase != HolePhase.OnGreen) return state
        // The count of shots to the green can't go below zero, however many strokes are taken off.
        val adjustment = strokeAdjustment.coerceAtLeast(-state.shots.size)
        val score = HoleScore(
            state.currentHole.ref, state.shots, putts.coerceAtLeast(0),
            par = state.currentHole.effectivePar, strokeAdjustment = adjustment,
        )
        val completed = state.completedHoles + score
        val last = state.holeIndex >= state.holes.lastIndex
        // The next hole starts as soon as this one is scored. Until the player gets to its tee, [isWalkingToTee] is true.
        return if (last) {
            state.copy(completedHoles = completed, shots = emptyList(), pendingSwings = emptyList(), greenEntry = null, phase = HolePhase.RoundComplete)
        } else {
            state.copy(
                completedHoles = completed,
                holeIndex = state.holeIndex + 1,
                phase = HolePhase.Playing,
                shots = emptyList(),
                pendingSwings = emptyList(),
                greenEntry = null,
            )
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
        if (state.phase == HolePhase.RoundComplete || index <= state.holeIndex) return state
        return state.copy(holeIndex = index, phase = HolePhase.Playing, shots = emptyList(), pendingSwings = emptyList(), greenEntry = null)
    }

    /**
     * Sets the score of [holeRef] to [shotCount] shots and [putts] putts, replacing the score it has or adding one it
     * doesn't. It's for a hole other than the one being played, so the player can fix a score or enter one that was
     * skipped, and it doesn't move the round. A hole that already has recorded shots keeps them, with the difference
     * to [shotCount] kept as strokes without a shot.
     */
    fun editHoleScore(state: RoundState, holeRef: Int, shotCount: Int, putts: Int): RoundState {
        val hole = state.holes.firstOrNull { it.ref == holeRef } ?: return state
        if (hole.ref == state.currentHole.ref && state.phase != HolePhase.RoundComplete) return state
        val shots = state.completedHoles.firstOrNull { it.holeRef == holeRef }?.shots.orEmpty()
        val count = shotCount.coerceAtLeast(0)
        val score = HoleScore(holeRef, shots, putts.coerceAtLeast(0), par = hole.effectivePar, strokeAdjustment = count - shots.size)
        val order = state.holes.map { it.ref }
        val completed = (state.completedHoles.filterNot { it.holeRef == holeRef } + score).sortedBy { order.indexOf(it.holeRef) }
        return state.copy(completedHoles = completed)
    }

    /**
     * Ends the round before the last hole. Holes already scored are kept. The hole in progress isn't scored,
     * and its detected swings are dropped.
     */
    fun endRound(state: RoundState): RoundState {
        if (state.phase == HolePhase.RoundComplete) return state
        return state.copy(pendingSwings = emptyList(), phase = HolePhase.RoundComplete)
    }

    /** Ends the round and marks it to be dropped rather than saved. A round that is already over stays as it is. */
    fun discardRound(state: RoundState): RoundState {
        if (state.phase == HolePhase.RoundComplete) return state
        return endRound(state).copy(discarded = true)
    }

    /**
     * True when the hole being played hasn't been started: no shot yet, and the player is farther than
     * [ARRIVE_AT_TEE_METERS] from its tee. The apps then show the way to the tee. It's about where the player is, so it
     * isn't saved with the round, and a device that has seen the player at the tee ignores it for the rest of the hole.
     */
    fun isWalkingToTee(state: RoundState): Boolean {
        val position = state.position ?: return false
        if (state.phase != HolePhase.Playing || state.shots.isNotEmpty() || state.pendingSwings.isNotEmpty()) return false
        return Geo.distanceMeters(position, WalkLayout.teePoint(state.currentHole, position)) > ARRIVE_AT_TEE_METERS
    }

    /** How close to the tee, in meters, counts as being at it. */
    const val ARRIVE_AT_TEE_METERS = 20.0

    fun toRound(state: RoundState, finishedAtMs: Long?): Round = Round(
        id = state.roundId,
        courseId = state.course.osmId,
        courseName = state.course.name,
        startedAtMs = state.startedAtMs,
        finishedAtMs = finishedAtMs,
        holes = state.completedHoles,
        teeId = state.teeId,
    )

    private fun enterGreen(state: RoundState, at: LatLng): RoundState =
        recomputeDistances(state.copy(phase = HolePhase.OnGreen, greenEntry = at))

    /**
     * A shot's distance is how far it is from the start of the next shot. For the last shot, the next
     * start is the next unconfirmed swing, or else where the player reached the green.
     */
    private fun recomputeDistances(state: RoundState): RoundState {
        val updated = state.shots.mapIndexed { i, shot ->
            val nextStart = state.shots.getOrNull(i + 1)?.from
                ?: state.pendingSwings.firstOrNull()?.position
                ?: state.greenEntry
            shot.copy(distanceYards = nextStart?.let { Geo.distanceYards(shot.from, it).roundToInt() })
        }
        return state.copy(shots = updated)
    }
}
