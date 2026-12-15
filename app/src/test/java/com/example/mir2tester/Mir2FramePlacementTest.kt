package com.example.mir2tester

import org.junit.Assert.assertEquals
import org.junit.Test

class Mir2FramePlacementTest {
    @Test fun normalMapSpriteBottomAlignsToCellBottom() {
        assertEquals(16f, Mir2FramePlacement.bottomAlignedTileY(100f, 32f, 116f, 1f), 0.0001f)
    }

    @Test fun blendMapSpriteUsesLegacyOffsetCorrection() {
        assertEquals(18f, Mir2FramePlacement.blendTileX(20f, 0, 1f), 0.0001f)
        assertEquals(32f, Mir2FramePlacement.blendTileY(100f, 0, 1f), 0.0001f)
    }

    @Test fun actorFrameUsesItsStoredAnchorWithoutBlendCorrection() {
        assertEquals(-3f, Mir2FramePlacement.actorOffsetX(-3, 1f), 0.0001f)
        assertEquals(17f, Mir2FramePlacement.actorOffsetY(17, 1f), 0.0001f)
    }
}
