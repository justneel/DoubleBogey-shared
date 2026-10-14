package com.justneel.golfrangefinder.shared.club

import kotlinx.serialization.Serializable

/**
 * A way of swinging a club that goes a different distance, such as a half swing with a wedge.
 *
 * @property id Stable identifier within the club. Shots refer to swings by ID, so don't change an ID after it's in use.
 * @property carryYards How far the player aims to hit the club this way, used until the app has real shot data.
 */
@Serializable
data class Swing(
    val id: String,
    val name: String,
    val carryYards: Int,
)

/**
 * A club in the player's bag.
 *
 * @property id Stable identifier. Shots refer to clubs by ID, so don't change an ID after it's in use.
 * @property typicalCarryYards Starting estimate of how far this club hits, used until the app has real shot data. It's
 * the distance of a full swing.
 * @property swings The other ways the player swings this club, each with its own distance. The full swing isn't one of
 * them: it's what a shot with no swing is. Empty for most clubs.
 */
@Serializable
data class Club(
    val id: String,
    val name: String,
    val shortName: String,
    val typicalCarryYards: Int,
    val swings: List<Swing> = emptyList(),
) {
    fun swing(swingId: String?): Swing? = swingId?.let { id -> swings.firstOrNull { it.id == id } }

    /** This club with a new swing called [name] that is aimed to go [carryYards]. Its ID comes from the name, and is never one the club already has. */
    fun withSwing(name: String, carryYards: Int): Club {
        val base = name.lowercase().replace(Regex("[^a-z0-9]+"), "-").trim('-').ifEmpty { "swing" }
        var id = base
        var n = 2
        while (swings.any { it.id == id }) id = "$base-${n++}"
        return copy(swings = swings + Swing(id, name.trim(), carryYards))
    }

    fun withoutSwing(swingId: String): Club = copy(swings = swings.filterNot { it.id == swingId })

    fun withSwingCarry(swingId: String, carryYards: Int): Club =
        copy(swings = swings.map { if (it.id == swingId) it.copy(carryYards = carryYards) else it })
}

@Serializable
data class ClubBag(val clubs: List<Club>) {
    fun find(id: String): Club? = clubs.firstOrNull { it.id == id }

    companion object {
        /** A common 12-club bag, shown until the user sets up their own. The putter isn't listed because putts are counted, not tracked. */
        val Default = ClubBag(
            listOf(
                Club("driver", "Driver", "Dr", 230),
                Club("3w", "3 Wood", "3W", 215),
                Club("5w", "5 Wood", "5W", 200),
                Club("4h", "4 Hybrid", "4H", 185),
                Club("5i", "5 Iron", "5i", 170),
                Club("6i", "6 Iron", "6i", 160),
                Club("7i", "7 Iron", "7i", 150),
                Club("8i", "8 Iron", "8i", 140),
                Club("9i", "9 Iron", "9i", 130),
                Club("pw", "Pitching Wedge", "PW", 120),
                Club("gw", "Gap Wedge", "GW", 105),
                Club("sw", "Sand Wedge", "SW", 90),
            ),
        )
    }
}
