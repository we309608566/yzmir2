package com.example.mir2tester;

/**
 * Sprite placement rules taken from the original Delphi client:
 * ordinary map sprites are bottom-aligned to a 48x32 cell; blend sprites
 * use their stored px/py with the legacy -2/-68 correction; actor body
 * frames use dx+px and dy+py without the blend correction.
 */
public final class Mir2FramePlacement {
    private Mir2FramePlacement() {}

    public static float bottomAlignedTileY(float tileTop, float tileHeight,
                                           float frameHeight, float scale) {
        return tileTop + (tileHeight - frameHeight) * scale;
    }

    public static float blendTileX(float tileLeft, int px, float scale) {
        return tileLeft + (px - 2f) * scale;
    }

    public static float blendTileY(float tileTop, int py, float scale) {
        return tileTop + (py - 68f) * scale;
    }

    public static float actorOffsetX(int px, float scale) {
        return px * scale;
    }

    public static float actorOffsetY(int py, float scale) {
        return py * scale;
    }
}
