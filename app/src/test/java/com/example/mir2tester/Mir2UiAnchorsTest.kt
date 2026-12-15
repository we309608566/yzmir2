package com.example.mir2tester

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class Mir2UiAnchorsTest {
    @Test fun runToggleHitAreaContainsVisibleBoundsAndSharesItsAnchor() {
        // Test primitive geometry, not android.graphics.RectF: the latter is
        // supplied by the Android mockable jar and is not a reliable JVM value type.
        val visible = Mir2UiAnchors.runToggleBoundsValues()
        val hit = Mir2UiAnchors.runToggleHitBoundsValues()
        assertEquals(145f, visible[2] - visible[0], 0.0001f)
        assertEquals(67.5f, visible[3] - visible[1], 0.0001f)
        assertTrue(hit[0] < visible[0])
        assertTrue(hit[1] < visible[1])
        assertTrue(hit[2] > visible[2])
        assertTrue(hit[3] > visible[3])
        assertEquals(630f, visible[0], 0.0001f)
        assertEquals(417.5f, visible[1], 0.0001f)
    }

    @Test fun joystickUsesOneLogicalCenterForVisualAndHitRegions() {
        assertEquals(115f, Mir2UiAnchors.JOYSTICK_CENTER_X, 0.0001f)
        assertEquals(487.5f, Mir2UiAnchors.JOYSTICK_CENTER_Y, 0.0001f)
        assertTrue(Mir2UiAnchors.JOYSTICK_HIT_RADIUS > Mir2UiAnchors.JOYSTICK_VISUAL_RADIUS)
    }
}
