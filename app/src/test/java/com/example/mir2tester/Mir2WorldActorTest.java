package com.example.mir2tester;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNotNull;

import java.nio.ByteBuffer;
import java.nio.ByteOrder;

import org.junit.Test;

public class Mir2WorldActorTest {
    @Test public void decodesTheOriginalEightByteCharacterDescriptor() {
        int feature = (5 << 24) | (3 << 16) | (2 << 8);
        int status = 0x12345678;
        byte[] raw = ByteBuffer.allocate(8).order(ByteOrder.LITTLE_ENDIAN)
                .putInt(feature).putInt(status).array();
        byte[] encoded = Mir2OriginalProtocol.INSTANCE.encodeBuffer(raw);
        byte[] name = Mir2OriginalProtocol.INSTANCE.encodeString("Guard");
        byte[] body = new byte[encoded.length + name.length];
        System.arraycopy(encoded, 0, body, 0, encoded.length);
        System.arraycopy(name, 0, body, encoded.length, name.length);

        Mir2OriginalProtocol.CharacterDescriptor desc =
                Mir2OriginalProtocol.INSTANCE.decodeCharacterDescriptor(body);
        assertNotNull(desc);
        assertEquals(feature, desc.getFeature());
        assertEquals(status, desc.getStatus());
        assertEquals("Guard", desc.getName());
    }

    @Test public void runInterpolatesTwoCellsAndReturnsToStandAfterSixFrames() {
        int feature = (5 << 24) | (3 << 16) | (2 << 8);
        Mir2WorldActor actor = new Mir2WorldActor(42, 10, 10, 0, feature, 0, "Guard", 1_000L);
        actor.update(10, 8, 0, feature, 0, "Guard", 13, 1_000L);

        assertEquals(10f, actor.renderX(1_000L), 0.001f);
        assertEquals(9f, actor.renderY(1_360L), 0.001f);
        assertEquals(8f, actor.renderY(1_720L), 0.001f);
        assertEquals(13, actor.animationAction(1_719L));
        assertEquals(10, actor.animationAction(1_720L));
        assertEquals(1_720L, actor.animationStartTime(1_720L));
    }

    @Test public void appearanceBytesPreserveSexDressWeaponAndHair() {
        int feature = (5 << 24) | (3 << 16) | (2 << 8);
        Mir2WorldActor actor = new Mir2WorldActor(7, 1, 2, 0, feature, 0, "", 1L);
        assertEquals(0, actor.race());
        assertEquals(2, actor.weapon());
        assertEquals(3, actor.hair());
        assertEquals(5, actor.dress());
        assertEquals(1, actor.sex());
        assertEquals(2, actor.bodyFileIndex());
        assertEquals(0, actor.weaponFileIndex());
    }
}
