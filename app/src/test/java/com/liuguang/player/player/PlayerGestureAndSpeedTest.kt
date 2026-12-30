package com.liuguang.player.player

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class PlayerGestureAndSpeedTest {
    @Test
    fun seekSensitivityRespectsOneTenthAndMinMaxBounds() {
        // 10 min video (600s): 1/10 is 60s -> clamped to min 90s for full screen drag
        assertEquals(90.0, PlayerGestureMath.fullScreenSeekSeconds(600.0), 0.01)
        assertEquals(
            90.0,
            PlayerGestureMath.calculateSeekDeltaSeconds(dxPx = 1000f, containerWidthPx = 1000f, durationSec = 600.0),
            0.01,
        )

        // 60 min video (3600s): 1/10 is 360s -> half screen drag = 180s (3 min)
        assertEquals(360.0, PlayerGestureMath.fullScreenSeekSeconds(3600.0), 0.01)
        assertEquals(
            180.0,
            PlayerGestureMath.calculateSeekDeltaSeconds(dxPx = 500f, containerWidthPx = 1000f, durationSec = 3600.0),
            0.01,
        )

        // 2 hour video (7200s): 1/10 is 720s -> clamped to max 600s (10 min), half screen = 300s (5 min)
        assertEquals(600.0, PlayerGestureMath.fullScreenSeekSeconds(7200.0), 0.01)
        assertEquals(
            300.0,
            PlayerGestureMath.calculateSeekDeltaSeconds(dxPx = 500f, containerWidthPx = 1000f, durationSec = 7200.0),
            0.01,
        )

        // Returning near origin cancels seek
        assertTrue(PlayerGestureMath.isSeekCancelled(0.4))
        assertTrue(PlayerGestureMath.isSeekCancelled(-0.9))
        assertFalse(PlayerGestureMath.isSeekCancelled(1.5))
        assertEquals("+1:25", PlayerGestureMath.formatSignedDelta(85.0))
        assertEquals("-0:12", PlayerGestureMath.formatSignedDelta(-12.0))
    }

    @Test
    fun gestureDirectionRequiresThresholdAndDistinguishesZones() {
        val threshold = 48f // 16dp at xxhdpi
        val width = 2280f

        // Below threshold -> NONE (allows single tap without conflict)
        assertEquals(
            GestureDirection.NONE,
            PlayerGestureMath.determineGestureDirection(dxPx = 20f, dyPx = 15f, startX = 500f, containerWidthPx = width, thresholdPx = threshold),
        )

        // Horizontal past threshold -> HORIZONTAL_SEEK
        assertEquals(
            GestureDirection.HORIZONTAL_SEEK,
            PlayerGestureMath.determineGestureDirection(dxPx = 60f, dyPx = 10f, startX = 1000f, containerWidthPx = width, thresholdPx = threshold),
        )

        // Left half vertical past threshold -> LEFT_BRIGHTNESS
        assertEquals(
            GestureDirection.LEFT_BRIGHTNESS,
            PlayerGestureMath.determineGestureDirection(dxPx = 10f, dyPx = -65f, startX = 400f, containerWidthPx = width, thresholdPx = threshold),
        )

        // Right half vertical past threshold -> RIGHT_VOLUME
        assertEquals(
            GestureDirection.RIGHT_VOLUME,
            PlayerGestureMath.determineGestureDirection(dxPx = -12f, dyPx = 70f, startX = 1800f, containerWidthPx = width, thresholdPx = threshold),
        )
    }

    @Test
    fun longPressSpeedSwitchesAndRestoresPersistentBaseSpeed() {
        val session = PlaybackSpeedSession(initialBaseSpeed = 1.0)
        assertEquals(1.0, session.activeSpeed, 0.001)

        // Set per-playback persistent speed to 1.25x
        assertEquals(1.25, session.setBaseSpeed(1.25), 0.001)

        // Long press starts at 2.0x
        assertEquals(2.0, session.startLongPress(), 0.001)
        // Drag right -> 3.0x
        assertEquals(3.0, session.updateLongPressDrag(dxFromAnchorPx = 180f, stepPx = 120f), 0.001)
        // Drag back to center -> 2.0x
        assertEquals(2.0, session.updateLongPressDrag(dxFromAnchorPx = 20f, stepPx = 120f), 0.001)
        // Drag left -> 1.5x
        assertEquals(1.5, session.updateLongPressDrag(dxFromAnchorPx = -150f, stepPx = 120f), 0.001)

        // Release restores persistent base speed (1.25x), NOT 1.0x and NOT 1.5x
        assertEquals(1.25, session.endLongPress(), 0.001)
        assertFalse(session.isLongPressActive)
    }

    @Test
    fun longPressSpeedRespectsCustomInitial1_5xWithoutSnappingBackTo2x() {
        val session = PlaybackSpeedSession(initialBaseSpeed = 1.0)
        assertEquals(1.5, session.startLongPress(1.5), 0.001)
        // Slight finger jitter below step threshold stays at 1.5x
        assertEquals(1.5, session.updateLongPressDrag(dxFromAnchorPx = 25f, stepPx = 120f), 0.001)
        // Drag right one step -> 2.0x, two steps -> 3.0x
        assertEquals(2.0, session.updateLongPressDrag(dxFromAnchorPx = 140f, stepPx = 120f), 0.001)
        assertEquals(3.0, session.updateLongPressDrag(dxFromAnchorPx = 260f, stepPx = 120f), 0.001)
        // Drag left stays clamped at 1.5x
        assertEquals(1.5, session.updateLongPressDrag(dxFromAnchorPx = -150f, stepPx = 120f), 0.001)
        assertEquals(1.0, session.endLongPress(), 0.001)
    }
}
