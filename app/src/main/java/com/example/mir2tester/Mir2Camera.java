package com.example.mir2tester;

import android.graphics.PointF;

/**
 * Camera transform matching the Delphi client map grid.
 * Map cells advance by UNITX=48 horizontally and UNITY=32 vertically;
 * the 48x32 tile bitmap itself carries the isometric artwork.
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

    /** Returns the logical top-left origin of the requested map cell. */
    public float[] worldToLogicalValues(float x, float y) {
        return new float[]{logicalCenterX + (x - worldX) * tileWidth,
                logicalCenterY + (y - worldY) * tileHeight};
    }

    public PointF worldToLogical(float x, float y) {
        float[] p = worldToLogicalValues(x, y);
        return new PointF(p[0], p[1]);
    }

    public float[] logicalToWorldValues(float logicalX, float logicalY) {
        return new float[]{worldX + (logicalX - logicalCenterX) / tileWidth,
                worldY + (logicalY - logicalCenterY) / tileHeight};
    }

    public PointF logicalToWorld(float logicalX, float logicalY) {
        float[] p = logicalToWorldValues(logicalX, logicalY);
        return new PointF(p[0], p[1]);
    }

    public float worldX() { return worldX; }
    public float worldY() { return worldY; }
}
