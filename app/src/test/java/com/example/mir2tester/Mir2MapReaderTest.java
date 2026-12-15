package com.example.mir2tester;

import org.junit.Test;
import static org.junit.Assert.*;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;

public class Mir2MapReaderTest {
    private byte[] fixture(int stride) {
        byte[] data=new byte[52+stride];
        ByteBuffer b=ByteBuffer.wrap(data).order(ByteOrder.LITTLE_ENDIAN);
        b.putShort(0,(short)1); b.putShort(2,(short)1);
        b.putShort(52,(short)0x0001); b.putShort(54,(short)0x0002); b.putShort(56,(short)0x8003);
        data[58]=1; data[59]=2; data[60]=(byte)0x83; data[61]=4; data[62]=5; data[63]=6;
        if(stride>=14){data[64]=1;data[65]=2;}
        return data;
    }
    @Test public void decodesClassicTwelveByteCell() throws Exception {
        Mir2MapReader.MapData map=Mir2MapReader.decode(fixture(12));
        assertEquals(1,map.width); assertEquals(1,map.height); assertEquals(12,map.bytesPerTile);
        Mir2MapReader.Tile t=map.at(0,0);
        assertEquals(0,t.back); assertEquals(1,t.middle); assertEquals(2,t.object);
        assertEquals(3,t.animation); assertTrue(t.blend); assertFalse(t.canStand); assertTrue(t.highWall);
    }

    @Test public void classicDelphiAreaByteIsNotAnObjectLibraryIndex() throws Exception {
        Mir2MapReader.Tile t=Mir2MapReader.decode(fixture(12)).at(0,0);
        assertEquals(5,t.area);
        assertEquals(6,t.light);
        assertEquals(0,t.objectFile);
    }

    @Test public void decodesFourteenByteVariantFileIndices() throws Exception {
        Mir2MapReader.Tile t=Mir2MapReader.decode(fixture(14)).at(0,0);
        assertEquals(2,t.backFile); assertEquals(3,t.middleFile);
    }
    @Test public void decodesExtendedMetadataAsUnsignedBytes() throws Exception {
        byte[] data=fixture(14);
        data[60]=(byte)0xfe; // animation metadata remains unsigned
        data[61]=(byte)0xfd; // animation tick
        data[64]=(byte)0xff; // background library index
        data[65]=(byte)0x80; // middle library index
        Mir2MapReader.Tile t=Mir2MapReader.decode(data).at(0,0);
        assertEquals(126,t.animation);
        assertEquals(253,t.animationTick);
        assertEquals(256,t.backFile);
        assertEquals(129,t.middleFile);
    }

    @Test public void middleLayerHighBitDoesNotBlockWalking() throws Exception {
        byte[] data=fixture(12);
        ByteBuffer b=ByteBuffer.wrap(data).order(ByteOrder.LITTLE_ENDIAN);
        b.putShort(56,(short)0x0003); // front layer clear
        b.putShort(54,(short)0x8002); // middle layer flagged
        Mir2MapReader.Tile tile=Mir2MapReader.decode(data).at(0,0);
        assertTrue(tile.canStand);
        assertFalse(tile.highWall);
    }
    @Test public void closedDoorBlocksUntilDoorOpenBitIsSet() throws Exception {
        byte[] data=fixture(12);
        ByteBuffer b=ByteBuffer.wrap(data).order(ByteOrder.LITTLE_ENDIAN);
        b.putShort(56,(short)0x0003); // front layer clear
        data[58]=(byte)0x80; // door exists
        data[59]=0; // closed
        assertFalse(Mir2MapReader.decode(data).at(0,0).canStand);
        data[59]=(byte)0x80; // opened
        assertTrue(Mir2MapReader.decode(data).at(0,0).canStand);
    }
    @Test public void backLayerHighBitBlocksWalking() throws Exception {
        byte[] data=fixture(12);
        ByteBuffer b=ByteBuffer.wrap(data).order(ByteOrder.LITTLE_ENDIAN);
        b.putShort(52,(short)0x8001);
        b.putShort(56,(short)0x0003);
        assertFalse(Mir2MapReader.decode(data).at(0,0).canStand);
    }


    @Test public void rejectsThirteenByteTileRecords() {
        try { Mir2MapReader.decode(fixture(13)); fail("expected IOException"); }
        catch(java.io.IOException expected) { assertTrue(expected.getMessage().contains("13")); }
    }

    @Test public void rejectsTruncatedMap() {
        try { Mir2MapReader.decode(new byte[51]); fail("expected IOException"); }
        catch(java.io.IOException expected) { assertTrue(expected.getMessage().contains("52")); }
    }
}