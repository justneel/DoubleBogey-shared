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

    /**
     * Everything inside [area] that the app might use now or later, so a course is only ever fetched once: every golf
     * feature, water, sand, woods, buildings, paths, land use, leisure areas, and amenities.
     */
    private fun everythingIn(area: String): String = """
          way["golf"]($area);
          node["golf"]($area);
          relation["golf"]($area);
          way["natural"~"^(water|sand|wood|scrub|tree_row|wetland)${'$'}"]($area);
          relation["natural"~"^(water|sand|wood|wetland)${'$'}"]($area);
          way["water"]($area);
          way["waterway"]($area);
          way["building"]($area);
          way["highway"~"^(path|footway|service|track|cycleway|pedestrian|steps)${'$'}"]($area);
          way["landuse"]($area);
          way["leisure"]($area);
          node["amenity"]($area);
    """.trimIndent()

    /** The county areas to search, as an Overpass `area` set called `.region`. [bbox] keeps the name search inside the right state. */
    private fun regionArea(counties: List<String>, bbox: String): String =
        """area["boundary"="administrative"]["admin_level"="6"]["name"~"^(${counties.joinToString("|")})( County)?${'$'}"]($bbox)->.region;"""

    /**
     * One request for a whole region: every golf course, with its outline, and everything inside every course.
     * Features aren't labelled with their course, so the response is split afterwards by where each one lies.
     */
    fun fetchRegion(counties: List<String>, bbox: String): String = """
        [out:json][timeout:900][maxsize:2147483648];
        ${regionArea(counties, bbox)}
        (
          way["leisure"="golf_course"](area.region);
          relation["leisure"="golf_course"](area.region);
        )->.courses;
        .courses map_to_area->.areas;
        (
          .courses;
          ${everythingIn("area.areas")}
        );
        out geom;
    """.trimIndent()

    /** The courses in a region, with tags and a center point, for fetching them one at a time. */
    fun fetchCourseList(counties: List<String>, bbox: String): String = """
        [out:json][timeout:180];
        ${regionArea(counties, bbox)}
        (
          way["leisure"="golf_course"](area.region);
          relation["leisure"="golf_course"](area.region);
        );
        out tags center;
    """.trimIndent()

    /** One course and everything inside it, for when the whole-region request is too big for the Overpass server. */
    fun fetchCourse(courseId: Long, osmType: String): String = """
        [out:json][timeout:300];
        $osmType($courseId)->.course;
        .course map_to_area->.area;
        (
          .course;
          ${everythingIn("area.area")}
        );
        out geom;
    """.trimIndent()
}
