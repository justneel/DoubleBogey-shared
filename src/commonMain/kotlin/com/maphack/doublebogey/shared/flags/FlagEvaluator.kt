package com.maphack.doublebogey.shared.flags

/** Why a flag came out as it did. */
enum class FlagReason { NotListed, Disabled, TooOld, Allowed, Everyone, Nobody, Split, NoInstallId }

data class FlagDecision(val enabled: Boolean, val reason: FlagReason)

/**
 * The rules for who gets a flag. They run on the device, so a rollout needs no account and no call to the server, and a device
 * that is offline keeps the answers it had.
 */
object FlagEvaluator {
    /** Which of 100 buckets an install falls in for a flag. The flag key is part of the hash, so one flag's early adopters aren't another's. */
    fun bucket(flagKey: String, installId: String): Int {
        var hash = 0x811c9dc5.toInt()
        for (byte in "$flagKey:$installId".encodeToByteArray()) {
            hash = (hash xor (byte.toInt() and 0xff)) * 0x01000193
        }
        // FNV-1a leaves the low bits weak for short keys, so mix them before taking a remainder.
        hash = hash xor (hash ushr 16)
        hash *= 0x85ebca6b.toInt()
        hash = hash xor (hash ushr 13)
        hash *= 0xc2b2ae35.toInt()
        hash = hash xor (hash ushr 16)
        return ((hash.toLong() and 0xffffffffL) % 100).toInt()
    }

    fun evaluate(rule: FlagRule?, flagKey: String, installId: String, versionCode: Int): FlagDecision {
        if (rule == null) return FlagDecision(false, FlagReason.NotListed)
        if (!rule.enabled) return FlagDecision(false, FlagReason.Disabled)
        if (versionCode < rule.minVersionCode) return FlagDecision(false, FlagReason.TooOld)
        if (installId in rule.allowIds) return FlagDecision(true, FlagReason.Allowed)
        val percent = rule.rolloutPercent.coerceIn(0, 100)
        if (percent >= 100) return FlagDecision(true, FlagReason.Everyone)
        if (percent <= 0) return FlagDecision(false, FlagReason.Nobody)
        if (installId.isBlank()) return FlagDecision(false, FlagReason.NoInstallId)
        return FlagDecision(bucket(flagKey, installId) < percent, FlagReason.Split)
    }
}
