package com.maphack.doublebogey.shared.weather

import com.maphack.doublebogey.shared.geo.LatLng
import io.ktor.client.HttpClient
import io.ktor.client.request.get
import io.ktor.client.request.parameter
import io.ktor.client.statement.bodyAsText
import io.ktor.http.isSuccess
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.doubleOrNull
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.longOrNull

/** Asks Open-Meteo (free, no key) for the wind at a point. Open-Meteo's terms ask for credit and non-commercial use of the free tier. */
class OpenMeteoClient(private val http: HttpClient, private val baseUrl: String = "https://api.open-meteo.com") {
    /** The current wind at [at], or null when the answer can't be read. Throws when the request fails. */
    suspend fun wind(at: LatLng): Wind? {
        val response = http.get("${baseUrl.trimEnd('/')}/v1/forecast") {
            parameter("latitude", at.lat)
            parameter("longitude", at.lon)
            parameter("current", "wind_speed_10m,wind_direction_10m,wind_gusts_10m")
            parameter("wind_speed_unit", "ms")
            parameter("timeformat", "unixtime")
        }
        if (!response.status.isSuccess()) throw WeatherException(response.status.value)
        return parse(response.bodyAsText())
    }

    companion object {
        private val json = Json { ignoreUnknownKeys = true }

        /** The wind in an Open-Meteo `current` answer, or null if it lacks a speed or direction. */
        fun parse(body: String): Wind? {
            val current = runCatching { json.parseToJsonElement(body).jsonObject["current"]?.jsonObject }.getOrNull() ?: return null
            val speed = current.number("wind_speed_10m") ?: return null
            val from = current.number("wind_direction_10m") ?: return null
            val time = current["time"]?.jsonPrimitive?.longOrNull ?: 0L
            return Wind(speed, from, current.number("wind_gusts_10m"), time * 1000)
        }

        private fun JsonObject.number(key: String): Double? = this[key]?.jsonPrimitive?.doubleOrNull
    }
}

class WeatherException(val status: Int) : Exception("The weather service answered $status")
