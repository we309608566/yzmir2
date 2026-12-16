package com.example.mir2tester;

import java.io.File;
import java.io.FileOutputStream;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import org.junit.Assert;
import org.junit.Test;

public class Mir2WixWilReaderTest {
    private static final int DATA_OFFSET=1080;
    private static final int VERSIONED_DATA_OFFSET=1084;

    private static byte[] wix(int offset) {
        byte[] bytes=new byte[52];
        ByteBuffer b=ByteBuffer.wrap(bytes).order(ByteOrder.LITTLE_ENDIAN);
        b.putInt(44,1);
        b.putInt(48,offset);
        return bytes;
    }

    private static byte[] versionedWix(int offset) {
        byte[] bytes=new byte[56];
        ByteBuffer b=ByteBuffer.wrap(bytes).order(ByteOrder.LITTLE_ENDIAN);
        b.putInt(44,1);
        b.putInt(48,1);
        b.putInt(52,offset);
        return bytes;
    }

    private static byte[] palette(boolean green) {
        byte[] p=new byte[1024];
        for(int i=0;i<256;i++) {
            p[i*4]=(byte)(green?0:i); // R
            p[i*4+1]=(byte)(green?i:0); // G
            p[i*4+2]=0; // B
            p[i*4+3]=(byte)(i==0?0:255); // RGBA fallback; index zero transparent.
        }
        return p;
    }

    private static void writeWilPalette(byte[] wil,int offset,byte[] rgba) {
        for(int i=0;i<256;i++) {
            int p=offset+i*4;
            wil[p]=rgba[i*4+2];     // B
            wil[p+1]=rgba[i*4+1];   // G
            wil[p+2]=rgba[i*4];     // R
            wil[p+3]=0;             // reserved
        }
    }

    private static byte[] wil(int width,int height,byte[] data) {
        byte[] bytes=new byte[DATA_OFFSET+8+data.length];
        ByteBuffer b=ByteBuffer.wrap(bytes).order(ByteOrder.LITTLE_ENDIAN);
        writeWilPalette(bytes,56,palette(false));
        b.putShort(DATA_OFFSET,(short)width);
        b.putShort(DATA_OFFSET+2,(short)height);
        b.putShort(DATA_OFFSET+4,(short)-2);
        b.putShort(DATA_OFFSET+6,(short)7);
        System.arraycopy(data,0,bytes,DATA_OFFSET+8,data.length);
        return bytes;
    }

    private static byte[] versionedWil(int width,int height,byte[] data) {
        byte[] bytes=new byte[VERSIONED_DATA_OFFSET+12+data.length];
        ByteBuffer b=ByteBuffer.wrap(bytes).order(ByteOrder.LITTLE_ENDIAN);
        b.putInt(56,1);
        writeWilPalette(bytes,60,palette(false));
        b.putShort(VERSIONED_DATA_OFFSET,(short)width);
        b.putShort(VERSIONED_DATA_OFFSET+2,(short)height);
        b.putShort(VERSIONED_DATA_OFFSET+4,(short)-5);
        b.putShort(VERSIONED_DATA_OFFSET+6,(short)9);
        b.putInt(VERSIONED_DATA_OFFSET+8,0x12345678); // stored bits pointer in Delphi's 12-byte record
        System.arraycopy(data,0,bytes,VERSIONED_DATA_OFFSET+12,data.length);
        return bytes;
    }

    private static byte[] wzx(int offset) {
        byte[] bytes=new byte[52];
        ByteBuffer b=ByteBuffer.wrap(bytes).order(ByteOrder.LITTLE_ENDIAN);
        b.putInt(44,1);
        b.putInt(48,offset);
        return bytes;
    }

    private static byte[] zlib(byte[] raw) throws Exception {
        java.io.ByteArrayOutputStream out=new java.io.ByteArrayOutputStream();
        try(java.util.zip.DeflaterOutputStream deflater=new java.util.zip.DeflaterOutputStream(out)) {
            deflater.write(raw);
        }
        return out.toByteArray();
    }

    private static byte[] wzl(int format,int width,int height,int hotX,int hotY,byte[] raw) throws Exception {
        byte[] compressed=zlib(raw);
        int offset=8;
        byte[] bytes=new byte[offset+16+compressed.length];
        ByteBuffer b=ByteBuffer.wrap(bytes).order(ByteOrder.LITTLE_ENDIAN);
        b.put(offset,(byte)format);
        b.putShort(offset+4,(short)width);
        b.putShort(offset+6,(short)height);
        b.putShort(offset+8,(short)hotX);
        b.putShort(offset+10,(short)hotY);
        b.putInt(offset+12,compressed.length);
        System.arraycopy(compressed,0,bytes,offset+16,compressed.length);
        return bytes;
    }

    @Test public void readsWzxCountAndCompressedWzlRgb565Pixels() throws Exception {
        // WZL rows are DWORD-aligned and stored bottom-up.
        byte[] raw={
            0x00,(byte)0xf8, (byte)0xe0,0x07, // bottom row: red, green
            0x1f,0x00, (byte)0xff,(byte)0xff // top row: blue, white
        };
        Mir2WixWilReader r=Mir2WixWilReader.openWzlWzx(wzx(8),
                wzl(5,2,2,-3,6,raw),palette(false));
        Assert.assertEquals(1,r.imageCount());
        Mir2WixWilReader.Image im=r.imageInfo(0);
        Assert.assertEquals(-3,im.px);
        Assert.assertEquals(6,im.py);
        Assert.assertEquals(16,im.bits);
        Assert.assertEquals(16,im.recordHeaderSize);
        int[] pixels=r.decodePixels(0);
        Assert.assertEquals(0xff0000f8,pixels[0]); // blue
        Assert.assertEquals(0xfff8fcf8,pixels[1]); // white
        Assert.assertEquals(0xfff80000,pixels[2]); // red
        Assert.assertEquals(0xff00fc00,pixels[3]); // green
    }

    @Test public void wzlEightBitPaletteKeepsIndexZeroOpaque() throws Exception {
        Mir2WixWilReader r=Mir2WixWilReader.openWzlWzx(wzx(8),
                wzl(0,1,1,0,0,new byte[]{0,0,0,0}),palette(false));
        int pixel=r.decodePixels(0)[0];
        Assert.assertEquals(255,(pixel>>>24)&255);
        Assert.assertEquals(0,pixel&0x00ffffff);
    }

    @Test public void readsCompressedWzlEightBitPaletteAndRowPadding() throws Exception {
        byte[] raw={4,5,6,99,1,2,3,99};
        Mir2WixWilReader r=Mir2WixWilReader.openWzlWzx(wzx(8),
                wzl(0,3,2,0,0,raw),palette(false));
        Assert.assertEquals(8,r.imageInfo(0).bits);
        int[] pixels=r.decodePixels(0);
        Assert.assertEquals(1,(pixels[0]>>>16)&255);
        Assert.assertEquals(2,(pixels[1]>>>16)&255);
        Assert.assertEquals(3,(pixels[2]>>>16)&255);
        Assert.assertEquals(4,(pixels[3]>>>16)&255);
        Assert.assertEquals(5,(pixels[4]>>>16)&255);
        Assert.assertEquals(6,(pixels[5]>>>16)&255);
    }

    @Test(expected=java.io.IOException.class)
    public void rejectsWzxOffsetOutsideWzl() throws Exception {
        Mir2WixWilReader.openWzlWzx(wzx(1000),wzl(5,1,1,0,0,new byte[]{0,0,0,0}),palette(false));
    }

    @Test public void readsWixCountAndImageAnchors() throws Exception {
        byte[] data={1,2,3,4,5,6};
        Mir2WixWilReader r=Mir2WixWilReader.open(wix(DATA_OFFSET),wil(3,2,data),palette(false));
        Mir2WixWilReader.Image im=r.imageInfo(0);
        Assert.assertEquals(1,r.imageCount());
        Assert.assertEquals(3,im.width);
        Assert.assertEquals(2,im.height);
        Assert.assertEquals(-2,im.px);
        Assert.assertEquals(7,im.py);
        Assert.assertEquals(8,im.bits);
        Assert.assertEquals(8,im.recordHeaderSize);
    }

    @Test public void readsVersionedWixAndWilHeaders() throws Exception {
        byte[] data={11,12,13,14};
        Mir2WixWilReader r=Mir2WixWilReader.open(
                versionedWix(VERSIONED_DATA_OFFSET),
                versionedWil(2,2,data),palette(false));
        Mir2WixWilReader.Image im=r.imageInfo(0);
        Assert.assertEquals(1,r.imageCount());
        Assert.assertEquals(-5,im.px);
        Assert.assertEquals(9,im.py);
        Assert.assertEquals(2,im.width);
        Assert.assertEquals(2,im.height);
    }

    @Test public void usesThePaletteEmbeddedInEachWilLibrary() throws Exception {
        byte[] data={7,7,7,7};
        byte[] bytes=wil(2,2,data);
        writeWilPalette(bytes,56,palette(true));
        Mir2WixWilReader r=Mir2WixWilReader.open(wix(DATA_OFFSET),bytes,palette(false));
        int[] pixels=r.decodePixels(0);
        Assert.assertEquals(0,(pixels[0]>>>16)&255);
        Assert.assertEquals(7,(pixels[0]>>>8)&255);
        Assert.assertEquals(0,(pixels[1]>>>16)&255);
        Assert.assertEquals(7,(pixels[1]>>>8)&255);
    }

    @Test public void decodesEightBitPaletteAndBottomUpRows() throws Exception {
        byte[] data={4,5,6,99,1,2,3,99};
        Mir2WixWilReader r=Mir2WixWilReader.open(wix(DATA_OFFSET),wil(3,2,data),palette(false));
        int[] pixels=r.decodePixels(0);
        Assert.assertEquals(6,pixels.length);
        // WIL scanlines are stored bottom-up; decoded Android pixels are top-down.
        Assert.assertEquals(1,(pixels[0]>>>16)&255);
        Assert.assertEquals(2,(pixels[1]>>>16)&255);
        Assert.assertEquals(3,(pixels[2]>>>16)&255);
        Assert.assertEquals(4,(pixels[3]>>>16)&255);
        Assert.assertEquals(5,(pixels[4]>>>16)&255);
        Assert.assertEquals(6,(pixels[5]>>>16)&255);
    }


    @Test public void narrowEightBitRowsAreNotMistakenForSixteenBitPixels() throws Exception {
        byte[] data={2,0,0,0,1,0,0,0}; // one pixel followed by three bytes of row padding
        Mir2WixWilReader r=Mir2WixWilReader.open(wix(DATA_OFFSET),wil(1,2,data),palette(false));
        Assert.assertEquals(8,r.imageInfo(0).bits);
        int[] pixels=r.decodePixels(0);
        Assert.assertEquals(1,(pixels[0]>>>16)&255);
        Assert.assertEquals(2,(pixels[1]>>>16)&255);
    }

    @Test public void decodesSixteenBitRgb565AndBlackTransparency() throws Exception {
        byte[] data={0x00,(byte)0xf8,(byte)0xe0,0x07};
        Mir2WixWilReader r=Mir2WixWilReader.open(wix(DATA_OFFSET),wil(1,2,data),palette(false));
        Assert.assertEquals(16,r.imageInfo(0).bits);
        int[] pixels=r.decodePixels(0);
        Assert.assertEquals(0xff00fc00,pixels[0]);
        Assert.assertEquals(0xfff80000,pixels[1]);
    }

    @Test public void decodesFromMemoryMappedWILFile() throws Exception {
        byte[] data={1,2,3,4};
        byte[] wilBytes=wil(2,2,data);
        File temp=File.createTempFile("mir2-wil-", ".wil");
        temp.deleteOnExit();
        try(FileOutputStream out=new FileOutputStream(temp)){out.write(wilBytes);}
        Mir2WixWilReader r=Mir2WixWilReader.open(wix(DATA_OFFSET),temp,palette(false));
        int[] pixels=r.decodePixels(0);
        Assert.assertEquals(4,pixels.length);
        // The file-backed reader must preserve the same bottom-up row convention
        // as the in-memory decoder: the second stored row is displayed first.
        Assert.assertEquals(3,(pixels[0]>>>16)&255);
        Assert.assertEquals(4,(pixels[1]>>>16)&255);
        Assert.assertEquals(1,(pixels[2]>>>16)&255);
        Assert.assertEquals(2,(pixels[3]>>>16)&255);
    }

    @Test(expected=java.io.IOException.class)
    public void rejectsWixOffsetOutsideWil() throws Exception {
        Mir2WixWilReader.open(wix(DATA_OFFSET+100),wil(2,2,new byte[]{1,2,3,4}),palette(false));
    }

    @Test(expected=java.io.IOException.class)
    public void rejectsTruncatedWixIndexArray() throws Exception {
        byte[] broken=new byte[48];
        ByteBuffer.wrap(broken).order(ByteOrder.LITTLE_ENDIAN).putInt(44,1);
        Mir2WixWilReader.open(broken,wil(2,2,new byte[]{1,2,3,4}),palette(false));
    }

    @Test(expected=java.io.IOException.class)
    public void rejectsTruncatedVersionedWixIndexArray() throws Exception {
        byte[] broken=new byte[52];
        ByteBuffer b=ByteBuffer.wrap(broken).order(ByteOrder.LITTLE_ENDIAN);
        b.putInt(44,1);
        b.putInt(48,1);
        Mir2WixWilReader.open(broken,versionedWil(2,2,new byte[]{1,2,3,4}),palette(false));
    }
}
