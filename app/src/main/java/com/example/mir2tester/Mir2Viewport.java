package com.example.mir2tester;

import android.graphics.Canvas;
import android.graphics.RectF;

/**
 * Authoritative 800x600 logical canvas.
 * Physical pixels are used only at the viewport boundary and for input inversion.
 */
public final class Mir2Viewport {
    public static final float LOGICAL_WIDTH = 800f;
    public static final float LOGICAL_HEIGHT = 600f;

    private float scale = 1f;
    private float offsetX;
    private float offsetY;
    private float density = 1f;
    private int physicalWidth;
    private int physicalHeight;

    public void configure(int widthPx, int heightPx, float density) {
        physicalWidth = Math.max(0, widthPx);
        physicalHeight = Math.max(0, heightPx);
        this.density = density > 0f ? density : 1f;
        scale = Math.min(physicalWidth / LOGICAL_WIDTH, physicalHeight / LOGICAL_HEIGHT);
        if (scale <= 0f) scale = 1f;
        offsetX = (physicalWidth - LOGICAL_WIDTH * scale) * 0.5f;
        offsetY = (physicalHeight - LOGICAL_HEIGHT * scale) * 0.5f;
    }

    public void begin(Canvas canvas) {
        canvas.save();
        canvas.translate(offsetX, offsetY);
        canvas.scale(scale, scale);
        canvas.clipRect(0f, 0f, LOGICAL_WIDTH, LOGICAL_HEIGHT);
    }

    public void end(Canvas canvas) {
        canvas.restore();
    }

    public float physicalToLogicalX(float x) { return (x - offsetX) / scale; }
    public float physicalToLogicalY(float y) { return (y - offsetY) / scale; }
    public float logicalToPhysicalX(float x) { return offsetX + x * scale; }
    public float logicalToPhysicalY(float y) { return offsetY + y * scale; }

    public boolean containsPhysical(float x, float y) {
        float lx = physicalToLogicalX(x);
        float ly = physicalToLogicalY(y);
        // Match Canvas.clipRect's half-open hit-test bounds: right/bottom edges are outside.
        return lx >= 0f && lx < LOGICAL_WIDTH && ly >= 0f && ly < LOGICAL_HEIGHT;
    }

    public RectF physicalToLogical(RectF rect) {
        return new RectF(physicalToLogicalX(rect.left), physicalToLogicalY(rect.top),
                physicalToLogicalX(rect.right), physicalToLogicalY(rect.bottom));
    }

    public float scale() { return scale; }
    public float offsetX() { return offsetX; }
    public float offsetY() { return offsetY; }
    public float density() { return density; }
    public int physicalWidth() { return physicalWidth; }
    public int physicalHeight() { return physicalHeight; }
}
