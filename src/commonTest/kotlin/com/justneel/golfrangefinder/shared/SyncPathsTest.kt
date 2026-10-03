package com.justneel.golfrangefinder.shared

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
}
