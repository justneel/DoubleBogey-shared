package com.justneel.golfrangefinder.shared.debug

import com.justneel.golfrangefinder.shared.club.ClubBag
import com.justneel.golfrangefinder.shared.round.HoleTracking
import com.justneel.golfrangefinder.shared.round.RoundSnapshot
import com.justneel.golfrangefinder.shared.round.Shot
import com.justneel.golfrangefinder.shared.settings.WatchSettings
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject

/**
 * Debug builds only: everything the watch knew when the phone asked for a screenshot (**Settings > Debug builds > Screenshot the
 * watch**), so the screen in the picture can be rebuilt on a computer. It is `report.json` in the zip the watch sends. The zip also
 * holds `screenshot.png`, `course.json`, `debug-log.txt` and the images named in [images].
 *
 * The inputs of the round screens are all here: the round, what the watch tracks about the player, the GPS fix and compass, the
 * settings, the bag, the shots that club stats come from, and the state the screens keep to themselves ([ui]).
 */
@Serializable
data class WatchReport(
    val id: String,
    val takenAtMs: Long,
    /** The app's version and build type, such as "0.1 debug". */
    val app: String,
    val device: ReportDevice,
    val settings: WatchSettings,
    val session: ReportSession,
    val bag: ClubBag,
    /** Every shot in the watch's round history. Club stats, and so the club suggestions, come from them. */
    val pastShots: List<Shot> = emptyList(),
    /** The aerial images the watch held for the course in play. Missing from the zip means the watch didn't have them. */
    val images: List<ReportImage> = emptyList(),
    /**
     * What the screens and view models publish about themselves, keyed by name: the page, the overlay, the map's zoom and pan, the
     * step of confirming a shot, the compass, the recent GPS fixes, the route, and a summary of what the view model drew.
     */
    val ui: JsonObject = JsonObject(emptyMap()),
    /** The name of the screenshot in the zip, or null when the watch couldn't take one (see [screenshotProblem]). */
    val screenshot: String? = null,
    val screenshotProblem: String? = null,
    /** The last lines of the watch's debug log, oldest first. */
    val log: List<String> = emptyList(),
) {
    fun toJson(): String = json.encodeToString(serializer(), this)

    companion object {
        const val FILE = "report.json"
        const val SCREENSHOT_FILE = "screenshot.png"
        const val COURSE_FILE = "course.json"
        const val LOG_FILE = "debug-log.txt"

        private val json = Json { ignoreUnknownKeys = true; encodeDefaults = true; prettyPrint = true }

        fun fromJson(text: String): WatchReport = json.decodeFromString(serializer(), text)
    }
}

@Serializable
data class ReportDevice(
    val manufacturer: String,
    val model: String,
    val sdk: Int,
    val widthPx: Int,
    val heightPx: Int,
    val widthDp: Int,
    val heightDp: Int,
    val density: Float,
    val fontScale: Float,
    val round: Boolean,
    val locale: String,
    val timeZone: String,
    /** True when the app was on screen. */
    val appVisible: Boolean,
)

/** What the round session held. The course is `course.json`. */
@Serializable
data class ReportSession(
    val round: RoundSnapshot? = null,
    val tracking: HoleTracking = HoleTracking(),
    val loading: Boolean = false,
    val error: String? = null,
    val finishedRoundId: String? = null,
    val hasGpsFix: Boolean = false,
    val accuracyMeters: Float? = null,
)

/** One aerial image in the zip: [holeRef] is [com.justneel.golfrangefinder.shared.imagery.OVERVIEW_IMAGERY_REF] for the whole course. */
@Serializable
data class ReportImage(val courseId: Long, val holeRef: Int, val jpeg: String, val bounds: String)

/**
 * What the phone keeps beside a report (`report-meta.json`): the note the player wrote about what is wrong. [handled] is for the
 * computer to set when it has dealt with the note.
 */
@Serializable
data class ReportMeta(
    val id: String,
    val takenAtMs: Long,
    val note: String = "",
    val hasScreenshot: Boolean = true,
    val handled: Boolean = false,
) {
    fun toJson(): String = json.encodeToString(serializer(), this)

    companion object {
        const val FILE = "report-meta.json"

        private val json = Json { ignoreUnknownKeys = true; encodeDefaults = true; prettyPrint = true }

        fun fromJson(text: String): ReportMeta = json.decodeFromString(serializer(), text)
    }
}
