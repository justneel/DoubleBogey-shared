package com.justneel.golfrangefinder.shared.model

/** What OpenStreetMap has mapped for one hole. Missing features limit what the watch can show. */
data class HoleCoverage(
    val holeRef: Int,
    val hasGreen: Boolean,
    val hasPin: Boolean,
    val hasFairway: Boolean,
    val bunkerCount: Int,
    val waterCount: Int,
) {
    /** The watch can show front, center, and back distances only when the green is mapped. */
    val hasGreenDistances: Boolean get() = hasGreen
}

data class CourseCoverage(val holes: List<HoleCoverage>) {
    val holesWithGreen: Int get() = holes.count { it.hasGreen }
    val holesWithPin: Int get() = holes.count { it.hasPin }
    val holesWithFairway: Int get() = holes.count { it.hasFairway }
    val totalBunkers: Int get() = holes.sumOf { it.bunkerCount }

    /** True when every hole has a green, so the watch can measure to every green. */
    val isPlayable: Boolean get() = holes.isNotEmpty() && holes.all { it.hasGreen }

    companion object {
        fun analyze(course: Course): CourseCoverage = CourseCoverage(
            course.holes.map { hole ->
                HoleCoverage(
                    holeRef = hole.ref,
                    hasGreen = hole.green != null,
                    hasPin = hole.pin != null,
                    hasFairway = hole.fairways.isNotEmpty(),
                    bunkerCount = hole.bunkers.size,
                    waterCount = hole.water.size,
                )
            },
        )
    }
}
