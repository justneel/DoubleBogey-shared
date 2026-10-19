package com.maphack.doublebogey.shared.api

import com.maphack.doublebogey.shared.geo.LatLng
import com.maphack.doublebogey.shared.scorecard.Scorecard
import kotlinx.serialization.Serializable

/** A course in a search result. */
@Serializable
data class CourseSummaryDto(
    val id: Long,
    val name: String?,
    val center: LatLng,
    val holeCount: Int,
    val hasScorecard: Boolean,
    /**
     * False when OpenStreetMap doesn't map this course's holes, so the server has no map data for it. The course is
     * listed so it can be found, but it can't be played yet.
     */
    val mapped: Boolean = true,
    /** How many holes the scorecard has. More than [holeCount] when OpenStreetMap maps only some of the course. */
    val scorecardHoles: Int = 0,
    /** True for a course that is known to be closed. */
    val closed: Boolean = false,
    /** Distance from the search point, when the search was by location. */
    val distanceMeters: Double? = null,
)

/** Everything the server knows about one course, short of the polygons themselves. */
@Serializable
data class CourseDetailDto(
    val summary: CourseSummaryDto,
    val scorecard: Scorecard? = null,
    val ingestedAtMs: Long,
)

@Serializable
data class ErrorDto(val error: String, val code: String? = null)

/** [ErrorDto.code] for a course that's listed but has no map data yet. */
const val ERROR_COURSE_NOT_MAPPED = "course-not-mapped"

/** [ErrorDto.code] for an app older than the server's minimum version. */
const val ERROR_UPDATE_REQUIRED = "update-required"
