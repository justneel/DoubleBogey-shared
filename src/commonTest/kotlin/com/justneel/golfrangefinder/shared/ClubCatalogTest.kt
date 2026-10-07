package com.justneel.golfrangefinder.shared

import com.justneel.golfrangefinder.shared.club.Club
import com.justneel.golfrangefinder.shared.club.ClubBag
import com.justneel.golfrangefinder.shared.club.ClubCatalog
import com.justneel.golfrangefinder.shared.club.ClubCategory
import com.justneel.golfrangefinder.shared.geo.LatLng
import com.justneel.golfrangefinder.shared.round.ClubReport
import com.justneel.golfrangefinder.shared.round.HoleScore
import com.justneel.golfrangefinder.shared.round.Round
import com.justneel.golfrangefinder.shared.round.Shot
import com.justneel.golfrangefinder.shared.round.ShotRating
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

class ClubCatalogTest {
    @Test
    fun everyDefaultClubIsInTheCatalogWithTheSameId() {
        ClubBag.Default.clubs.forEach { club ->
            assertEquals(club.id, ClubCatalog.find(club.id)?.id, club.id)
            assertEquals(club.name, ClubCatalog.find(club.id)?.name, club.id)
        }
    }

    @Test
    fun clubIdsAreUnique() {
        val ids = ClubCategory.entries.flatMap { ClubCatalog.clubs(it) }.map { it.id }
        assertEquals(ids.size, ids.toSet().size)
    }

    @Test
    fun aSpotInOrBesideABunkerIsNearOneAndAFarSpotIsNot() {
        val center = LatLng(37.98, -122.06)
        fun box(c: LatLng, meters: Double) = listOf(
            LatLng(c.lat - meters / 111_195.0, c.lon - meters / 88_000.0), LatLng(c.lat - meters / 111_195.0, c.lon + meters / 88_000.0),
            LatLng(c.lat + meters / 111_195.0, c.lon + meters / 88_000.0), LatLng(c.lat + meters / 111_195.0, c.lon - meters / 88_000.0),
        )
        val hole = com.justneel.golfrangefinder.shared.model.Hole(1, listOf(center, LatLng(center.lat + 0.003, center.lon)), bunkers = listOf(box(center, 5.0)))

        assertTrue(hole.isNearBunker(center, 10.0))
        assertTrue(hole.isNearBunker(LatLng(center.lat + 12.0 / 111_195.0, center.lon), 10.0))
        assertFalse(hole.isNearBunker(LatLng(center.lat + 40.0 / 111_195.0, center.lon), 10.0))
        assertFalse(com.justneel.golfrangefinder.shared.model.Hole(1, listOf(center, center)).isNearBunker(center, 10.0))
    }

    @Test
    fun theWoodsStartWithTheDriver() {
        assertEquals(listOf("Driver", "2 Wood", "3 Wood", "4 Wood", "5 Wood", "7 Wood", "9 Wood"), ClubCatalog.clubs(ClubCategory.Woods).map { it.name })
        assertEquals(listOf("Putter"), ClubCatalog.clubs(ClubCategory.Putter).map { it.name })
    }

    @Test
    fun aBagListsClubsDriverFirstAndPutterLast() {
        val shuffled = listOf("putter", "7i", "driver", "3h", "mystery", "pw", "4w").map { id ->
            ClubCatalog.find(id) ?: Club(id, id, id, 100)
        }
        assertEquals(listOf("driver", "4w", "3h", "7i", "pw", "putter", "mystery"), ClubCatalog.inBagOrder(shuffled).map { it.id })
    }

    private fun shot(club: String, rating: ShotRating, yards: Int?) = Shot(1, 1, club, rating, LatLng(0.0, 0.0), 0L, yards)

    private fun round(id: String, vararg shots: Shot) = Round(id = id, courseId = 1L, courseName = null, startedAtMs = 0L, holes = listOf(HoleScore(1, shots.toList(), putts = 2)))

    @Test
    fun aReportAveragesDistancesAndCountsGoodHits() {
        val rounds = listOf(
            round("a", shot("7i", ShotRating.Good, 150), shot("7i", ShotRating.Good, 160), shot("driver", ShotRating.Good, 240)),
            round("b", shot("7i", ShotRating.Bad, 110), shot("7i", ShotRating.Good, 5)),
        )

        val report = ClubReport.of("7i", rounds)

        assertEquals(4, report.shotCount)
        assertEquals(2, report.roundCount)
        assertEquals(3, report.measuredCount)
        assertEquals(140, report.averageYards)
        assertEquals(160, report.longestYards)
        assertEquals(110, report.shortestYards)
        assertEquals(155, report.goodAverageYards)
        assertEquals(110, report.badAverageYards)
        assertEquals(75, report.goodPercent)
        assertEquals(22, report.spreadYards)
    }

    @Test
    fun aClubWithNoShotsHasAnEmptyReport() {
        val report = ClubReport.of("9i", listOf(round("a", shot("7i", ShotRating.Good, 150))))

        assertEquals(0, report.shotCount)
        assertNull(report.averageYards)
        assertNull(report.goodPercent)
        assertNull(report.spreadYards)
    }

    @Test
    fun spreadNeedsThreeMeasuredShots() {
        val report = ClubReport.of("7i", listOf(round("a", shot("7i", ShotRating.Good, 150), shot("7i", ShotRating.Good, 170))))
        assertNull(report.spreadYards)
        assertEquals(160, report.averageYards)
    }
}
