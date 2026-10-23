package com.maphack.doublebogey.shared.osm

import com.maphack.doublebogey.shared.model.Course
import io.ktor.client.HttpClient
import io.ktor.client.plugins.HttpTimeout
import io.ktor.client.plugins.defaultRequest
import io.ktor.client.request.forms.submitForm
import io.ktor.client.request.header
import io.ktor.client.statement.bodyAsText
import io.ktor.http.HttpHeaders
import io.ktor.http.parameters
import kotlinx.serialization.json.Json

class OverpassException(message: String, cause: Throwable? = null) : Exception(message, cause)

/**
 * Sends Overpass QL queries. The public Overpass servers are often overloaded,
 * so the client tries each endpoint in order and returns the first valid response.
 */
class OverpassClient(
    private val endpoints: List<String> = DEFAULT_ENDPOINTS,
    private val http: HttpClient = defaultHttpClient(),
    /** Sent with every request. They go to every endpoint. */
    private val headers: Map<String, String> = emptyMap(),
) {
    private val json = Json { ignoreUnknownKeys = true }

    suspend fun fetchCourse(courseId: Long, osmType: String = "way"): Course {
        require(osmType == "way" || osmType == "relation") { "OSM type must be way or relation, not $osmType" }
        val response = query(OverpassQueries.courseFeatures(courseId, osmType))
        return OsmCourseParser.parse(response, courseId)
    }

    /** Lists golf courses (name and ID only) near a point. */
    suspend fun findCoursesNear(lat: Double, lon: Double, radiusMeters: Int = 5_000): List<CourseSummary> =
        query(OverpassQueries.coursesNear(lat, lon, radiusMeters)).elements
            .filter { it.tags["leisure"] == "golf_course" }
            .map { CourseSummary(it.id, it.type, it.tags["name"]) }

    suspend fun query(ql: String): OverpassResponse = json.decodeFromString(OverpassResponse.serializer(), queryRaw(ql).body)

    /** The raw JSON text of the first valid response, and the endpoint that gave it. Used to save a response unchanged. */
    suspend fun queryRaw(ql: String): RawResponse {
        val failures = mutableListOf<String>()
        for (endpoint in endpoints) {
            try {
                val body = http.submitForm(endpoint, parameters { append("data", ql) }) {
                    this@OverpassClient.headers.forEach { (name, value) -> header(name, value) }
                }.bodyAsText()
                // Overpass reports some errors as an HTML or XML page with a 200 status.
                if (!body.trimStart().startsWith("{")) {
                    failures += "$endpoint: server returned a non-JSON error page"
                    continue
                }
                val parsed = json.decodeFromString(OverpassResponse.serializer(), body)
                // A timeout or memory error can come with part of the data. Saving that would leave holes in the dataset.
                if (parsed.remark?.contains("error", ignoreCase = true) == true) {
                    failures += "$endpoint: ${parsed.remark}"
                    continue
                }
                return RawResponse(body, endpoint)
            } catch (e: Exception) {
                failures += "$endpoint: ${e.message ?: e::class.simpleName}"
            }
        }
        throw OverpassException("All Overpass endpoints failed:\n" + failures.joinToString("\n"))
    }

    companion object {
        val DEFAULT_ENDPOINTS = listOf(
            "https://overpass-api.de/api/interpreter",
            "https://overpass.private.coffee/api/interpreter",
            "https://overpass.kumi.systems/api/interpreter",
        )

        fun defaultHttpClient(requestTimeoutMs: Long = 60_000) = HttpClient {
            install(HttpTimeout) {
                requestTimeoutMillis = requestTimeoutMs
                connectTimeoutMillis = 10_000
            }
            defaultRequest {
                // Overpass operators ask clients to identify themselves.
                header(HttpHeaders.UserAgent, "DoubleBogey/0.1 (prototype)")
            }
        }
    }
}

/** An Overpass response exactly as the server sent it. */
data class RawResponse(val body: String, val endpoint: String)

data class CourseSummary(val osmId: Long, val osmType: String, val name: String?)
