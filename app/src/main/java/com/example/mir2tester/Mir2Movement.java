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
    public int tileDeltaX(){if(!active)return 0;return axisX>0.25f?1:axisX< -0.25f?-1:0;}
    public int tileDeltaY(){if(!active)return 0;return axisY>0.25f?1:axisY< -0.25f?-1:0;}
}