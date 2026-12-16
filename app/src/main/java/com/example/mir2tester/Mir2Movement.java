package com.example.mir2tester;

/** Touch-independent 8-way movement controller; axes follow Delphi map-cell coordinates. */
public final class Mir2Movement {
    public static final int NONE=-1;
    private float axisX,axisY;
    private boolean active;
    public void setVector(float dx,float dy,float radius){
        float len=(float)Math.hypot(dx,dy); if(radius<=0||len<radius*0.12f){axisX=axisY=0;active=false;return;}
        float scale=Math.min(1f,len/radius); axisX=dx/len*scale;axisY=dy/len*scale;active=true;
    }
    public void release(){axisX=axisY=0;active=false;}
    public boolean isActive(){return active;}
    public float getMagnitude(){return (float)Math.hypot(axisX,axisY);}
    /** Delphi directions: 0=up, 1=up-right, ... 7=up-left in map-cell space. */
    public int direction(){
        if(!active)return NONE;
        int octant=(int)Math.round(Math.atan2(axisY,axisX)/(Math.PI/4));
        return (octant+2+8)%8;
    }
    /** Speed is expressed in map cells per second, not logical screen pixels. */
    public float getMapVelocityX(float cellsPerSecond){return axisX*cellsPerSecond;}
    public float getMapVelocityY(float cellsPerSecond){return axisY*cellsPerSecond;}
    /** Retained for callers that explicitly need logical-pixel velocity. */
    public float getScreenVelocityX(float pixelsPerSecond){return axisX*pixelsPerSecond;}
    public float getScreenVelocityY(float pixelsPerSecond){return axisY*pixelsPerSecond;}
    /** Tile deltas are derived from the same octant as direction, never independent axis thresholds. */
    public int tileDeltaX(){
        switch(direction()) {
            case 1: case 2: case 3: return 1;
            case 5: case 6: case 7: return -1;
            default: return 0;
        }
    }
    public int tileDeltaY(){
        switch(direction()) {
            case 3: case 4: case 5: return 1;
            case 0: case 1: case 7: return -1;
            default: return 0;
        }
    }
}