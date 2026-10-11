package com.justneel.golfrangefinder.shared.round

import com.justneel.golfrangefinder.shared.geo.Geo
import com.justneel.golfrangefinder.shared.geo.LatLng
import com.justneel.golfrangefinder.shared.scene.WalkLayout

/**
 * What one device knows about the player on the hole being played, apart from the round itself: where they are, the
 * swings the watch detected that nobody has confirmed, where they first stood on the green, and where they said the
 * last shot ended. Each device tracks its own, and it isn't saved with the round or sent to the other device.
 */
data class HoleTracking(
    val position: LatLng? = null,
    /** Detected swings waiting for the player to confirm, oldest first. */
    val pendingSwings: List<PendingSwing> = emptyList(),
    /** Where the player first stood on the green. Used to measure the last shot. */
    val greenEntry: LatLng? = null,
    /** Where the player said the last shot ended, standing at the ball. It sets that shot's distance in place of [greenEntry]. */
    val ballAt: LatLng? = null,
) {
    /** True once the player has reached the green of this hole, or marked it. The apps then offer to save the hole. */
    val onGreen: Boolean get() = greenEntry != null

    /** The same tracking for a new hole: where the player is carries over, and nothing else does. */
    fun forNextHole() = HoleTracking(position = position)
}

/** A round together with what this device knows about the player on its current hole. */
data class LiveRound(val round: RoundState, val tracking: HoleTracking = HoleTracking())

/**
 * The rules that depend on where the player is and what the device has seen: reaching the green, swings waiting for a
 * club, and the end of the last shot. Each takes a [LiveRound] and returns one, changing the [RoundState] with
 * [RoundEngine] where the game itself changes. Pure functions, like [RoundEngine]'s.
 */
object HoleTracker {
    /** Swings detected this close together, in meters, are one: practice swings before the real one. */
    const val SAME_SPOT_METERS = 3.0

    /** A swing this close to the last shot, within [SHOT_SETTLE_MS] of it, is that shot's follow-through or a practice swing where the ball was. */
    const val SHOT_SETTLE_METERS = 3.0
    const val SHOT_SETTLE_MS = 30_000L

    /** How close to the tee, in meters, counts as being at it. */
    const val ARRIVE_AT_TEE_METERS = 20.0

    /** Records the player's position. Marks the player as on the green when they reach it after hitting at least one shot. */
    fun onPosition(live: LiveRound, position: LatLng): LiveRound {
        val (round, tracking) = live
        val moved = tracking.copy(position = position)
        val reachedGreen = !round.complete && tracking.greenEntry == null &&
            (round.shots.isNotEmpty() || tracking.pendingSwings.isNotEmpty()) &&
            round.currentHole.isOnGreen(position)
        return if (reachedGreen) measured(live.copy(tracking = moved.copy(greenEntry = position))) else live.copy(tracking = moved)
    }

    /** Moves to the green by hand, for holes where the green isn't mapped or GPS missed it. */
    fun markOnGreen(live: LiveRound): LiveRound {
        val (round, tracking) = live
        if (round.complete || tracking.greenEntry != null) return live
        val here = tracking.position ?: round.currentHole.line.last()
        return measured(live.copy(tracking = tracking.copy(greenEntry = here)))
    }

    /**
     * Queues a detected swing for confirmation. It counts for the hole in play, wherever the player is standing, so a
     * shot hit into the next fairway still belongs to the hole being played. A swing on the green is ignored once the
     * player is on it, because putts are counted instead. A swing within [SAME_SPOT_METERS] of the one waiting last
     * replaces it, whatever the time between them, so practice swings and the shot that follows are one pending swing. A swing
     * within [SHOT_SETTLE_METERS] of the last shot, soon after it, is ignored: the ball has left that spot.
     */
    fun onSwingDetected(live: LiveRound, position: LatLng, timestampMs: Long): LiveRound {
        val (round, tracking) = live
        if (round.complete) return live
        if (tracking.onGreen && round.currentHole.isOnGreen(position)) return live
        val lastShot = round.shots.lastOrNull()
        if (lastShot != null && timestampMs - lastShot.timestampMs in 0..SHOT_SETTLE_MS &&
            Geo.distanceMeters(lastShot.from, position) <= SHOT_SETTLE_METERS
        ) return live
        val swing = PendingSwing(position, timestampMs)
        val last = tracking.pendingSwings.lastOrNull()
        val pending = if (last != null && Geo.distanceMeters(last.position, position) <= SAME_SPOT_METERS) {
            tracking.pendingSwings.dropLast(1) + swing
        } else {
            tracking.pendingSwings + swing
        }
        return measured(live.copy(tracking = tracking.copy(pendingSwings = pending)))
    }

    /** Confirms the oldest pending swing as a shot. */
    fun confirmShot(live: LiveRound, clubId: String, rating: ShotRating): LiveRound {
        val swing = live.tracking.pendingSwings.firstOrNull() ?: return live
        val round = RoundEngine.addShot(live.round, clubId, rating, swing.position, swing.timestampMs)
        // The ball the player marked was for the shot before this one.
        return measured(LiveRound(round, live.tracking.copy(pendingSwings = live.tracking.pendingSwings.drop(1), ballAt = null)))
    }

    /** Adds a shot the player hit that no device detected, from where they stood when they chose to add it. */
    fun addShot(live: LiveRound, clubId: String, rating: ShotRating, position: LatLng, timestampMs: Long): LiveRound {
        if (live.round.complete) return live
        val round = RoundEngine.addShot(live.round, clubId, rating, position, timestampMs)
        return measured(LiveRound(round, live.tracking.copy(ballAt = null)))
    }

    /**
     * Says the last shot ended where the player stands, so its distance is measured to the ball and not to where the
     * player first stepped onto the green. It needs a confirmed shot with no swing waiting after it.
     */
    fun markBallHere(live: LiveRound): LiveRound {
        val (round, tracking) = live
        val here = tracking.position ?: return live
        if (round.complete || round.shots.isEmpty() || tracking.pendingSwings.isNotEmpty()) return live
        return measured(live.copy(tracking = tracking.copy(ballAt = here)))
    }

    /** Removes the confirmed shot with [strokeNumber]. The shots after it move up a number. */
    fun deleteShot(live: LiveRound, strokeNumber: Int): LiveRound {
        val round = RoundEngine.deleteShot(live.round, strokeNumber)
        if (round === live.round) return live
        return measured(LiveRound(round, live.tracking.copy(ballAt = live.tracking.ballAt.takeIf { round.shots.isNotEmpty() })))
    }

    /** Removes the swing at [index] in the queue of swings waiting for a club. */
    fun deletePendingSwing(live: LiveRound, index: Int): LiveRound {
        val pending = live.tracking.pendingSwings
        if (index !in pending.indices) return live
        return measured(live.copy(tracking = live.tracking.copy(pendingSwings = pending.filterIndexed { i, _ -> i != index })))
    }

    /** Drops the oldest pending swing, for practice swings. */
    fun discardPending(live: LiveRound): LiveRound = deletePendingSwing(live, 0)

    /** Scores the hole with [putts] putts and moves on to the next one, with nothing tracked yet. */
    fun finishHole(live: LiveRound, putts: Int, strokeAdjustment: Int = 0): LiveRound {
        val round = RoundEngine.finishHole(measured(live).round, putts, strokeAdjustment)
        return LiveRound(round, live.tracking.forNextHole())
    }

    /** Moves the round on to a later hole. See [RoundEngine.goToHole]. */
    fun goToHole(live: LiveRound, holeRef: Int): LiveRound {
        val round = RoundEngine.goToHole(live.round, holeRef)
        return if (round === live.round) live else LiveRound(round, live.tracking.forNextHole())
    }

    /** Sets the score of a hole. For the hole in play it saves the hole. See [RoundEngine.editHoleScore]. */
    fun editHoleScore(live: LiveRound, holeRef: Int, shotCount: Int, putts: Int): LiveRound {
        val round = live.round
        if (holeRef == round.currentHole.ref && !round.complete) {
            return finishHole(live, putts, strokeAdjustment = shotCount - round.shots.size)
        }
        return live.copy(round = RoundEngine.editHoleScore(round, holeRef, shotCount, putts))
    }

    /** Ends the round. The swings waiting for a club are dropped. */
    fun endRound(live: LiveRound): LiveRound =
        if (live.round.complete) live else LiveRound(RoundEngine.endRound(live.round), live.tracking.copy(pendingSwings = emptyList()))

    /** Ends the round and marks it to be dropped rather than saved. */
    fun discardRound(live: LiveRound): LiveRound =
        if (live.round.complete) live else LiveRound(RoundEngine.discardRound(live.round), live.tracking.copy(pendingSwings = emptyList()))

    /**
     * True when the hole being played hasn't been started: no shot yet, and the player is farther than
     * [ARRIVE_AT_TEE_METERS] from its tee. The apps then show the way to the tee. A device that has seen the player at the
     * tee ignores it for the rest of the hole.
     */
    fun isWalkingToTee(live: LiveRound): Boolean {
        val (round, tracking) = live
        val position = tracking.position ?: return false
        if (round.complete || tracking.onGreen || round.shots.isNotEmpty() || tracking.pendingSwings.isNotEmpty()) return false
        return Geo.distanceMeters(position, WalkLayout.teePoint(round.currentHole, position)) > ARRIVE_AT_TEE_METERS
    }

    /**
     * Sets the distance of the last shot from where it ended: the swing waiting after it, or where the player said the
     * ball is, or where they first stood on the green.
     */
    private fun measured(live: LiveRound): LiveRound {
        val tracking = live.tracking
        val end = tracking.pendingSwings.firstOrNull()?.position ?: tracking.ballAt ?: tracking.greenEntry
        return live.copy(round = RoundEngine.withLastShotEnd(live.round, end))
    }
}
