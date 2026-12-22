package com.maphack.doublebogey.shared.flags

import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

/** How one flag is set on the server. A flag the server doesn't list is off in the apps, unless the code says otherwise. */
@Serializable
data class FlagRule(
    /** The master switch. Off, the flag is off for everyone, including the people in [allowIds]. */
    val enabled: Boolean = false,
    /** The share of installs that get the flag, 0 to 100. The same installs stay in as the number goes up. */
    val rolloutPercent: Int = 100,
    /** Installs that always get the flag (while [enabled] and new enough), whatever the rollout says. Used for testers. */
    val allowIds: List<String> = emptyList(),
    /** Apps older than this version code never get the flag, for a feature that needs code an old app doesn't have. */
    val minVersionCode: Int = 0,
)

/** The two apps that the server can require an update of. */
enum class AppKind { Phone, Watch }

/**
 * Everything the server tells the apps: the flags, and the oldest version of each app that may still be used. This is what
 * `GET /v1/flags` answers. The apps keep the last answer, so a required update still holds when the phone is offline.
 */
@Serializable
data class FlagRules(
    val flags: Map<String, FlagRule> = emptyMap(),
    /** Phone apps with a lower version code must be updated before they are used. 0 requires nothing. */
    val minPhoneVersionCode: Int = 0,
    /** The same for the watch app. */
    val minWatchVersionCode: Int = 0,
    /** Said on the screen that asks for the update. Empty uses the app's own words. */
    val updateMessage: String = "",
) {
    /** True when [app], at [versionCode], is older than the server allows. */
    fun updateRequired(app: AppKind, versionCode: Int): Boolean =
        versionCode < if (app == AppKind.Phone) minPhoneVersionCode else minWatchVersionCode

    companion object {
        private val json = Json { ignoreUnknownKeys = true }
        fun fromJson(text: String): FlagRules? = runCatching { json.decodeFromString(serializer(), text) }.getOrNull()
    }
}

/**
 * What a device needs to decide its flags: the rules, and the install they are decided for. The phone's install ID goes to the
 * watch too, so both devices of one player agree.
 */
@Serializable
data class FlagConfig(
    val installId: String = "",
    val rules: FlagRules = FlagRules(),
)

/** A flag the code asks about. Its [default] applies until the server has been reached, and when the server doesn't list the key. */
data class Flag(val key: String, val default: Boolean = false) {
    init {
        require(FLAG_KEY.matches(key)) { "A flag key is lowercase letters, digits and hyphens, such as 'new-club-picker': $key" }
    }

    companion object {
        val FLAG_KEY = Regex("[a-z][a-z0-9-]{0,63}")
    }
}
