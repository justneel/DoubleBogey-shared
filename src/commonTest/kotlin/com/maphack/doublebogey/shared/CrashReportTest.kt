package com.maphack.doublebogey.shared

import com.maphack.doublebogey.shared.crash.CrashFingerprint
import com.maphack.doublebogey.shared.crash.CrashReport
import com.maphack.doublebogey.shared.flags.AppKind
import com.maphack.doublebogey.shared.flags.FlagRules
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotEquals
import kotlin.test.assertTrue

class CrashReportTest {
    private val trace = """
        java.lang.RuntimeException: Unable to start activity
        	at android.app.ActivityThread.performLaunchActivity(ActivityThread.java:3449)
        	at android.app.ActivityThread.handleLaunchActivity(ActivityThread.java:3601)
        Caused by: java.lang.IllegalStateException: no round
        	at com.maphack.doublebogey.phone.round.RoundViewModel.load(RoundViewModel.kt:211)
        	at com.maphack.doublebogey.phone.round.RoundUI.Content(RoundUI.kt:40)
        	... 12 more
    """.trimIndent()

    @Test
    fun theRootCauseNamesTheCrash() {
        assertEquals("java.lang.IllegalStateException", CrashFingerprint.rootException(trace))
        assertEquals("java.lang.RuntimeException", CrashFingerprint.rootException("java.lang.RuntimeException: boom\n\tat a.B.c(B.kt:1)"))
    }

    @Test
    fun theSameBugKeepsItsFingerprintWhateverTheMessageOrLineNumbers() {
        val moved = trace.replace("no round", "something else entirely").replace("RoundViewModel.kt:211", "RoundViewModel.kt:230")
        assertEquals(CrashFingerprint.of(trace), CrashFingerprint.of(moved))
    }

    @Test
    fun aDifferentBugHasADifferentFingerprint() {
        val other = trace.replace("RoundViewModel.load", "RoundViewModel.save")
        assertNotEquals(CrashFingerprint.of(trace), CrashFingerprint.of(other))
        assertNotEquals(CrashFingerprint.of(trace), CrashFingerprint.of(trace.replace("IllegalStateException", "IllegalArgumentException")))
        assertEquals(16, CrashFingerprint.of(trace).length)
    }

    @Test
    fun theFingerprintNeverChanges() {
        // The server groups crashes by it across versions of the app, so a change here would split every bug in two.
        assertEquals("99c8210d8fcce426", CrashFingerprint.of(trace))
    }

    @Test
    fun buildsAReportFromAThrowableAndTrimsIt() {
        val error = IllegalStateException("x".repeat(2_000), RuntimeException("cause"))
        val report = CrashReport.from(
            error, id = "id-1", app = CrashReport.APP_WATCH, debug = false, versionCode = 7, versionName = "1.2", occurredAtMs = 99,
            installId = "install-1", androidSdk = 34, device = "Google Pixel Watch", thread = "main",
        )
        assertEquals("java.lang.RuntimeException", report.exception)
        assertEquals(CrashReport.MAX_MESSAGE, report.message.length)
        assertTrue(report.stackTrace.length <= CrashReport.MAX_STACK_TRACE)
        assertEquals(CrashFingerprint.of(error.stackTraceToString()), report.fingerprint)
        assertEquals(report, CrashReport.fromJson(report.toJson()))
    }
}

class UpdateRequiredTest {
    @Test
    fun anAppBelowTheMinimumMustUpdate() {
        val rules = FlagRules(minPhoneVersionCode = 5, minWatchVersionCode = 8)
        assertTrue(rules.updateRequired(AppKind.Phone, 4))
        assertEquals(false, rules.updateRequired(AppKind.Phone, 5))
        assertTrue(rules.updateRequired(AppKind.Watch, 7))
        assertEquals(false, rules.updateRequired(AppKind.Watch, 8))
    }

    @Test
    fun nothingIsRequiredUntilTheServerSaysSo() {
        assertEquals(false, FlagRules().updateRequired(AppKind.Phone, 1))
        assertEquals(false, FlagRules.fromJson("""{"flags":{}}""")!!.updateRequired(AppKind.Watch, 1))
    }

    @Test
    fun readsTheMinimumsTheServerSends() {
        val rules = FlagRules.fromJson("""{"flags":{},"minPhoneVersionCode":3,"minWatchVersionCode":4,"updateMessage":"Please update."}""")!!
        assertEquals(3, rules.minPhoneVersionCode)
        assertEquals("Please update.", rules.updateMessage)
    }
}
