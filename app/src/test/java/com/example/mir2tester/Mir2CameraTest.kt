package com.example.mir2tester

import org.junit.Assert.assertEquals
import org.junit.Test

class Mir2CameraTest {
    @Test fun delphiMapGridUsesFortyEightByThirtyTwoCellSteps() {
        val camera = Mir2Camera()
        camera.setWorldPosition(350f, 244f)
        camera.setLogicalCenter(320f, 206.4f)
        val logical = camera.worldToLogicalValues(353f, 247f)
        assertEquals(464f, logical[0], 0.0001f)
        assertEquals(302.4f, logical[1], 0.0001f)
        val world = camera.logicalToWorldValues(logical[0], logical[1])
        assertEquals(353f, world[0], 0.0001f)
        assertEquals(247f, world[1], 0.0001f)
    }

    @Test fun cameraMovementKeepsItsLogicalAnchorStable() {
        val camera = Mir2Camera()
        camera.setWorldPosition(10f, 10f)
        val before = camera.worldToLogicalValues(10f, 10f)
        camera.setWorldPosition(40f, 40f)
        val after = camera.worldToLogicalValues(40f, 40f)
        assertEquals(before[0], after[0], 0.0001f)
        assertEquals(before[1], after[1], 0.0001f)
    }
}
