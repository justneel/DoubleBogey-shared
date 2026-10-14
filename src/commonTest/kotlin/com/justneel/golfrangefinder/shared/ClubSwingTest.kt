package com.justneel.golfrangefinder.shared

import com.justneel.golfrangefinder.shared.club.Club
import com.justneel.golfrangefinder.shared.club.ClubBag
import com.justneel.golfrangefinder.shared.geo.LatLng
import com.justneel.golfrangefinder.shared.round.ClubReport
import com.justneel.golfrangefinder.shared.round.ClubStats
import com.justneel.golfrangefinder.shared.round.ClubSuggester
import com.justneel.golfrangefinder.shared.round.HoleScore
import com.justneel.golfrangefinder.shared.round.Round
import com.justneel.golfrangefinder.shared.round.Shot
import com.justneel.golfrangefinder.shared.round.ShotRating
import com.justneel.golfrangefinder.shared.round.SwingFilter
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class ClubSwingTest {
    private val wedge = Club("pw", "Pitching Wedge", "PW", 120)
        .withSwing("Half swing", 80)
        .withSwing("Shortened half swing", 60)
        .withSwing("Mini swing", 40)

    private fun shot(n: Int, club: String, swing: String?, yards: Int, rating: ShotRating = ShotRating.Good) =
        Shot(1, n, club, rating, LatLng(0.0, 0.0), n * 1_000L, distanceYards = yards, swingId = swing)

    @Test
    fun aClubGetsSwingsWithIdsFromTheirNames() {
        assertEquals(listOf("half-swing", "shortened-half-swing", "mini-swing"), wedge.swings.map { it.id })
        assertEquals(listOf(80, 60, 40), wedge.swings.map { it.carryYards })
        assertEquals("Half swing", wedge.swing("half-swing")?.name)
        assertNull(wedge.swing(null))
        assertNull(wedge.swing("gone"))
    }

    @Test
    fun twoSwingsWithTheSameNameGetDifferentIds() {
        val twice = wedge.withSwing("Half swing", 85)

        assertEquals(listOf("half-swing", "shortened-half-swing", "mini-swing", "half-swing-2"), twice.swings.map { it.id })
        assertEquals("swing", Club("x", "X", "X", 100).withSwing("!!!", 50).swings.single().id)
    }

    @Test
    fun aSwingCanBeRemovedOrChangedWithoutTouchingTheOthers() {
        assertEquals(listOf("half-swing", "mini-swing"), wedge.withoutSwing("shortened-half-swing").swings.map { it.id })
        assertEquals(listOf(80, 55, 40), wedge.withSwingCarry("shortened-half-swing", 55).swings.map { it.carryYards })
    }

    @Test
    fun anOldBagWithoutSwingsStillReads() {
        val json = kotlinx.serialization.json.Json { ignoreUnknownKeys = true }
        val club = json.decodeFromString(Club.serializer(), """{"id":"7i","name":"7 Iron","shortName":"7i","typicalCarryYards":150}""")

        assertEquals(emptyList(), club.swings)
    }

    @Test
    fun eachSwingHasStatsOfItsOwnAndTheClubsAreForTheFullSwing() {
        val stats = ClubStats.compute(
            listOf(shot(1, "pw", null, 118), shot(2, "pw", null, 122), shot(3, "pw", "half-swing", 78), shot(4, "pw", "half-swing", 82), shot(5, "7i", null, 150)),
        )

        assertEquals(120, stats[ClubStats.key("pw")]!!.goodAverageYards)
        assertEquals(80, stats[ClubStats.key("pw", "half-swing")]!!.goodAverageYards)
        assertEquals("half-swing", stats[ClubStats.key("pw", "half-swing")]!!.swingId)
        assertEquals(150, stats["7i"]!!.goodAverageYards)
    }

    @Test
    fun aReportCanBeForAllShotsTheFullSwingOrOneSwing() {
        val round = Round(
            "r", 1L, "Test", 0L,
            holes = listOf(HoleScore(1, listOf(shot(1, "pw", null, 120), shot(2, "pw", "half-swing", 80), shot(3, "pw", "half-swing", 90), shot(4, "pw", "mini-swing", 40)), putts = 2)),
        )

        assertEquals(4, ClubReport.of("pw", listOf(round)).shotCount)
        assertEquals(1, ClubReport.of("pw", listOf(round), SwingFilter.Full).shotCount)
        val half = ClubReport.of("pw", listOf(round), SwingFilter.Only("half-swing"))
        assertEquals(2, half.shotCount)
        assertEquals(85, half.averageYards)
        assertEquals(1, ClubReport.of("pw", listOf(round), SwingFilter.Only("mini-swing")).roundCount)
        assertEquals(0, ClubReport.of("pw", listOf(round), SwingFilter.Only("gone")).roundCount)
    }

    private val bag = ClubBag(listOf(Club("7i", "7 Iron", "7i", 150), wedge))

    @Test
    fun theSuggestionCanBeASwingOfAClub() {
        val choice = ClubSuggester.suggestShot(bag, emptyMap(), 62, firstShotOfHole = false, nearBunker = false)!!

        assertEquals("pw", choice.club.id)
        assertEquals("shortened-half-swing", choice.swing?.id)
        // From farther out, the full swing.
        val full = ClubSuggester.suggestShot(bag, emptyMap(), 118, firstShotOfHole = false, nearBunker = false)!!
        assertEquals("pw", full.club.id)
        assertNull(full.swing)
    }

    @Test
    fun aSwingsOwnGoodHitsReplaceTheDistanceThePlayerAimedFor() {
        // The half swing is aimed at 80 but really goes 100: from 100 yards, it's the one.
        val stats = ClubStats.compute(listOf(shot(1, "pw", "half-swing", 99), shot(2, "pw", "half-swing", 101)))

        assertEquals("half-swing", ClubSuggester.suggestShot(bag, stats, 100, firstShotOfHole = false, nearBunker = false)!!.swing?.id)
    }

    @Test
    fun aChoiceIsLabeledWithTheClubAndTheSwing() {
        val club = bag.find("pw")!!
        assertEquals("7i", com.justneel.golfrangefinder.shared.round.ClubChoice(bag.find("7i")!!).label())
        assertEquals("PW", com.justneel.golfrangefinder.shared.round.ClubChoice(club).label())
        assertEquals("PW · Half swing", com.justneel.golfrangefinder.shared.round.ClubChoice(club, club.swing("half-swing")).label())
        // A long name is cut for a small screen.
        assertEquals("PW · Shortened…", com.justneel.golfrangefinder.shared.round.ClubChoice(club, club.swing("shortened-half-swing")).label(maxSwingChars = 10))
        assertEquals("PW · Mini swing", com.justneel.golfrangefinder.shared.round.ClubChoice(club, club.swing("mini-swing")).label(maxSwingChars = 10))
    }

    @Test
    fun theClubSuggestionIsTheClubOfTheChoice() {
        assertEquals("pw", ClubSuggester.suggest(bag, emptyMap(), 62, firstShotOfHole = false, nearBunker = false)?.id)
    }
}
