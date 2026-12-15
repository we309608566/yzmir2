package com.example.mir2tester

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class Mir2ActorAnimationTest {
    @Test fun standUsesEightDirectionBlocksAndFourFrames() {
        assertEquals(0, Mir2ActorAnimation.frameIndex(0, Mir2ActorAnimation.Action.STAND, 0))
        assertEquals(8, Mir2ActorAnimation.frameIndex(0, Mir2ActorAnimation.Action.STAND, 1))
        // Direction 7 starts at frame 56; four stand frames occupy 56..59 (60..63 are skip slots).
        assertEquals(59, Mir2ActorAnimation.frameIndex(600, Mir2ActorAnimation.Action.STAND, 7))
    }

    @Test fun walkUsesOriginalHaOffsetsAndNinetyMillisecondFrames() {
        assertEquals(64, Mir2ActorAnimation.frameIndex(0, Mir2ActorAnimation.Action.WALK, 0, 0))
        assertEquals(65, Mir2ActorAnimation.frameIndex(90, Mir2ActorAnimation.Action.WALK, 0, 0))
        assertEquals(72, Mir2ActorAnimation.frameIndex(0, Mir2ActorAnimation.Action.WALK, 1, 0))
    }

    @Test fun runAndAttackUseTheirOriginalSegments() {
        assertEquals(128, Mir2ActorAnimation.frameIndex(0, Mir2ActorAnimation.Action.RUN, 0, 0))
        assertEquals(200, Mir2ActorAnimation.frameIndex(0, Mir2ActorAnimation.Action.ATTACK, 0, 0))
        assertEquals(392, Mir2ActorAnimation.frameIndex(0, Mir2ActorAnimation.Action.SPELL, 0, 0))
    }

    @Test fun directionWrapsAndNegativeElapsedTimeNeverMovesBeforeActionStart() {
        val walk = Mir2ActorAnimation.Action.WALK
        assertEquals(64, Mir2ActorAnimation.frameIndex(-500, walk, 0, 0))
        assertEquals(64, Mir2ActorAnimation.frameIndex(0, walk, 8, 0))
        assertEquals(120, Mir2ActorAnimation.frameIndex(0, walk, -1, 0))
    }

    @Test fun deathAnimationStopsOnItsLastFrame() {
        val die = Mir2ActorAnimation.Action.DIE
        assertEquals(536, Mir2ActorAnimation.frameIndex(0, die, 0, 0))
        assertEquals(539, Mir2ActorAnimation.frameIndex(10_000, die, 0, 0))
    }

    @Test fun everyActionDirectionBlockStaysInsideHumanAppearance() {
        for (action in Mir2ActorAnimation.Action.values()) {
            for (direction in -8..15) {
                val first = Mir2ActorAnimation.frameIndex(0, action, direction, 0)
                val last = Mir2ActorAnimation.frameIndex(1_000_000, action, direction, 0)
                assertTrue("$action direction=$direction first=$first", first in 0..599)
                assertTrue("$action direction=$direction last=$last", last in 0..599)
            }
        }
    }
}
