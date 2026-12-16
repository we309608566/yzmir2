package com.example.mir2tester;

import android.graphics.Bitmap;
import java.io.File;
import java.io.FileInputStream;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.util.zip.InflaterInputStream;
import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.channels.FileChannel;

/** WIX index and WIL image decoder, ported against jootm2 frontend/gfx/wil.mjs. */
public final class Mir2WixWilReader {
    public static final class Image {
        public final int index, offset, width, height, px, py, bits, recordHeaderSize, dataLength;
        public final boolean compressed;
        Image(int i, int o, int w, int h, int x, int y, int b, int headerSize,
              int length, boolean isCompressed) {
            index=i; offset=o; width=w; height=h; px=x; py=y; bits=b;
            recordHeaderSize=headerSize; dataLength=length; compressed=isCompressed;
        }
    }

    // WIL is memory-mapped on Android so large client libraries do not occupy Java heap.
    private final ByteBuffer wil;
    private final int wilLength;
    private final int[] offsets;
    private final byte[] palette;
    private final int recordHeaderSize;
    private final boolean wzl;

    private Mir2WixWilReader(ByteBuffer wil, int[] offsets, byte[] palette, int recordHeaderSize) {
        this(wil, offsets, palette, recordHeaderSize, false);
    }

    private Mir2WixWilReader(ByteBuffer wil, int[] offsets, byte[] palette, int recordHeaderSize, boolean isWzl) {
        this.wil=wil.asReadOnlyBuffer();
        this.wilLength=wil.limit();
        this.offsets=offsets;
        this.palette=palette;
        this.recordHeaderSize=recordHeaderSize;
        this.wzl=isWzl;
    }

    /** In-memory overload used by small fixtures and unit tests. */
    public static Mir2WixWilReader open(byte[] wix, byte[] wil, byte[] rgbaPalette) throws IOException {
        if (wil==null) throw new IOException("WIL data is null");
        return openBuffer(wix, ByteBuffer.wrap(wil), rgbaPalette);
    }

    /** File-backed overload used on device; maps the WIL without copying the whole file into heap. */
    public static Mir2WixWilReader open(byte[] wix, File wilFile, byte[] rgbaPalette) throws IOException {
        if (wilFile==null || !wilFile.isFile()) throw new IOException("WIL file does not exist");
        long size=wilFile.length();
        if (size<1080L) throw new IOException("WIL file shorter than 1080-byte image-data header");
        if (size>Integer.MAX_VALUE) throw new IOException("WIL file exceeds ByteBuffer's 2GB address limit");
        try (FileInputStream in=new FileInputStream(wilFile);
             FileChannel channel=in.getChannel()) {
            ByteBuffer mapped=channel.map(FileChannel.MapMode.READ_ONLY,0,size);
            return openBuffer(wix,mapped,rgbaPalette);
        }
    }

    /** WZL/WZX Shanda library: WZX count at byte 44, offsets from byte 48;
     * each WZL image has a 16-byte header and a zlib-compressed pixel payload. */
    public static Mir2WixWilReader openWzlWzx(byte[] wzx, byte[] wzl, byte[] rgbaPalette) throws IOException {
        if (wzl == null) throw new IOException("WZL data is null");
        return openWzlWzxBuffer(wzx, ByteBuffer.wrap(wzl), rgbaPalette);
    }

    /** File-backed WZL overload; keeps large compressed libraries memory-mapped. */
    public static Mir2WixWilReader openWzlWzx(byte[] wzx, File wzlFile, byte[] rgbaPalette) throws IOException {
        if (wzlFile == null || !wzlFile.isFile()) throw new IOException("WZL file does not exist");
        long size = wzlFile.length();
        if (size < 16L) throw new IOException("WZL file shorter than one 16-byte image header");
        if (size > Integer.MAX_VALUE) throw new IOException("WZL file exceeds ByteBuffer's 2GB address limit");
        try (FileInputStream in = new FileInputStream(wzlFile);
             FileChannel channel = in.getChannel()) {
            return openWzlWzxBuffer(wzx, channel.map(FileChannel.MapMode.READ_ONLY, 0, size), rgbaPalette);
        }
    }

    private static Mir2WixWilReader openWzlWzxBuffer(byte[] wzx, ByteBuffer wzl, byte[] rgbaPalette) throws IOException {
        if (wzx == null || wzx.length < 48) throw new IOException("WZX header shorter than 48 bytes");
        if (wzl == null || wzl.limit() < 16) throw new IOException("WZL file shorter than one image header");
        if (rgbaPalette == null || rgbaPalette.length < 1024)
            throw new IOException("Palette must contain 256 RGBA entries");
        ByteBuffer index = ByteBuffer.wrap(wzx).order(ByteOrder.LITTLE_ENDIAN);
        long count = index.getInt(44) & 0xffffffffL;
        if (count <= 0 || count > 1_000_000L || 48L + count * 4L > wzx.length)
            throw new IOException("Invalid WZX image count " + count);
        int[] offsets = new int[(int) count];
        int length = wzl.limit();
        for (int i = 0; i < offsets.length; i++) {
            long offset = index.getInt(48 + i * 4) & 0xffffffffL;
            if (offset == 0) offsets[i] = 0;
            else if (offset > length - 16L)
                throw new IOException("WZX offset outside WZL at image " + i + ": " + offset);
            else offsets[i] = (int) offset;
        }
        byte[] wzlPalette = rgbaPalette.clone();
        // Shanda WZL's built-in 256-color palette uses opaque black at index 0;
        // 16-bit WZL images retain their separate zero-pixel transparency rule.
        wzlPalette[3] = (byte) 255;
        return new Mir2WixWilReader(wzl, offsets, wzlPalette, 16, true);
    }

    private static Mir2WixWilReader openBuffer(byte[] wix, ByteBuffer wil, byte[] rgbaPalette) throws IOException {
        if (wix==null || wix.length<48) throw new IOException("WIX header shorter than 48 bytes");
        if (wil==null || wil.limit()<1080) throw new IOException("WIL file shorter than 1080-byte image-data header");
        if (rgbaPalette==null || rgbaPalette.length<1024) throw new IOException("Palette must contain 256 RGBA entries");

        // Delphi TWMImageHeader is 56 bytes in the legacy format and 60 bytes
        // when VerFlag is present. The palette follows that header, so image
        // records begin at 1080 (legacy) or 1084 (versioned).
        ByteBuffer wilHeader=wil.asReadOnlyBuffer().order(ByteOrder.LITTLE_ENDIAN);
        ByteBuffer b=ByteBuffer.wrap(wix).order(ByteOrder.LITTLE_ENDIAN);
        // In legacy files byte 56 begins palette entry zero, not VerFlag.
        // Require the WIL and WIX version markers to agree; this avoids treating
        // a non-black first palette entry as a versioned header.
        int wilVersion=wil.limit()>=60?wilHeader.getInt(56):0;
        int wixVersion=wix.length>=52?b.getInt(48):0;
        boolean versioned=wilVersion!=0 && wilVersion==wixVersion;
        int imageDataStart=versioned?1084:1080;
        int wixTableStart=versioned?52:48; // TWMIndexHeader: optional VerFlag adds four bytes.
        long count=b.getInt(44)&0xffffffffL;
        if (count>1_000_000L || (long)wixTableStart+count*4L>wix.length)
            throw new IOException("Invalid WIX image count "+count+" for "+(versioned?"versioned":"legacy")+" header");
        int[] offsets=new int[(int)count];
        int wilLength=wil.limit();
        for(int i=0;i<offsets.length;i++) {
            long off=b.getInt(wixTableStart+i*4)&0xffffffffL;
            if(off<imageDataStart) offsets[i]=0;
            else if(off>wilLength-8L) throw new IOException("WIX offset outside WIL at image "+i+": "+off);
            else offsets[i]=(int)off;
        }
        // Delphi TWMImages.LoadPalette reads the 256-entry TRgbQuad palette
        // from this WIL file (not a process-wide palette shared by all libraries).
        int paletteOffset=versioned?60:56;
        byte[] filePalette=readPalette(wil,paletteOffset,rgbaPalette);
        return new Mir2WixWilReader(wil,offsets,filePalette,versioned?12:8);
    }


    /** Convert the file's Windows TRgbQuad (B,G,R,reserved) table to Android RGBA. */
    private static byte[] readPalette(ByteBuffer wil,int paletteOffset,byte[] fallback) throws IOException {
        if(paletteOffset<0 || (long)paletteOffset+1024L>wil.limit())
            throw new IOException("WIL palette outside file");
        byte[] rgba=new byte[1024];
        boolean hasColor=false;
        for(int i=0;i<256;i++) {
            int p=paletteOffset+i*4;
            int blue=wil.get(p)&255;
            int green=wil.get(p+1)&255;
            int red=wil.get(p+2)&255;
            rgba[i*4]=(byte)red;
            rgba[i*4+1]=(byte)green;
            rgba[i*4+2]=(byte)blue;
            if(i>0 && (red!=0 || green!=0 || blue!=0)) hasColor=true;
            // Delphi surfaces use palette index zero as the transparent color.
            rgba[i*4+3]=(byte)(i==0?0:255);
        }
        return hasColor?rgba:fallback.clone();
    }

    public int imageCount(){ return offsets.length; }

    private int nextOffset(int index, int current) {
        for(int i=index+1;i<offsets.length;i++) if(offsets[i]>current) return offsets[i];
        return wilLength;
    }

    public Image imageInfo(int index) throws IOException {
        if(index<0 || index>=offsets.length) throw new IndexOutOfBoundsException("image "+index);
        if (wzl) return wzlImageInfo(index);
        int off=offsets[index];
        if(off==0) return null;
        if(off<0 || off>wilLength-8) throw new IOException("WIL image header outside file at index "+index);
        ByteBuffer b=wil.asReadOnlyBuffer().order(ByteOrder.LITTLE_ENDIAN);
        int w=b.getShort(off)&0xffff, h=b.getShort(off+2)&0xffff;
        int px=b.getShort(off+4), py=b.getShort(off+6);
        if(w<=0 || h<=1) return null; // Match jootm2: 1-pixel-high placeholder images are skipped.
        if(w>4096 || h>4096) throw new IOException("Unreasonable WIL image dimensions "+w+"x"+h);
        // Delphi TWMImageInfo is 12 bytes in VerFlag libraries and 8 bytes in
        // legacy libraries: the former also stores the four-byte bits pointer.
        int recordHeaderSize=this.recordHeaderSize;
        if(off>wilLength-recordHeaderSize) throw new IOException("Truncated WIL image header at index "+index);
        int next=nextOffset(index,off);
        long span=(long)next-off;
        long dataBytes=span-recordHeaderSize;
        long pixelCount=(long)w*h;
        int aligned8Row=((8*w+31)>>5)<<2;
        long padded8Bytes=(long)aligned8Row*h;
        if(dataBytes<pixelCount) throw new IOException("Image record truncated at index "+index);
        // Prefer exact 8-bit row layouts before considering 16-bit data. This
        // avoids mistaking 4-byte row padding for a second byte per pixel.
        int bits=(dataBytes==pixelCount || dataBytes==padded8Bytes)?8:
                (dataBytes>=pixelCount*2L?16:8);
        return new Image(index,off,w,h,px,py,bits,recordHeaderSize,(int)dataBytes,false);
    }

    private Image wzlImageInfo(int index) throws IOException {
        int off = offsets[index];
        if (off == 0) return null;
        if (off < 0 || off > wilLength - 16) throw new IOException("WZL image header outside file at index " + index);
        ByteBuffer b = wil.asReadOnlyBuffer().order(ByteOrder.LITTLE_ENDIAN);
        int format = b.get(off) & 255;
        int w = b.getShort(off + 4) & 0xffff;
        int h = b.getShort(off + 6) & 0xffff;
        int px = b.getShort(off + 8);
        int py = b.getShort(off + 10);
        long dataSize = b.getInt(off + 12) & 0xffffffffL;
        if (w <= 0 || h <= 0) return null;
        if (w > 4096 || h > 4096) throw new IOException("Unreasonable WZL image dimensions " + w + "x" + h);
        if (dataSize == 0) return null; // Delphi treats zero-size WZL records as empty images.
        if (dataSize > Integer.MAX_VALUE || (long) off + 16L + dataSize > wilLength)
            throw new IOException("WZL compressed image payload outside file at index " + index);
        int bits = format == 5 ? 16 : 8;
        return new Image(index, off, w, h, px, py, bits, 16, (int) dataSize, true);
    }

    /** WZL image records are zlib streams containing bottom-up, DWORD-aligned rows. */
    private int[] decodeCompressedWzlPixels(Image im) throws IOException {
        int rowBytes = (((im.width * im.bits) + 31) >> 5) << 2;
        long expectedLong = (long) rowBytes * im.height;
        if (expectedLong <= 0 || expectedLong > 64L * 1024L * 1024L)
            throw new IOException("WZL decompressed image exceeds safe size limit");
        int expected = (int) expectedLong;
        byte[] compressed = new byte[im.dataLength];
        ByteBuffer source = wil.asReadOnlyBuffer();
        source.position(im.offset + 16);
        source.get(compressed);
        byte[] raw;
        try (InflaterInputStream inflater = new InflaterInputStream(new ByteArrayInputStream(compressed));
             ByteArrayOutputStream output = new ByteArrayOutputStream(expected)) {
            byte[] chunk = new byte[8192];
            int n;
            while ((n = inflater.read(chunk)) != -1) {
                if (output.size() + n > expected + 4096)
                    throw new IOException("WZL decompressed payload exceeds expected row buffer");
                output.write(chunk, 0, n);
            }
            raw = output.toByteArray();
        } catch (IOException e) {
            throw new IOException("Unable to inflate WZL image " + im.index + ": " + e.getMessage(), e);
        }
        if (raw.length < expected)
            throw new IOException("WZL image " + im.index + " decompressed to " + raw.length + " bytes; expected " + expected);

        int[] pixels = new int[im.width * im.height];
        int bytesPerPixel = im.bits / 8;
        int visibleRowBytes = im.width * bytesPerPixel;
        int src = 0;
        for (int y = im.height - 1; y >= 0; y--) {
            for (int x = 0; x < im.width; x++) {
                int argb;
                if (im.bits == 16) {
                    int value = (raw[src] & 255) | ((raw[src + 1] & 255) << 8);
                    src += 2;
                    int red = (value & 0xf800) >> 8;
                    int green = (value & 0x07e0) >> 3;
                    int blue = (value & 0x001f) << 3;
                    argb = (red == 0 && green == 0 && blue == 0) ? 0
                        : 0xff000000 | (red << 16) | (green << 8) | blue;
                } else {
                    int colorIndex = raw[src++] & 255;
                    int paletteOffset = colorIndex * 4;
                    int red = palette[paletteOffset] & 255;
                    int green = palette[paletteOffset + 1] & 255;
                    int blue = palette[paletteOffset + 2] & 255;
                    int alpha = palette[paletteOffset + 3] & 255;
                    argb = (alpha << 24) | (red << 16) | (green << 8) | blue;
                }
                pixels[y * im.width + x] = argb;
            }
            src += rowBytes - visibleRowBytes;
        }
        return pixels;
    }

    /** Returns Android ARGB pixels, independently testable without Bitmap runtime. */
    public int[] decodePixels(int index) throws IOException {
        Image im=imageInfo(index);
        if(im==null) return null;
        if (im.compressed) return decodeCompressedWzlPixels(im);
        int next=nextOffset(index,im.offset);
        int span=next-im.offset;
        int dataLength=span-im.recordHeaderSize;
        int p=im.offset+im.recordHeaderSize;
        int[] pixels=new int[im.width*im.height];
        int tightRow=im.width*(im.bits/8);
        int aligned8Row=((8*im.width+31)>>5)<<2;
        boolean padded8=im.bits==8 && dataLength==aligned8Row*im.height && aligned8Row>im.width;
        int rowPadding=padded8 ? aligned8Row-im.width : 0;
        if(im.bits==16 && dataLength < (long)tightRow*im.height)
            throw new IOException("16-bit pixels exceed WIL record at index "+index);
        if(im.bits==8 && !padded8 && dataLength < (long)im.width*im.height)
            throw new IOException("8-bit pixels exceed WIL record at index "+index);

        // Delphi WidthBytes stores padding at the END of each bottom-up row.
        // Copy only visible pixels into Android's tightly packed ARGB array.
        for(int y=im.height-1;y>=0;y--) {
            for(int x=0;x<im.width;x++) {
                int argb;
                if(im.bits==8) {
                    int ci=wil.get(p++)&255, q=ci*4;
                    int r=palette[q]&255, g=palette[q+1]&255, bl=palette[q+2]&255, a=palette[q+3]&255;
                    argb=(a<<24)|(r<<16)|(g<<8)|bl;
                } else {
                    int v=(wil.get(p)&255)|((wil.get(p+1)&255)<<8); p+=2;
                    int r=(v&0xf800)>>8, g=(v&0x07e0)>>3, bl=(v&0x001f)<<3;
                    argb=(r==0 && g==0 && bl==0)?0: (0xff000000)|(r<<16)|(g<<8)|bl;
                }
                pixels[y*im.width+x]=argb;
            }
            if(padded8) p+=rowPadding;
        }
        return pixels;
    }

    public Bitmap decode(int index) throws IOException {
        Image im=imageInfo(index);
        if(im==null) return null;
        int[] pixels=decodePixels(index);
        Bitmap bitmap=Bitmap.createBitmap(im.width,im.height,Bitmap.Config.ARGB_8888);
        bitmap.setPixels(pixels,0,im.width,0,0,im.width,im.height);
        return bitmap;
    }
}
