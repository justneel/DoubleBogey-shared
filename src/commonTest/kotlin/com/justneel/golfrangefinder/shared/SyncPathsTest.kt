package com.justneel.golfrangefinder.shared

import com.justneel.golfrangefinder.shared.geo.LatLng
import com.justneel.golfrangefinder.shared.round.Device
import com.justneel.golfrangefinder.shared.settings.WatchSettings
import com.justneel.golfrangefinder.shared.sync.SyncPaths
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class SyncPathsTest {
    @Test
    fun aSensorLogChannelPathCarriesTheSegmentNameAndLength() {
        val path = SyncPaths.sensorLogChannel("seg-1700000000000.jsonl", 2_000_123L)

        assertEquals("seg-1700000000000.jsonl" to 2_000_123L, SyncPaths.decodeSensorLogChannel(path))
        assertEquals(null, SyncPaths.decodeSensorLogChannel("/debug/position"))
        assertEquals(null, SyncPaths.decodeSensorLogChannel("/debug/sensor-log/seg.jsonl/abc"))
    }

    @Test
    fun pathsAreRecognizedByKind() {
        assertTrue(SyncPaths.isCourse(SyncPaths.course(31345297L)))
        assertTrue(SyncPaths.isBag(SyncPaths.BAG))
        assertFalse(SyncPaths.isCourse(SyncPaths.BAG))
        assertFalse(SyncPaths.isRoundCopy(SyncPaths.course(1L)))
    }

    @Test
    fun watchSettingsSurviveJson() {
        assertEquals(WatchSettings(rateHits = false), WatchSettings.fromJson(WatchSettings(rateHits = false).toJson()))
        assertEquals(WatchSettings(recordSwingData = true), WatchSettings.fromJson(WatchSettings(recordSwingData = true).toJson()))
        assertEquals(WatchSettings(simulateLocation = true), WatchSettings.fromJson(WatchSettings(simulateLocation = true).toJson()))
        assertEquals(WatchSettings(), WatchSettings.fromJson("{}"))
        assertEquals(null, WatchSettings.fromJson("not json"))
        assertTrue(SyncPaths.isSettings(SyncPaths.SETTINGS))
    }

    @Test
    fun aDebugPositionSurvivesAMessage() {
        val p = LatLng(37.98123456, -122.06123456)
        assertEquals(p, SyncPaths.decodePosition(SyncPaths.encodePosition(p)))
    }

    @Test
    fun aBadDebugPositionIsIgnored() {
        assertEquals(null, SyncPaths.decodePosition("nope".toByteArray()))
        assertEquals(null, SyncPaths.decodePosition("1,x".toByteArray()))
        assertEquals(null, SyncPaths.decodePosition(ByteArray(0)))
    }

    @Test
    fun coursePathsKeepTheirId() {
        assertEquals("/courses/31345297", SyncPaths.course(31345297L))
    }

    @Test
    fun imageryPathsCarryTheCourseAndTheHole() {
        assertEquals("/imagery/31345297/4", SyncPaths.imagery(31345297L, 4))
        assertTrue(SyncPaths.isImagery(SyncPaths.imagery(31345297L, 4)))
        assertEquals(31345297L to 4, SyncPaths.imageryKey(SyncPaths.imagery(31345297L, 4)))
        assertEquals(null, SyncPaths.imageryKey("/courses/1"))
        assertEquals(null, SyncPaths.imageryKey("/imagery/31345297"))
        assertEquals(null, SyncPaths.imageryKey("/imagery/31345297/x"))
    }

    @Test
    fun eachDeviceHasItsOwnPathForTheRoundInProgress() {
        assertEquals("/round/abc/phone", SyncPaths.roundCopy("abc", Device.Phone))
        assertEquals("/round/abc/watch", SyncPaths.roundCopy("abc", Device.Watch))
    }

    @Test
    fun roundCopyPathsCarryTheRoundIdAndTheDevice() {
        val path = SyncPaths.roundCopy("3f2a-91", Device.Watch)
        assertTrue(SyncPaths.isRoundCopy(path))
        assertEquals("3f2a-91", SyncPaths.roundCopyId(path))
        assertEquals(Device.Watch, SyncPaths.roundCopyDevice(path))
    }

    @Test
    fun roundCopiesShareAPrefixSoTheyCanBeDeletedTogether() {
        val prefix = SyncPaths.roundCopies("abc")
        assertTrue(SyncPaths.roundCopy("abc", Device.Phone).startsWith(prefix))
        assertTrue(SyncPaths.roundCopy("abc", Device.Watch).startsWith(prefix))
        assertFalse(SyncPaths.roundCopy("abcd", Device.Phone).startsWith(prefix))
    }

    @Test
    fun otherPathsAreNotRoundCopies() {
        assertFalse(SyncPaths.isRoundCopy(SyncPaths.course(1L)))
        assertFalse(SyncPaths.isRoundCopy("/rounds/abc"))
        assertFalse(SyncPaths.isRoundCopy("/round/abc"))
        assertFalse(SyncPaths.isRoundCopy("/round/abc/tablet"))
        assertFalse(SyncPaths.isRoundCopy("/round//phone"))
        assertEquals(null, SyncPaths.roundCopyId("/courses/1"))
        assertEquals(null, SyncPaths.roundCopyDevice("/round/abc/tablet"))
    }

    @Test
    fun theLinkThatOpensTheWatchAppNamesTheRound() {
        assertEquals("golfrangefinder://round/3f2a-91", SyncPaths.launchLink("3f2a-91"))
    }
}
