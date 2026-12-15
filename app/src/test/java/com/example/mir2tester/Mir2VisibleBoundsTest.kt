package com.example.mir2tester

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class Mir2VisibleBoundsTest {
    @Test fun boundsFollowTheLogicalViewportAndCamera() {
        val camera = Mir2Camera()
        camera.setLogicalCenter(320f, 206.4f)
        camera.setWorldPosition(350f, 244f)
        val bounds = Mir2VisibleBounds.calculate(camera, 700, 700, 2, 2, 8)
        assertEquals(341, bounds.left)
        assertEquals(359, bounds.right)
        assertEquals(235, bounds.top)
        assertEquals(261, bounds.bottom)
    }

    @Test fun boundsClampAtMapEdges() {
        val camera = Mir2Camera()
        camera.setLogicalCenter(320f, 206.4f)
        camera.setWorldPosition(1f, 1f)
        val bounds = Mir2VisibleBounds.calculate(camera, 20, 20, 2, 2, 8)
        assertEquals(0, bounds.left)
        assertEquals(0, bounds.top)
        assertEquals(10, bounds.right)
        assertEquals(18, bounds.bottom)
        assertTrue(!bounds.isEmpty)
    }
}
