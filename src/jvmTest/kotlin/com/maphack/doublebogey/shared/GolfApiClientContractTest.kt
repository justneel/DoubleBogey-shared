package com.maphack.doublebogey.shared

import com.maphack.doublebogey.shared.api.ApiException
import com.maphack.doublebogey.shared.api.GolfApiClient
import io.ktor.client.HttpClient
import io.ktor.client.engine.mock.MockEngine
import io.ktor.client.engine.mock.respond
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpStatusCode
import io.ktor.http.headersOf
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertNotNull
import kotlin.test.assertTrue

/**
 * Checks that the client reads what the course API sends. The files in `src/jvmTest/resources/api` are the Node API's
 * real answers for Buchanan Fields (`server/`), so a change to the API's JSON that the app can't read fails here.
 * To renew them, run the API's tests' fake store through `createApp` and save each response.
 */
class GolfApiClientContractTest {
    private fun fixture(name: String) =
        checkNotNull(javaClass.getResourceAsStream("/api/$name.json")) { "Missing fixture $name" }.bufferedReader().use { it.readText() }

    private val json = headersOf(HttpHeaders.ContentType, "application/json")

    /** A client whose server answers from the fixtures and wants the token "secret". */
    private fun client(token: String? = "secret"): GolfApiClient {
        val engine = MockEngine { request ->
            val path = request.url.encodedPath
            if (request.headers[HttpHeaders.Authorization] != "Bearer secret") {
                return@MockEngine respond("""{"error":"Missing or wrong API token.","code":null}""", HttpStatusCode.Unauthorized, json)
            }
            when {
                path == "/v1/courses" && request.url.parameters["q"] != null -> respond(fixture("courses-search"), headers = json)
                path == "/v1/courses" -> respond(fixture("courses-near"), headers = json)
                path == "/v1/flags" -> respond(fixture("flags"), headers = json)
                path == "/v1/courses/31345297" -> respond(fixture("course-detail"), headers = json)
                path == "/v1/courses/31345297/course" -> respond(fixture("course"), headers = json)
                path == "/v1/courses/31345297/scorecard" -> respond(fixture("scorecard"), headers = json)
                path == "/v1/courses/19305773/course" -> respond(fixture("error-not-mapped"), HttpStatusCode.NotFound, json)
                else -> respond(fixture("error-not-found"), HttpStatusCode.NotFound, json)
            }
        }
        return GolfApiClient(HttpClient(engine), "http://localhost", token)
    }

    @Test
    fun readsCourseSearches() = runTest {
        val nearby = client().nearby(37.98, -122.06, radiusKm = 3.0).single()
        assertEquals("Buchanan Fields Golf Course", nearby.name)
        assertEquals(9, nearby.holeCount)
        assertTrue(nearby.hasScorecard && nearby.mapped)
        assertNotNull(nearby.distanceMeters)
        assertEquals(1, client().search("buchanan").size)
    }

    @Test
    fun readsTheFeatureFlagRules() = runTest {
        val flags = client().flags().flags
        assertEquals(com.maphack.doublebogey.shared.flags.FlagRule(true, 25, listOf("tester-1"), 2), flags["club-wizard"])
        assertEquals(false, flags.getValue("dark-map").enabled)
    }

    @Test
    fun postsACrashReportWithTheToken() = runTest {
        var seen: Triple<String, String, String?>? = null
        val engine = MockEngine { request ->
            seen = Triple(request.method.value, request.url.encodedPath, request.headers[HttpHeaders.Authorization])
            respond("""{"saved":true}""", HttpStatusCode.Created, json)
        }
        val report = com.maphack.doublebogey.shared.crash.CrashReport.from(
            IllegalStateException("boom"), "id-1", "phone", false, 3, "0.3", 1L, "install-1", 34, "Google Pixel", "main",
        )
        GolfApiClient(HttpClient(engine), "http://localhost", "secret").reportCrash(report)
        assertEquals(Triple("POST", "/v1/crashes", "Bearer secret"), seen)
    }

    @Test
    fun aRejectedCrashReportThrowsWithItsStatus() = runTest {
        val engine = MockEngine { respond("""{"error":"Too many.","code":null}""", HttpStatusCode.TooManyRequests, json) }
        val report = com.maphack.doublebogey.shared.crash.CrashReport.from(IllegalStateException(), "i", "phone", false, 1, "1", 1L, "", 1, "d", "t")
        val failure = assertFailsWith<ApiException> { GolfApiClient(HttpClient(engine), "http://localhost", "t").reportCrash(report) }
        assertEquals(429, failure.status)
    }

    @Test
    fun readsTheCourseWithItsScorecardApplied() = runTest {
        val course = client().course(31345297)
        assertEquals(31, course.holes.sumOf { it.par ?: 0 })
        assertEquals(31, course.scorecard!!.totalPar)
        assertTrue(course.holes.all { it.line.size >= 2 })
    }

    @Test
    fun readsTheScorecardAndTheDetail() = runTest {
        assertEquals(31, client().scorecard(31345297).totalPar)
        val detail = client().detail(31345297)
        assertEquals(31, detail.scorecard!!.totalPar)
        assertEquals(31345297, detail.summary.id)
    }

    @Test
    fun aWrongTokenBecomesAnApiException() = runTest {
        val error = assertFailsWith<ApiException> { client(token = "wrong").nearby(37.98, -122.06) }
        assertEquals(401, error.status)
    }

    @Test
    fun anUnknownCourseBecomesAnApiExceptionWithTheServersMessage() = runTest {
        val error = assertFailsWith<ApiException> { client().course(12345) }
        assertEquals(404, error.status)
        assertTrue(error.message!!.contains("isn't in the database"))
    }

    @Test
    fun aCourseWithNoMapDataIsRecognized() = runTest {
        val error = assertFailsWith<ApiException> { client().course(19305773) }
        assertTrue(error.isCourseNotMapped)
        assertEquals("We don't have this course's data yet.", error.message)
    }
}
