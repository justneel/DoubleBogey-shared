package com.maphack.doublebogey.shared

import com.maphack.doublebogey.shared.club.ClubBag
import com.maphack.doublebogey.shared.debug.ReportDevice
import com.maphack.doublebogey.shared.debug.ReportMeta
import com.maphack.doublebogey.shared.debug.ReportSession
import com.maphack.doublebogey.shared.debug.WatchReport
import com.maphack.doublebogey.shared.geo.LatLng
import com.maphack.doublebogey.shared.round.HoleTracking
import com.maphack.doublebogey.shared.round.PendingSwing
import com.maphack.doublebogey.shared.settings.WatchSettings
import com.maphack.doublebogey.shared.sync.SyncPaths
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

    @Test
    fun theEarlyScreenshotChannelNamesTheReportItsLengthAndWhetherItIsAPicture() {
        val picture = SyncPaths.reportScreenshotChannel("1700-ab12", 9_876L, picture = true)
        assertEquals(SyncPaths.ReportScreenshotChannel("1700-ab12", 9_876L, picture = true), SyncPaths.decodeReportScreenshotChannel(picture))
        val problem = SyncPaths.reportScreenshotChannel("1700-ab12", 40L, picture = false)
        assertEquals(SyncPaths.ReportScreenshotChannel("1700-ab12", 40L, picture = false), SyncPaths.decodeReportScreenshotChannel(problem))
        assertNull(SyncPaths.decodeReportScreenshotChannel("/debug/report-screenshot/x/gif/5"))
        assertNull(SyncPaths.decodeReportScreenshotChannel("/debug/report-screenshot/x/png/abc"))
        assertNull(SyncPaths.decodeReportScreenshotChannel("/debug/report-screenshot//png/5"))
    }

    @Test
    fun theEarlyScreenshotAndTheZipAreToldApart() {
        // The zip's channel is not read as a screenshot, and the screenshot's is not read as a zip.
        assertNull(SyncPaths.decodeReportScreenshotChannel(SyncPaths.reportChannel("r1", 5L)))
        assertNull(SyncPaths.decodeReportChannel(SyncPaths.reportScreenshotChannel("r1", 5L, picture = true)))
    }

    @Test
    fun theWatchLogChannelPathNamesTheSegmentAndItsLength() {
        val path = SyncPaths.watchLogChannel("seg-1700.jsonl", 4_096L)
        assertEquals("seg-1700.jsonl" to 4_096L, SyncPaths.decodeWatchLogChannel(path))
        assertNull(SyncPaths.decodeWatchLogChannel("/debug/watch-log/no-length"))
        // It isn't read as the sensor log, or the other way round.
        assertNull(SyncPaths.decodeSensorLogChannel(path))
        assertNull(SyncPaths.decodeWatchLogChannel(SyncPaths.sensorLogChannel("seg-1.jsonl", 5L)))
    }
}
