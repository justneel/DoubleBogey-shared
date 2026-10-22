package com.maphack.doublebogey.shared

import com.maphack.doublebogey.shared.geo.FacingTracker
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

class FacingTrackerTest {
    private val T0 = 0L

    /** Holds the compass at [compass] for 2 s, in readings every 100 ms, and gives the last facing. */
    private fun settle(tracker: FacingTracker, compass: Double, from: Long): Double? {
        var facing: Double? = null
        for (t in 0..2_000L step 100L) facing = tracker.facing(course = null, compass = compass, nowMs = from + t)
        return facing
    }

    @Test
    fun beforeAnyWalkingTheCompassIsTheAnswer() {
        val tracker = FacingTracker()

        assertEquals(120.0, tracker.facing(course = null, compass = 120.0, nowMs = T0))
        assertNull(tracker.facing(course = null, compass = null, nowMs = T0))
    }

    @Test
    fun walkingFollowsTheWayThePlayerIsGoing() {
        assertEquals(10.0, FacingTracker().facing(course = 10.0, compass = 200.0, nowMs = T0))
    }

    @Test
    fun standingStillKeepsTheWalkingDirectionInFrontEvenIfTheCompassReadsDifferently() {
        val tracker = FacingTracker()
        // Walking north, with the watch's top pointing 70 degrees off that way.
        tracker.facing(course = 0.0, compass = 70.0, nowMs = T0)

        assertEquals(0.0, tracker.facing(course = null, compass = 70.0, nowMs = T0)!!, 0.001)
    }

    @Test
    fun turningWhileStandingTurnsTheMapByTheSameAmount() {
        val tracker = FacingTracker()
        tracker.facing(course = 0.0, compass = 70.0, nowMs = T0)

        // A quarter turn to the right, held.
        assertEquals(90.0, settle(tracker, compass = 160.0, from = 0L)!!, 0.001)
        // And back, then a quarter turn to the left.
        assertEquals(0.0, settle(tracker, compass = 70.0, from = 10_000L)!!, 0.001)
        assertEquals(270.0, settle(tracker, compass = 340.0, from = 20_000L)!!, 0.001)
    }

    @Test
    fun theTurnWorksAcrossNorth() {
        val tracker = FacingTracker()
        tracker.facing(course = 350.0, compass = 355.0, nowMs = T0)

        assertEquals(50.0, settle(tracker, compass = 55.0, from = 0L)!!, 0.001)
    }

    @Test
    fun walkingAgainStartsFromTheNewDirection() {
        val tracker = FacingTracker()
        tracker.facing(course = 0.0, compass = 70.0, nowMs = T0)
        tracker.facing(course = 90.0, compass = 40.0, nowMs = T0)

        assertEquals(180.0, settle(tracker, compass = 130.0, from = 0L)!!, 0.001)
    }

    @Test
    fun withoutACompassThePlayerStillFacesTheWayTheyWalked() {
        val tracker = FacingTracker()
        tracker.facing(course = 45.0, compass = 10.0, nowMs = T0)

        assertEquals(45.0, tracker.facing(course = null, compass = null, nowMs = T0)!!, 0.001)
    }

    @Test
    fun aWristSwingWhileStandingDoesNotTurnTheMap() {
        val tracker = FacingTracker()
        tracker.facing(course = 180.0, compass = 26.0, nowMs = 0L)

        // The compass swings 50 degrees either way every few hundred milliseconds, as a wrist raised to read the watch does.
        val swings = listOf(306.0, 357.0, 315.0, 349.0, 309.0, 340.0, 312.0, 353.0)
        swings.forEachIndexed { i, compass ->
            assertEquals(180.0, tracker.facing(course = null, compass = compass, nowMs = i * 300L)!!, 0.001)
        }
    }

    @Test
    fun aSmallSteadyDriftDoesNotTurnTheMap() {
        val tracker = FacingTracker()
        tracker.facing(course = 180.0, compass = 26.0, nowMs = 0L)

        assertEquals(180.0, settle(tracker, compass = 50.0, from = 1_000L)!!, 0.001)
    }

    @Test
    fun aBigTurnIsFollowedOnlyOnceItHoldsStill() {
        val tracker = FacingTracker()
        tracker.facing(course = 0.0, compass = 70.0, nowMs = 0L)

        assertEquals(0.0, tracker.facing(course = null, compass = 160.0, nowMs = 1_000L)!!, 0.001)
        assertTrue(tracker.hasPendingTurn)
        assertEquals(0.0, tracker.facing(course = null, compass = 160.0, nowMs = 2_000L)!!, 0.001)
        assertEquals(90.0, tracker.facing(course = null, compass = 160.0, nowMs = 2_600L)!!, 0.001)
        assertFalse(tracker.hasPendingTurn)
    }

    @Test
    fun aTurnThatKeepsMovingRestartsTheWait() {
        val tracker = FacingTracker()
        tracker.facing(course = 0.0, compass = 70.0, nowMs = 0L)

        tracker.facing(course = null, compass = 160.0, nowMs = 0L)
        // 40 degrees further on, so it hasn't settled, however long since the first reading.
        assertEquals(0.0, tracker.facing(course = null, compass = 200.0, nowMs = 1_600L)!!, 0.001)
        assertEquals(130.0, tracker.facing(course = null, compass = 200.0, nowMs = 3_200L)!!, 0.001)
    }
}
