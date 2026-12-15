package com.example.mir2tester;

import android.graphics.PointF;

/**
 * Camera transform from isometric map-cell coordinates into 640x480 logical pixels.
 * Camera state is expressed in world-cell coordinates and never affects the UI pass.
 */
public final class Mir2Camera {
    private float worldX;
    private float worldY;
    private float logicalCenterX = Mir2Viewport.LOGICAL_WIDTH * 0.5f;
    private float logicalCenterY = Mir2Viewport.LOGICAL_HEIGHT * 0.43f;
    private float tileWidth = 48f;
    private float tileHeight = 32f;

    public void setWorldPosition(float x, float y) {
        worldX = x;
        worldY = y;
    }

    public void setLogicalCenter(float x, float y) {
        logicalCenterX = x;
        logicalCenterY = y;
    }

    public void setTileSize(float width, float height) {
        if (width <= 0f || height <= 0f) throw new IllegalArgumentException("tile size must be positive");
        tileWidth = width;
        tileHeight = height;
    }

    public float[] worldToLogicalValues(float x, float y) {
        float dx = x - worldX;
        float dy = y - worldY;
        return new float[]{logicalCenterX + (dx - dy) * tileWidth * 0.5f,
                logicalCenterY + (dx + dy) * tileHeight * 0.5f};
    }

    public PointF worldToLogical(float x, float y) {
        float[] p = worldToLogicalValues(x, y);
        return new PointF(p[0], p[1]);
    }

    public float[] logicalToWorldValues(float logicalX, float logicalY) {
        float sx = (logicalX - logicalCenterX) / (tileWidth * 0.5f);
        float sy = (logicalY - logicalCenterY) / (tileHeight * 0.5f);
        float dx = (sx + sy) * 0.5f;
        float dy = (sy - sx) * 0.5f;
        return new float[]{worldX + dx, worldY + dy};
    }

    public PointF logicalToWorld(float logicalX, float logicalY) {
        float[] p = logicalToWorldValues(logicalX, logicalY);
        return new PointF(p[0], p[1]);
    }

    public float worldX() { return worldX; }
    public float worldY() { return worldY; }
}
