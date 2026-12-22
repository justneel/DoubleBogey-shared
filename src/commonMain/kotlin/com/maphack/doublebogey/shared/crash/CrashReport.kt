package com.maphack.doublebogey.shared.crash

import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

/**
 * One crash, as the app that crashed wrote it down. The phone uploads it to the server (its own, and the watch's, which reaches the
 * phone over the Data Layer). It holds no course, round, location, or name: the stack trace, the exception's message, the
 * app and device versions, and the random install ID.
 */
@Serializable
data class CrashReport(
    /** Random, made when the crash happened. The server keeps one report per ID, so an upload that is sent twice isn't counted twice. */
    val id: String,
    /** [APP_PHONE] or [APP_WATCH]. */
    val app: String,
    /** True for a debug build, so crashes while developing can be left out. */
    val debug: Boolean,
    val versionCode: Int,
    val versionName: String,
    val occurredAtMs: Long,
    /** The install the flags are decided for, so a crash can be matched to a rollout. Empty before the app had heard from the phone or server. */
    val installId: String,
    val androidSdk: Int,
    /** Manufacturer and model. */
    val device: String,
    val thread: String,
    /** The class of the exception that started it, which is the root cause when there is one. */
    val exception: String,
    val message: String,
    val stackTrace: String,
    /** Crashes with the same fingerprint are the same bug: see [CrashFingerprint]. */
    val fingerprint: String,
) {
    fun toJson(): String = json.encodeToString(serializer(), this)

    companion object {
        const val APP_PHONE = "phone"
        const val APP_WATCH = "watch"
        const val MAX_MESSAGE = 500
        const val MAX_STACK_TRACE = 16_000

        private val json = Json { ignoreUnknownKeys = true; encodeDefaults = true }

        fun fromJson(text: String): CrashReport? = runCatching { json.decodeFromString(serializer(), text) }.getOrNull()

        fun from(
            throwable: Throwable,
            id: String,
            app: String,
            debug: Boolean,
            versionCode: Int,
            versionName: String,
            occurredAtMs: Long,
            installId: String,
            androidSdk: Int,
            device: String,
            thread: String,
        ): CrashReport {
            val stack = throwable.stackTraceToString()
            return CrashReport(
                id = id, app = app, debug = debug, versionCode = versionCode, versionName = versionName,
                occurredAtMs = occurredAtMs, installId = installId, androidSdk = androidSdk, device = device, thread = thread,
                exception = CrashFingerprint.rootException(stack),
                message = (throwable.message ?: "").take(MAX_MESSAGE),
                stackTrace = stack.take(MAX_STACK_TRACE),
                fingerprint = CrashFingerprint.of(stack),
            )
        }
    }
}

/**
 * Tells one bug from another. It's a hash of the root cause's exception class and its top frames' classes and methods, so the same bug
 * has the same fingerprint when the message differs, on another phone, or in another version where the line numbers moved.
 */
object CrashFingerprint {
    private const val FRAMES = 5

    /** The part of a printed stack trace that belongs to the root cause: from its last "Caused by:" line, or all of it. */
    private fun rootBlock(stackTrace: String): List<String> {
        val lines = stackTrace.lines()
        val start = lines.indexOfLast { it.startsWith("Caused by: ") }.coerceAtLeast(0)
        return lines.drop(start)
    }

    /** The exception class of the root cause, such as `java.lang.IllegalStateException`. */
    fun rootException(stackTrace: String): String =
        rootBlock(stackTrace).firstOrNull().orEmpty().removePrefix("Caused by: ").substringBefore(": ").trim()

    fun of(stackTrace: String): String {
        val frames = rootBlock(stackTrace)
            .filter { it.trimStart().startsWith("at ") }
            .take(FRAMES)
            .map { it.trim().removePrefix("at ").substringBefore('(') }
        return fnv1a64Hex("${rootException(stackTrace)}|${frames.joinToString("|")}")
    }

    private fun fnv1a64Hex(text: String): String {
        var hash = -0x340d631b7bdddcdbL // 0xcbf29ce484222325
        for (byte in text.encodeToByteArray()) {
            hash = (hash xor (byte.toLong() and 0xff)) * 0x100000001b3L
        }
        return hash.toULong().toString(16).padStart(16, '0')
    }
}
