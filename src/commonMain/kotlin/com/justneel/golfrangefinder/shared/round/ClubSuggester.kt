package com.justneel.golfrangefinder.shared.round

import com.justneel.golfrangefinder.shared.club.Club
import com.justneel.golfrangefinder.shared.club.ClubBag
import kotlin.math.abs

/** Picks the club to preselect when the player confirms a shot. */
object ClubSuggester {
    /**
     * Returns the club whose good-hit average (or typical carry, if the player has no good hits with it)
     * is closest to [distanceYards]. Thumbs-down shots never count toward a club's distance.
     */
    fun suggest(bag: ClubBag, stats: Map<String, ClubStats>, distanceYards: Int): Club? =
        bag.clubs.minByOrNull { club ->
            val expected = stats[club.id]?.goodAverageYards ?: club.typicalCarryYards
            abs(expected - distanceYards)
        }
}
