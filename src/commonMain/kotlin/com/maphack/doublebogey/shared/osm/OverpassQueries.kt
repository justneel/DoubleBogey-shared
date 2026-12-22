package com.maphack.doublebogey.shared.osm

/** Overpass QL queries. Both return JSON with geometry included (`out geom`). */
object OverpassQueries {
    /**
     * How far outside the course outline a path is still fetched. A cart path often leaves the course to cross a road or
     * reach a tee, and a path that crosses the outline isn't inside the area, so the area filter alone drops it.
     */
    const val PATH_MARGIN_METERS = 50

    /** The path ways within [PATH_MARGIN_METERS] of the course (the set `.course`): walking paths, and `golf=cartpath` and `golf=path`. */
    private val pathsNearCourse = """
          way["highway"~"^(path|footway|service|track|cycleway|pedestrian|steps)${'$'}"](around.course:$PATH_MARGIN_METERS);
          way["golf"~"^(cartpath|path)${'$'}"](around.course:$PATH_MARGIN_METERS);
    """.trimEnd()

    /** Finds golf courses within [radiusMeters] of a point. */
    fun coursesNear(lat: Double, lon: Double, radiusMeters: Int): String = """
        [out:json][timeout:25];
        (
          way["leisure"="golf_course"](around:$radiusMeters,$lat,$lon);
          relation["leisure"="golf_course"](around:$radiusMeters,$lat,$lon);
        );
        out tags center;
    """.trimIndent()

    /**
     * Fetches every golf feature inside the course area, plus water and sand. [osmType] is `way` or `relation`:
     * some courses are mapped as a multipolygon relation.
     */
    fun courseFeatures(courseId: Long, osmType: String = "way"): String = """
        [out:json][timeout:300];
        $osmType($courseId)->.course;
        .course map_to_area->.area;
        (
          .course;
          way["golf"](area.area);
          node["golf"](area.area);
          relation["golf"](area.area);
          way["natural"~"^(water|sand)${'$'}"](area.area);
          way["highway"~"^(path|footway|service|track|cycleway|pedestrian|steps)${'$'}"](area.area);$pathsNearCourse
        );
        out geom;
    """.trimIndent()
}
