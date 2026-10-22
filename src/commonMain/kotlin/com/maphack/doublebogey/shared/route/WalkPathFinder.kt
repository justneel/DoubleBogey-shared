package com.maphack.doublebogey.shared.route

import com.maphack.doublebogey.shared.geo.LatLng
import com.maphack.doublebogey.shared.model.Course

/**
 * Finds the way to walk to a tee along a course's paths. It builds the [PathNetwork] once per course, so asking again with every GPS
 * fix costs a search and not a rebuild.
 */
class WalkPathFinder {
    private var paths: List<List<LatLng>>? = null
    private var network: PathNetwork? = null

    /** The path route from [from] to [to] on [course], or null when the course has no paths or none helps. */
    fun route(course: Course, from: LatLng, to: LatLng): PathRoute? {
        if (course.paths.isEmpty()) return null
        // The same course arrives as the same list, so a list that's the same one means the same network.
        if (paths !== course.paths) {
            network = PathNetwork(course.paths)
            paths = course.paths
        }
        return network?.route(from, to)
    }
}
