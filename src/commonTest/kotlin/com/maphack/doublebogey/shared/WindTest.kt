package com.maphack.doublebogey.shared

import com.maphack.doublebogey.shared.geo.DistanceUnit
import com.maphack.doublebogey.shared.weather.OpenMeteoClient
import com.maphack.doublebogey.shared.weather.Wind
import com.maphack.doublebogey.shared.weather.WindKind
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

class WindTest {
    private val northWest = Wind(speedMetersPerSecond = 4.5, fromDegrees = 315.0)

    @Test
    fun windFromAheadIsAHeadwind() {
        val onLine = northWest.relativeTo(bearingDegrees = 315.0)
        assertEquals(WindKind.Headwind, onLine.kind)
        assertTrue(onLine.headMetersPerSecond > 4.4)
    }

    @Test
    fun windFromBehindIsATailwind() {
        assertEquals(WindKind.Tailwind, northWest.relativeTo(bearingDegrees = 135.0).kind)
    }

    @Test
    fun windFromTheSideIsNamedByTheSideItComesFrom() {
        // Playing north with the wind from the west: it comes from the player's left.
        assertEquals(WindKind.FromLeft, Wind(4.0, 270.0).relativeTo(0.0).kind)
        assertEquals(WindKind.FromRight, Wind(4.0, 90.0).relativeTo(0.0).kind)
    }

    @Test
    fun aDiagonalWindIsNamedByItsBiggerPart() {
        // 20 degrees off straight ahead is mostly head; 70 degrees is mostly cross.
        assertEquals(WindKind.Headwind, Wind(5.0, 20.0).relativeTo(0.0).kind)
        assertEquals(WindKind.FromRight, Wind(5.0, 70.0).relativeTo(0.0).kind)
    }

    @Test
    fun theArrowPointsTheWayTheWindBlowsWithThePinUp() {
        // Playing north: a wind from the south pushes toward the pin (up), one from the north is in the face (down), one from the west blows to the right.
        assertEquals(0.0, Wind(4.0, 180.0).relativeTo(0.0).towardDegrees, 0.001)
        assertEquals(180.0, Wind(4.0, 0.0).relativeTo(0.0).towardDegrees, 0.001)
        assertEquals(90.0, Wind(4.0, 270.0).relativeTo(0.0).towardDegrees, 0.001)
        // Playing east, the same northerly wind comes from the left and blows to the right.
        assertEquals(90.0, Wind(4.0, 0.0).relativeTo(90.0).towardDegrees, 0.001)
    }

    @Test
    fun lightWindIsCalmWhicheverWayItBlows() {
        assertEquals(WindKind.Calm, Wind(0.6, 0.0).relativeTo(0.0).kind)
    }

    @Test
    fun speedsAreRoundedInTheUnitsOfTheSetting() {
        assertEquals("10 mph", northWest.speedText(DistanceUnit.Yards))
        assertEquals("16 km/h", northWest.speedText(DistanceUnit.Meters))
    }

    @Test
    fun jsonRoundTrips() {
        assertEquals(northWest, Wind.fromJson(northWest.toJson()))
        assertNull(Wind.fromJson("not json"))
    }

    @Test
    fun readsOpenMeteosCurrentWind() {
        val wind = OpenMeteoClient.parse("""{"latitude":34.1,"current":{"time":1792000000,"interval":900,"wind_speed_10m":3.2,"wind_direction_10m":240,"wind_gusts_10m":6.1}}""")
        assertNotNull(wind)
        assertEquals(3.2, wind.speedMetersPerSecond)
        assertEquals(240.0, wind.fromDegrees)
        assertEquals(6.1, wind.gustMetersPerSecond)
        assertEquals(1792000000_000L, wind.observedAtMillis)
    }

    @Test
    fun anAnswerWithoutWindIsNull() {
        assertNull(OpenMeteoClient.parse("""{"current":{"time":1}}"""))
        assertNull(OpenMeteoClient.parse("""{"error":true,"reason":"bad"}"""))
        assertNull(OpenMeteoClient.parse("garbage"))
    }
}
