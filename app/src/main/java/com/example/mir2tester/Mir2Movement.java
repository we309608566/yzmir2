package com.example.mir2tester;

/** Touch-independent 8-way movement controller; coordinates follow classic 48x32 isometric tiles. */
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
    /** Convert screen-space input through the 48x32 isometric projection. */
    public int direction(){
        if(!active)return NONE;
        float mapX=(axisX/24f+axisY/16f)*0.5f;
        float mapY=(axisY/16f-axisX/24f)*0.5f;
        int octant=(int)Math.round(Math.atan2(mapY,mapX)/(Math.PI/4));
        return (octant+2+8)%8;
    }
    public float getScreenVelocityX(float speed){return axisX*speed;}
    public float getScreenVelocityY(float speed){return axisY*speed;}
    public int tileDeltaX(){if(!active)return 0;return axisX>0.25f?1:axisX< -0.25f?-1:0;}
    public int tileDeltaY(){if(!active)return 0;return axisY>0.25f?1:axisY< -0.25f?-1:0;}
}