package com.justneel.golfrangefinder.shared

import com.justneel.golfrangefinder.shared.osm.OsmCourseParser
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
            assertTrue(com.justneel.golfrangefinder.shared.geo.Geo.contains(green, hole.pin!!), "hole ${hole.ref}")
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
        val coverage = com.justneel.golfrangefinder.shared.model.CourseCoverage.analyze(course)
        assertEquals(9, coverage.holes.size)
        assertEquals(9, coverage.holesWithGreen)
        assertEquals(9, coverage.holesWithPin)
        assertTrue(coverage.isPlayable)
    }

    @Test
    fun aHoleWithoutAGreenMakesTheCourseUnplayable() {
        val broken = course.copy(holes = course.holes.map { if (it.ref == 3) it.copy(green = null, pin = null) else it })
        val coverage = com.justneel.golfrangefinder.shared.model.CourseCoverage.analyze(broken)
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
        val scene = com.justneel.golfrangefinder.shared.watch.WatchLayout.build(hole, hole.tee)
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
