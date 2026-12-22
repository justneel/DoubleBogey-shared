package com.maphack.doublebogey.shared.flags

import dev.openfeature.kotlin.sdk.ImmutableContext
import dev.openfeature.kotlin.sdk.Value
import dev.openfeature.kotlin.sdk.isolated.ExperimentalIsolatedApi
import dev.openfeature.kotlin.sdk.isolated.createOpenFeatureAPIInstance
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

/**
 * The app's feature flags, behind OpenFeature. The rules come from our server ([RulesFeatureProvider]); the rest of the app only
 * asks [isEnabled]. Swapping to another flag service later means a new provider here, and no change at the call sites.
 *
 * Until [update] has been called, every flag has its default. Answers can change while the app runs, so read a flag when you
 * use it, and watch [revision] to redraw.
 */
@OptIn(ExperimentalIsolatedApi::class)
class FeatureFlags {
    private val provider = RulesFeatureProvider()
    private val api = createOpenFeatureAPIInstance()
    private val client = api.getClient("double-bogey")
    private val lock = Mutex()
    private var providerSet = false
    private val _revision = MutableStateFlow(0)

    /** Goes up each time [update] has run, so a screen or view model can read its flags again. */
    val revision: StateFlow<Int> = _revision.asStateFlow()

    /** Gives the flags the rules and the install they are decided for. [versionCode] is this app's. */
    suspend fun update(config: FlagConfig, versionCode: Int) = lock.withLock {
        val context = ImmutableContext(config.installId, mapOf(CONTEXT_VERSION_CODE to Value.Integer(versionCode)))
        provider.update(config.rules)
        if (!providerSet) {
            api.setProviderAndWait(provider, initialContext = context)
            providerSet = true
        }
        api.setEvaluationContextAndWait(context)
        _revision.update { it + 1 }
    }

    fun isEnabled(flag: Flag): Boolean = client.getBooleanValue(flag.key, flag.default)
}
