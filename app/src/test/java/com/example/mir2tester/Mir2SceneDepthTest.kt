package com.example.mir2tester

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class Mir2SceneDepthTest {
    @Test fun sameRowObjectIsPaintedBeforeActor() {
        assertFalse(Mir2SceneDepth.actorBeforeObject(5f, 5))
    }

    @Test fun actorIsPaintedAfterEarlierRowsAndBeforeLaterRows() {
        assertFalse(Mir2SceneDepth.actorBeforeObject(5.4f, 5))
        assertTrue(Mir2SceneDepth.actorBeforeObject(5.4f, 6))
    }

    @Test fun xCoordinateDoesNotChangeDelphiRowDepth() {
        assertFalse(Mir2SceneDepth.actorBeforeObject(12f, 12))
        assertTrue(Mir2SceneDepth.actorBeforeObject(12f, 13))
    }
}
