package com.maphack.doublebogey.shared.flags

import dev.openfeature.kotlin.sdk.EvaluationContext
import dev.openfeature.kotlin.sdk.FeatureProvider
import dev.openfeature.kotlin.sdk.Hook
import dev.openfeature.kotlin.sdk.ProviderEvaluation
import dev.openfeature.kotlin.sdk.ProviderMetadata
import dev.openfeature.kotlin.sdk.Reason
import dev.openfeature.kotlin.sdk.Value
import dev.openfeature.kotlin.sdk.events.OpenFeatureProviderEvents
import dev.openfeature.kotlin.sdk.exceptions.ErrorCode
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlin.concurrent.Volatile

/** The evaluation context attribute that carries the app's version code. */
const val CONTEXT_VERSION_CODE = "versionCode"

/**
 * An OpenFeature provider that answers from [FlagRules] the server sent. The context's targeting key is the install ID.
 * Flags are on or off: the other value types answer with the default and a type mismatch.
 */
class RulesFeatureProvider : FeatureProvider {
    override val hooks: List<Hook<*>> = emptyList()
    override val metadata: ProviderMetadata = object : ProviderMetadata {
        override val name: String = "Double Bogey rules"
    }

    @Volatile
    private var rules = FlagRules()
    private val events = MutableSharedFlow<OpenFeatureProviderEvents>(extraBufferCapacity = 16)

    /** Replaces the rules and tells OpenFeature which flags changed. */
    fun update(newRules: FlagRules) {
        val old = rules.flags
        rules = newRules
        val changed = (old.keys + newRules.flags.keys).filter { old[it] != newRules.flags[it] }.toSet()
        if (changed.isNotEmpty()) {
            events.tryEmit(
                OpenFeatureProviderEvents.ProviderConfigurationChanged(OpenFeatureProviderEvents.EventDetails(flagsChanged = changed)),
            )
        }
    }

    override suspend fun initialize(initialContext: EvaluationContext?) = Unit

    override fun shutdown() = Unit

    override suspend fun onContextSet(oldContext: EvaluationContext?, newContext: EvaluationContext) = Unit

    override fun observe(): Flow<OpenFeatureProviderEvents> = events.asSharedFlow()

    override fun getBooleanEvaluation(key: String, defaultValue: Boolean, context: EvaluationContext?): ProviderEvaluation<Boolean> {
        val versionCode = context?.getValue(CONTEXT_VERSION_CODE)?.asInteger() ?: 0
        val decision = FlagEvaluator.evaluate(rules.flags[key], key, context?.getTargetingKey().orEmpty(), versionCode)
        return when (decision.reason) {
            FlagReason.NotListed -> ProviderEvaluation(defaultValue, reason = Reason.DEFAULT.toString(), errorCode = ErrorCode.FLAG_NOT_FOUND, errorMessage = "The server doesn't list $key.")
            FlagReason.NoInstallId -> ProviderEvaluation(defaultValue, reason = Reason.ERROR.toString(), errorCode = ErrorCode.TARGETING_KEY_MISSING, errorMessage = "There is no install ID to roll $key out by.")
            else -> ProviderEvaluation(
                value = decision.enabled,
                variant = if (decision.enabled) "on" else "off",
                reason = when (decision.reason) {
                    FlagReason.Disabled, FlagReason.TooOld -> Reason.DISABLED
                    FlagReason.Allowed -> Reason.TARGETING_MATCH
                    FlagReason.Split -> Reason.SPLIT
                    else -> Reason.STATIC
                }.toString(),
            )
        }
    }

    override fun getStringEvaluation(key: String, defaultValue: String, context: EvaluationContext?) = notABoolean(defaultValue)
    override fun getIntegerEvaluation(key: String, defaultValue: Int, context: EvaluationContext?) = notABoolean(defaultValue)
    override fun getLongEvaluation(key: String, defaultValue: Long, context: EvaluationContext?) = notABoolean(defaultValue)
    override fun getDoubleEvaluation(key: String, defaultValue: Double, context: EvaluationContext?) = notABoolean(defaultValue)
    override fun getObjectEvaluation(key: String, defaultValue: Value, context: EvaluationContext?) = notABoolean(defaultValue)

    private fun <T> notABoolean(defaultValue: T) = ProviderEvaluation(
        defaultValue,
        reason = Reason.ERROR.toString(),
        errorCode = ErrorCode.TYPE_MISMATCH,
        errorMessage = "Flags are on or off.",
    )
}
