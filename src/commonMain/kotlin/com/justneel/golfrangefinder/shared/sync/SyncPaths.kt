package com.justneel.golfrangefinder.shared.sync

/**
 * The Data Layer paths the phone and watch use to share data.
 *
 * - The phone sends courses and the club bag to the watch.
 * - The watch sends finished rounds to the phone.
 */
object SyncPaths {
    private const val COURSES = "/courses"
    const val BAG = "/bag"
    private const val ROUNDS = "/rounds"
    private const val IMAGERY = "/imagery"

    /** The key of the asset that holds a JSON payload. */
    const val PAYLOAD_KEY = "json"

    /** Imagery travels as two assets: the JPEG, and a JSON file saying where the image sits on the map. */
    const val IMAGE_KEY = "image"
    const val IMAGE_BOUNDS_KEY = "bounds"

    fun course(courseId: Long) = "$COURSES/$courseId"
    fun round(roundId: String) = "$ROUNDS/$roundId"
    fun imagery(courseId: Long) = "$IMAGERY/$courseId"

    fun isCourse(path: String) = path.startsWith("$COURSES/")
    fun isRound(path: String) = path.startsWith("$ROUNDS/")
    fun isImagery(path: String) = path.startsWith("$IMAGERY/")

    /** The course ID at the end of an imagery path, or null if the path isn't one. */
    fun imageryCourseId(path: String): Long? = if (isImagery(path)) path.removePrefix("$IMAGERY/").toLongOrNull() else null
    fun isBag(path: String) = path == BAG
}
