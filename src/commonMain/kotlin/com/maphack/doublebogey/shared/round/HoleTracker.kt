package com.maphack.doublebogey.shared.round

import com.maphack.doublebogey.shared.geo.Geo
import com.maphack.doublebogey.shared.geo.LatLng
import com.maphack.doublebogey.shared.scene.WalkLayout
import com.maphack.doublebogey.shared.settings.TrackingTuning
import kotlinx.serialization.Serializable

/**
 * What one device knows about the player on the hole being played, apart from the round itself: where they are, the
 * swings the watch detected that nobody has confirmed, where they first stood on the green, and where they said the
 * last shot ended. Each device tracks its own, and it isn't saved with the round or sent to the other device.
 */
@Serializable
data class HoleTracking(
    val position: LatLng? = null,
    /** Detected swings waiting for the player to confirm, oldest first. */
    val pendingSwings: List<PendingSwing> = emptyList(),
    /** Where the player first stood on the green. Used to measure the last shot. */
    val greenEntry: LatLng? = null,
    /** Where the player said the last shot ended, standing at the ball. It sets that shot's distance in place of [greenEntry]. */
    val ballAt: LatLng? = null,
    /** Where the player turned down the last detected swing as not a shot. Another swing within [TrackingTuning.rejectMoveMeters] of it is ignored. */
    val rejectedAt: LatLng? = null,
    /**
     * True once the player has been within [TrackingTuning.arriveAtTeeMeters] of this hole's tee. It holds for the rest of the hole,
     * so a GPS fix that wanders a little farther doesn't switch swing tracking off or bring back the walk to the tee.
     */
    val atTee: Boolean = false,
) {
    /** True once the player has reached the green of this hole, or marked it. The apps then offer to save the hole. */
    val onGreen: Boolean get() = greenEntry != null

    /** The same tracking for a new hole: where the player is carries over, and nothing else does. */
    fun forNextHole() = HoleTracking(position = position)
}

/** A round together with what this device knows about the player on its current hole. */
data class LiveRound(
    val round: RoundState,
    val tracking: HoleTracking = HoleTracking(),
    /** The limits [HoleTracker] applies. They come from the settings, so they can change mid-round. */
    val tuning: TrackingTuning = TrackingTuning(),
)

/**
 * The rules that depend on where the player is and what the device has seen: reaching the green, swings waiting for a
 * club, and the end of the last shot. Each takes a [LiveRound] and returns one, changing the [RoundState] with
 * [RoundEngine] where the game itself changes. Pure functions, like [RoundEngine]'s.
 */
object HoleTracker {
    /**
     * Records the player's position. Marks the player as on the green when they reach it, within [TrackingTuning.greenReachMeters] of it,
     * whether or not any shot was recorded, since the watch can miss swings.
     * A swing waiting for a club stays however far the player walks: the shot is placed where the swing was detected, so only
     * [TrackingTuning.confirmSeconds] drops it.
     */
    fun onPosition(live: LiveRound, position: LatLng): LiveRound {
        val (round, tracking) = live
        val movedWithoutArrival = tracking.copy(position = position)
        val arrivedAtTee = !round.complete && !tracking.atTee && !tracking.onGreen &&
            WalkLayout.distanceToTeeMeters(round.currentHole, position) <= live.tuning.arriveAtTeeMeters
        val moved = if (arrivedAtTee) movedWithoutArrival.copy(atTee = true) else movedWithoutArrival
        val reachedGreen = !round.complete && live.tuning.greenFromGps && tracking.greenEntry == null && round.currentHole.distanceToGreenMeters(position) <= live.tuning.greenReachMeters
        val next = if (reachedGreen) live.copy(tracking = moved.copy(greenEntry = position)) else live.copy(tracking = moved)
        return if (reachedGreen) measured(next) else next
    }

    /**
     * Says the player is at the tee of the hole in play, for when GPS never puts them within [TrackingTuning.arriveAtTeeMeters] of
     * it, such as on a tee the map doesn't have. It ends the walk to the tee and turns swing tracking on. Does nothing once the hole
     * has a shot, the player is on the green, or they were already at the tee.
     */
    fun markAtTee(live: LiveRound): LiveRound {
        val (round, tracking) = live
        if (round.complete || tracking.atTee || tracking.onGreen || round.shots.isNotEmpty()) return live
        return live.copy(tracking = tracking.copy(atTee = true))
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
     * shot hit into the next fairway still belongs to the hole being played. Only one swing waits at a time: a new swing
     * replaces the one waiting, so the last swing is the one to confirm.
     *
     * A player who has finished tracking or reached the green, and who then swings at the next hole's tee, has moved on
     * without saving the hole. The hole is saved first (see [atTheNextTee]) and the swing counts for the next hole.
     *
     * A swing is ignored when:
     * - the player has finished tracking (said where the ball is, and is putting),
     * - the player is on the green, or still walking to the tee of a hole with no shot yet,
     * - it is within [TrackingTuning.rejectMoveMeters] of where the player turned down the last one, or
     * - it is within [TrackingTuning.settleMeters] of the last shot, soon after it: the ball has left that spot.
     */
    fun onSwingDetected(live: LiveRound, position: LatLng, timestampMs: Long): LiveRound {
        val here = atTheNextTee(live, position)
        if (whyIgnored(here, position, timestampMs) != null) return live
        return measured(here.copy(tracking = here.tracking.copy(pendingSwings = listOf(PendingSwing(position, timestampMs)))))
    }

    /**
     * When the player has finished tracking or is on the green and is now within [TrackingTuning.arriveAtTeeMeters] of the next hole's tee,
     * saves the hole in play with the shots it has and the suggested putts, and moves on to the next hole. The player can fix the
     * score from the holes page. Otherwise returns [live] as it is.
     */
    private fun atTheNextTee(live: LiveRound, position: LatLng): LiveRound {
        val (round, tracking) = live
        if (!live.tuning.saveAtNextTee) return live
        val next = round.nextHole ?: return live
        if (round.complete || (tracking.ballAt == null && !tracking.onGreen)) return live
        if (WalkLayout.distanceToTeeMeters(next, position) > live.tuning.arriveAtTeeMeters) return live
        return finishHole(live, round.puttSuggestion)
    }

    /**
     * Whether the watch's swing sensor needs to run, from where the player is and what they've done. It is off when no swing
     * could start a shot, which saves battery: the round is over, the player is putting or standing on the green, or is still
     * walking to the tee of a hole with no shot yet. A player who is putting or on the green and walks up to the next hole's tee
     * (within [TrackingTuning.arriveAtTeeMeters]) is about to start that hole, so the sensor is back on by then. Without a position
     * it stays on, since nothing says the swing couldn't count. The short-lived reasons to ignore a swing, such as the follow-through
     * of the last shot, don't switch it off.
     */
    fun listensForSwings(live: LiveRound): Boolean {
        val (round, tracking) = live
        if (round.complete) return false
        val position = tracking.position ?: return true
        val finishedOrOnGreen = tracking.ballAt != null || (tracking.onGreen && round.currentHole.isOnGreen(position))
        if (finishedOrOnGreen) {
            val next = round.nextHole ?: return false
            return WalkLayout.distanceToTeeMeters(next, position) <= live.tuning.arriveAtTeeMeters
        }
        return !(round.shots.isEmpty() && !tracking.onGreen && !tracking.atTee &&
            WalkLayout.distanceToTeeMeters(round.currentHole, position) > live.tuning.arriveAtTeeMeters)
    }

    /** Why [onSwingDetected] would ignore a swing at [position], or null when it would queue it. For the debug log. */
    fun whyIgnored(live: LiveRound, position: LatLng, timestampMs: Long): String? {
        val (round, tracking) = atTheNextTee(live, position)
        val tuning = live.tuning
        if (round.complete) return "the round is over"
        if (tracking.ballAt != null) return "the player finished tracking and is putting"
        if (tracking.onGreen && round.currentHole.isOnGreen(position)) return "the player is on the green"
        if (round.shots.isEmpty() && !tracking.onGreen && !tracking.atTee &&
            WalkLayout.distanceToTeeMeters(round.currentHole, position) > live.tuning.arriveAtTeeMeters
        ) return "the player hasn't reached the tee yet"
        if (tracking.rejectedAt?.let { Geo.distanceMeters(it, position) < tuning.rejectMoveMeters } == true) return "the player hasn't moved ${tuning.rejectMoveMeters.toInt()} m since the last swing they turned down"
        val lastShot = round.shots.lastOrNull()
        if (lastShot != null && timestampMs - lastShot.timestampMs in 0..tuning.settleMs &&
            Geo.distanceMeters(lastShot.from, position) <= tuning.settleMeters
        ) return "it is the last shot's follow-through"
        return null
    }

    /**
     * Confirms the swing waiting as a shot. The shot is placed where the swing was detected, whatever the player has done since:
     * one who swung, walked off the tee and only then picked the club still gets the shot at the tee.
     */
    fun confirmShot(live: LiveRound, clubId: String, rating: ShotRating, swingId: String? = null): LiveRound {
        val swing = live.tracking.pendingSwings.firstOrNull() ?: return live
        val round = RoundEngine.addShot(live.round, clubId, rating, swing.position, swing.timestampMs, swingId)
        // The ball the player marked was for the shot before this one.
        return measured(live.copy(round = round, tracking = live.tracking.copy(pendingSwings = live.tracking.pendingSwings.drop(1), ballAt = null, rejectedAt = null)))
    }

    /** Adds a shot the player hit that no device detected, from where they stood when they chose to add it. */
    fun addShot(live: LiveRound, clubId: String, rating: ShotRating, position: LatLng, timestampMs: Long, swingId: String? = null): LiveRound {
        if (live.round.complete) return live
        val round = RoundEngine.addShot(live.round, clubId, rating, position, timestampMs, swingId)
        return measured(live.copy(round = round, tracking = live.tracking.copy(ballAt = null, rejectedAt = null)))
    }

    /**
     * Says the last shot ended where the player stands, so its distance is measured to the ball and not to where the
     * player first stepped onto the green. It needs a confirmed shot with no swing waiting after it. The player is putting
     * now, so it counts as being on the green, which is what offers Save hole.
     */
    fun markBallHere(live: LiveRound): LiveRound {
        val (round, tracking) = live
        val here = tracking.position ?: return live
        if (round.complete || round.shots.isEmpty() || tracking.pendingSwings.isNotEmpty()) return live
        return measured(live.copy(tracking = tracking.copy(ballAt = here, greenEntry = tracking.greenEntry ?: here)))
    }

    /** Removes the confirmed shot with [strokeNumber]. The shots after it move up a number. */
    fun deleteShot(live: LiveRound, strokeNumber: Int): LiveRound {
        val round = RoundEngine.deleteShot(live.round, strokeNumber)
        if (round === live.round) return live
        return measured(live.copy(round = round, tracking = live.tracking.copy(ballAt = live.tracking.ballAt.takeIf { round.shots.isNotEmpty() })))
    }

    /** Removes the swing at [index] in the queue of swings waiting for a club. */
    fun deletePendingSwing(live: LiveRound, index: Int): LiveRound {
        val pending = live.tracking.pendingSwings
        if (index !in pending.indices) return live
        return measured(live.copy(tracking = live.tracking.copy(pendingSwings = pending.filterIndexed { i, _ -> i != index })))
    }

    /**
     * Drops the swing waiting for a club because it wasn't a shot: the player said so, backed out, took too long, or walked away.
     * The player has to move [TrackingTuning.rejectMoveMeters] from where it was before another swing is suggested.
     */
    fun discardPending(live: LiveRound): LiveRound {
        val swing = live.tracking.pendingSwings.firstOrNull() ?: return live
        return measured(live.copy(tracking = live.tracking.copy(pendingSwings = emptyList(), rejectedAt = swing.position)))
    }

    /** Scores the hole with [putts] putts and moves on to the next one, with nothing tracked yet. */
    fun finishHole(live: LiveRound, putts: Int, strokeAdjustment: Int? = null, penalties: Int? = null): LiveRound {
        val round = RoundEngine.finishHole(measured(live).round, putts, strokeAdjustment, penalties)
        return live.copy(round = round, tracking = live.tracking.forNextHole())
    }

    /** Moves the round on to a later hole. See [RoundEngine.goToHole]. */
    fun goToHole(live: LiveRound, holeRef: Int): LiveRound {
        val round = RoundEngine.goToHole(live.round, holeRef)
        return if (round === live.round) live else live.copy(round = round, tracking = live.tracking.forNextHole())
    }

    /** Sets the score of a hole. For the hole in play it saves the hole. See [RoundEngine.editHoleScore]. */
    fun editHoleScore(live: LiveRound, holeRef: Int, shotCount: Int, putts: Int, penalties: Int? = null): LiveRound {
        val round = live.round
        if (holeRef == round.currentHole.ref && !round.complete) {
            return finishHole(live, putts, strokeAdjustment = shotCount - round.shots.size, penalties = penalties)
        }
        return live.copy(round = RoundEngine.editHoleScore(round, holeRef, shotCount, putts, penalties))
    }

    /**
     * Adds a shot with no club and no position to the hole being played. The player is playing the hole, so it also counts as
     * being at the tee. See [RoundEngine.addUntrackedShot].
     */
    fun addUntrackedShot(live: LiveRound): LiveRound {
        val round = RoundEngine.addUntrackedShot(live.round)
        if (round === live.round) return live
        return live.copy(round = round, tracking = live.tracking.copy(atTee = live.tracking.atTee || !live.tracking.onGreen))
    }

    /** Adds penalty strokes to the hole being played. See [RoundEngine.addPenaltyStrokes]. */
    fun addPenaltyStrokes(live: LiveRound, count: Int): LiveRound = live.copy(round = RoundEngine.addPenaltyStrokes(live.round, count))

    /** Ends the round. The swings waiting for a club are dropped. */
    fun endRound(live: LiveRound): LiveRound =
        if (live.round.complete) live else live.copy(round = RoundEngine.endRound(live.round), tracking = live.tracking.copy(pendingSwings = emptyList()))

    /** Ends the round and marks it to be dropped rather than saved. */
    fun discardRound(live: LiveRound): LiveRound =
        if (live.round.complete) live else live.copy(round = RoundEngine.discardRound(live.round), tracking = live.tracking.copy(pendingSwings = emptyList()))

    /**
     * True when the hole being played hasn't been started: no shot yet, and the player is farther than
     * [TrackingTuning.arriveAtTeeMeters] from its tee. The apps then show the way to the tee. A device that has seen the player at the
     * tee ([HoleTracking.atTee]) ignores it for the rest of the hole.
     */
    fun isWalkingToTee(live: LiveRound): Boolean {
        val (round, tracking) = live
        val position = tracking.position ?: return false
        if (round.complete || tracking.onGreen || tracking.atTee || round.shots.isNotEmpty() || tracking.pendingSwings.isNotEmpty()) return false
        return WalkLayout.distanceToTeeMeters(round.currentHole, position) > live.tuning.arriveAtTeeMeters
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
