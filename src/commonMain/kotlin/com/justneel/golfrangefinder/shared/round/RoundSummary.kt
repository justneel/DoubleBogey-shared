package com.justneel.golfrangefinder.shared.round

/** One line that says what a round copy is, for logs and for telling copies apart. */
fun RoundSnapshot.summary(): String =
    "round ${roundId.take(8)} rev ${revisionInfo.revision} by ${revisionInfo.editedBy} hole#$holeIndex scored ${completedHoles.size} " +
        "shots ${shots.size} complete=$complete discarded=$discarded"

/** One line that says what a round is, for logs. */
fun RoundState.summary(): String =
    "round ${roundId.take(8)} rev ${revisionInfo.revision} by ${revisionInfo.editedBy} hole ${currentHole.ref} (#$holeIndex) " +
        "scored ${completedHoles.size} shots ${shots.size} complete=$complete discarded=$discarded"

/** One line that says what a device knows about the player on the hole, for logs. */
fun HoleTracking.summary(): String =
    "position=${position?.let { "%.5f,%.5f".format(it.lat, it.lon) } ?: "none"} pending=${pendingSwings.size} onGreen=$onGreen ballMarked=${ballAt != null}"
