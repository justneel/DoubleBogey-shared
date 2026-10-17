package com.maphack.doublebogey.shared.round

import com.maphack.doublebogey.shared.model.Course
import com.maphack.doublebogey.shared.model.Hole

/** The order the player plays a course's holes. */
object HoleSequence {
    /** Holes in numeric order, starting at [startingHole] and wrapping around. Falls back to the first hole if [startingHole] doesn't exist. */
    fun order(course: Course, startingHole: Int = 1): List<Hole> {
        val sorted = course.holes.sortedBy { it.ref }
        val start = sorted.indexOfFirst { it.ref == startingHole }.coerceAtLeast(0)
        return sorted.drop(start) + sorted.take(start)
    }
}
