package com.justneel.golfrangefinder.shared

import com.justneel.golfrangefinder.shared.scene.MapView
import com.justneel.golfrangefinder.shared.scene.SceneFrame
import com.justneel.golfrangefinder.shared.scene.ScreenPoint
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class MapViewTest {
    private val frame = SceneFrame(width = 200.0, height = 400.0, mapLeft = 20.0, mapTop = 60.0, mapRight = 180.0, mapBottom = 340.0)

    /** Where a scene point ends up on screen: zoomed around the player, then moved by the pan. */
    private fun shown(view: MapView, player: ScreenPoint, p: ScreenPoint, pixelsPerUnit: Double) = ScreenPoint(
        player.x + (p.x - player.x) * view.zoom + view.panX / pixelsPerUnit,
        player.y + (p.y - player.y) * view.zoom + view.panY / pixelsPerUnit,
    )

    @Test
    fun theWalkFitsThePlayerAndTheTeeInTheMapArea() {
        val player = ScreenPoint(100.0, 300.0)
        val tee = ScreenPoint(100.0, 220.0)

        val view = MapView.fitting(player, tee, frame, pixelsPerUnit = 2.0)

        val a = shown(view, player, player, 2.0)
        val b = shown(view, player, tee, 2.0)
        assertTrue(a.y <= frame.mapBottom && b.y >= frame.mapTop)
        assertTrue(view.zoom > 1.0)
        // They are centered in the area.
        assertEquals((frame.mapTop + frame.mapBottom) / 2, (a.y + b.y) / 2, 1e-9)
        assertEquals((frame.mapLeft + frame.mapRight) / 2, (a.x + b.x) / 2, 1e-9)
    }

    @Test
    fun aFarTeeIsNotZoomedOut() {
        val view = MapView.fitting(ScreenPoint(100.0, 330.0), ScreenPoint(100.0, 70.0), frame, pixelsPerUnit = 2.0)
        assertEquals(1.0, view.zoom)
    }

    @Test
    fun movingBetweenViewsKeepsTheZoomRatioSteady() {
        val from = MapView(zoom = 4.0, panX = 100.0, panY = -60.0)
        val middle = from.lerp(MapView(), 0.5)
        assertEquals(2.0, middle.zoom, 1e-9)
        assertEquals(50.0, middle.panX, 1e-9)
        assertEquals(from, from.lerp(MapView(), 0.0))
        assertEquals(MapView(), from.lerp(MapView(), 1.0))
    }
}
