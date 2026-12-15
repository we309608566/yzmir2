package com.example.mir2tester

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class Mir2ViewportTest {
    @Test fun sixteenByNineUsesCenteredLetterboxAndRoundTripsTouch() {
        val viewport = Mir2Viewport()
        viewport.configure(1920, 1080, 3f)
        assertEquals(1.8f, viewport.scale(), 0.0001f)
        assertEquals(240f, viewport.offsetX(), 0.0001f)
        assertEquals(0f, viewport.offsetY(), 0.0001f)
        val logicalX = viewport.physicalToLogicalX(viewport.logicalToPhysicalX(173f))
        val logicalY = viewport.physicalToLogicalY(viewport.logicalToPhysicalY(291f))
        assertEquals(173f, logicalX, 0.0001f)
        assertEquals(291f, logicalY, 0.0001f)
        assertFalse(viewport.containsPhysical(100f, 540f))
        assertTrue(viewport.containsPhysical(960f, 540f))
        assertTrue(viewport.containsPhysical(viewport.logicalToPhysicalX(799.999f), 540f))
        assertFalse(viewport.containsPhysical(viewport.logicalToPhysicalX(800f), 540f))
        assertFalse(viewport.containsPhysical(960f, viewport.logicalToPhysicalY(600f)))
    }

    @Test fun fourByThreeFillsViewportWithoutLetterbox() {
        val viewport = Mir2Viewport()
        viewport.configure(1280, 960, 2f)
        assertEquals(1.6f, viewport.scale(), 0.0001f)
        assertEquals(0f, viewport.offsetX(), 0.0001f)
        assertEquals(0f, viewport.offsetY(), 0.0001f)
        assertEquals(800f, viewport.physicalToLogicalX(1280f), 0.0001f)
        assertEquals(600f, viewport.physicalToLogicalY(960f), 0.0001f)
    }
}
