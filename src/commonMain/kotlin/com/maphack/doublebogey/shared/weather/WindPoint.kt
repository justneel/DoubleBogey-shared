package com.maphack.doublebogey.shared.weather

import com.maphack.doublebogey.shared.geo.LatLng
import com.maphack.doublebogey.shared.model.Course

/** Where to ask for the wind over this course: the middle of its holes' end points, or null when no hole has a line. */
fun Course.windPoint(): LatLng? {
    val points = holes.flatMap { listOfNotNull(it.line.firstOrNull(), it.line.lastOrNull()) }
    if (points.isEmpty()) return null
    return LatLng(points.map { it.lat }.average(), points.map { it.lon }.average())
}
