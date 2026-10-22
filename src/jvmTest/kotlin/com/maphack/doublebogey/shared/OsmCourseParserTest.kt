package com.maphack.doublebogey.shared

import com.maphack.doublebogey.shared.geo.LatLng
import com.maphack.doublebogey.shared.osm.OsmCourseParser
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertTrue

class OsmCourseParserTest {
    private val courseId = 31345297L

    private val course by lazy {
        val text = checkNotNull(javaClass.getResourceAsStream("/buchanan-fields.overpass.json")) { "fixture missing" }
            .bufferedReader().use { it.readText() }
        OsmCourseParser.parse(text, courseId)
    }

    @Test
    fun readsCourseNameAndAllNineHoles() {
        assertEquals("Buchanan Fields Golf Course", course.name)
        assertEquals((1..9).toList(), course.holes.map { it.ref })
    }

    @Test
    fun everyHoleHasAGreenPinAndFairway() {
        for (hole in course.holes) {
            assertNotNull(hole.green, "hole ${hole.ref} green")
            assertNotNull(hole.pin, "hole ${hole.ref} pin")
            assertEquals(1, hole.fairways.size, "hole ${hole.ref} fairways")
        }
    }

    @Test
    fun pinSitsInsideItsGreen() {
        for (hole in course.holes) {
            val green = hole.green!!
            assertTrue(com.maphack.doublebogey.shared.geo.Geo.contains(green, hole.pin!!), "hole ${hole.ref}")
        }
    }

    @Test
    fun holeLengthsMatchTheMappedLines() {
        val hole1 = course.holes.first { it.ref == 1 }
        assertEquals(281.0, hole1.lengthYards, 3.0)
        val hole4 = course.holes.first { it.ref == 4 }
        assertEquals(329.0, hole4.lengthYards, 3.0)
    }

    @Test
    fun everyMappedHazardIsAssignedToExactlyOneHole() {
        val bunkers = course.holes.sumOf { it.bunkers.size }
        val water = course.holes.sumOf { it.water.size }
        assertTrue(bunkers in 1..8, "bunkers assigned: $bunkers")
        assertTrue(water >= 1, "water assigned: $water")
    }

    @Test
    fun doglegsAppearOnHolesWithBendsInTheLine() {
        // Holes 3, 4, 7, and 8 have more than two points in their hole line.
        val withBends = course.holes.filter { it.line.size > 2 }.map { it.ref }
        assertEquals(listOf(3, 4, 7, 8), withBends)
        assertTrue(course.holes.first { it.ref == 2 }.doglegs().isEmpty())
    }
}

class CourseCoverageTest {
    private val course = OsmCourseParser.parse(
        checkNotNull(CourseCoverageTest::class.java.getResourceAsStream("/buchanan-fields.overpass.json")).bufferedReader().use { it.readText() },
        31345297L,
    )

    @Test
    fun buchananFieldsIsFullyPlayable() {
        val coverage = com.maphack.doublebogey.shared.model.CourseCoverage.analyze(course)
        assertEquals(9, coverage.holes.size)
        assertEquals(9, coverage.holesWithGreen)
        assertEquals(9, coverage.holesWithPin)
        assertTrue(coverage.isPlayable)
    }

    @Test
    fun aHoleWithoutAGreenMakesTheCourseUnplayable() {
        val broken = course.copy(holes = course.holes.map { if (it.ref == 3) it.copy(green = null, pin = null) else it })
        val coverage = com.maphack.doublebogey.shared.model.CourseCoverage.analyze(broken)
        assertEquals(8, coverage.holesWithGreen)
        assertEquals(false, coverage.isPlayable)
    }
}

class GreensideBunkersOnBuchananFieldsTest {
    private val course = OsmCourseParser.parse(
        checkNotNull(GreensideBunkersOnBuchananFieldsTest::class.java.getResourceAsStream("/buchanan-fields.overpass.json")).bufferedReader().use { it.readText() },
        31345297L,
    )

    @Test
    fun everyBunkerOnHoleOneIsGreenside() {
        val hole = course.holes.first { it.ref == 1 }
        val scene = com.maphack.doublebogey.shared.scene.HoleLayout.build(hole, hole.tee)
        assertEquals(2, scene.bunkers.size)
        assertTrue(scene.bunkers.all { it.nearGreen })
    }
}

class ParTagTest {
    @Test
    fun readsTheParTagWhenAHoleHasOne() {
        val json = """{"elements":[{"type":"way","id":1,"tags":{"golf":"hole","ref":"1","par":"5"},"geometry":[{"lat":37.0,"lon":-122.0},{"lat":37.002,"lon":-122.0}]},
            {"type":"way","id":2,"tags":{"golf":"hole","ref":"2","par":"nine"},"geometry":[{"lat":37.0,"lon":-122.0},{"lat":37.001,"lon":-122.0}]}]}"""
        val course = OsmCourseParser.parse(json, 99L)
        assertEquals(5, course.holes.first { it.ref == 1 }.par)
        // A tag that isn't a sensible par is ignored.
        assertEquals(null, course.holes.first { it.ref == 2 }.par)
    }
}

class TeeBoxParserTest {
    private val json = """{"elements":[
        {"type":"way","id":1,"tags":{"golf":"hole","ref":"1"},"geometry":[{"lat":37.0,"lon":-122.0},{"lat":37.002,"lon":-122.0}]},
        {"type":"way","id":2,"tags":{"golf":"hole","ref":"2"},"geometry":[{"lat":37.01,"lon":-122.0},{"lat":37.012,"lon":-122.0}]},
        {"type":"way","id":3,"tags":{"golf":"tee","ref":"2"},"geometry":[{"lat":37.0099,"lon":-122.0001},{"lat":37.0099,"lon":-121.9999},{"lat":37.0101,"lon":-121.9999},{"lat":37.0101,"lon":-122.0001}]},
        {"type":"way","id":4,"tags":{"golf":"tee"},"geometry":[{"lat":36.9999,"lon":-122.0001},{"lat":36.9999,"lon":-121.9999},{"lat":37.0001,"lon":-121.9999},{"lat":37.0001,"lon":-122.0001}]}]}"""

    @Test
    fun teeBoxesGoToTheirHole() {
        val course = OsmCourseParser.parse(json, 99L)
        // Tee 3 names hole 2. Tee 4 has no ref, so it goes to the hole whose line starts beside it.
        assertEquals(1, course.holes.first { it.ref == 2 }.tees.size)
        assertEquals(1, course.holes.first { it.ref == 1 }.tees.size)
    }
}

class FairwayAssignmentTest {
    // Hole 1 runs north from 37.000. Hole 2 runs north from 37.010, 100 m east. Hole 3 is a par 3 at 37.020.
    private fun hole(ref: Int, lat: Double, lon: Double, length: Double) =
        """{"type":"way","id":$ref,"tags":{"golf":"hole","ref":"$ref"},"geometry":[{"lat":$lat,"lon":$lon},{"lat":${lat + length},"lon":$lon}]}"""

    private fun ring(south: Double, north: Double, west: Double, east: Double) =
        """[{"lat":$south,"lon":$west},{"lat":$south,"lon":$east},{"lat":$north,"lon":$east},{"lat":$north,"lon":$west},{"lat":$south,"lon":$west}]"""

    private val holes = listOf(hole(1, 37.000, -122.0000, 0.003), hole(2, 37.010, -121.9989, 0.003), hole(3, 37.020, -122.0000, 0.001))

    private fun parse(vararg features: String) =
        OsmCourseParser.parse("""{"elements":[${(holes + features).joinToString(",")}]}""", 99L)

    @Test
    fun aFairwayWayWithNoRefGoesToTheHoleWhoseLineRunsThroughIt() {
        val course = parse("""{"type":"way","id":10,"tags":{"golf":"fairway"},"geometry":${ring(37.0003, 37.0027, -122.0003, -121.9997)}}""")
        assertEquals(1, course.holes.first { it.ref == 1 }.fairways.size)
        assertEquals(0, course.holes.first { it.ref == 2 }.fairways.size)
    }

    @Test
    fun aFairwayRelationWithNoRefIsAssignedTheSameWay() {
        val course = parse(
            """{"type":"relation","id":11,"tags":{"golf":"fairway","type":"multipolygon"},"members":[
                {"type":"way","ref":5,"role":"outer","geometry":${ring(37.0103, 37.0127, -121.9992, -121.9986)}}]}""",
        )
        assertEquals(1, course.holes.first { it.ref == 2 }.fairways.size)
        assertEquals(0, course.holes.first { it.ref == 1 }.fairways.size)
    }

    @Test
    fun aFairwaysRefTagStillWins() {
        val course = parse("""{"type":"way","id":12,"tags":{"golf":"fairway","ref":"2"},"geometry":${ring(37.0003, 37.0027, -122.0003, -121.9997)}}""")
        assertEquals(1, course.holes.first { it.ref == 2 }.fairways.size)
        assertEquals(0, course.holes.first { it.ref == 1 }.fairways.size)
    }

    @Test
    fun aFairwayBesideAHoleLineGoesToTheNearestHole() {
        // A strip 20 m east of hole 1's line that the line never enters.
        val course = parse("""{"type":"way","id":13,"tags":{"golf":"fairway"},"geometry":${ring(37.0005, 37.0025, -121.99980, -121.99970)}}""")
        assertEquals(1, course.holes.first { it.ref == 1 }.fairways.size)
        assertEquals(0, course.holes.first { it.ref == 2 }.fairways.size)
    }

    @Test
    fun aFairwayFarFromEveryHoleIsLeftOut() {
        val course = parse("""{"type":"way","id":14,"tags":{"golf":"fairway"},"geometry":${ring(37.5, 37.501, -122.0, -121.999)}}""")
        assertEquals(0, course.holes.sumOf { it.fairways.size })
    }

    @Test
    fun oneFairwayCanServeTwoHolesWhoseLinesBothRunThroughIt() {
        // Two holes whose lines run side by side through the same wide fairway.
        val shared = OsmCourseParser.parse(
            """{"elements":[${hole(1, 37.000, -122.0000, 0.003)},${hole(2, 37.0005, -121.99995, 0.0025)},
                {"type":"way","id":15,"tags":{"golf":"fairway"},"geometry":${ring(37.0003, 37.0027, -122.0003, -121.9996)}}]}""",
            99L,
        )
        assertEquals(1, shared.holes.first { it.ref == 1 }.fairways.size)
        assertEquals(1, shared.holes.first { it.ref == 2 }.fairways.size)
    }
}

class PathParserTest {
    private fun way(id: Int, tags: String, vararg points: Pair<Double, Double>) =
        """{"type":"way","id":$id,"tags":{$tags},"geometry":[${points.joinToString(",") { """{"lat":${it.first},"lon":${it.second}}""" }}]}"""

    private val holeLine = """{"type":"way","id":1,"tags":{"golf":"hole","ref":"1"},"geometry":[{"lat":37.0,"lon":-122.0},{"lat":37.002,"lon":-122.0}]}"""

    private fun parse(vararg features: String) =
        OsmCourseParser.parse("""{"elements":[${(listOf(holeLine) + features).joinToString(",")}]}""", 99L)

    private val a = 37.0 to -122.0
    private val b = 37.001 to -122.0
    private val c = 37.001 to -121.999

    @Test
    fun readsCartPathsAndWalkingPaths() {
        val course = parse(
            way(10, """"golf":"cartpath","golf_cart":"yes","highway":"path"""", a, b),
            way(11, """"highway":"footway"""", b, c),
            way(12, """"golf":"path"""", a, c),
            way(13, """"highway":"service"""", a, b, c),
            way(14, """"highway":"track"""", a, c),
        )
        assertEquals(5, course.paths.size)
        assertEquals(3, course.paths[3].size)
        assertEquals(listOf(LatLng(37.0, -122.0), LatLng(37.001, -122.0)), course.paths.first())
    }

    @Test
    fun keepsPrivatePathsButNotClosedOnesOrAreas() {
        val course = parse(
            way(20, """"highway":"path","access":"private"""", a, b),
            way(21, """"highway":"path","access":"no"""", a, b),
            way(22, """"highway":"pedestrian","area":"yes"""", a, b, c, a),
        )
        assertEquals(1, course.paths.size)
    }

    @Test
    fun leavesOutRoadsAndOtherWays() {
        val course = parse(
            way(30, """"highway":"residential"""", a, b),
            way(31, """"highway":"trunk"""", a, b),
            way(32, """"waterway":"stream"""", a, b),
            way(33, """"highway":"path"""", a),
        )
        assertEquals(0, course.paths.size)
    }

    @Test
    fun aCourseWithNoPathsHasNone() {
        assertEquals(emptyList(), parse().paths)
    }
}
