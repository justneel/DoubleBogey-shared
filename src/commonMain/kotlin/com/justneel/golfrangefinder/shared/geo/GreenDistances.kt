package com.justneel.golfrangefinder.shared.geo

import kotlin.math.hypot

/** Distances from a player to a green, measured along the line from the player to the green center. */
data class GreenDistances(
    val frontMeters: Double,
    val centerMeters: Double,
    val backMeters: Double,
    val pinMeters: Double?,
) {
    val frontYards get() = Geo.metersToYards(frontMeters)
    val centerYards get() = Geo.metersToYards(centerMeters)
    val backYards get() = Geo.metersToYards(backMeters)
    val pinYards get() = pinMeters?.let { Geo.metersToYards(it) }
}

object GreenGeometry {
    /**
     * Computes front, center, and back distances to [green] from [from].
     *
     * Each polygon vertex is projected onto the line from [from] to the green centroid.
     * The smallest projection is the front edge and the largest is the back edge.
     */
    fun distances(from: LatLng, green: List<LatLng>, pin: LatLng? = null): GreenDistances {
        val center = Geo.toLocal(from, Geo.centroid(green))
        val centerDistance = hypot(center.x, center.y)
        if (centerDistance == 0.0) {
            return GreenDistances(0.0, 0.0, 0.0, pin?.let { Geo.distanceMeters(from, it) })
        }
        val ux = center.x / centerDistance
        val uy = center.y / centerDistance
        val projections = green.map { v ->
            val p = Geo.toLocal(from, v)
            p.x * ux + p.y * uy
        }
        return GreenDistances(
            frontMeters = projections.min(),
            centerMeters = centerDistance,
            backMeters = projections.max(),
            pinMeters = pin?.let { Geo.distanceMeters(from, it) },
        )
    }
}
