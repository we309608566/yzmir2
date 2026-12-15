package com.example.mir2tester;

/** Computes map-cell bounds from the logical viewport, not a guessed screen-radius. */
public final class Mir2VisibleBounds {
    public static final class Bounds {
        public final int left, top, right, bottom;
        Bounds(int left,int top,int right,int bottom) {
            this.left=left; this.top=top; this.right=right; this.bottom=bottom;
        }
        public boolean isEmpty(){ return left>right || top>bottom; }
    }

    private Mir2VisibleBounds() {}

    /**
     * Extra rows above/below cover ground-cell overhang and tall front objects.
     * The bottom margin is intentionally larger because tall objects are anchored
     * at their map cell and can extend upward into the viewport.
     */
    public static Bounds calculate(Mir2Camera camera,int mapWidth,int mapHeight,
                                   int horizontalMargin,int topMargin,int bottomMargin) {
        if(camera==null) throw new IllegalArgumentException("camera is required");
        if(mapWidth<=0 || mapHeight<=0) return new Bounds(0,0,-1,-1);
        if(horizontalMargin<0 || topMargin<0 || bottomMargin<0)
            throw new IllegalArgumentException("margins must not be negative");
        float[] a=camera.logicalToWorldValues(0f,0f);
        float[] b=camera.logicalToWorldValues(Mir2Viewport.LOGICAL_WIDTH,Mir2Viewport.LOGICAL_HEIGHT);
        int left=Math.max(0,(int)Math.floor(Math.min(a[0],b[0]))-horizontalMargin);
        int right=Math.min(mapWidth-1,(int)Math.ceil(Math.max(a[0],b[0]))+horizontalMargin);
        int top=Math.max(0,(int)Math.floor(Math.min(a[1],b[1]))-topMargin);
        int bottom=Math.min(mapHeight-1,(int)Math.ceil(Math.max(a[1],b[1]))+bottomMargin);
        return new Bounds(left,top,right,bottom);
    }
}
