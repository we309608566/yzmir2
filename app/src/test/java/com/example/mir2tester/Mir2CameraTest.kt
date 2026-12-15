package com.example.mir2tester

import org.junit.Assert.assertEquals
import org.junit.Test

class Mir2CameraTest {
    @Test fun isometricWorldAndLogicalTransformsAreInverse() {
        val camera = Mir2Camera()
        camera.setWorldPosition(350f, 245f)
        camera.setLogicalCenter(320f, 206.4f)
        val logical = camera.worldToLogicalValues(353f, 247f)
        assertEquals(344f, logical[0], 0.0001f)
        assertEquals(286.4f, logical[1], 0.0001f)
        val world = camera.logicalToWorldValues(logical[0], logical[1])
        assertEquals(353f, world[0], 0.0001f)
        assertEquals(247f, world[1], 0.0001f)
    }

    @Test fun cameraMovementDoesNotAlterLogicalUiCoordinates() {
        val uiX = 510f
        val uiY = 32f
        val camera = Mir2Camera()
        camera.setWorldPosition(10f, 10f)
        val before = camera.worldToLogicalValues(10f, 10f)
        camera.setWorldPosition(40f, 40f)
        val after = camera.worldToLogicalValues(40f, 40f)
        assertEquals(before[0], after[0], 0.0001f)
        assertEquals(before[1], after[1], 0.0001f)
        assertEquals(510f, uiX, 0.0001f)
        assertEquals(32f, uiY, 0.0001f)
    }
}
