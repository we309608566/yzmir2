package com.example.mir2tester

import java.io.IOException
import java.net.InetSocketAddress
import java.net.Socket
import java.util.concurrent.atomic.AtomicBoolean

/**
 * Native TCP transport for the original MIR2 '#' payload '!' protocol.
 * One connection is retained across login, registration, server selection,
 * character management and the game hand-off, as in the Delphi client.
 */
class Mir2TcpConnection(
    private val listener: Listener
) {
    interface Listener {
        fun onConnected()
        fun onMessage(message: Mir2OriginalProtocol.DefaultMessage, body: String, rawBody: ByteArray)
        fun onRawMessage(body: String)
        fun onDisconnected(reason: String)
        fun onError(reason: String)
    }

    private val writeLock = Any()
    @Volatile private var socket: Socket? = null
    @Volatile private var clientCode = 1
    private val closed = AtomicBoolean(true)

    val connected: Boolean
        get() = socket?.isConnected == true && socket?.isClosed == false && !closed.get()

    fun connect(host: String, port: Int) {
        close()
        require(host.isNotBlank()) { "服务器地址不能为空" }
        require(port in 1..65535) { "服务器端口无效" }
        val next = Socket()
        next.tcpNoDelay = true
        next.keepAlive = true
        next.connect(InetSocketAddress(host.trim(), port), 5_000)
        socket = next
        clientCode = 1
        closed.set(false)
        // The target Delphi client's CSocketConnect event does not emit CM_PROTOCOL.
        // It transitions by connection state: login packet, character query, or run-login.
        listener.onConnected()
        Thread({ readLoop(next) }, "mir2-tcp-reader").apply {
            isDaemon = true
            start()
        }
    }

    fun sendMessage(
        ident: Int,
        recog: Int = 0,
        param: Int = 0,
        tag: Int = 0,
        series: Int = 0,
        body: String = ""
    ): Boolean {
        val message = Mir2OriginalProtocol.DefaultMessage(recog, ident, param, tag, series)
        val payload = Mir2OriginalProtocol.encodeMessageWithBody(
            message,
            Mir2OriginalProtocol.encodeString(body)
        )
        return writeClientPayload(payload)
    }

    /** Sends a raw Delphi string frame (e.g. the '**run login' hand-off). */
    fun sendRaw(body: String): Boolean =
        writeClientPayload(Mir2OriginalProtocol.encodeString(body))

    /** Sends pre-encoded binary body data (TUserEntry/TUserEntryAdd). */
    fun sendMessageWithEncodedBody(ident: Int, body: ByteArray): Boolean {
        val message = Mir2OriginalProtocol.DefaultMessage(ident = ident)
        return writeClientPayload(Mir2OriginalProtocol.encodeMessageWithBody(message, body))
    }

    private fun writeClientPayload(payload: ByteArray): Boolean {
        val active = socket ?: return false
        if (!connected) return false
        return try {
            synchronized(writeLock) {
                val (frame, nextCode) = Mir2OriginalProtocol.formatClientFrame(payload, clientCode)
                active.getOutputStream().write(frame)
                active.getOutputStream().flush()
                clientCode = nextCode
            }
            true
        } catch (e: Exception) {
            listener.onError(e.message ?: "发送原版协议消息失败")
            false
        }
    }

    private fun readLoop(active: Socket) {
        val scanner = Mir2OriginalProtocol.FrameScanner()
        val buffer = ByteArray(4096)
        try {
            val input = active.getInputStream()
            while (!closed.get() && !active.isClosed) {
                val count = input.read(buffer)
                if (count < 0) throw IOException("服务器关闭了连接")
                if (count == 0) continue
                val batch = scanner.feed(buffer.copyOf(count))
                if (batch.overflow) throw IOException("服务器数据帧超过缓冲区上限")
                if (batch.keepAliveCount > 0) {
                    synchronized(writeLock) {
                        val output = active.getOutputStream()
                        repeat(batch.keepAliveCount) { output.write('*'.code) }
                        output.flush()
                    }
                }
                for (payload in batch.payloads) dispatchPayload(payload)
            }
        } catch (e: Exception) {
            if (!closed.get()) {
                closed.set(true)
                listener.onDisconnected(e.message ?: "TCP连接已断开")
            }
        } finally {
            if (socket === active) {
                try { active.close() } catch (_: Exception) {}
                socket = null
            }
        }
    }

    private fun dispatchPayload(payload: ByteArray) {
        // The Delphi server sends action-lock replies (+GOOD/+FAIL) as raw
        // control text inside the frame, not as 6-bit encoded game messages.
        val controlText = String(payload, Mir2OriginalProtocol.legacyCharset).trim('\u0000', '\r', '\n', ' ')
        if (controlText.startsWith("+GOOD") || controlText.startsWith("+FAIL")) {
            listener.onRawMessage(controlText)
            return
        }
        val decoded = Mir2OriginalProtocol.decode6Bit(payload)
        if (decoded.isEmpty()) return
        val rawText = String(decoded, Mir2OriginalProtocol.legacyCharset)
        if (rawText.startsWith("**") || payload.size < Mir2OriginalProtocol.ENCODED_MESSAGE_SIZE) {
            listener.onRawMessage(rawText)
            return
        }
        val message = Mir2OriginalProtocol.decodeMessage(payload)
        if (message == null) {
            listener.onError("收到无法解析的原版协议消息")
            return
        }
        val rawBody = if (payload.size > Mir2OriginalProtocol.ENCODED_MESSAGE_SIZE) {
            Mir2OriginalProtocol.decode6Bit(payload.copyOfRange(Mir2OriginalProtocol.ENCODED_MESSAGE_SIZE, payload.size))
        } else ByteArray(0)
        val body = String(rawBody, Mir2OriginalProtocol.legacyCharset)
        listener.onMessage(message, body, rawBody)
    }

    fun close() {
        closed.set(true)
        val old = socket
        socket = null
        if (old != null) {
            try { old.close() } catch (_: Exception) {}
        }
    }

    companion object {
        // Ten-year client version constants from the Delphi/mirgo reference.
        const val CLIENT_VERSION = 120040918
        const val RUN_LOGIN_CODE = 9
    }
}
