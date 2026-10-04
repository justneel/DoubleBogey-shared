package com.justneel.golfrangefinder.shared

import com.justneel.golfrangefinder.shared.round.Device
import com.justneel.golfrangefinder.shared.sync.SyncPaths
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class SyncPathsTest {
    @Test
    fun pathsAreRecognizedByKind() {
        assertTrue(SyncPaths.isCourse(SyncPaths.course(31345297L)))
        assertTrue(SyncPaths.isRound(SyncPaths.round("abc")))
        assertTrue(SyncPaths.isBag(SyncPaths.BAG))
        assertFalse(SyncPaths.isCourse(SyncPaths.BAG))
        assertFalse(SyncPaths.isRound(SyncPaths.course(1L)))
    }

    @Test
    fun coursePathsKeepTheirId() {
        assertEquals("/courses/31345297", SyncPaths.course(31345297L))
    }

    @Test
    fun imageryPathsCarryTheCourseId() {
        assertTrue(SyncPaths.isImagery(SyncPaths.imagery(31345297L)))
        assertEquals(31345297L, SyncPaths.imageryCourseId(SyncPaths.imagery(31345297L)))
        assertEquals(null, SyncPaths.imageryCourseId("/courses/1"))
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
        assertFalse(SyncPaths.isRoundCopy(SyncPaths.round("abc")))
        assertFalse(SyncPaths.isRoundCopy("/round/abc"))
        assertFalse(SyncPaths.isRoundCopy("/round/abc/tablet"))
        assertFalse(SyncPaths.isRoundCopy("/round//phone"))
        assertEquals(null, SyncPaths.roundCopyId("/courses/1"))
        assertEquals(null, SyncPaths.roundCopyDevice("/round/abc/tablet"))
    }
}
