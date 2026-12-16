package com.example.mir2tester

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Test

class Mir2OriginalProtocolTest {
    @Test fun matchesDelphiSixBitKnownAnswers() {
        val p = Mir2OriginalProtocol
        assertEquals("<<<<", String(p.encode6Bit(byteArrayOf(0, 0, 0)), Charsets.US_ASCII))
        assertEquals("{{{{", String(p.encode6Bit(byteArrayOf(0xff.toByte(), 0xff.toByte(), 0xff.toByte())), Charsets.US_ASCII))
        assertEquals("<<", String(p.encode6Bit(byteArrayOf(0)), Charsets.US_ASCII))
        assertEquals("{l", String(p.encode6Bit(byteArrayOf(0xff.toByte())), Charsets.US_ASCII))
        assertEquals("<<<", String(p.encode6Bit(byteArrayOf(0, 0)), Charsets.US_ASCII))
        assertEquals("NBQhWBx", String(p.encode6Bit("Hello".toByteArray()), Charsets.US_ASCII))
        assertArrayEquals("Hello".toByteArray(), p.decode6Bit("NBQhWBx".toByteArray(Charsets.US_ASCII)))
    }

    @Test fun defaultMessageUsesTwelveLittleEndianBytesAndSixteenWireChars() {
        val expected = Mir2OriginalProtocol.DefaultMessage(1, 2, 3, 4, 5)
        val encoded = Mir2OriginalProtocol.encodeMessage(expected)
        assertEquals(16, encoded.size)
        assertEquals(expected, Mir2OriginalProtocol.decodeMessage(encoded))
    }

    @Test fun movementCommandsCarryTargetCoordinatesAndOriginalActionIds() {
        val walk = Mir2OriginalProtocol.movementMessage(false, 10, 20, 3)
        assertEquals(Mir2OriginalProtocol.CM_WALK, walk.ident)
        assertEquals(10, walk.recog)
        assertEquals(20, walk.param)
        assertEquals(3, walk.tag)
        assertEquals(0, walk.series)

        val run = Mir2OriginalProtocol.movementMessage(true, 12, 22, 5)
        assertEquals(Mir2OriginalProtocol.CM_RUN, run.ident)
        assertEquals(12, run.recog)
        assertEquals(22, run.param)
        assertEquals(5, run.tag)

        val turn = Mir2OriginalProtocol.turnMessage(10, 20, 7)
        assertEquals(Mir2OriginalProtocol.CM_TURN, turn.ident)
        assertEquals(10, turn.recog)
        assertEquals(20, turn.param)
        assertEquals(7, turn.tag)
    }

    @Test fun gbkTextEncodingRoundTrips() {
        val value = "传奇登录"
        assertEquals(value, Mir2OriginalProtocol.decodeString(Mir2OriginalProtocol.encodeString(value)))
    }

    @Test fun scannerHandlesFragmentedFramesAndKeepAlive() {
        val scanner = Mir2OriginalProtocol.FrameScanner()
        val first = scanner.feed("#hello".toByteArray(Charsets.US_ASCII))
        assertEquals(0, first.payloads.size)
        assertEquals(6, scanner.pendingBytes())
        val second = scanner.feed("*!#world!".toByteArray(Charsets.US_ASCII))
        assertEquals(1, second.keepAliveCount)
        assertEquals(2, second.payloads.size)
        assertEquals("hello", String(second.payloads[0], Charsets.US_ASCII))
        assertEquals("world", String(second.payloads[1], Charsets.US_ASCII))
        assertEquals(0, scanner.pendingBytes())
    }

    @Test fun scannerStripsClientSequenceDigitOnlyWhenRequested() {
        val scanner = Mir2OriginalProtocol.FrameScanner()
        val batch = scanner.feed("#3payload!#server!".toByteArray(Charsets.US_ASCII), true)
        assertEquals(listOf("3".toByteArray().toList()), batch.clientCodes.map { listOf(it) })
        assertEquals(2, batch.payloads.size)
        assertEquals("payload", String(batch.payloads[0], Charsets.US_ASCII))
        assertEquals("server", String(batch.payloads[1], Charsets.US_ASCII))
    }

    @Test fun clientFrameSequenceCyclesOneThroughNine() {
        var code = 1
        val seen = mutableListOf<String>()
        repeat(10) {
            val (frame, next) = Mir2OriginalProtocol.formatClientFrame(byteArrayOf('x'.code.toByte()), code)
            seen += String(frame, Charsets.US_ASCII)
            code = next
        }
        assertEquals("#1x!", seen.first())
        assertEquals("#9x!", seen[8])
        assertEquals("#1x!", seen[9])
    }

    @Test fun invalidAndShortMessagesAreRejected() {
        assertArrayEquals(ByteArray(0), Mir2OriginalProtocol.decode6Bit(byteArrayOf('<'.code.toByte(), 0x20)))
        assertNull(Mir2OriginalProtocol.decodeMessage("short".toByteArray()))
    }

    @Test fun serverFrameHasNoClientSequenceDigit() {
        val frame = Mir2OriginalProtocol.formatServerFrame("payload".toByteArray())
        assertEquals("#payload!", String(frame, Charsets.US_ASCII))
    }
    @Test fun startPlayEndpointUsesDecodedHostAndPort() {
        assertEquals("192.168.1.20" to 7100,
            Mir2Connection.parseRunServerEndpoint("192.168.1.20/7100"))
        assertEquals("game.example.net" to 7000,
            Mir2Connection.parseRunServerEndpoint("game.example.net/7000/"))
    }

    @Test fun malformedStartPlayEndpointIsRejected() {
        org.junit.Assert.assertThrows(IllegalArgumentException::class.java) {
            Mir2Connection.parseRunServerEndpoint("only-host")
        }
        org.junit.Assert.assertThrows(IllegalArgumentException::class.java) {
            Mir2Connection.parseRunServerEndpoint("host/70000")
        }
    }

    @Test fun walkAndRunPacketsMatchDelphiActorSendMsgFieldOrder() {
        val walk = Mir2OriginalProtocol.movementMessage(false, 321, 245, 7)
        assertEquals(321, walk.recog)
        assertEquals(Mir2OriginalProtocol.CM_WALK, walk.ident)
        assertEquals(245, walk.param)
        assertEquals(7, walk.tag)
        assertEquals(0, walk.series)

        val run = Mir2OriginalProtocol.movementMessage(true, 322, 246, 9)
        assertEquals(322, run.recog)
        assertEquals(Mir2OriginalProtocol.CM_RUN, run.ident)
        assertEquals(246, run.param)
        assertEquals(7, run.tag)
        assertEquals(0, run.series)
    }

    @Test fun logonBodyMatchesDelphiTMessageBodyWL() {
        val raw = java.nio.ByteBuffer.allocate(16)
            .order(java.nio.ByteOrder.LITTLE_ENDIAN)
            .putInt(0x11223344)
            .putInt(0x55667788)
            .putInt(0x10203040)
            .putInt(0x50607080)
            .array()
        assertEquals(
            Mir2OriginalProtocol.LogonBody(0x11223344, 0x55667788, 0x10203040, 0x50607080),
            Mir2OriginalProtocol.decodeLogonBody(raw)
        )
        assertEquals(null, Mir2OriginalProtocol.decodeLogonBody(raw.copyOf(15)))
    }

}
