package com.justneel.golfrangefinder.shared.model

import kotlinx.serialization.Serializable

/**
 * The ground height along one hole, in meters above sea level, from a terrain model.
 *
 * @property line The height at each point of [Hole.line], in the same order, so it always has as many values as the line.
 * @property green The height at the middle of the green, or null when the green isn't mapped.
 * @property pin The height at the mapped pin, or null when the pin isn't mapped.
 * @property resolutionMeters The size of the terrain model's grid at its coarsest point on this hole: 1 for lidar, 10 for
 * the national 10 m model, 90 for the worldwide model.
 */
@Serializable
data class HoleElevation(
    val line: List<Double>,
    val green: Double? = null,
    val pin: Double? = null,
    val resolutionMeters: Int,
) {
    /**
     * True when the grid is fine enough to adjust a distance for. At Franklin Canyon the 10 m model was off by 3.7 m on
     * average and the 90 m model by 5 m, with misses of 15 and 24 m, so only 10 m or finer counts.
     */
    val isReliable: Boolean get() = resolutionMeters <= RELIABLE_RESOLUTION_METERS

    companion object {
        const val RELIABLE_RESOLUTION_METERS = 10
    }
}
