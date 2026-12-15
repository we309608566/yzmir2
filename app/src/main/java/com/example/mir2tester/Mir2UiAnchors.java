package com.example.mir2tester;

import android.graphics.RectF;

/**
 * Single source of truth for screen-space control anchors.
 * Geometry is calculated as primitive logical-canvas values; RectF is only
 * an Android rendering/input adapter around those values.
 */
public final class Mir2UiAnchors {
    private Mir2UiAnchors() {}

    public static final float JOYSTICK_CENTER_X = 92f;
    public static final float JOYSTICK_CENTER_Y = 390f;
    public static final float JOYSTICK_VISUAL_RADIUS = 58f;
    public static final float JOYSTICK_HIT_RADIUS = 92f;

    /** Returns left, top, right, bottom in the 640x480 logical canvas. */
    public static float[] runToggleBoundsValues() {
        float width = 116f;
        float height = 54f;
        float left = Mir2Viewport.LOGICAL_WIDTH - width - 20f;
        float top = Mir2Viewport.LOGICAL_HEIGHT - height - 92f;
        return new float[] {left, top, left + width, top + height};
    }

    public static RectF runToggleBounds() {
        float[] b = runToggleBoundsValues();
        return new RectF(b[0], b[1], b[2], b[3]);
    }

    /** Small touch tolerance around the visible button, without moving its anchor. */
    public static float[] runToggleHitBoundsValues() {
        float[] b = runToggleBoundsValues();
        return new float[] {b[0] - 8f, b[1] - 8f, b[2] + 8f, b[3] + 8f};
    }

    public static RectF runToggleHitBounds() {
        float[] b = runToggleHitBoundsValues();
        return new RectF(b[0], b[1], b[2], b[3]);
    }

    public static RectF backHitBounds() {
        return new RectF(Mir2Viewport.LOGICAL_WIDTH - 88f, 12f,
                Mir2Viewport.LOGICAL_WIDTH - 8f, 58f);
    }
}
