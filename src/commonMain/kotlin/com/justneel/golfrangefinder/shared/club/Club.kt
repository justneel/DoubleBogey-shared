package com.justneel.golfrangefinder.shared.club

import kotlinx.serialization.Serializable

/**
 * A club in the player's bag.
 *
 * @property id Stable identifier. Shots refer to clubs by ID, so don't change an ID after it's in use.
 * @property typicalCarryYards Starting estimate of how far this club hits, used until the app has real shot data.
 */
@Serializable
data class Club(
    val id: String,
    val name: String,
    val shortName: String,
    val typicalCarryYards: Int,
)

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
