package com.maphack.doublebogey.shared.settings

import com.maphack.doublebogey.shared.flags.FlagConfig
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

/** The phone settings the watch follows. The phone sends them whenever the player changes one. */
@Serializable
data class WatchSettings(
    /** Ask for a thumbs up or down after each shot. When off, every shot counts as a good hit and the thumbs step is skipped. */
    val rateHits: Boolean = true,
    /** Detect swings on the watch and ask for a club. When off, shots are added by hand. */
    val autoShotTracking: Boolean = true,
    /** Buzz the watch when it detects a swing. */
    val swingVibration: Boolean = true,
    /** Debug builds only: how easily the watch detects a swing, from [MIN_SWING_SENSITIVITY] (hard) to [MAX_SWING_SENSITIVITY] (easy). 0 is the normal setting. */
    val swingSensitivity: Int = 0,
    /** Debug builds only: record the watch's motion readings around each swing and send them to the phone. */
    val recordSwingData: Boolean = false,
    /** Debug builds only: append every sensor reading (gyroscope, acceleration, GPS, compass) and what the app did to a log on the watch, for analysis later. */
    val recordAllSensors: Boolean = false,
    /** Debug builds only: the watch follows the phone's virtual player instead of reading its own GPS and compass. */
    val simulateLocation: Boolean = false,
    /** Show the club the app recommends for the distance to the pin. */
    val recommendClub: Boolean = true,
    /** Recommend the club for how far the shot plays once the climb or drop to the pin is counted, and use how far past shots played the same way. */
    val playsLike: Boolean = true,
    /** Show the wind over the course. The phone sends it only while this is on. */
    val showWind: Boolean = true,
    /** Draw the aerial images the phone sent. When off, the watch draws every map from the hole's shapes, and keeps the images it has until the round ends. */
    val aerialImagery: Boolean = true,
    /** Pinch the watch's hole map to zoom. When off, a pinch does nothing. */
    val pinchZoom: Boolean = true,
    /** Press and hold the watch's hole map, then drag, to move it (and drag it once zoomed in). When off, the map stays centered. */
    val panMap: Boolean = true,
    /** Tap the watch's hole map to see how far a spot is, and how far it is from there to the green. */
    val tapToMeasure: Boolean = false,
    /** Keep the watch screen on for the whole round. Uses more battery. */
    val keepScreenOn: Boolean = false,
    /** Show distances in meters instead of yards. */
    val useMeters: Boolean = false,
    /** Mark the shots already taken on the hole map, with the club and a faint trail. */
    val showShotMarkers: Boolean = true,
    /** The hole map goes back to its usual view after 10 seconds without a touch. When off, it stays where the player left it. */
    val mapAutoReturn: Boolean = true,
    /** Show the map that leads to the next tee after a hole. When off, the hole map shows at once. */
    val showWalkToTee: Boolean = true,
    /** Lead the walk to the next tee along the course's cart paths and walking paths, when the course maps them. When off, or with no path to follow, the walk is a straight line. */
    val walkOnPaths: Boolean = true,
    /** Record the round as a golf exercise on the watch (heart rate, calories, steps), and write it to Health Connect on the phone. */
    val recordExercise: Boolean = false,
    /** Debug builds only: the limits that decide when a detected swing counts or is dropped. */
    val tuning: TrackingTuning = TrackingTuning(),
    /** The feature flag rules and the phone's install ID, so the watch decides its flags the way the phone does. */
    val flags: FlagConfig = FlagConfig(),
) {
    fun toJson(): String = json.encodeToString(serializer(), this)

    companion object {
        const val MIN_SWING_SENSITIVITY = -5
        const val MAX_SWING_SENSITIVITY = 5

        // Every field is written, even at its default, so a setting that goes back to its default is still a change the watch hears about.
        private val json = Json { ignoreUnknownKeys = true; encodeDefaults = true }

        fun fromJson(text: String): WatchSettings? = runCatching { json.decodeFromString(serializer(), text) }.getOrNull()
    }
}
