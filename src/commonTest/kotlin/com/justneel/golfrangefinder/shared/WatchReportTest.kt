package com.justneel.golfrangefinder.shared

import com.justneel.golfrangefinder.shared.club.ClubBag
import com.justneel.golfrangefinder.shared.debug.ReportDevice
import com.justneel.golfrangefinder.shared.debug.ReportMeta
import com.justneel.golfrangefinder.shared.debug.ReportSession
import com.justneel.golfrangefinder.shared.debug.WatchReport
import com.justneel.golfrangefinder.shared.geo.LatLng
import com.justneel.golfrangefinder.shared.round.HoleTracking
import com.justneel.golfrangefinder.shared.round.PendingSwing
import com.justneel.golfrangefinder.shared.settings.WatchSettings
import com.justneel.golfrangefinder.shared.sync.SyncPaths
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class WatchReportTest {
    private val device = ReportDevice("Google", "Pixel Watch", 35, 454, 454, 227, 227, 2f, 1f, true, "en-US", "America/Los_Angeles", true)

    @Test
    fun aReportSurvivesJson() {
        val report = WatchReport(
            id = "r1", takenAtMs = 5L, app = "0.1 debug", device = device, settings = WatchSettings(),
            session = ReportSession(tracking = HoleTracking(position = LatLng(1.0, 2.0), pendingSwings = listOf(PendingSwing(LatLng(1.0, 2.0), 9L))), hasGpsFix = true, accuracyMeters = 4f),
            bag = ClubBag.Default, ui = JsonObject(mapOf("route" to JsonPrimitive("round"))), screenshot = WatchReport.SCREENSHOT_FILE, log = listOf("a", "b"),
        )
        assertEquals(report, WatchReport.fromJson(report.toJson()))
    }

    @Test
    fun aNoteSurvivesJson() {
        val meta = ReportMeta(id = "r1", takenAtMs = 5L, note = "The label is cut off.\nSecond line.")
        assertEquals(meta, ReportMeta.fromJson(meta.toJson()))
    }

    @Test
    fun theReportChannelPathNamesTheReportAndItsLength() {
        val path = SyncPaths.reportChannel("1700-ab12", 123_456L)
        assertEquals("1700-ab12" to 123_456L, SyncPaths.decodeReportChannel(path))
        assertNull(SyncPaths.decodeReportChannel("/debug/sensor-log/x/5"))
        assertNull(SyncPaths.decodeReportChannel("/debug/report/no-length"))
    }
}
