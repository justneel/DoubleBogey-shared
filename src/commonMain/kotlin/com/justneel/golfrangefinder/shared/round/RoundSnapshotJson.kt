package com.justneel.golfrangefinder.shared.round

import kotlinx.serialization.json.Json

/** Reads and writes a [RoundSnapshot] as JSON. */
object RoundSnapshotJson {
    private val json = Json { ignoreUnknownKeys = true }

    fun encode(snapshot: RoundSnapshot): String = json.encodeToString(RoundSnapshot.serializer(), snapshot)

    fun decode(text: String): RoundSnapshot = json.decodeFromString(RoundSnapshot.serializer(), text)
}
