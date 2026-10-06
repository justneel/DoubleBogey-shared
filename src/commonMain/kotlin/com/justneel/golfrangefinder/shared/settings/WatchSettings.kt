package com.justneel.golfrangefinder.shared.settings

import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

/** The phone settings the watch follows. The phone sends them whenever the player changes one. */
@Serializable
data class WatchSettings(
    /** Ask for a thumbs up or down after each shot. When off, every shot counts as a good hit and the thumbs step is skipped. */
    val rateHits: Boolean = true,
    /** Debug builds only: record the watch's motion readings around each swing and send them to the phone. */
    val recordSwingData: Boolean = false,
) {
    fun toJson(): String = json.encodeToString(serializer(), this)

    companion object {
        private val json = Json { ignoreUnknownKeys = true }

        fun fromJson(text: String): WatchSettings? = runCatching { json.decodeFromString(serializer(), text) }.getOrNull()
    }
}
