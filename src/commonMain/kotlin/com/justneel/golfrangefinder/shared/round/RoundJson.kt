package com.justneel.golfrangefinder.shared.round

import kotlinx.serialization.json.Json

/** Reads and writes a [Round] as JSON, for storage and for sending between watch and phone. */
object RoundJson {
    private val json = Json { ignoreUnknownKeys = true }

    fun encode(round: Round): String = json.encodeToString(Round.serializer(), round)

    fun decode(text: String): Round = json.decodeFromString(Round.serializer(), text)
}
