package com.example.mir2tester;

import java.io.*;
import java.nio.*;
import java.util.*;

/** Binary MAP reader matching jootm2/frontend/map/Maps.mjs. */
public final class Mir2MapReader {
    public static final int HEADER_SIZE = 52;
    public static final class Tile {
        public final int x,y,back,middle,object,doorIndex,doorOffset,animation,animationTick,objectFile,area,light,backFile,middleFile;
        public final boolean canStand, highWall, blend;
        Tile(int x,int y,int back,int middle,int object,int doorIndex,int doorOffset,int animation,int animationTick,int objectFile,int area,int light,int backFile,int middleFile) {
            this.x=x; this.y=y; this.back=decodeImage(back); this.middle=decodeImage(middle); this.object=decodeImage(object);
            // Delphi TMap.CanMove checks the back and front (wFrImg) high
            // bits, but deliberately does not use wMidImg as a walk blocker.
            // A marked door is blocked until its open bit is set in btDoorOffset.
            boolean blockedLayer=(back&0x8000)!=0 || (object&0x8000)!=0;
            boolean closedDoor=(doorIndex&0x80)!=0 && (doorOffset&0x80)==0;
            this.canStand=!blockedLayer && !closedDoor;
            this.highWall=(object&0x8000)!=0; this.doorIndex=doorIndex; this.doorOffset=doorOffset;
            this.animation=animation&0x7f; this.blend=(animation&0x80)!=0; this.animationTick=animationTick;
            this.objectFile=objectFile==0?0:objectFile+1; this.area=area; this.light=light;
            this.backFile=backFile==0?0:backFile+1; this.middleFile=middleFile==0?0:middleFile+1;
        }
        private static int decodeImage(int value) { int n=value&0x7fff; return n>0?n-1:-1; }
    }
    public static final class MapData {
        public final int width,height,bytesPerTile;
        public final Tile[][] tiles;
        MapData(int w,int h,int b,Tile[][] t){width=w;height=h;bytesPerTile=b;tiles=t;}
        public Tile at(int x,int y){return x>=0&&x<width&&y>=0&&y<height?tiles[x][y]:null;}
    }
    private Mir2MapReader(){}
    public static MapData decode(byte[] bytes) throws IOException {
        if(bytes==null||bytes.length<HEADER_SIZE) throw new IOException("MAP header shorter than 52 bytes");
        ByteBuffer b=ByteBuffer.wrap(bytes).order(ByteOrder.LITTLE_ENDIAN);
        int w=b.getShort(0)&0xffff, h=b.getShort(2)&0xffff;
        if(w<1||h<1||w>2048||h>2048) throw new IOException("Invalid MAP dimensions "+w+"x"+h);
        long cells=(long)w*h, payload=bytes.length-HEADER_SIZE;
        if(payload%cells!=0) throw new IOException("MAP payload is not evenly divisible by tile count");
        int stride=(int)(payload/cells);
        if(stride<12 || stride==13) throw new IOException("Unsupported MAP tile stride "+stride);
        Tile[][] tiles=new Tile[w][h]; int off=HEADER_SIZE;
        for(int x=0;x<w;x++) for(int y=0;y<h;y++) {
            int back=b.getShort(off)&0xffff; off+=2;
            int middle=b.getShort(off)&0xffff; off+=2;
            int object=b.getShort(off)&0xffff; off+=2;
            // MAP record metadata are unsigned bytes. Keeping them signed corrupts
            // library indices >= 128 and can address the wrong WIL file.
            int door=b.get(off++)&0xff, doorOffset=b.get(off++)&0xff;
            int anim=b.get(off++)&0xff, tick=b.get(off++)&0xff;
            // The original Delphi TMapInfo is exactly 12 packed bytes:
            // btArea occupies byte 10 and btLight byte 11. It has no WIL
            // library selector in this classic layout.
            int objectFile=0, area=-1, light;
            int backFile=0,middleFile=0;
            if(stride==12) {
                area=b.get(off++)&0xff;
                light=b.get(off++)&0xff;
            } else if(stride>=14) {
                // Preserve the newer 14+ byte extension layout used by the
                // companion JS reader: object library, light, back library,
                // and middle library.
                objectFile=b.get(off++)&0xff;
                light=b.get(off++)&0xff;
                backFile=b.get(off++)&0xff;
                middleFile=b.get(off++)&0xff;
                off+=stride-14;
            } else {
                throw new IOException("Unsupported MAP tile stride "+stride);
            }
            tiles[x][y]=new Tile(x,y,back,middle,object,door,doorOffset,anim,tick,objectFile,area,light,backFile,middleFile);
        }
        return new MapData(w,h,stride,tiles);
    }
    public static MapData read(InputStream in,long maxBytes) throws IOException {
        try(InputStream input=in; ByteArrayOutputStream out=new ByteArrayOutputStream()){
            byte[] buf=new byte[65536]; int n; while((n=input.read(buf))!=-1){if((long)out.size()+n>maxBytes)throw new IOException("MAP exceeds size limit");out.write(buf,0,n);}
            return decode(out.toByteArray());
        }
    }
}