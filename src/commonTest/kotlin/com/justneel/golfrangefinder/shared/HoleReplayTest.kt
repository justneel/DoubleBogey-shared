package com.justneel.golfrangefinder.shared

import com.justneel.golfrangefinder.shared.geo.LatLng
import com.justneel.golfrangefinder.shared.model.Hole
import com.justneel.golfrangefinder.shared.round.HoleReplay
import com.justneel.golfrangefinder.shared.round.HoleScore
import com.justneel.golfrangefinder.shared.round.Shot
import com.justneel.golfrangefinder.shared.round.ShotRating
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class HoleReplayTest {
    private val tee = LatLng(37.98, -122.06)
    private val pin = LatLng(37.9827, -122.06)
    private val hole = Hole(ref = 1, line = listOf(tee, pin), pin = pin)

    private fun shot(n: Int, from: LatLng, to: LatLng? = null) = Shot(1, n, "driver", ShotRating.Good, from, n * 1_000L, to = to)

    private val middle = LatLng(37.9815, -122.06)

    @Test
    fun aShotEndsWhereTheNextOneStartsAndTheLastEndsAtItsOwnEnd() {
        val end = LatLng(37.9826, -122.0601)
        val replay = HoleReplay.of(hole, HoleScore(1, listOf(shot(1, tee, middle), shot(2, middle, end)), putts = 2))

        assertEquals(listOf(middle, end), replay.legs.map { it.to })
    }

    @Test
    fun aShotWithNoKnownEndUsesTheNextShotThenThePin() {
        val replay = HoleReplay.of(hole, HoleScore(1, listOf(shot(1, tee), shot(2, middle)), putts = 1))

        assertEquals(middle, replay.legs[0].to)
        assertEquals(pin, replay.legs[1].to)
    }

    @Test
    fun theBallStartsAtTheTeeAndRestsWhereEachShotLands() {
        val replay = HoleReplay.of(hole, HoleScore(1, listOf(shot(1, tee, middle), shot(2, middle, pin)), putts = 1))

        assertEquals(tee, replay.ballAt(0.0))
        assertEquals(middle, replay.ballAt(0.9))
        assertEquals(middle, replay.ballAt(1.0))
        assertEquals(pin, replay.ballAt(replay.length))
    }

    @Test
    fun theBallIsPartwayBetweenTheEndsMidFlight() {
        val replay = HoleReplay.of(hole, HoleScore(1, listOf(shot(1, tee, middle)), putts = 1))

        val ball = replay.ballAt(HoleReplay.FLIGHT_FRACTION / 2)!!
        assertEquals((tee.lat + middle.lat) / 2, ball.lat, 1e-9)
    }

    @Test
    fun countsTheShotUnderWayAsHit() {
        val replay = HoleReplay.of(hole, HoleScore(1, listOf(shot(1, tee, middle), shot(2, middle, pin)), putts = 1))

        assertEquals(1, replay.shotsHitAt(0.0))
        assertEquals(2, replay.shotsHitAt(1.2))
        assertEquals(2, replay.shotsHitAt(replay.length))
        assertEquals(0, replay.legIndexAt(0.99))
    }

    @Test
    fun aHoleWithNoShotsHasNothingToPlay() {
        val replay = HoleReplay.of(hole, HoleScore(1, emptyList(), putts = 2))

        assertEquals(0.0, replay.length)
        assertNull(replay.ballAt(0.0))
        assertNull(replay.legIndexAt(0.0))
        assertEquals(0, replay.shotsHitAt(0.0))
    }
}
