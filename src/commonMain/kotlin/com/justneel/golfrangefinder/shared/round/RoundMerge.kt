package com.justneel.golfrangefinder.shared.round

import kotlinx.serialization.Serializable

/**
 * Marks one change to a round, so two devices that each hold a copy can tell which copy is newer.
 *
 * @property revision Counts changes. A device that receives a copy sets its own revision above the copy's before
 * it makes its next change, so a change made after seeing another always has a higher revision.
 * @property updatedAtMs When the change was made, by the clock of the device that made it.
 * @property editedBy The device that made the change.
 */
@Serializable
data class RevisionInfo(
    val revision: Long = 0L,
    val updatedAtMs: Long = 0L,
    val editedBy: Device = Device.Phone,
)

/** The two devices that hold a copy of a round. */
@Serializable
enum class Device { Phone, Watch }

/**
 * Combines the copies of one round that the phone and the watch each keep.
 *
 * The rule is simple on purpose. One copy wins as a whole, and nothing is mixed between copies:
 * 1. The copy that is further along wins. A finished round is furthest. Otherwise it's the later hole, or, on the
 *    same hole, the one that reached the green. If the watch finished a hole while the phone was out of reach, the
 *    phone's edits to that hole don't undo it.
 * 2. If both are at the same point, the higher [RevisionInfo.revision] wins.
 * 3. If the revisions match, the later [RevisionInfo.updatedAtMs] wins.
 * 4. If those match too, the copy edited by the watch wins, so both devices pick the same copy.
 *
 * The cost is that when both devices change the same step of a hole while disconnected, one of the changes is lost.
 */
object RoundMerge {
    /** Which copy of a round to keep. Returns [a] or [b], never a mix. Both must be copies of the same round. */
    fun merge(a: RoundSnapshot, b: RoundSnapshot): RoundSnapshot {
        require(a.roundId == b.roundId) { "Can't merge copies of different rounds: ${a.roundId} and ${b.roundId}" }
        return if (compare(a, b) >= 0) a else b
    }

    /**
     * Takes the other device's copy of the round into [local]. Returns [local] itself if it wins, so callers can tell
     * that nothing changed. If [remote] wins, the result is the remote round, with the player's position kept
     * because a snapshot doesn't carry one. Returns [local] if [remote] doesn't fit the course.
     */
    fun applyRemote(local: RoundState, remote: RoundSnapshot): RoundState {
        val localSnapshot = RoundEngine.snapshot(local)
        if (merge(localSnapshot, remote) === localSnapshot) return local
        val restored = RoundEngine.restore(local.course, remote) ?: return local
        return restored.copy(position = local.position)
    }

    /**
     * Marks [state] as changed by [editedBy] at [nowMs]. Pass the revision of the latest copy seen from the other
     * device as [seenRevision], so this change counts as newer than everything seen so far.
     */
    fun revised(state: RoundState, editedBy: Device, nowMs: Long, seenRevision: Long = 0L): RoundState =
        state.copy(
            revisionInfo = RevisionInfo(
                revision = maxOf(state.revisionInfo.revision, seenRevision) + 1,
                updatedAtMs = nowMs,
                editedBy = editedBy,
            ),
        )

    /**
     * Returns [after], marked as a new change by [editedBy] if it differs from [before] in anything a snapshot keeps.
     * A change that only moves the player, which a snapshot doesn't carry, isn't a new revision, so GPS fixes don't
     * make the devices exchange copies.
     */
    fun revisedIfChanged(before: RoundState, after: RoundState, editedBy: Device, nowMs: Long, seenRevision: Long = 0L): RoundState {
        val unmarked = RevisionInfo()
        val beforeContent = RoundEngine.snapshot(before).copy(revisionInfo = unmarked)
        val afterContent = RoundEngine.snapshot(after).copy(revisionInfo = unmarked)
        return if (beforeContent == afterContent) after else revised(after, editedBy, nowMs, seenRevision)
    }

    /** Positive if [a] wins, negative if [b] wins, zero if they are the same copy. */
    private fun compare(a: RoundSnapshot, b: RoundSnapshot): Int {
        val byProgress = progress(a).compareTo(progress(b))
        if (byProgress != 0) return byProgress
        val byRevision = a.revisionInfo.revision.compareTo(b.revisionInfo.revision)
        if (byRevision != 0) return byRevision
        val byTime = a.revisionInfo.updatedAtMs.compareTo(b.revisionInfo.updatedAtMs)
        if (byTime != 0) return byTime
        return a.revisionInfo.editedBy.compareTo(b.revisionInfo.editedBy)
    }

    /** A finished round wins over any other copy. Otherwise a copy grows with every hole and with reaching the green. */
    private fun progress(snapshot: RoundSnapshot): Int =
        if (snapshot.complete) Int.MAX_VALUE else snapshot.holeIndex * 2 + if (snapshot.greenEntry != null) 1 else 0
}
