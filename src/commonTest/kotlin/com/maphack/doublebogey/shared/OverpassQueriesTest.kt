package com.maphack.doublebogey.shared

import com.maphack.doublebogey.shared.osm.OverpassQueries
import kotlin.test.Test
import kotlin.test.assertContains
import kotlin.test.assertTrue

class OverpassQueriesTest {
    private val margin = OverpassQueries.PATH_MARGIN_METERS

    @Test
    fun theCourseFeaturesQueryFetchesPathsJustOutsideTheCourse() {
        val query = OverpassQueries.courseFeatures(246119516, "relation")
        assertContains(query, "relation(246119516)->.course;")
        assertContains(query, "(around.course:$margin);")
    }

    @Test
    fun theMarginIsSlight() {
        assertTrue(margin in 20..100, "a path margin of $margin m")
    }
}
