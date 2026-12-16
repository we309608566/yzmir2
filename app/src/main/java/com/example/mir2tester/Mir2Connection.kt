package com.example.mir2tester

import org.json.JSONArray
import org.json.JSONObject

/** Activity-facing adapter for the original MIR2 TCP protocol. JSON objects are local UI events only. */
class Mir2Connection(private val listener: Listener) : Mir2TcpConnection.Listener {
    interface Listener {
        fun onConnected()
        fun onDisconnected(reason: String)
        fun onMessage(message: JSONObject)
        fun onError(reason: String)
    }

    @Volatile private var tcp: Mir2TcpConnection? = null
    @Volatile private var loginId = ""
    @Volatile private var password = ""
    @Volatile private var certification = 0
    @Volatile private var selectedCharacterName = ""
    @Volatile private var selectedCharacterJob = 0
    @Volatile private var selectedCharacterSex = 0
    @Volatile private var selectedCharacterHair = 0
    @Volatile private var currentMapName = ""
    @Volatile private var currentMapX = 0
    @Volatile private var currentMapY = 0
    @Volatile private var pendingLogon: JSONObject? = null
    @Volatile private var internalReconnect = false
    @Volatile private var awaitingGameServerLogin = false

    val connected: Boolean get() = tcp?.connected == true

    override fun onConnected() {
        when {
            awaitingGameServerLogin -> {
                // Delphi ClientGetStartPlay -> reconnect run server -> SendRunLogin.
                awaitingGameServerLogin = false
                val raw = "**$loginId/$selectedCharacterName/$certification/" +
                    "${Mir2TcpConnection.CLIENT_VERSION}/${Mir2TcpConnection.RUN_LOGIN_CODE}"
                if (tcp?.sendRaw(raw) != true) {
                    listener.onError("游戏服务器登录握手发送失败")
                    emit("enterGameResult", JSONObject().put("ok", false).put("error", "游戏服务器登录握手发送失败"))
                }
            }
            internalReconnect -> {
                internalReconnect = false
                // Delphi CSocketConnect(cnsSelChr) opens the login gate; the
                // original SelChrWaitTimer is 3300ms and only then sends QueryChr.
                emit("characterGateOpening", JSONObject())
                Thread({
                    try { Thread.sleep(3300L) }
                    catch (_: InterruptedException) { Thread.currentThread().interrupt(); return@Thread }
                    if (tcp?.sendMessage(
                        Mir2OriginalProtocol.CM_QUERY_CHR,
                        body = "$loginId/$certification"
                    ) != true) listener.onError("角色列表查询发送失败")
                }, "mir2-character-gate-timer").apply { isDaemon = true; start() }
            }
            else -> listener.onConnected()
        }
    }

    override fun onMessage(
        message: Mir2OriginalProtocol.DefaultMessage,
        body: String,
        rawBody: ByteArray
    ) {
        when (message.ident) {
            Mir2OriginalProtocol.SM_PASSWORD_FAIL,
            Mir2OriginalProtocol.SM_CERTIFICATION_FAIL,
            Mir2OriginalProtocol.SM_ID_NOT_FOUND -> {
                val reason = when (message.recog) {
                    -1 -> "密码错误"
                    -2 -> "密码输入错误超过3次，账号暂时锁定"
                    -3 -> "账号已经登录"
                    -4 -> "付费账号服务失败"
                    -5 -> "游戏账号已被禁止"
                    else -> "账号不存在或认证失败"
                }
                emit("loginResult", JSONObject().put("ok", false).put("error", reason))
            }

            Mir2OriginalProtocol.SM_PASS_OK_SELECT_SERVER -> {
                // This is the login-gate authentication success that carries the
                // server directory (Delphi ClientGetPasswordOK).
                emit("loginResult", JSONObject().put("ok", true)
                    .put("servers", parseServerList(body, message.series)))
            }

            Mir2OriginalProtocol.SM_SELECT_SERVER_OK -> {
                val parts = body.split('/')
                if (parts.size < 3) {
                    listener.onError("选区响应格式错误：$body")
                    return
                }
                val host = parts[0].trim()
                val port = parts[1].toIntOrNull()
                val cert = parts[2].toIntOrNull()
                if (host.isBlank() || port == null || port !in 1..65535 || cert == null) {
                    listener.onError("选区服务器地址或认证码无效")
                    return
                }
                certification = cert
                internalReconnect = true
                val active = tcp ?: run {
                    internalReconnect = false
                    listener.onError("登录连接对象不存在")
                    return
                }
                // Delphi closes the login socket, waits 500ms, then connects
                // the selected character gate.
                active.close()
                Thread({
                    try {
                        Thread.sleep(500L)
                        active.connect(host, port)
                    } catch (e: Exception) {
                        internalReconnect = false
                        listener.onError(e.message ?: "连接选角服务器失败")
                    }
                }, "mir2-select-server-reconnect").apply { isDaemon = true; start() }
            }

            Mir2OriginalProtocol.SM_QUERY_CHR -> {
                emit("characterList", JSONObject().put("characters", parseCharacters(body)))
            }
            Mir2OriginalProtocol.SM_QUERY_CHR_FAIL -> {
                emit("characterListFailure", JSONObject().put("error", "服务器返回角色列表查询失败"))
            }
            Mir2OriginalProtocol.SM_NEW_CHR_SUCCESS,
            Mir2OriginalProtocol.SM_DEL_CHR_SUCCESS -> {
                tcp?.sendMessage(Mir2OriginalProtocol.CM_QUERY_CHR, body = "$loginId/$certification")
            }
            Mir2OriginalProtocol.SM_NEW_CHR_FAIL -> {
                val reason = when (message.recog) {
                    0 -> "角色名称不合法"
                    2 -> "角色名称已被使用"
                    3 -> "最多创建两个角色"
                    4 -> "创建角色失败"
                    else -> "创建角色失败（${message.recog}）"
                }
                emit("createCharacterResult", JSONObject().put("ok", false).put("error", reason))
            }
            Mir2OriginalProtocol.SM_DEL_CHR_FAIL -> {
                emit("deleteCharacterResult", JSONObject().put("ok", false))
            }
            Mir2OriginalProtocol.SM_START_PLAY -> {
                val endpoint = try { parseRunServerEndpoint(body) } catch (e: Exception) {
                    emit("enterGameResult", JSONObject().put("ok", false)
                        .put("error", e.message ?: "游戏服务器地址无效"))
                    return
                }
                // Original Delphi flow does not send the run-login packet to the
                // character server. It closes that socket, connects to the run
                // server, then sends the raw '**account/character/cert/version/code'.
                        internalReconnect = false
                awaitingGameServerLogin = true
                val active = tcp ?: run {
                    awaitingGameServerLogin = false
                    listener.onError("游戏服务器连接对象不存在")
                    return
                }
                // Delphi ClientGetStartPlay closes the character socket,
                // waits 500ms, then connects to the run server.
                active.close()
                Thread({
                    try {
                        Thread.sleep(500L)
                        active.connect(endpoint.first, endpoint.second)
                    } catch (e: Exception) {
                        awaitingGameServerLogin = false
                        emit("enterGameResult", JSONObject().put("ok", false)
                            .put("error", e.message ?: "连接游戏服务器失败"))
                        listener.onError(e.message ?: "连接游戏服务器失败")
                    }
                }, "mir2-run-server-reconnect").apply { isDaemon = true; start() }
            }
            Mir2OriginalProtocol.SM_START_FAIL -> {
                emit("enterGameResult", JSONObject().put("ok", false).put("error", "服务器满员"))
            }
            Mir2OriginalProtocol.SM_SEND_NOTICE -> {
                val lines = JSONArray()
                body.split('\n').filter { it.isNotBlank() }.forEach { lines.put(it) }
                emit("notice", JSONObject().put("lines", lines))
            }
            Mir2OriginalProtocol.SM_NEW_MAP -> {
                Mir2WorldState.clear()
                currentMapName = body.trim('\u0000', '\r', '\n', ' ')
                // Delphi SM_NEWMAP forwards Param as X and Tag as Y; Recog is not a coordinate.
                currentMapX = message.param
                currentMapY = message.tag
                emitEnterGameIfReady()
            }
            Mir2OriginalProtocol.SM_TURN -> {
                if (message.recog == Mir2GameSession.playerId) {
                    Mir2GameSession.updatePlayer(message.recog, message.param, message.tag, message.series and 0xff)
                } else {
                    val desc = Mir2OriginalProtocol.decodeCharacterDescriptor(rawBody)
                    if (desc != null) Mir2WorldState.update(message.recog, message.param, message.tag,
                        message.series and 0xff, desc.feature, desc.status, desc.name,
                        Mir2OriginalProtocol.SM_TURN)
                }
            }
            Mir2OriginalProtocol.SM_MOVE_FAIL -> {
                // Delphi ActionFailed corrects only the local actor.
                Mir2GameSession.updatePlayer(message.recog, message.param, message.tag, message.series and 0xff)
            }
            Mir2OriginalProtocol.SM_WALK,
            Mir2OriginalProtocol.SM_RUN,
            Mir2OriginalProtocol.SM_BACKSTEP -> {
                // Delphi ignores echoed self walk/run packets; other actors receive TCharDesc.
                if (message.recog != Mir2GameSession.playerId) {
                    val desc = Mir2OriginalProtocol.decodeCharacterDescriptor(rawBody)
                    if (desc != null) Mir2WorldState.update(message.recog, message.param, message.tag,
                        message.series and 0xff, desc.feature, desc.status, desc.name,
                        if (message.ident == Mir2OriginalProtocol.SM_BACKSTEP)
                            Mir2OriginalProtocol.SM_WALK else message.ident)
                }
            }
            Mir2OriginalProtocol.SM_HIDE -> Mir2WorldState.remove(message.recog)
            Mir2OriginalProtocol.SM_THROW,
            Mir2OriginalProtocol.SM_FIRE_HIT,
            Mir2OriginalProtocol.SM_SIT_DOWN,
            Mir2OriginalProtocol.SM_HIT,
            Mir2OriginalProtocol.SM_HEAVY_HIT,
            Mir2OriginalProtocol.SM_BIG_HIT,
            Mir2OriginalProtocol.SM_SPELL,
            Mir2OriginalProtocol.SM_POWER_HIT,
            Mir2OriginalProtocol.SM_LONG_HIT,
            Mir2OriginalProtocol.SM_DIG_UP,
            Mir2OriginalProtocol.SM_DIG_DOWN,
            Mir2OriginalProtocol.SM_STRUCK,
            Mir2OriginalProtocol.SM_DEATH,
            Mir2OriginalProtocol.SM_SKELETON,
            Mir2OriginalProtocol.SM_NOW_DEATH,
            Mir2OriginalProtocol.SM_ALIVE -> {
                if (message.recog != Mir2GameSession.playerId) {
                    Mir2WorldState.updateAction(message.recog, message.param, message.tag,
                        message.series and 0xff, message.ident)
                }
            }
            Mir2OriginalProtocol.SM_FEATURE_CHANGED -> {
                val desc = Mir2OriginalProtocol.decodeCharacterDescriptor(rawBody)
                if (desc != null) Mir2WorldState.updateFeature(message.recog, desc.feature, desc.status)
            }
            Mir2OriginalProtocol.SM_CHAR_STATUS_CHANGED -> {
                val desc = Mir2OriginalProtocol.decodeCharacterDescriptor(rawBody)
                if (desc != null) Mir2WorldState.updateStatus(message.recog, desc.feature)
            }
            Mir2OriginalProtocol.SM_USERNAME -> {
                val name = Mir2OriginalProtocol.decodeString(rawBody).trim('\u0000', '\r', '\n', ' ', '/')
                Mir2WorldState.updateName(message.recog, name)
            }

            Mir2OriginalProtocol.SM_LOGON -> {
                // Delphi ClMain decodes TMessageBodyWL (16 bytes): Feature, Status,
                // group flags and extension flags. Job/sex/hair are from selected character.
                val logon = Mir2OriginalProtocol.decodeLogonBody(rawBody)
                if (logon == null) {
                    listener.onError("SM_LOGON 数据长度不足：需要 Delphi TMessageBodyWL 16 字节")
                    return
                }
                val feature = logon.feature
                val featureEx = logon.status
                val dress = (feature ushr 24) and 0xff
                val player = JSONObject()
                    .put("name", selectedCharacterName)
                    .put("job", selectedCharacterJob)
                    .put("x", message.param)
                    .put("y", message.tag)
                    .put("direction", message.series and 0xff)
                    .put("id", message.recog)
                    .put("feature", feature)
                    .put("featureEx", featureEx)
                    .put("dress", dress)
                    .put("hair", (feature ushr 16) and 0xff)
                    .put("weapon", (feature ushr 8) and 0xff)
                    .put("sex", selectedCharacterSex)
                Mir2GameSession.updatePlayer(message.recog, message.param, message.tag, message.series and 0xff)
                // Delphi sends CM_QUERYBAGITEMS immediately after switching to stPlayGame.
                tcp?.sendMessage(Mir2OriginalProtocol.CM_QUERY_BAG_ITEMS)
                pendingLogon = JSONObject().put("player", player)
                    .put("rawLogonBodyLength", rawBody.size)
                    .put("logonFlags", logon.tag1)
                    .put("logonFlagsEx", logon.tag2)
                emitEnterGameIfReady()
            }
            Mir2OriginalProtocol.SM_NEW_ID_SUCCESS -> emit("registerResult", JSONObject().put("ok", true))
            Mir2OriginalProtocol.SM_NEW_ID_FAIL -> emit("registerResult", JSONObject().put("ok", false)
                .put("error", when (message.recog) {
                    0 -> "账号已存在"
                    -2 -> "系统繁忙"
                    else -> "账号包含非法字符或无法创建"
                }))
            Mir2OriginalProtocol.SM_CHANGE_PASSWORD_SUCCESS ->
                emit("changePasswordResult", JSONObject().put("ok", true))
            Mir2OriginalProtocol.SM_CHANGE_PASSWORD_FAIL ->
                emit("changePasswordResult", JSONObject().put("ok", false)
                    .put("error", when (message.recog) {
                        -1 -> "原密码错误"
                        -2 -> "两次新密码不一致"
                        else -> "修改密码失败"
                    }))
            else -> emit("systemMessage", JSONObject().put("message",
                "原版协议消息：ID=${message.ident} 参数=${message.recog}"))
        }
    }

    override fun onRawMessage(body: String) {
        val control = body.trim()
        when {
            control.startsWith("+GOOD") -> {
                Mir2GameSession.reportActionResult(true)
                emit("actionResult", JSONObject().put("accepted", true).put("raw", control))
            }
            control.startsWith("+FAIL") -> {
                Mir2GameSession.reportActionResult(false)
                emit("actionResult", JSONObject().put("accepted", false).put("raw", control))
            }
            else -> emit("systemMessage", JSONObject().put("message", body))
        }
    }
    override fun onDisconnected(reason: String) = listener.onDisconnected(reason)
    override fun onError(reason: String) = listener.onError(reason)

    fun connect(serverAddress: String) {
        val (host, port) = parseAddress(serverAddress)
        close()
        val connection = Mir2TcpConnection(this)
        tcp = connection
        Thread({
            try { connection.connect(host, port) }
            catch (e: Exception) { listener.onError(e.message ?: "TCP连接失败") }
        }, "mir2-tcp-connect").apply { isDaemon = true; start() }
    }

    fun send(type: String, payload: JSONObject = JSONObject()): Boolean {
        val active = tcp ?: return false
        return when (type) {
            "login" -> {
                loginId = payload.optString("username").lowercase()
                password = payload.optString("password")
                active.sendMessage(Mir2OriginalProtocol.CM_ID_PASSWORD, body = "$loginId/$password")
            }
            "selectServer" -> active.sendMessage(Mir2OriginalProtocol.CM_SELECT_SERVER, body = payload.optString("name"))
            "listCharacters" -> active.sendMessage(Mir2OriginalProtocol.CM_QUERY_CHR, body = "$loginId/$certification")
            "createCharacter" -> {
                val name = payload.optString("name")
                val hair = payload.optInt("hair", 1).coerceIn(1, 5)
                val job = payload.optInt("job", 0).coerceIn(0, 2)
                val sex = payload.optInt("sex", 0).coerceIn(0, 1)
                selectedCharacterJob = job
                active.sendMessage(Mir2OriginalProtocol.CM_NEW_CHR, body = "$loginId/$name/$hair/$job/$sex")
            }
            "deleteCharacter" -> active.sendMessage(Mir2OriginalProtocol.CM_DEL_CHR, body = payload.optString("name"))
            "enterGame" -> {
                pendingLogon = null
                currentMapName = ""
                currentMapX = 0
                currentMapY = 0
                selectedCharacterName = payload.optString("name")
                selectedCharacterJob = payload.optInt("job", 0).coerceIn(0, 2)
                selectedCharacterSex = payload.optInt("sex", 0).coerceIn(0, 1)
                selectedCharacterHair = payload.optInt("hair", 0).coerceAtLeast(0)
                active.sendMessage(Mir2OriginalProtocol.CM_SEL_CHR, body = "$loginId/$selectedCharacterName")
            }
            "noticeOk" -> active.sendMessage(Mir2OriginalProtocol.CM_LOGIN_NOTICE_OK)
            "register" -> {
                val entry = ByteArray(148)
                val entryAdd = ByteArray(143)
                putShortString(entry, 0, 11, payload.optString("username").lowercase())
                putShortString(entry, 11, 11, payload.optString("password"))
                putShortString(entry, 22, 21, payload.optString("realName"))
                putShortString(entry, 43, 15, payload.optString("idCard"))
                putShortString(entry, 58, 15, payload.optString("phone"))
                putShortString(entry, 73, 21, payload.optString("question1"))
                putShortString(entry, 94, 13, payload.optString("answer1").trim())
                putShortString(entry, 107, 41, payload.optString("email").trim())
                putShortString(entryAdd, 0, 21, payload.optString("question2"))
                putShortString(entryAdd, 21, 13, payload.optString("answer2").trim())
                putShortString(entryAdd, 34, 11, payload.optString("birthday"))
                putShortString(entryAdd, 45, 16, payload.optString("mobile"))
                val encoded = Mir2OriginalProtocol.encodeBuffer(entry) +
                    Mir2OriginalProtocol.encodeBuffer(entryAdd)
                active.sendMessageWithEncodedBody(Mir2OriginalProtocol.CM_ADD_NEW_USER, encoded)
            }
            "changePassword" -> active.sendMessage(Mir2OriginalProtocol.CM_CHANGE_PASSWORD,
                body = payload.optString("username") + "\t" +
                    payload.optString("oldPassword") + "\t" + payload.optString("newPassword"))
            else -> {
                listener.onError("未移植的原版客户端消息类型：$type")
                false
            }
        }
    }

    /** Delphi TActor.SendMsg(CM_WALK/CM_RUN, currX, currY, direction, 0, 0, '', 0). */
    fun sendGameMove(run: Boolean, x: Int, y: Int, direction: Int): Boolean {
        val packet = Mir2OriginalProtocol.movementMessage(run, x, y, direction)
        return tcp?.sendMessage(
            ident = packet.ident,
            recog = packet.recog,
            param = packet.param,
            tag = packet.tag,
            series = packet.series
        ) == true
    }

    fun sendGameTurn(x: Int, y: Int, direction: Int): Boolean {
        val packet = Mir2OriginalProtocol.turnMessage(x, y, direction)
        return tcp?.sendMessage(
            ident = packet.ident,
            recog = packet.recog,
            param = packet.param,
            tag = packet.tag,
            series = packet.series
        ) == true
    }

    fun close() {
        tcp?.close()
        tcp = null
        internalReconnect = false
        awaitingGameServerLogin = false
    }

    /** Delphi TShortString layout: byte[0]=byte length, then GBK bytes, zero padded. */
    private fun putShortString(target: ByteArray, offset: Int, fieldSize: Int, value: String) {
        val bytes = value.toByteArray(Mir2OriginalProtocol.legacyCharset)
        val length = bytes.size.coerceAtMost(fieldSize - 1)
        target[offset] = length.toByte()
        bytes.copyOf(length).copyInto(target, offset + 1)
    }

    private fun parseServerList(body: String, advertisedCount: Int): JSONArray {
        val result = JSONArray()
        val parts = body.split('/')
        var i = 0
        while (i + 1 < parts.size && result.length() < advertisedCount.coerceIn(0, 6)) {
            val name = parts[i].trim()
            val status = parts[i + 1].toIntOrNull() ?: 0
            if (name.isNotEmpty()) result.put(JSONObject().put("name", name).put("status", status))
            i += 2
        }
        return result
    }

    /** Do not enter the viewport until both original SM_LOGON and SM_NEWMAP arrive. */
    private fun emitEnterGameIfReady() {
        val pending = pendingLogon ?: return
        if (currentMapName.isBlank()) return
        pendingLogon = null
        val map = JSONObject().put("name", currentMapName).put("x", currentMapX).put("y", currentMapY)
        emit("enterGame", pending.put("map", map))
    }

    private fun parseCharacters(body: String): JSONArray {
        val result = JSONArray()
        val parts = body.split('/')
        var i = 0
        while (i + 4 < parts.size && result.length() < 2) {
            var name = parts[i]
            val selected = name.startsWith("*")
            if (selected) name = name.drop(1)
            val job = parts[i + 1].toIntOrNull() ?: 0
            val hair = parts[i + 2].toIntOrNull() ?: 0
            val level = parts[i + 3].toIntOrNull() ?: 1
            val sex = parts[i + 4].toIntOrNull() ?: 0
            if (name.isNotBlank()) result.put(JSONObject().put("name", name).put("job", job)
                .put("hair", hair).put("level", level).put("sex", sex).put("selected", selected))
            i += 5
        }
        return result
    }

    private fun emit(type: String, payload: JSONObject) {
        payload.put("type", type)
        listener.onMessage(payload)
    }

    companion object {
        /** SM_STARTPLAY body is DecodeString(host + '/' + port), per Delphi ClientGetStartPlay. */
        fun parseRunServerEndpoint(body: String): Pair<String, Int> {
            val parts = body.split('/')
            require(parts.size >= 2) { "进入游戏响应缺少服务器地址或端口" }
            val host = parts[0].trim()
            val port = parts[1].trim().toIntOrNull()
            require(host.isNotBlank() && port != null && port in 1..65535) {
                "游戏服务器地址或端口无效"
            }
            return host to port
        }

        fun parseAddress(value: String): Pair<String, Int> {
            var address = value.trim().removePrefix("tcp://").removePrefix("http://")
                .removePrefix("https://").trimEnd('/')
            val split = address.lastIndexOf(':')
            require(split > 0 && split < address.length - 1) {
                "服务器地址格式应为 主机:端口，例如 192.168.1.10:7000"
            }
            val host = address.substring(0, split).trim().removePrefix("[").removeSuffix("]")
            val port = address.substring(split + 1).toIntOrNull()
                ?: throw IllegalArgumentException("服务器端口无效")
            require(host.isNotBlank() && port in 1..65535) { "服务器地址或端口无效" }
            return host to port
        }
    }
}
