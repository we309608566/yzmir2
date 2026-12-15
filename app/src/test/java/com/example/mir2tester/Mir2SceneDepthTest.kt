package com.example.mir2tester

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class Mir2SceneDepthTest {
    @Test fun actorBehindSameDiagonalObjectIsDrawnAfterIt() {
        assertFalse(Mir2SceneDepth.actorBeforeObject(350.4f, 245.4f, 595, 0))
    }

    @Test fun actorAheadOfNextDiagonalObjectIsDrawnBeforeIt() {
        assertTrue(Mir2SceneDepth.actorBeforeObject(350.4f, 245.4f, 596, 0))
    }

    @Test fun equalDepthUsesStableActorFirstTieBreak() {
        assertTrue(Mir2SceneDepth.actorBeforeObject(350f, 245f, 595, 0))
    }
}
