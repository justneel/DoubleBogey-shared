package com.justneel.golfrangefinder.shared

import com.justneel.golfrangefinder.shared.geo.Geo
import com.justneel.golfrangefinder.shared.geo.LatLng
import com.justneel.golfrangefinder.shared.model.Hole
import com.justneel.golfrangefinder.shared.model.HoleElevation
import com.justneel.golfrangefinder.shared.round.ClubStats
import com.justneel.golfrangefinder.shared.round.PlaysLike
import com.justneel.golfrangefinder.shared.round.Shot
import com.justneel.golfrangefinder.shared.round.ShotRating
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

class PlaysLikeTest {
    private val tee = LatLng(38.0, -122.0)
    private val bend = Geo.destination(tee, 0.0, 100.0)
    private val green = Geo.destination(bend, 0.0, 100.0)

    /** A straight hole 200 m long north from the tee, rising 10 m to the bend and 10 m more to the green. */
    private fun hole(elevation: HoleElevation? = HoleElevation(listOf(50.0, 60.0, 70.0), green = 71.0, pin = null, resolutionMeters = 1)) =
        Hole(ref = 1, line = listOf(tee, bend, green), elevation = elevation)

    @Test
    fun theHeightIsWorkedOutAlongTheLine() {
        val h = hole()
        assertEquals(50.0, h.groundHeightAt(tee)!!, 0.05)
        assertEquals(55.0, h.groundHeightAt(Geo.destination(tee, 0.0, 50.0))!!, 0.05)
        assertEquals(65.0, h.groundHeightAt(Geo.destination(tee, 0.0, 150.0))!!, 0.05)
        // A player beside the line takes the height of the line beside them.
        assertEquals(55.0, h.groundHeightAt(Geo.destination(Geo.destination(tee, 0.0, 50.0), 90.0, 20.0))!!, 0.05)
        // Past the ends, the end's height.
        assertEquals(70.0, h.groundHeightAt(Geo.destination(green, 0.0, 30.0))!!, 0.05)
    }

    @Test
    fun theAimIsThePinThenTheGreenThenTheEndOfTheLine() {
        assertEquals(71.0, hole().aimHeight)
        assertEquals(72.0, hole(HoleElevation(listOf(50.0, 60.0, 70.0), 71.0, 72.0, 1)).aimHeight)
        assertEquals(70.0, hole(HoleElevation(listOf(50.0, 60.0, 70.0), null, null, 1)).aimHeight)
    }

    @Test
    fun theHeightChangeToTheAimIsPositiveUphill() {
        val h = hole()
        assertEquals(21.0, h.heightChangeToAim(tee)!!, 0.05)
        assertEquals(11.0, h.heightChangeToAim(bend)!!, 0.05)
    }

    @Test
    fun noHeightsUnreliableHeightsOrAMismatchedLineGiveNothing() {
        assertNull(hole(null).groundHeightAt(tee))
        assertNull(hole(HoleElevation(listOf(50.0, 60.0, 70.0), null, null, 90)).groundHeightAt(tee))
        assertNull(hole(HoleElevation(listOf(50.0, 60.0), null, null, 1)).groundHeightAt(tee))
        assertNull(hole(null).heightChangeToAim(tee))
        assertNull(hole(HoleElevation(listOf(50.0, 60.0, 70.0), null, null, 90)).aimHeight)
    }

    @Test
    fun aDistancePlaysLongerUphillAndShorterDownhill() {
        assertEquals(1, PlaysLike.adjustmentYards(1.0))
        assertEquals(11, PlaysLike.adjustmentYards(10.0))
        assertEquals(-27, PlaysLike.adjustmentYards(-25.0))
        assertEquals(161, PlaysLike.yards(150, 10.0))
        assertEquals(150, PlaysLike.yards(150, null))
    }

    private fun shot(n: Int, yards: Int, climb: Double?) =
        Shot(1, n, "7i", ShotRating.Good, tee, n * 1_000L, distanceYards = yards, heightChangeMeters = climb)

    @Test
    fun aShotUpAHillCountsAsLongerWhenPlaysLikeIsOn() {
        val shots = listOf(shot(1, 140, 10.0), shot(2, 150, 0.0), shot(3, 160, -10.0), shot(4, 150, null))
        assertEquals(150, ClubStats.compute(shots).getValue("7i").goodAverageYards)
        // 151, 150, 149, 150: the slopes cancel out, and the shot with no heights counts as it was.
        assertEquals(150, ClubStats.compute(shots, playsLike = true).getValue("7i").goodAverageYards)
        val uphillOnly = listOf(shot(1, 140, 10.0))
        assertEquals(140, ClubStats.compute(uphillOnly).getValue("7i").goodAverageYards)
        assertEquals(151, ClubStats.compute(uphillOnly, playsLike = true).getValue("7i").goodAverageYards)
        assertTrue(assertNotNull(uphillOnly.single().playsLikeYards) == 151)
    }
}
