package com.example.mir2tester;

import android.graphics.RectF;

/**
 * Single source of truth for screen-space control anchors.
 * Geometry is calculated as primitive logical-canvas values; RectF is only
 * an Android rendering/input adapter around those values.
 */
public final class Mir2UiAnchors {
    private Mir2UiAnchors() {}

    public static final float JOYSTICK_CENTER_X = 115f;
    public static final float JOYSTICK_CENTER_Y = 487.5f;
    public static final float JOYSTICK_VISUAL_RADIUS = 72.5f;
    public static final float JOYSTICK_HIT_RADIUS = 115f;

    /** Returns left, top, right, bottom in the 800x600 logical canvas. */
    public static float[] runToggleBoundsValues() {
        float width = 145f;
        float height = 67.5f;
        float left = Mir2Viewport.LOGICAL_WIDTH - width - 25f;
        float top = Mir2Viewport.LOGICAL_HEIGHT - height - 115f;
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
        return new RectF(Mir2Viewport.LOGICAL_WIDTH - 110f, 15f,
                Mir2Viewport.LOGICAL_WIDTH - 10f, 72.5f);
    }
}
