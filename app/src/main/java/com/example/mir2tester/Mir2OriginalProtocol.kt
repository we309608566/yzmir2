package com.example.mir2tester

import java.io.ByteArrayOutputStream
import java.nio.charset.Charset
import java.nio.ByteBuffer
import java.nio.ByteOrder

/**
 * Original MIR2 TCP wire protocol primitives, ported from Delphi EDcode.pas
 * and the ten-year client protocol reference. This is not the JSON/WebSocket
 * envelope used by the temporary development bridge.
 */
object Mir2OriginalProtocol {
    const val FRAME_START: Byte = '#'.code.toByte()
    const val FRAME_END: Byte = '!'.code.toByte()
    const val ENCODE_OFFSET = 0x3C
    const val DEFAULT_MESSAGE_SIZE = 12
    const val ENCODED_MESSAGE_SIZE = 16
    const val MAX_RECV_BUFFER = 64 * 1024
    val legacyCharset: Charset = Charset.forName("GBK")

    data class DefaultMessage(
        val recog: Int = 0,
        val ident: Int = 0,
        val param: Int = 0,
        val tag: Int = 0,
        val series: Int = 0
    )

    data class FrameBatch(
        val payloads: List<ByteArray>,
        val keepAliveCount: Int,
        val overflow: Boolean,
        val clientCodes: List<Byte>
    )

    data class CharacterDescriptor(val feature: Int, val status: Int, val name: String)

    /** Delphi TCharDesc is two little-endian LongWords encoded with EncodeBuffer. */
    fun decodeCharacterDescriptor(body: ByteArray): CharacterDescriptor? {
        val encodedSize = 11 // EncodeBuffer(sizeof(TCharDesc=8))
        if (body.size < encodedSize) return null
        val decoded = decode6Bit(body.copyOfRange(0, encodedSize))
        if (decoded.size < 8) return null
        val buffer = ByteBuffer.wrap(decoded).order(ByteOrder.LITTLE_ENDIAN)
        val feature = buffer.int
        val status = buffer.int
        val nameBytes = body.copyOfRange(encodedSize, body.size)
        val name = if (nameBytes.isNotEmpty()) decodeString(nameBytes).trim('\u0000', '\r', '\n', ' ', '/') else ""
        return CharacterDescriptor(feature, status, name)
    }

    class FrameScanner {
        private var pending = ByteArray(0)

        @Synchronized
        fun feed(data: ByteArray, stripClientCode: Boolean = false): FrameBatch {
            val combined = ByteArray(pending.size + data.size)
            pending.copyInto(combined)
            data.copyInto(combined, pending.size)
            if (combined.size > MAX_RECV_BUFFER) {
                pending = ByteArray(0)
                return FrameBatch(emptyList(), 0, true, emptyList())
            }

            val filtered = ByteArrayOutputStream(combined.size)
            var keepAlive = 0
            for (byte in combined) {
                if (byte == '*'.code.toByte()) keepAlive++ else filtered.write(byte.toInt() and 0xff)
            }
            val input = filtered.toByteArray()
            val payloads = mutableListOf<ByteArray>()
            val codes = mutableListOf<Byte>()
            var offset = 0
            while (offset < input.size) {
                if (input[offset] != FRAME_START) {
                    offset++
                    continue
                }
                var end = offset + 1
                while (end < input.size && input[end] != FRAME_END) end++
                if (end >= input.size) break
                var start = offset + 1
                if (stripClientCode && start < end && input[start] in '0'.code.toByte()..'9'.code.toByte()) {
                    codes += input[start]
                    start++
                }
                if (start < end) payloads += input.copyOfRange(start, end)
                offset = end + 1
            }
            pending = input.copyOfRange(offset, input.size)
            if (pending.size > MAX_RECV_BUFFER) {
                pending = ByteArray(0)
                return FrameBatch(emptyList(), keepAlive, true, codes)
            }
            return FrameBatch(payloads, keepAlive, false, codes)
        }

        @Synchronized fun pendingBytes(): Int = pending.size
        @Synchronized fun reset() { pending = ByteArray(0) }
    }

    fun encode6Bit(source: ByteArray): ByteArray {
        if (source.isEmpty()) return ByteArray(0)
        val output = ByteArrayOutputStream((source.size * 4 + 2) / 3)
        var restCount = 0
        var rest = 0
        for (value in source) {
            val ch = value.toInt() and 0xff
            val made = (rest or (ch ushr (2 + restCount))) and 0x3f
            rest = ((ch shl (8 - (2 + restCount))) ushr 2) and 0x3f
            restCount += 2
            if (restCount < 6) {
                output.write(made + ENCODE_OFFSET)
            } else {
                output.write(made + ENCODE_OFFSET)
                output.write(rest + ENCODE_OFFSET)
                restCount = 0
                rest = 0
            }
        }
        if (restCount > 0) output.write(rest + ENCODE_OFFSET)
        return output.toByteArray()
    }

    fun decode6Bit(source: ByteArray): ByteArray {
        if (source.isEmpty()) return ByteArray(0)
        if (source.any { (it.toInt() and 0xff) < ENCODE_OFFSET }) return ByteArray(0)
        val output = ByteArrayOutputStream(source.size * 3 / 4 + 2)
        var bitPosition = 2
        var madeBits = 0
        var temp = 0
        for (value in source) {
            val ch = (value.toInt() and 0xff) - ENCODE_OFFSET
            if (madeBits + 6 >= 8) {
                val byte = temp or ((ch and 0x3f) ushr (6 - bitPosition))
                output.write(byte and 0xff)
                madeBits = 0
                if (bitPosition < 6) bitPosition += 2 else {
                    bitPosition = 2
                    continue
                }
            }
            val mask = when (bitPosition) {
                2 -> 0xfc
                3 -> 0xf8
                4 -> 0xf0
                5 -> 0xe0
                6 -> 0xc0
                else -> 0
            }
            temp = (ch shl bitPosition) and mask
            madeBits += 8 - bitPosition
        }
        return output.toByteArray()
    }

    data class LogonBody(val feature: Int, val status: Int, val tag1: Int, val tag2: Int)

    /** Delphi TMessageBodyWL: four consecutive little-endian 32-bit values. */
    fun decodeLogonBody(raw: ByteArray): LogonBody? {
        if (raw.size < 16) return null
        val b = ByteBuffer.wrap(raw, 0, 16).order(ByteOrder.LITTLE_ENDIAN)
        return LogonBody(b.int, b.int, b.int, b.int)
    }

    /** Exact field order used by Delphi TActor.SendMsg for CM_WALK/CM_RUN. */
    fun movementMessage(run: Boolean, x: Int, y: Int, direction: Int): DefaultMessage =
        DefaultMessage(
            recog = x,
            ident = if (run) CM_RUN else CM_WALK,
            param = y,
            tag = direction.coerceIn(0, 7),
            series = 0
        )

    /** Local actor turn command, queued and animated before the server echoes it. */
    fun turnMessage(x: Int, y: Int, direction: Int): DefaultMessage =
        DefaultMessage(
            recog = x,
            ident = CM_TURN,
            param = y,
            tag = direction.coerceIn(0, 7),
            series = 0
        )

    fun encodeMessage(message: DefaultMessage): ByteArray {
        val raw = ByteBuffer.allocate(DEFAULT_MESSAGE_SIZE).order(ByteOrder.LITTLE_ENDIAN)
            .putInt(message.recog)
            .putShort(message.ident.toShort())
            .putShort(message.param.toShort())
            .putShort(message.tag.toShort())
            .putShort(message.series.toShort())
            .array()
        return encode6Bit(raw)
    }

    fun decodeMessage(encoded: ByteArray): DefaultMessage? {
        if (encoded.size < ENCODED_MESSAGE_SIZE) return null
        val raw = decode6Bit(encoded.copyOfRange(0, ENCODED_MESSAGE_SIZE))
        if (raw.size < DEFAULT_MESSAGE_SIZE) return null
        val b = ByteBuffer.wrap(raw).order(ByteOrder.LITTLE_ENDIAN)
        return DefaultMessage(
            recog = b.int,
            ident = b.short.toInt() and 0xffff,
            param = b.short.toInt() and 0xffff,
            tag = b.short.toInt() and 0xffff,
            series = b.short.toInt() and 0xffff
        )
    }

    fun encodeString(value: String): ByteArray = encode6Bit(value.toByteArray(legacyCharset))
    fun decodeString(value: ByteArray): String = String(decode6Bit(value), legacyCharset)
    fun encodeBuffer(value: ByteArray): ByteArray =
        if (value.isEmpty() || value.size >= 10_000) ByteArray(0) else encode6Bit(value)

    fun encodeMessageWithBody(message: DefaultMessage, body: ByteArray = ByteArray(0)): ByteArray {
        val head = encodeMessage(message)
        return head + body
    }

    fun formatClientFrame(payload: ByteArray, code: Int): Pair<ByteArray, Int> {
        val safeCode = if (code !in 1..9) 1 else code
        val frame = byteArrayOf(FRAME_START, ('0'.code + safeCode).toByte()) + payload + byteArrayOf(FRAME_END)
        return frame to (if (safeCode == 9) 1 else safeCode + 1)
    }

    fun formatServerFrame(payload: ByteArray): ByteArray =
        byteArrayOf(FRAME_START) + payload + byteArrayOf(FRAME_END)

    const val CM_QUERY_BAG_ITEMS = 81
    const val CM_QUERY_CHR = 100
    const val CM_NEW_CHR = 101
    const val CM_DEL_CHR = 102
    const val CM_SEL_CHR = 103
    const val CM_SELECT_SERVER = 104
    const val CM_PROTOCOL = 2000
    const val CM_ID_PASSWORD = 2001
    const val CM_ADD_NEW_USER = 2002
    const val CM_CHANGE_PASSWORD = 2003
    const val CM_UPDATE_USER = 2004
    const val CM_LOGIN_NOTICE_OK = 1018
    const val CM_TURN = 3010
    const val CM_WALK = 3011
    const val CM_RUN = 3013
    const val CM_HIT = 3014
    const val CM_SPELL = 3017
    const val CM_HORSE_RUN = 3035

    const val SM_CERTIFICATION_SUCCESS = 500
    const val SM_CERTIFICATION_FAIL = 501
    const val SM_ID_NOT_FOUND = 502
    const val SM_SEND_NOTICE = 658
    const val SM_THROW = 5
    const val SM_RUSH = 6
    const val SM_RUSH_KUNG = 7
    const val SM_FIRE_HIT = 8
    const val SM_BACKSTEP = 9
    const val SM_TURN = 10
    const val SM_WALK = 11
    const val SM_RUN = 13
    const val SM_SIT_DOWN = 12
    const val SM_HIT = 14
    const val SM_HEAVY_HIT = 15
    const val SM_BIG_HIT = 16
    const val SM_SPELL = 17
    const val SM_POWER_HIT = 18
    const val SM_LONG_HIT = 19
    const val SM_DIG_UP = 20
    const val SM_DIG_DOWN = 21
    const val SM_ALIVE = 27
    const val SM_MOVE_FAIL = 28
    const val SM_HIDE = 29
    const val SM_STRUCK = 31
    const val SM_DEATH = 32
    const val SM_SKELETON = 33
    const val SM_NOW_DEATH = 34
    const val SM_FEATURE_CHANGED = 41
    const val SM_USERNAME = 42
    const val SM_CHAR_STATUS_CHANGED = 657
    const val SM_LOGON = 50
    const val SM_NEW_MAP = 51
    const val SM_PASSWORD_FAIL = 503
    const val SM_NEW_ID_SUCCESS = 504
    const val SM_NEW_ID_FAIL = 505
    const val SM_CHANGE_PASSWORD_SUCCESS = 506
    const val SM_CHANGE_PASSWORD_FAIL = 507
    const val SM_QUERY_CHR = 520
    const val SM_NEW_CHR_SUCCESS = 521
    const val SM_NEW_CHR_FAIL = 522
    const val SM_DEL_CHR_SUCCESS = 523
    const val SM_DEL_CHR_FAIL = 524
    const val SM_START_PLAY = 525
    const val SM_START_FAIL = 526
    const val SM_QUERY_CHR_FAIL = 527
    const val SM_PASS_OK_SELECT_SERVER = 529
    const val SM_SELECT_SERVER_OK = 530
    const val SM_NEED_UPDATE_ACCOUNT = 531
}
