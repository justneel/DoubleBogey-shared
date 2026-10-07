package com.justneel.golfrangefinder.shared

import com.justneel.golfrangefinder.shared.club.ClubBag
import com.justneel.golfrangefinder.shared.geo.LatLng
import com.justneel.golfrangefinder.shared.round.ClubStats
import com.justneel.golfrangefinder.shared.round.ClubSuggester
import com.justneel.golfrangefinder.shared.round.HoleScore
import com.justneel.golfrangefinder.shared.round.PuttSuggester
import com.justneel.golfrangefinder.shared.round.Shot
import com.justneel.golfrangefinder.shared.round.ShotRating
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class ClubLogicTest {
    private val here = LatLng(0.0, 0.0)

    private fun shot(club: String, rating: ShotRating, yards: Int?) =
        Shot(1, 1, club, rating, here, 0L, yards)

    @Test
    fun aShotThatWentNowhereDoesNotCountTowardAClubsDistance() {
        val stats = ClubStats.compute(
            listOf(shot("driver", ShotRating.Good, 240), shot("driver", ShotRating.Good, 0), shot("driver", ShotRating.Good, 3)),
        )

        assertEquals(1, stats.getValue("driver").goodCount)
        assertEquals(240, stats.getValue("driver").goodAverageYards)
    }

    @Test
    fun statsKeepGoodAndBadHitsSeparate() {
        val stats = ClubStats.compute(
            listOf(
                shot("driver", ShotRating.Good, 240),
                shot("driver", ShotRating.Good, 250),
                shot("driver", ShotRating.Bad, 120),
                shot("7i", ShotRating.Good, null),
            ),
        )
        val driver = stats.getValue("driver")
        assertEquals(245, driver.goodAverageYards)
        assertEquals(2, driver.goodCount)
        assertEquals(120, driver.badAverageYards)
        assertEquals(1, driver.badCount)
        // A shot with no measured distance isn't counted.
        assertNull(stats["7i"])
    }

    @Test
    fun suggestsTheClubClosestToTheDistance() {
        assertEquals("7i", ClubSuggester.suggest(ClubBag.Default, emptyMap(), 148, firstShotOfHole = true, nearBunker = false)?.id)
        assertEquals("driver", ClubSuggester.suggest(ClubBag.Default, emptyMap(), 300, firstShotOfHole = true, nearBunker = false)?.id)
        // Only the first shot of a hole can be a driver, however far the green is.
        assertEquals("3w", ClubSuggester.suggest(ClubBag.Default, emptyMap(), 300, firstShotOfHole = false, nearBunker = false)?.id)
        // The putter is never suggested, even for a short shot.
        val withPutter = ClubBag(ClubBag.Default.clubs + com.justneel.golfrangefinder.shared.club.ClubCatalog.find("putter")!!)
        assertEquals("gw", ClubSuggester.suggest(withPutter, emptyMap(), 30, firstShotOfHole = false, nearBunker = false)?.id)
        // The sand wedge is only for a bunker, or close to one.
        assertEquals("gw", ClubSuggester.suggest(ClubBag.Default, emptyMap(), 90, firstShotOfHole = false, nearBunker = false)?.id)
        assertEquals("sw", ClubSuggester.suggest(ClubBag.Default, emptyMap(), 90, firstShotOfHole = false, nearBunker = true)?.id)
    }

    @Test
    fun suggestionUsesGoodHitAveragesNotBadOnes() {
        val stats = ClubStats.compute(
            listOf(shot("7i", ShotRating.Good, 120), shot("7i", ShotRating.Bad, 60)),
        )
        // This player's 7 iron goes 120, so a 120-yard shot calls for it, ahead of the pitching wedge.
        assertEquals("7i", ClubSuggester.suggest(ClubBag.Default, stats, 120, firstShotOfHole = false, nearBunker = false)?.id)
    }

    @Test
    fun puttSuggestionRounds() {
        fun hole(putts: Int) = HoleScore(1, emptyList(), putts)
        assertEquals(2, PuttSuggester.suggest(emptyList()))
        assertEquals(2, PuttSuggester.suggest(listOf(hole(2), hole(2), hole(3))))
        assertEquals(1, PuttSuggester.suggest(listOf(hole(0))))
        assertEquals(4, PuttSuggester.suggest(listOf(hole(9))))
    }
}
