package com.justneel.golfrangefinder.shared.osm

import kotlinx.serialization.Serializable

/** The subset of an Overpass JSON response (requested with `out geom`) that the app reads. */
@Serializable
data class OverpassResponse(
    val elements: List<OverpassElement> = emptyList(),
    val remark: String? = null,
)

@Serializable
data class OverpassElement(
    val type: String,
    val id: Long,
    val lat: Double? = null,
    val lon: Double? = null,
    val tags: Map<String, String> = emptyMap(),
    val geometry: List<OverpassPoint>? = null,
    val members: List<OverpassMember>? = null,
    val center: OverpassPoint? = null,
)

@Serializable
data class OverpassPoint(val lat: Double, val lon: Double)

@Serializable
data class OverpassMember(
    val type: String,
    val ref: Long,
    val role: String = "",
    val geometry: List<OverpassPoint>? = null,
)
