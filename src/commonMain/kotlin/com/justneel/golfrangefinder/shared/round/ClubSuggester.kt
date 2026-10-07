package com.justneel.golfrangefinder.shared.round

import com.justneel.golfrangefinder.shared.club.Club
import com.justneel.golfrangefinder.shared.club.ClubBag
import com.justneel.golfrangefinder.shared.club.ClubCatalog
import kotlin.math.abs

/** Picks the club to preselect when the player confirms a shot. */
object ClubSuggester {
    /** From a bunker or this close to one, in meters, the sand wedge can be suggested. */
    const val NEAR_BUNKER_METERS = 10.0

    /**
     * Returns the club whose good-hit average (or typical carry, if the player has no good hits with it)
     * is closest to [distanceYards]. Thumbs-down shots never count toward a club's distance.
     *
     * Only the first shot on a hole ([firstShotOfHole]) can suggest the driver, however far the player is from the green.
     * The putter is never suggested: putts are counted, not tracked. The sand wedge is only suggested from a bunker or
     * close to one ([nearBunker]).
     */
    fun suggest(bag: ClubBag, stats: Map<String, ClubStats>, distanceYards: Int, firstShotOfHole: Boolean, nearBunker: Boolean): Club? =
        bag.clubs.filter {
            it.id != ClubCatalog.PUTTER_ID &&
                (firstShotOfHole || it.id != ClubCatalog.DRIVER_ID) &&
                (nearBunker || it.id != ClubCatalog.SAND_WEDGE_ID)
        }.minByOrNull { club ->
            val expected = stats[club.id]?.goodAverageYards ?: club.typicalCarryYards
            abs(expected - distanceYards)
        }
}
