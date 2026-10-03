package com.justneel.golfrangefinder.shared.model

import kotlinx.serialization.json.Json

/** Reads and writes a [Course] as JSON, for storage and for sending between phone and watch. */
object CourseJson {
    private val json = Json { ignoreUnknownKeys = true }

    fun encode(course: Course): String = json.encodeToString(Course.serializer(), course)

    fun decode(text: String): Course = json.decodeFromString(Course.serializer(), text)
}
