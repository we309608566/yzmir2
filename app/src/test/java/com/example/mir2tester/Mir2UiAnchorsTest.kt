package com.example.mir2tester

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class Mir2UiAnchorsTest {
    @Test fun runToggleHitAreaContainsVisibleBoundsAndSharesItsAnchor() {
        val visible = Mir2UiAnchors.runToggleBounds()
        val hit = Mir2UiAnchors.runToggleHitBounds()
        assertEquals(116f, visible.right - visible.left, 0.0001f)
        assertEquals(54f, visible.bottom - visible.top, 0.0001f)
        assertTrue(hit.left < visible.left)
        assertTrue(hit.top < visible.top)
        assertTrue(hit.right > visible.right)
        assertTrue(hit.bottom > visible.bottom)
        assertEquals(504f, visible.left, 0.0001f)
        assertEquals(334f, visible.top, 0.0001f)
    }

    @Test fun joystickUsesOneLogicalCenterForVisualAndHitRegions() {
        assertEquals(92f, Mir2UiAnchors.JOYSTICK_CENTER_X, 0.0001f)
        assertEquals(390f, Mir2UiAnchors.JOYSTICK_CENTER_Y, 0.0001f)
        assertTrue(Mir2UiAnchors.JOYSTICK_HIT_RADIUS > Mir2UiAnchors.JOYSTICK_VISUAL_RADIUS)
    }
}
