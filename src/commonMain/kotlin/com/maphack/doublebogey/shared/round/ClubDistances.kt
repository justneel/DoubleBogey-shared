package com.maphack.doublebogey.shared.round

import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

/**
 * What the phone knows about how far each club goes, sent to the watch at `SyncPaths.CLUB_STATS`. The watch keeps no past rounds, so it
 * recommends clubs from this. Both ways of measuring are in it, because the **Plays like** setting can change on the watch at any time.
 */
@Serializable
data class ClubDistances(
    /** The distance each shot went on the ground. */
    val flat: List<ClubStats> = emptyList(),
    /** What each shot would have gone on the flat (see [Shot.playsLikeYards]). */
    val playsLike: List<ClubStats> = emptyList(),
) {
    /** The stats to recommend from, keyed by [ClubStats.key]. */
    fun forSetting(playsLike: Boolean): Map<String, ClubStats> =
        (if (playsLike) this.playsLike else flat).associateBy { ClubStats.key(it.clubId, it.swingId) }

    fun toJson(): String = json.encodeToString(serializer(), this)

    companion object {
        private val json = Json { ignoreUnknownKeys = true }

        fun from(shots: List<Shot>) = ClubDistances(
            flat = ClubStats.compute(shots, playsLike = false).values.toList(),
            playsLike = ClubStats.compute(shots, playsLike = true).values.toList(),
        )

        /** The distances in [text], or null if it can't be read. */
        fun fromJson(text: String): ClubDistances? = runCatching { json.decodeFromString(serializer(), text) }.getOrNull()
    }
}
