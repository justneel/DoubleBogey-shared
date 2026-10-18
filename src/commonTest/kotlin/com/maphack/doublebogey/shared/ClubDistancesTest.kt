package com.maphack.doublebogey.shared

import com.maphack.doublebogey.shared.round.ClubDistances
import com.maphack.doublebogey.shared.round.ClubStats
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class ClubDistancesTest {
    private val stats = ClubStats("7i", null, goodCount = 3, goodAverageYards = 150, badCount = 1, badAverageYards = 120)

    @Test
    fun `distances survive a round trip and are keyed by club`() {
        val back = ClubDistances.fromJson(ClubDistances(flat = listOf(stats)).toJson())!!
        assertEquals(mapOf("7i" to stats), back.forSetting(playsLike = false))
        assertEquals(emptyMap(), back.forSetting(playsLike = true))
    }

    @Test
    fun `no shots gives no distances`() {
        assertEquals(emptyMap(), ClubDistances.from(emptyList()).forSetting(playsLike = false))
    }

    @Test
    fun `unreadable text is null`() {
        assertNull(ClubDistances.fromJson("not json"))
    }
}
