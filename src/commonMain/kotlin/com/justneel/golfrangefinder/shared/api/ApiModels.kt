package com.justneel.golfrangefinder.shared.api

import com.justneel.golfrangefinder.shared.geo.LatLng
import com.justneel.golfrangefinder.shared.imagery.ImageBounds
import com.justneel.golfrangefinder.shared.scorecard.Scorecard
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
    /** Distance from the search point, when the search was by location. */
    val distanceMeters: Double? = null,
)

/** Everything the server knows about one course, short of the polygons and imagery themselves. */
@Serializable
data class CourseDetailDto(
    val summary: CourseSummaryDto,
    val scorecard: Scorecard? = null,
    /** The area the stored imagery covers. Null until imagery has been fetched. */
    val imageryBounds: ImageBounds? = null,
    val ingestedAtMs: Long,
)

/** The response header that carries a [MosaicInfoDto] as JSON, next to the image bytes. */
const val MOSAIC_INFO_HEADER = "X-Mosaic-Info"

/** Where a stitched imagery image sits. The image itself comes from the matching `.jpg` endpoint. */
@Serializable
data class MosaicInfoDto(
    val zoom: Int,
    val bounds: ImageBounds,
    val provider: String,
    val attribution: String,
)

@Serializable
data class ErrorDto(val error: String, val code: String? = null)

/** [ErrorDto.code] for a course that's listed but has no map data yet. */
const val ERROR_COURSE_NOT_MAPPED = "course-not-mapped"
