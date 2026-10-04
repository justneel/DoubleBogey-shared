package com.justneel.golfrangefinder.shared.sync

import com.justneel.golfrangefinder.shared.round.Device

/**
 * The Data Layer paths the phone and watch use to share data.
 *
 * - The phone sends courses and the club bag to the watch.
 * - The watch sends finished rounds to the phone.
 * - Each device keeps its own copy of the round in progress at `/round/{roundId}/{device}`. A device writes only
 *   its own copy and reads the other's, so neither overwrites the other. Merge the two with `RoundMerge`.
 */
object SyncPaths {
    private const val COURSES = "/courses"
    const val BAG = "/bag"
    private const val ROUNDS = "/rounds"
    private const val IMAGERY = "/imagery"
    private const val ROUND_COPIES = "/round"

    /** The key of the asset that holds a JSON payload. */
    const val PAYLOAD_KEY = "json"

    /** The key of the content hash that every item carries, so a sender can skip an item that hasn't changed. */
    const val HASH_KEY = "hash"

    /** Imagery travels as two assets: the JPEG, and a JSON file saying where the image sits on the map. */
    const val IMAGE_KEY = "image"
    const val IMAGE_BOUNDS_KEY = "bounds"

    fun course(courseId: Long) = "$COURSES/$courseId"
    fun round(roundId: String) = "$ROUNDS/$roundId"
    fun imagery(courseId: Long) = "$IMAGERY/$courseId"

    /** Where [device] keeps its copy of the round in progress. */
    fun roundCopy(roundId: String, device: Device) = "$ROUND_COPIES/$roundId/${device.name.lowercase()}"

    /** The start of the paths of both devices' copies of a round. Use it to find or delete them together. */
    fun roundCopies(roundId: String) = "$ROUND_COPIES/$roundId/"

    fun isCourse(path: String) = path.startsWith("$COURSES/")
    fun isRound(path: String) = path.startsWith("$ROUNDS/")
    fun isImagery(path: String) = path.startsWith("$IMAGERY/")

    /** The course ID at the end of an imagery path, or null if the path isn't one. */
    fun imageryCourseId(path: String): Long? = if (isImagery(path)) path.removePrefix("$IMAGERY/").toLongOrNull() else null
    fun isBag(path: String) = path == BAG
    fun isRoundCopy(path: String) = roundCopyId(path) != null && roundCopyDevice(path) != null

    /** The round ID in a round copy's path, or null if the path isn't one. */
    fun roundCopyId(path: String): String? = roundCopyParts(path)?.first

    /** The device that wrote a round copy's path, or null if the path isn't one. */
    fun roundCopyDevice(path: String): Device? = roundCopyParts(path)?.second

    private fun roundCopyParts(path: String): Pair<String, Device>? {
        if (!path.startsWith("$ROUND_COPIES/")) return null
        val parts = path.removePrefix("$ROUND_COPIES/").split('/')
        if (parts.size != 2 || parts[0].isEmpty()) return null
        val device = Device.entries.firstOrNull { it.name.lowercase() == parts[1] } ?: return null
        return parts[0] to device
    }
}
