package com.justneel.golfrangefinder.shared.club

/** The groups the player picks from when adding a club to the bag. */
enum class ClubCategory { Woods, Hybrids, Irons, Putter }

/**
 * Every club a player can add to the bag, in the order a bag lists them: driver, woods, hybrids, irons and wedges, putter.
 * The IDs match the ones shots already use, so a club added here lines up with earlier rounds.
 */
object ClubCatalog {
    const val DRIVER_ID = "driver"
    const val PUTTER_ID = "putter"
    const val SAND_WEDGE_ID = "sw"

    private class Entry(val category: ClubCategory, val club: Club)

    private val entries: List<Entry> = buildList {
        fun add(category: ClubCategory, id: String, name: String, shortName: String, carry: Int) =
            add(Entry(category, Club(id, name, shortName, carry)))

        add(ClubCategory.Woods, "driver", "Driver", "Dr", 230)
        listOf("2" to 225, "3" to 215, "4" to 208, "5" to 200, "7" to 190, "9" to 180).forEach { (n, carry) ->
            add(ClubCategory.Woods, "${n}w", "$n Wood", "${n}W", carry)
        }
        listOf("2" to 200, "3" to 195, "4" to 185, "5" to 175, "6" to 165, "7" to 155).forEach { (n, carry) ->
            add(ClubCategory.Hybrids, "${n}h", "$n Hybrid", "${n}H", carry)
        }
        listOf("3" to 190, "4" to 180, "5" to 170, "6" to 160, "7" to 150, "8" to 140, "9" to 130).forEach { (n, carry) ->
            add(ClubCategory.Irons, "${n}i", "$n Iron", "${n}i", carry)
        }
        add(ClubCategory.Irons, "pw", "Pitching Wedge", "PW", 120)
        add(ClubCategory.Irons, "gw", "Gap Wedge", "GW", 105)
        add(ClubCategory.Irons, "sw", "Sand Wedge", "SW", 90)
        add(ClubCategory.Irons, "lw", "Lob Wedge", "LW", 70)
        add(ClubCategory.Putter, "putter", "Putter", "Pt", 10)
    }

    /** The clubs in one group, in bag order. */
    fun clubs(category: ClubCategory): List<Club> = entries.filter { it.category == category }.map { it.club }

    fun categoryOf(id: String): ClubCategory? = entries.firstOrNull { it.club.id == id }?.category

    fun find(id: String): Club? = entries.firstOrNull { it.club.id == id }?.club

    /** [clubs] in bag order. A club the catalog doesn't know goes last, in the order it came. */
    fun inBagOrder(clubs: List<Club>): List<Club> {
        val order = entries.map { it.club.id }
        return clubs.sortedBy { club -> order.indexOf(club.id).takeIf { it >= 0 } ?: Int.MAX_VALUE }
    }
}
