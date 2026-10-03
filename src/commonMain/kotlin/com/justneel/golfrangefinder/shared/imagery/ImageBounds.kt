package com.justneel.golfrangefinder.shared.imagery

import com.justneel.golfrangefinder.shared.geo.LatLng
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

/**
 * Where an aerial image sits on the map. The image covers the rectangle between the two corners
 * (in Web Mercator, as most imagery services serve it) and is [width] by [height] pixels.
 */
@Serializable
data class ImageBounds(
    val minLat: Double,
    val minLon: Double,
    val maxLat: Double,
    val maxLon: Double,
    val width: Int,
    val height: Int,
) {
    val northWest: LatLng get() = LatLng(maxLat, minLon)
    val northEast: LatLng get() = LatLng(maxLat, maxLon)
    val southWest: LatLng get() = LatLng(minLat, minLon)

    fun contains(p: LatLng): Boolean = p.lat in minLat..maxLat && p.lon in minLon..maxLon

    companion object {
        private val json = Json { ignoreUnknownKeys = true }

        fun decode(text: String): ImageBounds = json.decodeFromString(serializer(), text)
    }
}
