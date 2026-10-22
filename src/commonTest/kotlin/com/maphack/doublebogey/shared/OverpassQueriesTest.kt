package com.maphack.doublebogey.shared

import com.maphack.doublebogey.shared.osm.OverpassQueries
import kotlin.test.Test
import kotlin.test.assertContains
import kotlin.test.assertTrue

class OverpassQueriesTest {
    private val margin = OverpassQueries.PATH_MARGIN_METERS

    @Test
    fun theFetchAlsoFetchesPathsJustOutsideTheCourse() {
        val query = OverpassQueries.fetchCourse(246119516, "way")
        assertContains(query, """way["highway"~"^(path|footway|service|track|cycleway|pedestrian|steps)$"](around.course:$margin);""")
        assertContains(query, """way["golf"~"^(cartpath|path)$"](around.course:$margin);""")
        // The paths inside the outline still come from the area, so a path far from the edge isn't lost.
        assertContains(query, """way["highway"~"^(path|footway|service|track|cycleway|pedestrian|steps)$"](area.area);""")
    }

    @Test
    fun theCourseFeaturesQueryFetchesThemToo() {
        val query = OverpassQueries.courseFeatures(246119516, "relation")
        assertContains(query, "relation(246119516)->.course;")
        assertContains(query, "(around.course:$margin);")
    }

    @Test
    fun theMarginIsSlight() {
        assertTrue(margin in 20..100, "a path margin of $margin m")
    }
}
