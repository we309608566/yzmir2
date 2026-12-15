package com.example.mir2tester;

import android.graphics.RectF;

/**
 * Single source of truth for screen-space control anchors.
 * Both rendering and hit testing consume these logical-canvas bounds.
 */
public final class Mir2UiAnchors {
    private Mir2UiAnchors() {}

    public static final float JOYSTICK_CENTER_X = 92f;
    public static final float JOYSTICK_CENTER_Y = 390f;
    public static final float JOYSTICK_VISUAL_RADIUS = 58f;
    public static final float JOYSTICK_HIT_RADIUS = 92f;

    public static RectF runToggleBounds() {
        float width = 116f;
        float height = 54f;
        float left = Mir2Viewport.LOGICAL_WIDTH - width - 20f;
        float top = Mir2Viewport.LOGICAL_HEIGHT - height - 92f;
        return new RectF(left, top, left + width, top + height);
    }

    /** Small touch tolerance around the visible button, without moving its anchor. */
    public static RectF runToggleHitBounds() {
        RectF bounds = runToggleBounds();
        return new RectF(bounds.left - 8f, bounds.top - 8f,
                bounds.right + 8f, bounds.bottom + 8f);
    }

    public static RectF backHitBounds() {
        // The label is right-aligned near the upper-right corner of the logical canvas.
        return new RectF(Mir2Viewport.LOGICAL_WIDTH - 88f, 12f,
                Mir2Viewport.LOGICAL_WIDTH - 8f, 58f);
    }
}
