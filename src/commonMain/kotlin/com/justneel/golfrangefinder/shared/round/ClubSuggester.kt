package com.justneel.golfrangefinder.shared.round

import com.justneel.golfrangefinder.shared.club.Club
import com.justneel.golfrangefinder.shared.club.ClubBag
import com.justneel.golfrangefinder.shared.club.ClubCatalog
import com.justneel.golfrangefinder.shared.club.Swing
import com.justneel.golfrangefinder.shared.geo.Geo
import com.justneel.golfrangefinder.shared.geo.LatLng
import com.justneel.golfrangefinder.shared.model.Hole
import kotlin.math.abs
import kotlin.math.roundToInt

/** A club and, for a club with swings, the swing to use. A null swing is the full swing. */
data class ClubChoice(val club: Club, val swing: Swing? = null) {
    /**
     * What to show for the choice: the club's short name, such as "7i", and for a swing, a dot and the swing's name, such as
     * "PW · Half swing". A long swing name is cut to [maxSwingChars] characters, with an ellipsis, for a small screen.
     */
    fun label(maxSwingChars: Int = Int.MAX_VALUE): String {
        val name = swing?.name ?: return club.shortName
        val shown = if (name.length > maxSwingChars) name.take(maxSwingChars - 1).trimEnd() + "…" else name
        return "${club.shortName} · $shown"
    }
}

/**
 * The club to recommend from where the player stands, with the distances behind it.
 *
 * @property flatYards How far it is to the pin, along the ground.
 * @property playsLikeYards How far the shot plays with the climb or drop counted, or null when it isn't counted (the setting is off, or
 * the hole has no usable heights). The club was picked for this distance when it's set, and for [flatYards] when it isn't.
 */
data class ClubRecommendation(val choice: ClubChoice, val flatYards: Int, val playsLikeYards: Int? = null) {
    /** Yards the climb (positive) or drop (negative) adds to the shot, or null when it isn't counted or the shot plays as it measures. */
    val adjustmentYards: Int? get() = playsLikeYards?.minus(flatYards)?.takeIf { it != 0 }
}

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
        suggestShot(bag, stats, distanceYards, firstShotOfHole, nearBunker)?.club

    /**
     * Like [suggest], and also says which swing, for a club that has swings: each swing is a choice of its own, with the average
     * of its good hits, or the distance the player aims for it, as how far it goes. The full swing is the choice with no swing,
     * and goes the club's own good-hit average or typical carry.
     */
    fun suggestShot(bag: ClubBag, stats: Map<String, ClubStats>, distanceYards: Int, firstShotOfHole: Boolean, nearBunker: Boolean): ClubChoice? =
        bag.clubs.filter {
            it.id != ClubCatalog.PUTTER_ID &&
                (firstShotOfHole || it.id != ClubCatalog.DRIVER_ID) &&
                (nearBunker || it.id != ClubCatalog.SAND_WEDGE_ID)
        }.flatMap { club ->
            listOf(ClubChoice(club, null) to (stats[ClubStats.key(club.id)]?.goodAverageYards ?: club.typicalCarryYards)) +
                club.swings.map { swing -> ClubChoice(club, swing) to (stats[ClubStats.key(club.id, swing.id)]?.goodAverageYards ?: swing.carryYards) }
        }.minByOrNull { (_, expected) -> abs(expected - distanceYards) }?.first

    /**
     * The club for a shot from [from] at [hole]'s pin (or the middle of the green, or the end of the line). With [playsLike], the
     * distance is how far the shot plays once the climb or drop to the pin is counted, when the hole has heights. [stats] should be
     * built the same way (`ClubStats.compute(shots, playsLike)`), so the distances a club has gone are measured the same way.
     */
    fun recommend(bag: ClubBag, stats: Map<String, ClubStats>, hole: Hole, from: LatLng, firstShotOfHole: Boolean, playsLike: Boolean): ClubRecommendation? {
        val aim = hole.pin ?: hole.green?.let(Geo::centroid) ?: hole.line.last()
        val flat = Geo.distanceYards(from, aim).roundToInt()
        val change = if (playsLike) hole.heightChangeToAim(from) else null
        val target = PlaysLike.yards(flat, change)
        val choice = suggestShot(bag, stats, target, firstShotOfHole, hole.isNearBunker(from, NEAR_BUNKER_METERS)) ?: return null
        return ClubRecommendation(choice, flat, target.takeIf { change != null })
    }
}
