package com.justneel.golfrangefinder.shared.api

import com.justneel.golfrangefinder.shared.imagery.HOLE_IMAGERY_ZOOM
import com.justneel.golfrangefinder.shared.model.Course
import com.justneel.golfrangefinder.shared.model.CourseJson
import com.justneel.golfrangefinder.shared.scorecard.Scorecard
import io.ktor.client.HttpClient
import io.ktor.client.request.get
import io.ktor.client.request.header
import io.ktor.client.request.parameter
import io.ktor.client.statement.HttpResponse
import io.ktor.client.statement.bodyAsBytes
import io.ktor.client.statement.bodyAsText
import io.ktor.http.HttpHeaders
import io.ktor.http.isSuccess
import kotlinx.serialization.builtins.ListSerializer
import kotlinx.serialization.json.Json

/** The server answered with an error, or couldn't be understood. */
class ApiException(val status: Int, message: String, val code: String? = null) : Exception(message) {
    val isCourseNotMapped: Boolean get() = code == ERROR_COURSE_NOT_MAPPED
}

/** An imagery image from the server and where it sits on the map. */
class MosaicImage(val jpeg: ByteArray, val info: MosaicInfoDto)

/**
 * Talks to the backend server. The phone uses this to find and download courses.
 *
 * @param baseUrl The server's address, such as `https://golf.example.com`.
 * @param token The API token, sent as a bearer token. Null or empty sends none.
 */
class GolfApiClient(
    private val http: HttpClient,
    baseUrl: String,
    private val token: String? = null,
) {
    private val root = baseUrl.trimEnd('/')
    private val json = Json { ignoreUnknownKeys = true }

    /** Courses near a point, nearest first. */
    suspend fun nearby(lat: Double, lon: Double, radiusKm: Double = 10.0): List<CourseSummaryDto> =
        decode(ListSerializer(CourseSummaryDto.serializer()), get("/v1/courses") {
            parameter("lat", lat); parameter("lon", lon); parameter("radiusKm", radiusKm)
        }.text())

    /** Checks that the server is reachable and accepts the token. Throws [ApiException] if not. */
    suspend fun checkConnection() {
        get("/v1/courses") { parameter("lat", 0.0); parameter("lon", 0.0); parameter("radiusKm", 1.0) }
    }

    /** Courses whose name contains [text]. */
    suspend fun search(text: String): List<CourseSummaryDto> =
        decode(ListSerializer(CourseSummaryDto.serializer()), get("/v1/courses") { parameter("q", text) }.text())

    suspend fun detail(courseId: Long): CourseDetailDto =
        decode(CourseDetailDto.serializer(), get("/v1/courses/$courseId").text())

    /** The course's geometry with the scorecard's hole numbers and pars applied. */
    suspend fun course(courseId: Long): Course = CourseJson.decode(get("/v1/courses/$courseId/course").text())

    suspend fun scorecard(courseId: Long): Scorecard =
        decode(Scorecard.serializer(), get("/v1/courses/$courseId/scorecard").text())

    /**
     * An image of the course, or of one hole when [holeNumber] is given. The server may use a lower [zoom] than asked
     * for if the image would be too big. [MosaicImage.info] says what it used, and where the image sits.
     */
    suspend fun mosaic(courseId: Long, zoom: Int = 18, holeNumber: Int? = null, marginMeters: Double? = null): MosaicImage {
        val response = get("/v1/courses/$courseId/imagery/mosaic.jpg") {
            parameter("zoom", zoom)
            holeNumber?.let { parameter("hole", it) }
            marginMeters?.let { parameter("marginMeters", it) }
        }
        val header = response.headers[MOSAIC_INFO_HEADER]
            ?: throw ApiException(200, "The server's answer didn't say where the image sits.")
        return MosaicImage(response.bytes(), decode(MosaicInfoDto.serializer(), header))
    }

    /** The image the apps draw behind hole [holeRef]: the finest zoom, over the hole and a margin around it. */
    suspend fun holeImagery(courseId: Long, holeRef: Int): MosaicImage = mosaic(courseId, zoom = HOLE_IMAGERY_ZOOM, holeNumber = holeRef)

    // --- Plumbing ---

    private suspend fun get(path: String, configure: io.ktor.client.request.HttpRequestBuilder.() -> Unit = {}): HttpResponse {
        val response = http.get("$root$path") {
            token?.takeIf { it.isNotEmpty() }?.let { header(HttpHeaders.Authorization, "Bearer $it") }
            configure()
        }
        if (!response.status.isSuccess()) {
            val error = runCatching { json.decodeFromString(ErrorDto.serializer(), response.bodyAsText()) }.getOrNull()
            throw ApiException(response.status.value, error?.error ?: "The server answered ${response.status.value}.", error?.code)
        }
        return response
    }

    private suspend fun HttpResponse.text() = bodyAsText()
    private suspend fun HttpResponse.bytes() = bodyAsBytes()

    private fun <T> decode(serializer: kotlinx.serialization.KSerializer<T>, text: String): T = try {
        json.decodeFromString(serializer, text)
    } catch (e: Exception) {
        throw ApiException(200, "The server's answer wasn't what was expected: ${e.message}")
    }
}
