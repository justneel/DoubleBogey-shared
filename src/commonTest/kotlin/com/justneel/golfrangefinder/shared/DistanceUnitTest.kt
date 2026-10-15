package com.justneel.golfrangefinder.shared

import com.justneel.golfrangefinder.shared.geo.DistanceUnit
import kotlin.test.Test
import kotlin.test.assertEquals

class DistanceUnitTest {
    @Test
    fun yardsStayAsTheyAre() {
        assertEquals(150, DistanceUnit.Yards.fromYards(150))
        assertEquals("150 yd", DistanceUnit.Yards.format(150))
    }

    @Test
    fun metersAreConvertedAndRounded() {
        assertEquals(91, DistanceUnit.Meters.fromYards(100))
        assertEquals("137 m", DistanceUnit.Meters.format(150))
        assertEquals(0, DistanceUnit.Meters.fromYards(0))
        assertEquals(DistanceUnit.Meters, DistanceUnit.of(true))
    }
}
