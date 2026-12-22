package com.maphack.doublebogey.shared.sync

import com.maphack.doublebogey.shared.geo.LatLng
import com.maphack.doublebogey.shared.round.Device

/**
 * The Data Layer paths the phone and watch use to share data.
 *
 * - The phone sends courses, imagery, and the club bag to the watch.
 * - Each device keeps its own copy of the round in progress at `/round/{roundId}/{device}`. A device writes only
 *   its own copy and reads the other's, so neither overwrites the other. Merge the two with `RoundMerge`.
 */
object SyncPaths {
    const val COURSES_PREFIX = "/courses"
    const val BAG = "/bag"

    /**
     * How far each club goes, worked out on the phone from every round in its history (`ClubDistances`). The watch keeps no round history,
     * so this is what it recommends a club from.
     */
    const val CLUB_STATS = "/club-stats"

    /** The wind over the course, as `Wind` JSON. The phone fetches it and sends it while the Wind setting is on, and removes it when it's off. */
    const val WIND = "/wind"

    /** The phone settings the watch follows, as `WatchSettings` JSON. */
    const val SETTINGS = "/settings"
    const val IMAGERY_PREFIX = "/imagery"

    /** The start of the path of every exercise summary the watch sends. */
    const val EXERCISE_PREFIX = "/exercise/"

    /** The start of the path of every crash report the watch sends. */
    const val CRASH_PREFIX = "/crash/"

    /** The start of the path of every round copy. */
    const val ROUND_COPIES_PREFIX = "/round/"

    /**
     * The link the phone sends to open the watch app on a round. The watch's manifest has an intent filter for this
     * scheme and host, so change them in both places.
     */
    const val LAUNCH_SCHEME = "doublebogey"
    const val LAUNCH_HOST = "round"

    fun launchLink(roundId: String) = "$LAUNCH_SCHEME://$LAUNCH_HOST/$roundId"

    /**
     * Debug messages the phone sends so one device can drive the watch's simulated sensors while you test indoors.
     * They're messages, not data items, so the Data Layer doesn't keep them. The watch acts on them only in builds
     * that simulate sensors.
     */
    const val DEBUG_PREFIX = "/debug/"
    const val DEBUG_POSITION = "/debug/position"

    /**
     * Debug builds only: the watch sends its motion readings around a swing, with a label, so the phone keeps them
     * for tuning the swing detector. A message, not a data item. Release builds neither send nor read it.
     */
    const val DEBUG_SWING_DATA = "/debug/swing-data"

    /**
     * Debug builds only: the watch's sensor log (Record all sensor data) goes to the phone one finished segment at a time, over a
     * Data Layer channel at [sensorLogChannel]. When the phone has written a segment to its own log, it answers with a
     * [DEBUG_SENSOR_LOG_SAVED] message holding the segment's name, and only then does the watch delete its copy.
     */
    const val DEBUG_SENSOR_LOG_PREFIX = "/debug/sensor-log/"
    const val DEBUG_SENSOR_LOG_SAVED = "/debug/sensor-log-saved"

    /** The channel path for a segment called [name] that is [bytes] long. The phone checks the length, so a cut-off transfer isn't kept. */
    fun sensorLogChannel(name: String, bytes: Long) = "$DEBUG_SENSOR_LOG_PREFIX$name/$bytes"

    /** The name and length in a [sensorLogChannel] path, or null if it isn't one. */
    fun decodeSensorLogChannel(path: String): Pair<String, Long>? {
        if (!path.startsWith(DEBUG_SENSOR_LOG_PREFIX)) return null
        val rest = path.removePrefix(DEBUG_SENSOR_LOG_PREFIX)
        val slash = rest.lastIndexOf('/')
        if (slash <= 0) return null
        val bytes = rest.substring(slash + 1).toLongOrNull() ?: return null
        return rest.substring(0, slash) to bytes
    }

    /**
     * Debug builds only: the watch's debug log (everything `DebugLog` writes) goes to the phone on its own, always, a finished
     * segment at a time over a Data Layer channel at [watchLogChannel], and the phone keeps it in `files/watch-debug.log`. Like the
     * sensor log, the watch deletes a segment only after the phone answers with [DEBUG_WATCH_LOG_SAVED] and the segment's name.
     */
    const val DEBUG_WATCH_LOG_PREFIX = "/debug/watch-log/"
    const val DEBUG_WATCH_LOG_SAVED = "/debug/watch-log-saved"

    fun watchLogChannel(name: String, bytes: Long) = "$DEBUG_WATCH_LOG_PREFIX$name/$bytes"

    /** The name and length in a [watchLogChannel] path, or null if it isn't one. */
    fun decodeWatchLogChannel(path: String): Pair<String, Long>? {
        if (!path.startsWith(DEBUG_WATCH_LOG_PREFIX)) return null
        val rest = path.removePrefix(DEBUG_WATCH_LOG_PREFIX)
        val slash = rest.lastIndexOf('/')
        if (slash <= 0) return null
        val bytes = rest.substring(slash + 1).toLongOrNull() ?: return null
        return rest.substring(0, slash) to bytes
    }

    /**
     * Debug builds only: **Screenshot the watch** on the phone. The phone sends [DEBUG_REPORT_REQUEST] with a report ID, and the
     * watch answers with a zip (the screenshot and everything it knows, see `WatchReport`) over a Data Layer channel at
     * [reportChannel]. Release builds neither send nor read them.
     */
    const val DEBUG_REPORT_REQUEST = "/debug/report-request"
    const val DEBUG_REPORT_PREFIX = "/debug/report/"

    /** The channel path for the zip of report [id] that is [bytes] long. The phone checks the length, so a cut-off transfer isn't kept. */
    fun reportChannel(id: String, bytes: Long) = "$DEBUG_REPORT_PREFIX$id/$bytes"

    /** The report ID and length in a [reportChannel] path, or null if it isn't one. */
    fun decodeReportChannel(path: String): Pair<String, Long>? {
        if (!path.startsWith(DEBUG_REPORT_PREFIX)) return null
        val rest = path.removePrefix(DEBUG_REPORT_PREFIX)
        val slash = rest.lastIndexOf('/')
        if (slash <= 0) return null
        val bytes = rest.substring(slash + 1).toLongOrNull() ?: return null
        return rest.substring(0, slash) to bytes
    }

    /**
     * The watch sends the screenshot of report [id] by itself, ahead of the zip, so the phone can show it while the rest is still
     * being collected. [reportScreenshotChannel] carries the PNG, or, when there is no picture, the reason as text ([picture] false).
     */
    const val DEBUG_REPORT_SCREENSHOT_PREFIX = "/debug/report-screenshot/"

    fun reportScreenshotChannel(id: String, bytes: Long, picture: Boolean) =
        "$DEBUG_REPORT_SCREENSHOT_PREFIX$id/${if (picture) "png" else "problem"}/$bytes"

    /** What an early screenshot channel path says, or null if it isn't one. */
    data class ReportScreenshotChannel(val id: String, val bytes: Long, val picture: Boolean)

    fun decodeReportScreenshotChannel(path: String): ReportScreenshotChannel? {
        if (!path.startsWith(DEBUG_REPORT_SCREENSHOT_PREFIX)) return null
        val parts = path.removePrefix(DEBUG_REPORT_SCREENSHOT_PREFIX).split('/')
        if (parts.size != 3 || parts[0].isEmpty()) return null
        val picture = when (parts[1]) {
            "png" -> true
            "problem" -> false
            else -> return null
        }
        return ReportScreenshotChannel(parts[0], parts[2].toLongOrNull() ?: return null, picture)
    }

    /**
     * The capability the watch app declares in `wear/src/main/res/values/wear.xml`. A phone that finds a reachable node
     * with it knows the watch is connected and has the app, which a paired watch alone doesn't say.
     */
    const val WATCH_APP_CAPABILITY = "double_bogey_watch"

    /** The key of the asset that holds a JSON payload. */
    const val PAYLOAD_KEY = "json"

    /** The key of the content hash that every item carries, so a sender can skip an item that hasn't changed. */
    const val HASH_KEY = "hash"

    /** Imagery travels as two assets, one data item per hole: the JPEG, and a JSON file saying where the image sits on the map. */
    const val IMAGE_KEY = "image"
    const val IMAGE_BOUNDS_KEY = "bounds"

    fun course(courseId: Long) = "$COURSES_PREFIX/$courseId"
    fun imagery(courseId: Long, holeRef: Int) = "$IMAGERY_PREFIX/$courseId/$holeRef"

    /** Where [device] keeps its copy of the round in progress. */
    fun roundCopy(roundId: String, device: Device) = "$ROUND_COPIES_PREFIX$roundId/${device.name.lowercase()}"

    /** The start of the paths of both devices' copies of a round. Use it to find or delete them together. */
    fun roundCopies(roundId: String) = "$ROUND_COPIES_PREFIX$roundId/"

    /** Where the watch puts the [com.maphack.doublebogey.shared.exercise.ExerciseSummary] of a round. */
    fun exercise(roundId: String) = "$EXERCISE_PREFIX$roundId"

    /** Where the watch puts a [com.maphack.doublebogey.shared.crash.CrashReport] for the phone to upload. */
    fun crash(id: String) = "$CRASH_PREFIX$id"

    fun isCrash(path: String) = path.startsWith(CRASH_PREFIX) && path.length > CRASH_PREFIX.length

    fun isExercise(path: String) = path.startsWith(EXERCISE_PREFIX) && path.length > EXERCISE_PREFIX.length

    fun isCourse(path: String) = path.startsWith("$COURSES_PREFIX/")
    fun isImagery(path: String) = path.startsWith("$IMAGERY_PREFIX/")

    /** The course ID and hole in an imagery path, or null if the path isn't one. */
    fun imageryKey(path: String): Pair<Long, Int>? {
        if (!isImagery(path)) return null
        val parts = path.removePrefix("$IMAGERY_PREFIX/").split('/')
        if (parts.size != 2) return null
        val courseId = parts[0].toLongOrNull() ?: return null
        val holeRef = parts[1].toIntOrNull() ?: return null
        return courseId to holeRef
    }
    fun isBag(path: String) = path == BAG
    fun isClubStats(path: String) = path == CLUB_STATS
    fun isWind(path: String) = path == WIND
    fun isSettings(path: String) = path == SETTINGS
    fun isRoundCopy(path: String) = roundCopyId(path) != null && roundCopyDevice(path) != null

    /** The round ID in a round copy's path, or null if the path isn't one. */
    fun roundCopyId(path: String): String? = roundCopyParts(path)?.first

    /** The device that wrote a round copy's path, or null if the path isn't one. */
    fun roundCopyDevice(path: String): Device? = roundCopyParts(path)?.second

    private fun roundCopyParts(path: String): Pair<String, Device>? {
        if (!path.startsWith(ROUND_COPIES_PREFIX)) return null
        val parts = path.removePrefix(ROUND_COPIES_PREFIX).split('/')
        if (parts.size != 2 || parts[0].isEmpty()) return null
        val device = Device.entries.firstOrNull { it.name.lowercase() == parts[1] } ?: return null
        return parts[0] to device
    }

    /** The payload of a [DEBUG_POSITION] message: "lat,lon". */
    fun encodePosition(p: LatLng): ByteArray = "${p.lat},${p.lon}".toByteArray()

    /** The position in a [DEBUG_POSITION] payload, or null if it isn't one. */
    fun decodePosition(payload: ByteArray): LatLng? {
        val parts = payload.decodeToString().split(',')
        if (parts.size != 2) return null
        val lat = parts[0].toDoubleOrNull() ?: return null
        val lon = parts[1].toDoubleOrNull() ?: return null
        return LatLng(lat, lon)
    }
}
