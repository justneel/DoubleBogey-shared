package com.maphack.doublebogey.shared

import com.maphack.doublebogey.shared.flags.FeatureFlags
import com.maphack.doublebogey.shared.flags.Flag
import com.maphack.doublebogey.shared.flags.FlagConfig
import com.maphack.doublebogey.shared.flags.FlagEvaluator
import com.maphack.doublebogey.shared.flags.FlagReason
import com.maphack.doublebogey.shared.flags.FlagRule
import com.maphack.doublebogey.shared.flags.FlagRules
import com.maphack.doublebogey.shared.settings.WatchSettings
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertTrue

class FlagEvaluatorTest {
    private fun decide(rule: FlagRule?, id: String = "install-1", version: Int = 10) =
        FlagEvaluator.evaluate(rule, "new-thing", id, version)

    @Test
    fun aFlagTheServerDoesNotListIsNotListed() {
        assertEquals(FlagReason.NotListed, decide(null).reason)
    }

    @Test
    fun theMasterSwitchBeatsEverythingElse() {
        val off = FlagRule(enabled = false, rolloutPercent = 100, allowIds = listOf("install-1"))
        assertFalse(decide(off).enabled)
        assertEquals(FlagReason.Disabled, decide(off).reason)
    }

    @Test
    fun anOldAppNeverGetsTheFlag() {
        val rule = FlagRule(enabled = true, minVersionCode = 11, allowIds = listOf("install-1"))
        assertEquals(FlagReason.TooOld, decide(rule, version = 10).reason)
        assertTrue(decide(rule, version = 11).enabled)
    }

    @Test
    fun anAllowedInstallGetsTheFlagWhateverTheRollout() {
        val rule = FlagRule(enabled = true, rolloutPercent = 0, allowIds = listOf("install-1"))
        assertEquals(FlagReason.Allowed, decide(rule).reason)
        assertTrue(decide(rule).enabled)
        assertFalse(decide(rule, id = "install-2").enabled)
    }

    @Test
    fun fullAndEmptyRolloutsNeedNoInstallId() {
        assertTrue(decide(FlagRule(enabled = true, rolloutPercent = 100), id = "").enabled)
        assertFalse(decide(FlagRule(enabled = true, rolloutPercent = 0), id = "").enabled)
        assertEquals(FlagReason.NoInstallId, decide(FlagRule(enabled = true, rolloutPercent = 50), id = "").reason)
    }

    @Test
    fun aRolloutReachesAboutTheRightShare() {
        val rule = FlagRule(enabled = true, rolloutPercent = 10)
        val ids = (1..10_000).map { "install-$it" }
        val share = ids.count { FlagEvaluator.evaluate(rule, "new-thing", it, 1).enabled } / 100.0
        assertTrue(share in 8.5..11.5, "10% rollout reached $share%")
    }

    @Test
    fun raisingTheRolloutKeepsTheInstallsAlreadyIn() {
        val ids = (1..2_000).map { "install-$it" }
        fun inAt(percent: Int) = ids.filter {
            FlagEvaluator.evaluate(FlagRule(enabled = true, rolloutPercent = percent), "new-thing", it, 1).enabled
        }.toSet()
        assertTrue(inAt(25).containsAll(inAt(10)))
        assertTrue(inAt(60).containsAll(inAt(25)))
    }

    @Test
    fun twoFlagsRollOutToDifferentInstalls() {
        val ids = (1..2_000).map { "install-$it" }
        val a = ids.filter { FlagEvaluator.bucket("flag-a", it) < 10 }.toSet()
        val b = ids.filter { FlagEvaluator.bucket("flag-b", it) < 10 }.toSet()
        assertTrue(a != b)
        assertTrue((a intersect b).size < a.size / 2)
    }

    @Test
    fun theBucketNeverChanges() {
        // A rollout is a promise to the same installs, so the hash must not change between versions of the app.
        assertEquals(listOf(21, 21, 8), listOf("a", "b", "c").map { FlagEvaluator.bucket("new-thing", "install-$it") })
    }
}

class FeatureFlagsTest {
    private val enabledFlag = Flag("club-wizard")
    private val onByDefault = Flag("safe-mode", default = true)
    private fun config(installId: String = "install-1", vararg rules: Pair<String, FlagRule>) =
        FlagConfig(installId, FlagRules(rules.toMap()))

    @Test
    fun beforeTheFirstUpdateEveryFlagHasItsDefault() {
        val flags = FeatureFlags()
        assertFalse(flags.isEnabled(enabledFlag))
        assertTrue(flags.isEnabled(onByDefault))
    }

    @Test
    fun answersFromTheRulesThroughOpenFeature() = runTest {
        val flags = FeatureFlags()
        flags.update(config(rules = arrayOf("club-wizard" to FlagRule(enabled = true))), versionCode = 1)
        assertTrue(flags.isEnabled(enabledFlag))
    }

    @Test
    fun aFlagTheServerDoesNotListKeepsItsDefault() = runTest {
        val flags = FeatureFlags()
        flags.update(config(rules = arrayOf("other" to FlagRule(enabled = true))), versionCode = 1)
        assertFalse(flags.isEnabled(enabledFlag))
        assertTrue(flags.isEnabled(onByDefault))
    }

    @Test
    fun theServerCanTurnADefaultOnFlagOff() = runTest {
        val flags = FeatureFlags()
        flags.update(config(rules = arrayOf("safe-mode" to FlagRule(enabled = false))), versionCode = 1)
        assertFalse(flags.isEnabled(onByDefault))
    }

    @Test
    fun newRulesTakeEffectAndBumpTheRevision() = runTest {
        val flags = FeatureFlags()
        flags.update(config(rules = arrayOf("club-wizard" to FlagRule(enabled = false))), versionCode = 1)
        val before = flags.revision.value
        assertFalse(flags.isEnabled(enabledFlag))
        flags.update(config(rules = arrayOf("club-wizard" to FlagRule(enabled = true))), versionCode = 1)
        assertTrue(flags.isEnabled(enabledFlag))
        assertTrue(flags.revision.value > before)
    }

    @Test
    fun theInstallAndVersionDecideARollout() = runTest {
        val rule = FlagRule(enabled = true, rolloutPercent = 0, allowIds = listOf("tester"), minVersionCode = 5)
        val tester = FeatureFlags().apply { update(config("tester", "club-wizard" to rule), versionCode = 5) }
        val other = FeatureFlags().apply { update(config("someone", "club-wizard" to rule), versionCode = 5) }
        val oldTester = FeatureFlags().apply { update(config("tester", "club-wizard" to rule), versionCode = 4) }
        assertTrue(tester.isEnabled(enabledFlag))
        assertFalse(other.isEnabled(enabledFlag))
        assertFalse(oldTester.isEnabled(enabledFlag))
    }

    @Test
    fun flagKeysAreChecked() {
        assertFailsWith<IllegalArgumentException> { Flag("Bad Key") }
        assertNotNull(Flag("good-key-2"))
    }
}

class FlagRulesJsonTest {
    @Test
    fun readsWhatTheServerSends() {
        val rules = FlagRules.fromJson("""{"flags":{"a":{"enabled":true,"rolloutPercent":25,"allowIds":["x"],"minVersionCode":3,"extra":1}}}""")!!
        assertEquals(FlagRule(enabled = true, rolloutPercent = 25, allowIds = listOf("x"), minVersionCode = 3), rules.flags["a"])
        assertEquals(null, FlagRules.fromJson("not json"))
    }

    @Test
    fun watchSettingsCarryTheFlags() {
        val settings = WatchSettings(flags = FlagConfig("install-1", FlagRules(mapOf("a" to FlagRule(enabled = true)))))
        assertEquals(settings, WatchSettings.fromJson(settings.toJson()))
        // Settings from before flags existed still read.
        assertEquals(FlagConfig(), WatchSettings.fromJson("""{"rateHits":false}""")!!.flags)
    }
}
