package com.justneel.golfrangefinder.shared

import com.justneel.golfrangefinder.shared.geo.FacingTracker
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class FacingTrackerTest {
    @Test
    fun beforeAnyWalkingTheCompassIsTheAnswer() {
        val tracker = FacingTracker()

        assertEquals(120.0, tracker.facing(course = null, compass = 120.0))
        assertNull(tracker.facing(course = null, compass = null))
    }

    @Test
    fun walkingFollowsTheWayThePlayerIsGoing() {
        assertEquals(10.0, FacingTracker().facing(course = 10.0, compass = 200.0))
    }

    @Test
    fun standingStillKeepsTheWalkingDirectionInFrontEvenIfTheCompassReadsDifferently() {
        val tracker = FacingTracker()
        // Walking north, with the watch's top pointing 70 degrees off that way.
        tracker.facing(course = 0.0, compass = 70.0)

        assertEquals(0.0, tracker.facing(course = null, compass = 70.0)!!, 0.001)
    }

    @Test
    fun turningWhileStandingTurnsTheMapByTheSameAmount() {
        val tracker = FacingTracker()
        tracker.facing(course = 0.0, compass = 70.0)

        // A quarter turn to the right.
        assertEquals(90.0, tracker.facing(course = null, compass = 160.0)!!, 0.001)
        // And back, then a quarter turn to the left.
        assertEquals(0.0, tracker.facing(course = null, compass = 70.0)!!, 0.001)
        assertEquals(270.0, tracker.facing(course = null, compass = 340.0)!!, 0.001)
    }

    @Test
    fun theTurnWorksAcrossNorth() {
        val tracker = FacingTracker()
        tracker.facing(course = 350.0, compass = 355.0)

        assertEquals(20.0, tracker.facing(course = null, compass = 25.0)!!, 0.001)
    }

    @Test
    fun walkingAgainStartsFromTheNewDirection() {
        val tracker = FacingTracker()
        tracker.facing(course = 0.0, compass = 70.0)
        tracker.facing(course = 90.0, compass = 40.0)

        assertEquals(100.0, tracker.facing(course = null, compass = 50.0)!!, 0.001)
    }

    @Test
    fun withoutACompassThePlayerStillFacesTheWayTheyWalked() {
        val tracker = FacingTracker()
        tracker.facing(course = 45.0, compass = 10.0)

        assertEquals(45.0, tracker.facing(course = null, compass = null)!!, 0.001)
    }
}
