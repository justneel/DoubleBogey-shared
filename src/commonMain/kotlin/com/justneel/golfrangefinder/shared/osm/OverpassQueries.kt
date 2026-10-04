package com.justneel.golfrangefinder.shared.osm

/** Overpass QL queries. Both return JSON with geometry included (`out geom`). */
object OverpassQueries {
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
        [out:json][timeout:60];
        $osmType($courseId)->.course;
        .course map_to_area->.area;
        (
          .course;
          way["golf"](area.area);
          node["golf"](area.area);
          relation["golf"](area.area);
          way["natural"~"^(water|sand)${'$'}"](area.area);
        );
        out geom;
    """.trimIndent()
}
