package com.example.mir2tester

import android.app.Activity
import android.app.AlertDialog
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.os.Build
import android.os.Environment
import android.content.Intent
import android.net.Uri
import android.provider.Settings
import android.content.pm.PackageManager
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.BitmapDrawable
import android.view.View
import android.widget.FrameLayout
import android.widget.ImageButton
import java.io.File
import android.content.pm.ActivityInfo
import android.view.Gravity
import android.widget.*
import org.json.JSONArray
import org.json.JSONObject

/** Native implementation of jootm2's account -> character -> notice -> game protocol flow. */
class Mir2LoginActivity : Activity(), Mir2Connection.Listener {
    private lateinit var connection: Mir2Connection
    private lateinit var root: LinearLayout
    private lateinit var status: TextView
    private var loginCanvas: FrameLayout? = null
    private var pendingAccountPayload: JSONObject = JSONObject()
    private var prefillAccountAfterLogin: String? = null
    private lateinit var username: EditText
    private lateinit var password: EditText
    private lateinit var serverAddress: EditText
    private var characters = JSONArray()
    private var selectedName = ""
    private var pendingName = ""
    private var pendingAction = "idle"
    private var account = ""
    private var secret = ""
    private var permissionGatePassed = false
    private var permissionRequestLaunched = false
    private var settingsPageLaunched = false
    private var uiAssets: Mir2UiAssets? = null
    private var uiAssetError: String? = null
    private var serverChosen = false
    private var serverUrl = ""
    private var connectedServerUrl = ""
    private var selectedLocalServerId = ""
    private var selectedServerName = ""
    private var localMockSession = false
    private val doorHandler = Handler(Looper.getMainLooper())
    private var doorRunnable: Runnable? = null
    private var doorAnimationFinished = true
    private var pendingCharacterList: JSONArray? = null
    private data class CharacterVisualState(
        var freezeState: Boolean,
        var unfreezing: Boolean = false,
        var freezing: Boolean = false,
        var animationIndex: Int = 0,
        var animationTick: Long = 0L,
        var darkLevel: Int = 0,
        var darkTick: Long = 0L,
        var sprite: ImageView? = null,
        var shade: View? = null,
        var effect: ImageView? = null
    )
    private val characterVisuals = arrayOfNulls<CharacterVisualState>(2)
    private var selectedCharacterSlot = -1
    private val characterAnimationHandler = Handler(Looper.getMainLooper())
    private var characterAnimationRunnable: Runnable? = null
    private var characterEffectIndex = 0
    private var characterEffectTick = 0L
    private var characterCanvas: FrameLayout? = null
    private var characterCanvasScale = 1f

    companion object {
        private const val DEFAULT_SERVER_URL = "127.0.0.1:7000"
        private const val PREFS_NAME = "mir2_connection"
        private const val PREF_SERVER_URL = "server_url"
        private const val FILE_PERMISSION_REQUEST = 7301
        private val BG = Color.rgb(25, 21, 16)
        private val GOLD = Color.rgb(214, 180, 117)
        private val TEXT = Color.rgb(238, 225, 199)
    }

    private fun hasAllFilesAccess(): Boolean = if (Build.VERSION.SDK_INT >= 30) {
        Environment.isExternalStorageManager()
    } else {
        checkSelfPermission(android.Manifest.permission.READ_EXTERNAL_STORAGE) == PackageManager.PERMISSION_GRANTED
    }

    private fun enforceStoragePermissionFirst() {
        if (hasAllFilesAccess()) {
            startClientAfterPermission()
            return
        }
        if (Build.VERSION.SDK_INT >= 30) {
            if (permissionRequestLaunched) return
            permissionRequestLaunched = true
            AlertDialog.Builder(this)
                .setTitle("需要管理所有文件权限")
                .setMessage("东夷蛮荒需要读取手机 /storage/emulated/0/mir2/ 中的原版客户端素材。请在系统设置中允许“所有文件访问”。授权前不会连接服务器或进入游戏。")
                .setCancelable(false)
                .setPositiveButton("前往授权") { _, _ ->
                    val intent = Intent(Settings.ACTION_MANAGE_APP_ALL_FILES_ACCESS_PERMISSION,
                        Uri.parse("package:" + packageName))
                    settingsPageLaunched = true
                    try { startActivity(intent) } catch (_: Exception) {
                        startActivity(Intent(Settings.ACTION_MANAGE_ALL_FILES_ACCESS_PERMISSION))
                    }
                }
                .setNegativeButton("退出") { _, _ -> finish() }
                .show()
        } else {
            requestPermissions(arrayOf(android.Manifest.permission.READ_EXTERNAL_STORAGE,
                android.Manifest.permission.WRITE_EXTERNAL_STORAGE), FILE_PERMISSION_REQUEST)
        }
    }

    private fun startClientAfterPermission() {
        if (permissionGatePassed || isFinishing) return
        permissionGatePassed = true
        connection = Mir2Connection(this)
        Mir2GameSession.attach(connection)
        Mir2GameSession.reset()
        serverUrl = getSharedPreferences(PREFS_NAME, MODE_PRIVATE)
            .getString(PREF_SERVER_URL, DEFAULT_SERVER_URL) ?: DEFAULT_SERVER_URL
        uiAssets = try { Mir2UiAssets.load().also { uiAssetError = null } } catch (e: Exception) { uiAssetError = e.message; null }
        val accountPrefs = getSharedPreferences("mir2_local_accounts", MODE_PRIVATE)
        Mir2LocalMockServer.configure(object : Mir2AccountStorage {
            override fun get(key: String): String? = accountPrefs.getString(key, null)
            override fun put(key: String, value: String) {
                check(accountPrefs.edit().putString(key, value).commit()) { "无法保存本地账号数据" }
            }
        })
        // The original client opens directly into TLoginScene; do not insert
        // a custom launcher/menu between startup and the account login scene.
        showLogin()
    }

    override fun onResume() {
        super.onResume()
        if (permissionGatePassed && characterCanvas != null && serverChosen) startCharacterAnimationLoop()
        if (!permissionGatePassed && settingsPageLaunched) {
            settingsPageLaunched = false
            permissionRequestLaunched = false
            enforceStoragePermissionFirst()
        }
    }

    @Deprecated("Deprecated in Android API; retained for Android 10 and older storage permission flow")
    override fun onRequestPermissionsResult(requestCode: Int, permissions: Array<out String>, grantResults: IntArray) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults)
        if (requestCode == FILE_PERMISSION_REQUEST) {
            if (grantResults.isNotEmpty() && grantResults.all { it == PackageManager.PERMISSION_GRANTED }) {
                startClientAfterPermission()
            } else {
                AlertDialog.Builder(this).setTitle("必须允许读取本地素材")
                    .setMessage("未获得存储权限，无法加载传奇客户端资源。")
                    .setCancelable(false).setPositiveButton("重试") { _, _ -> enforceStoragePermissionFirst() }
                    .setNegativeButton("退出") { _, _ -> finish() }.show()
            }
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_LANDSCAPE
        window.statusBarColor = BG
        window.navigationBarColor = BG
        // Permission gate is deliberately first: no login UI or network connection before access.
        enforceStoragePermissionFirst()
    }

    private fun base(title: String, subtitle: String) {
        root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER_HORIZONTAL
            setPadding(dp(28), dp(14), dp(28), dp(14))
            setBackgroundColor(BG)
        }
        root.addView(TextView(this).apply {
            text = title; textSize = 27f; gravity = Gravity.CENTER
            typeface = Typeface.create("serif", Typeface.BOLD); setTextColor(GOLD)
        }, LinearLayout.LayoutParams(-1, dp(48)))
        root.addView(TextView(this).apply {
            text = subtitle; textSize = 13f; gravity = Gravity.CENTER; setTextColor(TEXT)
        }, LinearLayout.LayoutParams(-1, dp(28)))
        status = TextView(this).apply {
            textSize = 13f; gravity = Gravity.CENTER; setTextColor(Color.rgb(205, 185, 150))
        }
        root.addView(status, LinearLayout.LayoutParams(-1, dp(42)))
        setContentView(root)
    }


    /** Native four-entry launcher; single-player enters the local mock flow. */
    private fun showMainMenu() {
        val density = resources.displayMetrics.density
        fun d(v: Int) = (v * density).toInt()
        val frame = FrameLayout(this).apply { setBackgroundColor(Color.BLACK) }
        val bg = try { uiAssets?.chrSel(22) } catch (_: Exception) { null }
        if (bg != null) frame.background = BitmapDrawable(resources, bg).apply { gravity = Gravity.FILL }
        val shade = TextView(this).apply {
            text = "東夷蠻荒"
            textSize = 30f
            gravity = Gravity.CENTER
            typeface = Typeface.create("serif", Typeface.BOLD)
            setTextColor(GOLD)
            setShadowLayer(5f, 2f, 3f, Color.BLACK)
        }
        frame.addView(shade, FrameLayout.LayoutParams(-1, d(72), Gravity.TOP or Gravity.CENTER_HORIZONTAL).apply { topMargin = d(65) })
        val labels = listOf("单机游戏", "联机游戏", "游戏存/读档", "素材预览")
        val actions = listOf<() -> Unit>(
            { showLocalLogin() },
            { showLogin() },
            { showSaveLoadOptions() },
            { startActivity(Intent(this, AssetBatchPreviewActivity::class.java)) }
        )
        for (i in labels.indices) {
            val idx = 161 + i
            val bitmap = try { uiAssets?.prgUse(idx) } catch (_: Exception) { null }
            val button = FrameLayout(this)
            if (bitmap != null) {
                val image = ImageView(this).apply {
                    setImageBitmap(bitmap)
                    scaleType = ImageView.ScaleType.FIT_XY
                }
                button.addView(image, FrameLayout.LayoutParams(-1, -1))
            } else {
                button.background = android.graphics.drawable.GradientDrawable().apply {
                    setColor(Color.rgb(66, 48, 30)); setStroke(d(2), GOLD); cornerRadius = d(5).toFloat()
                }
            }
            button.addView(TextView(this).apply {
                text = labels[i]; textSize = 18f; gravity = Gravity.CENTER
                setTextColor(Color.rgb(255, 230, 180))
                typeface = Typeface.create("serif", Typeface.BOLD)
                setShadowLayer(3f, 1f, 2f, Color.BLACK)
            }, FrameLayout.LayoutParams(-1, -1))
            button.setOnTouchListener { v, e ->
                when (e.action) {
                    android.view.MotionEvent.ACTION_DOWN -> { v.alpha = 0.72f; v.scaleX = 0.97f; v.scaleY = 0.97f }
                    android.view.MotionEvent.ACTION_UP -> {
                        v.alpha = 1f; v.scaleX = 1f; v.scaleY = 1f
                        val inside = e.x >= 0f && e.y >= 0f && e.x < v.width && e.y < v.height
                        if (inside) actions[i]()
                        return@setOnTouchListener true
                    }
                    android.view.MotionEvent.ACTION_CANCEL -> { v.alpha = 1f; v.scaleX = 1f; v.scaleY = 1f }
                }
                true
            }
            val w = bitmap?.width?.coerceIn(170, 280) ?: 230
            val h = bitmap?.height?.coerceIn(42, 76) ?: 56
            val buttonHeight = if (i == 3) 48 else h
            frame.addView(button, FrameLayout.LayoutParams(d(w), d(buttonHeight), Gravity.TOP or Gravity.CENTER_HORIZONTAL).apply {
                topMargin = d(175 + i * 66)
            })
        }
        setContentView(frame)
    }

    /** Load a previously persisted local character from the launcher entry. */
    private fun showSaveLoadOptions() {
        if (account.isBlank()) account = "player"
        val saved = loadLocalCharacters()
        val entries = (0 until saved.length()).mapNotNull { index ->
            saved.optJSONObject(index)?.let { index to it }
        }
        if (entries.isEmpty()) {
            AlertDialog.Builder(this).setTitle("本地存档")
                .setMessage("账号 $account 暂无角色存档。请先进入单机游戏创建角色；角色创建后会自动保存到本机。")
                .setPositiveButton("返回", null).show()
            return
        }
        val labels = entries.map { (_, character) ->
            character.optString("name") + " · " +
                arrayOf("战士", "法师", "道士").getOrElse(character.optInt("job")) { "战士" }
        }
        AlertDialog.Builder(this).setTitle("选择本地存档角色")
            .setItems(labels.toTypedArray()) { _, which ->
                val character = entries[which].second
                val name = character.optString("name")
                val job = character.optInt("job", 0)
                if (name.isNotBlank()) {
                    selectedName = name
                    playStoneGateAnimation(name, job)
                }
            }
            .setNegativeButton("返回", null)
            .show()
    }

    /** Local mock authentication: no socket is opened in single-player mode. */
    private fun showLocalLogin() {
        base("单机登录", "本地模拟账号 · 不连接真实服务器")
        val localUser = edit("账号").apply { setText("player") }
        val localPassword = edit("密码").apply {
            setText("123456")
            inputType = android.text.InputType.TYPE_CLASS_TEXT or android.text.InputType.TYPE_TEXT_VARIATION_PASSWORD
        }
        root.addView(localUser, LinearLayout.LayoutParams(dp(280), dp(46)).apply { topMargin = dp(10) })
        root.addView(localPassword, LinearLayout.LayoutParams(dp(280), dp(46)).apply { topMargin = dp(8) })
        val confirm = button("确认登录")
        root.addView(confirm, LinearLayout.LayoutParams(dp(220), dp(46)).apply { topMargin = dp(14) })
        val back = button("返回主菜单")
        root.addView(back, LinearLayout.LayoutParams(dp(220), dp(42)).apply { topMargin = dp(8) })
        val accountActions = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER
        }
        val register = button("注册账号")
        val changePassword = button("修改密码")
        accountActions.addView(register, LinearLayout.LayoutParams(dp(132), dp(42)).apply { rightMargin = dp(8) })
        accountActions.addView(changePassword, LinearLayout.LayoutParams(dp(132), dp(42)))
        root.addView(accountActions, LinearLayout.LayoutParams(-1, dp(48)).apply { topMargin = dp(6) })
        register.setOnClickListener { showLocalRegisterDialog() }
        changePassword.setOnClickListener { showLocalChangePasswordDialog() }
        status.text = "测试账号：player / 123456；也可注册本地模拟账号。"
        confirm.setOnClickListener {
            val enteredAccount = localUser.text.toString().trim()
            val enteredPassword = localPassword.text.toString()
            when (Mir2LocalMockServer.authenticate(enteredAccount, enteredPassword)) {
                Mir2LocalMockServer.AuthResult.SUCCESS -> {
                    account = enteredAccount
                    selectedName = ""
                    selectedLocalServerId = ""
                    serverChosen = false
                    status.text = "模拟认证成功，正在读取区服列表…"
                    showLocalServerSelection()
                }
                Mir2LocalMockServer.AuthResult.INVALID_CREDENTIALS ->
                    status.text = "账号或密码错误。测试账号：player / 123456"
                Mir2LocalMockServer.AuthResult.EMPTY_FIELDS ->
                    status.text = "请输入账号和密码"
            }
        }
        back.setOnClickListener { showLogin() }
    }

    private fun showLocalRegisterDialog() {
        val name = edit("账号（3-16位字母、数字或下划线）")
        val pass = edit("密码（至少6位）").apply {
            inputType = android.text.InputType.TYPE_CLASS_TEXT or android.text.InputType.TYPE_TEXT_VARIATION_PASSWORD
        }
        val panel = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(18), dp(8), dp(18), dp(8))
            addView(name); addView(pass)
        }
        AlertDialog.Builder(this).setTitle("注册本地模拟账号").setView(panel)
            .setPositiveButton("注册") { _, _ ->
                val result = Mir2LocalMockServer.register(name.text.toString(), pass.text.toString())
                statusToast(when (result) {
                    Mir2LocalMockServer.AccountResult.SUCCESS -> "注册成功，请使用新账号登录"
                    Mir2LocalMockServer.AccountResult.INVALID_ACCOUNT -> "账号格式不正确"
                    Mir2LocalMockServer.AccountResult.WEAK_PASSWORD -> "密码至少需要6位"
                    Mir2LocalMockServer.AccountResult.ALREADY_EXISTS -> "账号已存在"
                    else -> "注册失败"
                })
            }.setNegativeButton("取消", null).show()
    }

    private fun showLocalChangePasswordDialog() {
        val name = edit("账号").apply { if (account.isNotBlank()) setText(account) }
        val oldPass = edit("旧密码").apply {
            inputType = android.text.InputType.TYPE_CLASS_TEXT or android.text.InputType.TYPE_TEXT_VARIATION_PASSWORD
        }
        val newPass = edit("新密码（至少6位）").apply {
            inputType = android.text.InputType.TYPE_CLASS_TEXT or android.text.InputType.TYPE_TEXT_VARIATION_PASSWORD
        }
        val panel = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(18), dp(8), dp(18), dp(8))
            addView(name); addView(oldPass); addView(newPass)
        }
        AlertDialog.Builder(this).setTitle("修改本地模拟账号密码").setView(panel)
            .setPositiveButton("确认修改") { _, _ ->
                val result = Mir2LocalMockServer.changePassword(
                    name.text.toString(), oldPass.text.toString(), newPass.text.toString()
                )
                statusToast(when (result) {
                    Mir2LocalMockServer.AccountResult.SUCCESS -> "密码修改成功"
                    Mir2LocalMockServer.AccountResult.ACCOUNT_NOT_FOUND -> "账号不存在"
                    Mir2LocalMockServer.AccountResult.WRONG_OLD_PASSWORD -> "旧密码不正确"
                    Mir2LocalMockServer.AccountResult.WEAK_PASSWORD -> "新密码至少需要6位"
                    else -> "修改密码失败"
                })
            }.setNegativeButton("取消", null).show()
    }

    /** Load zone records from the local mock-server catalog; no real socket is opened. */
    private fun showLocalServerSelection() {
        val zones = Mir2LocalMockServer.servers()
        if (zones.none { it.available }) {
            statusToast("模拟服务器没有可用区服")
            showLocalLogin()
            return
        }
        showServerSelection(null) { selected ->
            if (!Mir2LocalMockServer.isServerSelectable(selected.id)) {
                statusToast("当前区服维护中，请稍后再试")
                return@showServerSelection
            }
            selectedLocalServerId = selected.id
            selectedServerName = selected.name
            localMockSession = true
            serverChosen = true
            characters = loadLocalCharacters()
            applyCharacterList(characters)
        }
    }

    /** Local character selection/create backed by persistent per-account storage. */
    private fun showLocalCharacterSelection() {
        val saved = loadLocalCharacters()
        val entries = (0 until saved.length()).mapNotNull { saved.optJSONObject(it) }
        if (entries.none { it.optString("name") == selectedName }) {
            selectedName = entries.firstOrNull()?.optString("name").orEmpty()
        }

        // Delphi FState.pas: DSelectChr is a full-screen layer; its six controls
        // use absolute 800x600 logical coordinates, not coordinates relative to a panel.
        val frame = FrameLayout(this).apply { setBackgroundColor(Color.BLACK) }
        val background = try { uiAssets?.prgUse(65) } catch (_: Exception) { null }
        if (background != null) {
            frame.background = BitmapDrawable(resources, background).apply { gravity = Gravity.FILL }
        }
        frame.post {
            val scale = minOf(frame.width / 800f, frame.height / 600f)
            if (scale <= 0f) return@post
            fun px(v: Int) = (v * scale).toInt()
            val canvas = FrameLayout(this)
            frame.addView(canvas, FrameLayout.LayoutParams(px(800), px(600), Gravity.CENTER))

            val selected = entries.indexOfFirst { it.optString("name") == selectedName }
            val selectedCharacter = entries.getOrNull(selected)
            val selectedJob = selectedCharacter?.optInt("job", 0) ?: 0
            val jobName = arrayOf("战士", "法师", "道士").getOrElse(selectedJob) { "战士" }
            val characterLabel = TextView(this).apply {
                text = if (selectedCharacter == null) "尚无角色，请创建新角色"
                    else selectedCharacter.optString("name") + "    " + jobName +
                        "    等级 " + selectedCharacter.optInt("level", 1)
                gravity = Gravity.CENTER
                textSize = 18f * scale
                setTextColor(Color.rgb(255, 226, 163))
                setShadowLayer(4f * scale, scale, 2f * scale, Color.BLACK)
            }
            canvas.addView(characterLabel, FrameLayout.LayoutParams(px(430), px(44),
                Gravity.TOP or Gravity.LEFT).apply {
                leftMargin = px(185); topMargin = px(315)
            })

            // Frame IDs and positions are copied from the original FState.pas setup.
            addOriginalButton(canvas, uiAssets, 66, 134, 424, scale) {
                if (entries.isNotEmpty()) {
                    val next = (selected - 1 + entries.size) % entries.size
                    selectedName = entries[next].optString("name")
                    showLocalCharacterSelection()
                }
            }
            addOriginalButton(canvas, uiAssets, 67, 602, 424, scale) {
                if (entries.isNotEmpty()) {
                    val next = (selected + 1) % entries.size
                    selectedName = entries[next].optString("name")
                    showLocalCharacterSelection()
                }
            }
            addOriginalButton(canvas, uiAssets, 68, 374, 427, scale) {
                if (selectedCharacter == null) {
                    statusToast("请先选择或创建角色")
                } else {
                    playStoneGateAnimation(selectedCharacter.optString("name"), selectedJob)
                }
            }
            addOriginalButton(canvas, uiAssets, 69, 349, 467, scale) {
                showCreateLocalCharacterDialog()
            }
            addOriginalButton(canvas, uiAssets, 70, 349, 505, scale) {
                if (selectedCharacter == null) {
                    statusToast("没有可删除的角色")
                } else {
                    AlertDialog.Builder(this).setTitle("删除本地角色")
                        .setMessage("确定删除 ${selectedCharacter.optString("name")} 吗？")
                        .setPositiveButton("删除") { _, _ ->
                            val kept = JSONArray()
                            for (i in 0 until saved.length()) {
                                val item = saved.optJSONObject(i) ?: continue
                                if (item.optString("name") != selectedCharacter.optString("name")) kept.put(item)
                            }
                            persistLocalCharacters(kept)
                            selectedName = kept.optJSONObject(0)?.optString("name").orEmpty()
                            showLocalCharacterSelection()
                        }.setNegativeButton("取消", null).show()
                }
            }
            addOriginalButton(canvas, uiAssets, 72, 349, 543, scale) {
                showLocalServerSelection()
            }
        }
        setContentView(frame)
    }

    private fun showCreateLocalCharacterDialog() {
        if (loadLocalCharacters().length() >= 2) {
            statusToast("每个本地账号最多创建两个角色")
            return
        }
        val name = edit("角色名称（最多 14 个字符）")
        val job = spinner(listOf("战士", "法师", "道士"))
        val panel = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(18), dp(8), dp(18), dp(8))
            addView(name); addView(job)
        }
        AlertDialog.Builder(this).setTitle("创建本地角色").setView(panel)
            .setPositiveButton("创建") { _, _ ->
                val characterName = name.text.toString().trim()
                val current = loadLocalCharacters()
                val duplicate = (0 until current.length()).any {
                    current.optJSONObject(it)?.optString("name") == characterName
                }
                if (characterName.isBlank() || characterName.length > 14) {
                    statusToast("角色名称不能为空且不能超过14个字符")
                } else if (duplicate) {
                    statusToast("角色名称已存在")
                } else if (current.length() >= 2) {
                    statusToast("每个本地账号最多创建两个角色")
                } else {
                    current.put(JSONObject().put("name", characterName)
                        .put("job", job.selectedItemPosition).put("sex", 0).put("level", 1))
                    persistLocalCharacters(current)
                    selectedName = characterName
                    // Character creation returns to the original selection screen;
                    // entering the world remains an explicit Start-button action.
                    showLocalCharacterSelection()
                }
            }.setNegativeButton("取消", null).show()
    }

    private fun localCharactersKey() = "single_characters:$account:$selectedLocalServerId"

    private fun loadLocalCharacters(): JSONArray = try {
        JSONArray(getSharedPreferences("mir2_single_player", MODE_PRIVATE)
            .getString(localCharactersKey(), "[]") ?: "[]")
    } catch (_: Exception) { JSONArray() }

    private fun persistLocalCharacters(characters: JSONArray) {
        getSharedPreferences("mir2_single_player", MODE_PRIVATE).edit()
            .putString(localCharactersKey(), characters.toString()).apply()
    }

    /** Play the original ten ChrSel gate frames inside the shared 800x600 logical canvas. */
    private fun playStoneGateAnimation(characterName: String, job: Int) {
        stopCharacterAnimationLoop()
        characterCanvas = null
        val frame = FrameLayout(this).apply { setBackgroundColor(Color.BLACK) }
        val background = try { uiAssets?.chrSel(22) } catch (_: Exception) { null }
        if (background != null) {
            frame.background = BitmapDrawable(resources, background).apply { gravity = Gravity.FILL }
        }
        frame.post {
            val scale = minOf(frame.width / 800f, frame.height / 600f)
            if (scale <= 0f) return@post
            fun px(v: Int) = (v * scale).toInt()
            val canvas = FrameLayout(this)
            loginCanvas = canvas
            frame.addView(canvas, FrameLayout.LayoutParams(px(800), px(600), Gravity.CENTER))
            val gate = ImageView(this).apply { scaleType = ImageView.ScaleType.FIT_XY }
            canvas.addView(gate, FrameLayout.LayoutParams(-1, -1))
            val caption = TextView(this).apply {
                text = "城门开启中…"
                gravity = Gravity.CENTER
                textSize = 18f * scale
                setTextColor(GOLD)
                setShadowLayer(4f * scale, scale, 2f * scale, Color.BLACK)
            }
            canvas.addView(caption, FrameLayout.LayoutParams(-1, px(48), Gravity.BOTTOM))
            setContentView(frame)
            val handler = android.os.Handler(mainLooper)
            var frameIndex = 0
            val advance = object : Runnable {
                override fun run() {
                    if (isFinishing || isDestroyed) return
                    if (frameIndex < 10) {
                        val bitmap = try { uiAssets?.chrSel(23 + frameIndex) } catch (_: Exception) { null }
                        if (bitmap != null) gate.setImageBitmap(bitmap)
                        else caption.text = "城门动画素材缺失：ChrSel[" + (frameIndex + 23) + "]"
                        frameIndex++
                        handler.postDelayed(this, 90L)
                    } else {
                        showLocalNoticeAndEnter(characterName, job)
                    }
                }
            }
            handler.post(advance)
        }
    }

    /** Local mock notice is acknowledged before the map scene is opened. */
    private fun showLocalNoticeAndEnter(characterName: String, job: Int) {
        val zone = Mir2LocalMockServer.findServer(selectedLocalServerId)
        if (zone == null || !zone.available) {
            statusToast("模拟区服不可用，不能进入地图")
            return
        }
        val saved = loadLocalCharacters()
        val character = (0 until saved.length()).mapNotNull { saved.optJSONObject(it) }
            .firstOrNull { it.optString("name") == characterName }
        val noticeLines = JSONArray()
            .put(zone.notice)
            .put("当前为本地模拟服务流程，不会连接真实服务器。")
        showNotice(noticeLines) {
            startActivity(Intent(this, Mir2GameActivity::class.java)
                .putExtra("mir2.character.name", characterName)
                .putExtra("mir2.character.job", job)
                .putExtra("mir2.player.x", zone.spawnX)
                .putExtra("mir2.player.y", zone.spawnY)
                .putExtra("mir2.player.direction", zone.direction)
                .putExtra("mir2.player.sex", character?.optInt("sex", 0) ?: 0)
                .putExtra("mir2.player.hair", character?.optInt("hair", 0) ?: 0)
                .putExtra("mir2.map.name", zone.mapName)
                .putExtra("mir2.mode", "single")
                .putExtra("mir2.account", account))
        }
    }

    private fun statusToast(message: String) {
        android.widget.Toast.makeText(this, message, android.widget.Toast.LENGTH_SHORT).show()
    }

    /** Server selection: original 800x600 client canvas; button coordinates are main-form absolute coordinates from FState.pas. */
    /** Delphi TLoginScene server overlay: Prguse[256], six server rows, baked close-X hit area. */
    private fun showServerSelection(
        serverList: JSONArray? = null,
        onLocalServerSelected: ((Mir2LocalMockServer.Zone) -> Unit)? = null
    ) {
        val frame = FrameLayout(this).apply { setBackgroundColor(Color.BLACK) }
        setContentView(frame)
        frame.post {
            val scale = minOf(frame.width / 800f, frame.height / 600f)
            if (scale <= 0f) return@post
            fun px(v: Int) = (v * scale).toInt()
            val canvas = FrameLayout(this)
            loginCanvas = canvas
            frame.addView(canvas, FrameLayout.LayoutParams(px(800), px(600), Gravity.CENTER))

            val panelBitmap = try { uiAssets?.prgUse(256) } catch (_: Exception) {
                try { uiAssets?.prgUse2(256) } catch (_: Exception) {
                    try { uiAssets?.ui3(0) } catch (_: Exception) { null }
                }
            }
            if (panelBitmap == null) {
                canvas.addView(TextView(this).apply {
                    text = "原版选区面板缺失：Prguse[256] / Prguse2[256] / ui3[0]。未使用替代素材。"
                    gravity = Gravity.CENTER; setTextColor(Color.WHITE); textSize = 15f * scale
                }, FrameLayout.LayoutParams(-1, -1))
                return@post
            }
            val panelX = (800 - panelBitmap.width) / 2
            val panelY = (600 - panelBitmap.height) / 2
            canvas.addView(ImageView(this).apply {
                setImageBitmap(panelBitmap); scaleType = ImageView.ScaleType.FIT_XY
            }, FrameLayout.LayoutParams(px(panelBitmap.width), px(panelBitmap.height),
                Gravity.TOP or Gravity.LEFT).apply {
                leftMargin = px(panelX); topMargin = px(panelY)
            })

            val localZones = if (onLocalServerSelected != null) Mir2LocalMockServer.servers() else emptyList()
            val activeServerCount = if (onLocalServerSelected != null) localZones.size else serverList?.length() ?: 0
            if (activeServerCount == 0) {
                canvas.addView(TextView(this).apply {
                    text = "服务端未下发可用区服目录，不能跳过选区流程。"
                    gravity = Gravity.CENTER; setTextColor(Color.WHITE); textSize = 15f * scale
                }, FrameLayout.LayoutParams(-1, -1))
                return@post
            }
            // Delphi LoginScene.layoutSrvButtons/srvBtnY exact row offsets.
            val rowTops = when {
                activeServerCount <= 2 -> (0 until activeServerCount).map { 180 + it * 42 }
                activeServerCount == 3 -> (0 until 3).map { 155 + it * 42 }
                else -> (0 until activeServerCount.coerceAtMost(6)).map { 130 + it * 42 }
            }
            val buttonNormal = try { uiAssets?.prgUse(286) } catch (_: Exception) {
                try { uiAssets?.prgUse2(286) } catch (_: Exception) { null }
            }
            val buttonPressed = try { uiAssets?.prgUse(287) } catch (_: Exception) {
                try { uiAssets?.prgUse2(287) } catch (_: Exception) { null }
            }
            if (buttonNormal == null || buttonPressed == null) {
                canvas.addView(TextView(this).apply {
                    text = "原版区服按钮缺失：Prguse[286/287]。未使用替代素材。"
                    gravity = Gravity.CENTER; setTextColor(Color.WHITE); textSize = 15f * scale
                }, FrameLayout.LayoutParams(-1, -1))
                return@post
            }
            val buttonWidth = 180
            val buttonHeight = 35
            val buttonX = panelX + (panelBitmap.width - buttonWidth) / 2
            for (i in 0 until activeServerCount.coerceAtMost(6)) {
                val zone = localZones.getOrNull(i)
                val serverEntry = serverList?.optJSONObject(i)
                val serverName = zone?.name ?: serverEntry?.optString("name").orEmpty()
                val serverStatus = serverEntry?.optInt("status", 1) ?: 1
                val image = ImageView(this).apply {
                    setImageBitmap(buttonNormal)
                    scaleType = ImageView.ScaleType.FIT_XY
                }
                canvas.addView(image, FrameLayout.LayoutParams(px(buttonWidth), px(buttonHeight),
                    Gravity.TOP or Gravity.LEFT).apply {
                    leftMargin = px(buttonX); topMargin = px(panelY + rowTops[i])
                })
                val label = TextView(this).apply {
                    text = if (zone != null) "$serverName  ${zone.population}/${zone.capacity}"
                        else serverDisplayLabel(serverName, serverStatus)
                    gravity = Gravity.CENTER
                    textSize = 11f * scale
                    typeface = Typeface.DEFAULT_BOLD
                    setTextColor(serverStatusColor(serverStatus))
                    setShadowLayer(2f * scale, scale, scale, Color.BLACK)
                }
                canvas.addView(label, FrameLayout.LayoutParams(px(buttonWidth), px(buttonHeight),
                    Gravity.TOP or Gravity.LEFT).apply {
                    leftMargin = px(buttonX); topMargin = px(panelY + rowTops[i])
                })
                val hit = View(this).apply {
                    setBackgroundColor(Color.TRANSPARENT)
                    isClickable = true
                    setOnTouchListener { v, event ->
                        when (event.action) {
                            android.view.MotionEvent.ACTION_DOWN -> image.setImageBitmap(buttonPressed)
                            android.view.MotionEvent.ACTION_UP -> {
                                image.setImageBitmap(buttonNormal)
                                val inside = event.x >= 0f && event.y >= 0f &&
                                    event.x < v.width && event.y < v.height
                                if (inside) {
                                    serverChosen = true
                                    selectedServerName = serverName
                                    if (onLocalServerSelected != null && zone != null) {
                                        onLocalServerSelected.invoke(zone)
                                    } else if (serverName.isNotBlank()) {
                                        connection.send("selectServer", JSONObject().put("name", serverName))
                                    }
                                }
                                return@setOnTouchListener true
                            }
                            android.view.MotionEvent.ACTION_CANCEL -> image.setImageBitmap(buttonNormal)
                        }
                        true
                    }
                }
                canvas.addView(hit, FrameLayout.LayoutParams(px(buttonWidth), px(buttonHeight),
                    Gravity.TOP or Gravity.LEFT).apply {
                    leftMargin = px(buttonX); topMargin = px(panelY + rowTops[i])
                })
            }

            // The close X is baked into Prguse[256]; Delphi uses a transparent 24x24 hit target.
            val closeHit = View(this).apply {
                setBackgroundColor(Color.TRANSPARENT)
                isClickable = true
                setOnClickListener {
                    serverChosen = false
                    showLogin()
                }
            }
            canvas.addView(closeHit, FrameLayout.LayoutParams(px(24), px(24),
                Gravity.TOP or Gravity.LEFT).apply {
                leftMargin = px(panelX + 244); topMargin = px(panelY + 26)
            })
        }
    }

    /** Original Delphi login composition on a centered 800x600 logical UI canvas. */
    private fun showLogin() {
        stopCharacterAnimationLoop()
        characterCanvas = null
        val frame = FrameLayout(this).apply { setBackgroundColor(Color.BLACK) }
        val assets = uiAssets
        val bg = try { assets?.chrSel(22) } catch (_: Exception) { null }
        if (bg != null) frame.background = BitmapDrawable(resources, bg).apply { gravity = Gravity.FILL }

        val panelBg = try { assets?.prgUse(60) } catch (_: Exception) { null }

        frame.post {
            val scale = minOf(frame.width / 800f, frame.height / 600f)
            if (scale <= 0f) return@post
            fun px(v: Int) = (v * scale).toInt()
            val canvas = FrameLayout(this)
            loginCanvas = canvas
            frame.addView(canvas, FrameLayout.LayoutParams(px(800), px(600), Gravity.CENTER))
            if (panelBg == null) {
                canvas.addView(TextView(this).apply {
                    text = "原版登录面板缺失：Prguse[60]。请检查十周年客户端资源。"
                    gravity = Gravity.CENTER
                    setTextColor(Color.WHITE)
                    textSize = 16f * scale
                }, FrameLayout.LayoutParams(-1, -1))
                return@post
            }
            val logicalPanelWidth = panelBg.width
            val logicalPanelHeight = panelBg.height
            val panelX = (800 - logicalPanelWidth) / 2
            val panelY = (600 - logicalPanelHeight) / 2
            val panel = FrameLayout(this)
            panel.addView(ImageView(this).apply {
                setImageBitmap(panelBg); scaleType = ImageView.ScaleType.FIT_XY
            }, FrameLayout.LayoutParams(-1, -1))
            canvas.addView(panel, FrameLayout.LayoutParams(px(logicalPanelWidth), px(logicalPanelHeight),
                Gravity.TOP or Gravity.LEFT).apply {
                leftMargin = px(panelX); topMargin = px(panelY)
            })

            username = edit("账号").apply {
                textSize = 12f
                setPadding(px(3), 0, px(3), 0)
                setBackgroundColor(Color.BLACK)
                prefillAccountAfterLogin?.let {
                    setText(it)
                    prefillAccountAfterLogin = null
                }
            }
            password = edit("密码").apply {
                textSize = 12f
                setPadding(px(3), 0, px(3), 0)
                setBackgroundColor(Color.BLACK)
                inputType = android.text.InputType.TYPE_CLASS_TEXT or android.text.InputType.TYPE_TEXT_VARIATION_PASSWORD
            }
            panel.addView(username, FrameLayout.LayoutParams(px(140), px(17), Gravity.TOP or Gravity.LEFT).apply {
                leftMargin = px(96); topMargin = px(85)
            })
            panel.addView(password, FrameLayout.LayoutParams(px(141), px(17), Gravity.TOP or Gravity.LEFT).apply {
                leftMargin = px(96); topMargin = px(117)
            })
            username.setOnEditorActionListener { _, _, _ -> password.requestFocus(); true }
            password.setOnEditorActionListener { _, _, _ -> submitLogin(); true }

            addOriginalButton(panel, assets, 62, 168, 165, scale) { submitLogin() }
            addOriginalButton(panel, assets, 61, 26, 204, scale) { showRegisterDialog() }
            addOriginalButton(panel, assets, 53, 131, 204, scale) { showChangePasswordPanel() }
            addOriginalButton(panel, assets, 64, 252, 28, scale) { finish() }

            serverAddress = edit("登录服务器 主机:端口，例如 192.168.1.10:7000").apply {
                textSize = 12f
                setSingleLine(true)
                setText(serverUrl)
                setPadding(px(8), 0, px(8), 0)
            }
            canvas.addView(serverAddress, FrameLayout.LayoutParams(px(360), px(34),
                Gravity.TOP or Gravity.LEFT).apply {
                leftMargin = px(220); topMargin = px(panelY + logicalPanelHeight + 10)
            })
            status = TextView(this).apply {
                textSize = 12f
                gravity = Gravity.CENTER
                setTextColor(Color.WHITE)
                text = if (assets == null) "原版登录素材未加载：${uiAssetError ?: "未知原因"}"
                    else "原版登录素材已加载：${assets.sourceSummary()}\n请确认服务器地址后登录或注册"
            }
            canvas.addView(status, FrameLayout.LayoutParams(px(760), px(42),
                Gravity.TOP or Gravity.LEFT).apply {
                leftMargin = px(20); topMargin = px(panelY + logicalPanelHeight + 48)
            })
        }
        setContentView(frame)
    }

    private fun addOriginalButton(
        panel: FrameLayout, assets: Mir2UiAssets?, imageIndex: Int,
        x: Int, y: Int, scale: Float, action: () -> Unit
    ) {
        val bitmap = try { assets?.prgUse(imageIndex) } catch (_: Exception) { null } ?: return
        fun px(v: Int) = (v * scale).toInt()
        val pressed = ImageView(this).apply {
            setImageBitmap(bitmap)
            scaleType = ImageView.ScaleType.FIT_XY
            visibility = View.GONE
            isClickable = false
        }
        panel.addView(pressed, FrameLayout.LayoutParams(px(bitmap.width), px(bitmap.height),
            Gravity.TOP or Gravity.LEFT).apply {
            leftMargin = px(x); topMargin = px(y)
        })
        val hit = View(this).apply {
            setBackgroundColor(Color.TRANSPARENT)
            isClickable = true
            setOnTouchListener { view, event ->
                when (event.action) {
                    android.view.MotionEvent.ACTION_DOWN -> pressed.visibility = View.VISIBLE
                    android.view.MotionEvent.ACTION_UP -> {
                        pressed.visibility = View.GONE
                        val inside = event.x >= 0f && event.y >= 0f &&
                            event.x < view.width && event.y < view.height
                        if (inside) action()
                        return@setOnTouchListener true
                    }
                    android.view.MotionEvent.ACTION_CANCEL -> pressed.visibility = View.GONE
                }
                true
            }
        }
        panel.addView(hit, FrameLayout.LayoutParams(px(bitmap.width), px(bitmap.height),
            Gravity.TOP or Gravity.LEFT).apply {
            leftMargin = px(x); topMargin = px(y)
        })
    }

    private fun submitLogin() {
        account = username.text.toString().trim()
        secret = password.text.toString()
        if (account.isBlank() || secret.isBlank()) status.text = "请输入账号和密码"
        else requestAccount("login")
    }

    private fun showRegisterDialog(initial: JSONObject? = null) {
        val canvas = loginCanvas ?: return
        val assets = uiAssets ?: return
        val bitmap = try { assets.prgUse(63) } catch (_: Exception) { null } ?: run {
            status.text = "原版注册面板缺失：Prguse[63]"
            return
        }
        val scale = canvas.width / 800f
        if (scale <= 0f) return
        val overlay = FrameLayout(this)
        canvas.addView(overlay, FrameLayout.LayoutParams(-1, -1))
        overlay.addView(ImageView(this).apply {
            setImageBitmap(bitmap)
            scaleType = ImageView.ScaleType.FIT_XY
        }, FrameLayout.LayoutParams((bitmap.width * scale).toInt(), (bitmap.height * scale).toInt(),
            Gravity.TOP or Gravity.LEFT).apply {
            leftMargin = (80 * scale).toInt()
            topMargin = (64 * scale).toInt()
        })

        // Pixel-scanned Prguse[63] edit positions from the ten-year Delphi UI.
        val defs = arrayOf(
            intArrayOf(241,180,117,16,10), intArrayOf(241,201,117,16,10),
            intArrayOf(241,222,117,16,10), intArrayOf(241,251,117,16,20),
            intArrayOf(241,272,117,16,14), intArrayOf(241,293,117,16,10),
            intArrayOf(241,320,164,16,20), intArrayOf(241,340,164,16,12),
            intArrayOf(241,361,164,16,20), intArrayOf(241,381,164,16,12),
            intArrayOf(241,411,117,16,14), intArrayOf(241,432,117,16,13),
            intArrayOf(241,452,166,16,40)
        )
        val keys = arrayOf("username","password","confirm","realName","idCard","birthday",
            "question1","answer1","question2","answer2","phone","mobile","email")
        val hints = arrayOf("账号","密码","确认密码","真实姓名","身份证号","生日 YYYY/MM/DD",
            "安全问题一","答案一","安全问题二","答案二","电话","手机","邮箱")
        val fields = ArrayList<EditText>()
        defs.forEachIndexed { index, def ->
            val field = EditText(this).apply {
                textSize = 10f
                setTextColor(Color.WHITE)
                setHintTextColor(Color.GRAY)
                hint = hints[index]
                setPadding(0, 0, 0, 0)
                setBackgroundColor(Color.TRANSPARENT)
                setSingleLine(true)
                filters = arrayOf(android.text.InputFilter.LengthFilter(def[4]))
                if (index == 1 || index == 2) {
                    inputType = android.text.InputType.TYPE_CLASS_TEXT or
                        android.text.InputType.TYPE_TEXT_VARIATION_PASSWORD
                    filters = arrayOf(android.text.InputFilter.LengthFilter(def[4]),
                        android.text.InputFilter { source, _, _, _, _, _ ->
                            if (source.any { it == 126.toChar() || it == 39.toChar() || it == ' ' }) "" else null
                        })
                }
            }
            initial?.let { field.setText(it.optString(keys[index])) }
            overlay.addView(field, FrameLayout.LayoutParams((def[2] * scale).toInt(),
                (def[3] * scale).toInt(), Gravity.TOP or Gravity.LEFT).apply {
                leftMargin = (def[0] * scale).toInt()
                topMargin = (def[1] * scale).toInt()
            })
            fields += field
        }
        fun closePanel() { canvas.removeView(overlay) }
        addOriginalPressButton(overlay, scale, 62, 237, 479) {
            val v = fields.map { it.text.toString() }
            val user = v[0].trim()
            val pw = v[1]
            if (user.length < 3) {
                status.text = "账号长度必须至少3位"; fields[0].requestFocus()
                return@addOriginalPressButton
            }
            if (!validBirthday(v[5])) {
                status.text = "生日格式应为 YYYY/MM/DD"; fields[5].requestFocus()
                return@addOriginalPressButton
            }
            if (pw.length < 3) {
                status.text = "密码长度必须至少3位"; fields[1].requestFocus()
                return@addOriginalPressButton
            }
            if (pw != v[2]) {
                status.text = "两次输入的密码不一致"; fields[2].requestFocus()
                return@addOriginalPressButton
            }
            for (i in intArrayOf(3,4,6,7,8,9)) {
                if (v[i].trim().isEmpty()) {
                    status.text = "请填写完整的注册资料"; fields[i].requestFocus()
                    return@addOriginalPressButton
                }
            }
            account = user.lowercase()
            secret = pw
            val payload = JSONObject().put("username", account).put("password", pw)
                .put("realName", v[3].trim()).put("idCard", v[4].trim())
                .put("birthday", v[5].trim()).put("question1", v[6].trim())
                .put("answer1", v[7].trim()).put("question2", v[8].trim())
                .put("answer2", v[9].trim()).put("phone", v[10].trim())
                .put("mobile", v[11].trim()).put("email", v[12].trim())
            closePanel()
            requestAccount("register", payload)
        }
        addOriginalPressButton(overlay, scale, 52, 525, 482) { closePanel() }
        addOriginalPressButton(overlay, scale, 64, 667, 97) { closePanel() }
        fields.firstOrNull { it.text.isEmpty() }?.requestFocus()
    }

    private fun validBirthday(value: String): Boolean {
        val p = value.split('/')
        if (p.size != 3) return false
        val year = p[0].toIntOrNull() ?: return false
        val month = p[1].toIntOrNull() ?: return false
        val day = p[2].toIntOrNull() ?: return false
        return year > 1890 && year <= 2101 && month in 1..12 && day in 1..31
    }

    private fun showChangePasswordPanel() {
        val canvas = loginCanvas ?: return
        val assets = uiAssets ?: return
        val bitmap = try { assets.prgUse(50) } catch (_: Exception) { null } ?: run {
            status.text = "原版改密面板缺失：Prguse[50]"
            return
        }
        val scale = canvas.width / 800f
        if (scale <= 0f) return
        val overlay = FrameLayout(this)
        canvas.addView(overlay, FrameLayout.LayoutParams(-1, -1))
        overlay.addView(ImageView(this).apply {
            setImageBitmap(bitmap)
            scaleType = ImageView.ScaleType.FIT_XY
        }, FrameLayout.LayoutParams((bitmap.width * scale).toInt(), (bitmap.height * scale).toInt(),
            Gravity.TOP or Gravity.LEFT).apply {
            leftMargin = (190 * scale).toInt()
            topMargin = (150 * scale).toInt()
        })
        val coords = arrayOf(
            intArrayOf(429,268), intArrayOf(429,300),
            intArrayOf(429,327), intArrayOf(429,358)
        )
        val hints = arrayOf("账号","当前密码","新密码","重复新密码")
        val fields = coords.mapIndexed { index, pos ->
            EditText(this).apply {
                hint = hints[index]
                textSize = 10f
                setTextColor(Color.WHITE)
                setHintTextColor(Color.GRAY)
                setPadding(0,0,0,0)
                setBackgroundColor(Color.TRANSPARENT)
                setSingleLine(true)
                filters = arrayOf(android.text.InputFilter.LengthFilter(10))
                if (index > 0) inputType = android.text.InputType.TYPE_CLASS_TEXT or
                    android.text.InputType.TYPE_TEXT_VARIATION_PASSWORD
                if (index == 0) setText(account)
                overlay.addView(this, FrameLayout.LayoutParams((137 * scale).toInt(),
                    (16 * scale).toInt(), Gravity.TOP or Gravity.LEFT).apply {
                    leftMargin = (pos[0] * scale).toInt()
                    topMargin = (pos[1] * scale).toInt()
                })
            }
        }
        fun closePanel() { canvas.removeView(overlay) }
        addOriginalPressButton(overlay, scale, 81, 371, 402) {
            if (fields[2].text.toString() != fields[3].text.toString()) {
                status.text = "两次新密码不一致"
                fields[3].requestFocus()
                return@addOriginalPressButton
            }
            if (fields[0].text.isBlank() || fields[1].text.isBlank() || fields[2].text.isBlank()) {
                status.text = "请完整填写改密信息"
                return@addOriginalPressButton
            }
            val payload = JSONObject().put("username", fields[0].text.toString().trim())
                .put("oldPassword", fields[1].text.toString())
                .put("newPassword", fields[2].text.toString())
            closePanel()
            requestAccount("changePassword", payload)
        }
        addOriginalPressButton(overlay, scale, 52, 465, 401) { closePanel() }
        fields[0].requestFocus()
    }

    /** The default loopback endpoint is an in-process stand-in until a real game server is configured. */
    private fun isLocalMockEndpoint(candidate: String): Boolean =
        candidate.equals("mock", ignoreCase = true) ||
            candidate.equals("mock://local", ignoreCase = true) ||
            candidate.equals("127.0.0.1:7000", ignoreCase = true) ||
            candidate.equals("localhost:7000", ignoreCase = true)

    private fun requestAccount(type: String, payload: JSONObject = JSONObject()) {
        val candidate = serverAddress.text.toString().trim()
        if (isLocalMockEndpoint(candidate)) {
            serverUrl = candidate
            getSharedPreferences(PREFS_NAME, MODE_PRIVATE).edit()
                .putString(PREF_SERVER_URL, serverUrl).apply()
            processLocalMockAccount(type, payload)
            return
        }
        try {
            Mir2Connection.parseAddress(candidate)
        } catch (e: Exception) {
            status.text = e.message ?: "服务器地址无效，请填写 主机:端口"
            return
        }
        localMockSession = false
        serverUrl = candidate
        getSharedPreferences(PREFS_NAME, MODE_PRIVATE).edit()
            .putString(PREF_SERVER_URL, serverUrl).apply()
        pendingAction = type
        pendingAccountPayload = payload
        if (connection.connected && connectedServerUrl == serverUrl) {
            sendAccount(type)
        } else {
            connection.close()
            connectedServerUrl = ""
            status.text = "正在连接 $serverUrl …"
            connection.connect(serverUrl)
        }
    }

    /** Route the unchanged account UI through deterministic local server responses. */
    private fun processLocalMockAccount(type: String, payload: JSONObject) {
        when (type) {
            "login" -> when (Mir2LocalMockServer.authenticate(account, secret)) {
                Mir2LocalMockServer.AuthResult.SUCCESS -> {
                    localMockSession = true
                    selectedName = ""
                    selectedLocalServerId = ""
                    selectedServerName = ""
                    serverChosen = false
                    status.text = "本地模拟服务器认证成功，正在读取区服目录…"
                    showLocalServerSelection()
                }
                Mir2LocalMockServer.AuthResult.INVALID_CREDENTIALS ->
                    status.text = "模拟服务器拒绝登录：账号或密码错误"
                Mir2LocalMockServer.AuthResult.EMPTY_FIELDS ->
                    status.text = "请输入账号和密码"
            }
            "register" -> {
                val result = Mir2LocalMockServer.register(
                    payload.optString("username"), payload.optString("password")
                )
                if (result == Mir2LocalMockServer.AccountResult.SUCCESS) {
                    prefillAccountAfterLogin = account
                    showLogin()
                    statusToast("模拟服务器：账号注册成功，请登录")
                } else {
                    status.text = when (result) {
                        Mir2LocalMockServer.AccountResult.INVALID_ACCOUNT -> "注册失败：账号需为3-16位字母、数字或下划线"
                        Mir2LocalMockServer.AccountResult.WEAK_PASSWORD -> "注册失败：密码至少需要6位"
                        Mir2LocalMockServer.AccountResult.ALREADY_EXISTS -> "注册失败：账号已存在"
                        else -> "模拟服务器注册失败"
                    }
                }
            }
            "changePassword" -> {
                val result = Mir2LocalMockServer.changePassword(
                    payload.optString("username"),
                    payload.optString("oldPassword"),
                    payload.optString("newPassword")
                )
                showLogin()
                statusToast(when (result) {
                    Mir2LocalMockServer.AccountResult.SUCCESS -> "模拟服务器：密码修改成功"
                    Mir2LocalMockServer.AccountResult.ACCOUNT_NOT_FOUND -> "修改失败：账号不存在"
                    Mir2LocalMockServer.AccountResult.WRONG_OLD_PASSWORD -> "修改失败：旧密码不正确"
                    Mir2LocalMockServer.AccountResult.WEAK_PASSWORD -> "修改失败：新密码至少需要6位"
                    else -> "模拟服务器修改密码失败"
                })
            }
            else -> status.text = "本地模拟服务器不支持该请求：$type"
        }
    }

    private fun sendAccount(type: String) {
        val payload = if (type == "login") JSONObject().put("username", account).put("password", secret)
            else pendingAccountPayload
        connection.send(type, payload)
        status.text = when (type) {
            "register" -> "正在提交原版注册资料…"
            "changePassword" -> "正在修改密码…"
            else -> "正在登录…"
        }
    }

    private fun showCharacters() {
        val entries = (0 until characters.length()).mapNotNull { characters.optJSONObject(it) }
            .take(2)
        if (entries.none { it.optString("name") == selectedName }) {
            selectedName = entries.firstOrNull()?.optString("name").orEmpty()
        }

        val frame = FrameLayout(this).apply { setBackgroundColor(Color.BLACK) }
        setContentView(frame)
        loginCanvas = frame
        frame.post {
            val scale = minOf(frame.width / 800f, frame.height / 600f)
            if (scale <= 0f) return@post
            fun px(v: Int) = (v * scale).toInt()
            val canvas = FrameLayout(this)
            loginCanvas = canvas
            frame.addView(canvas, FrameLayout.LayoutParams(px(800), px(600), Gravity.CENTER))

            // Delphi TSelectChrScene paints Prguse[65] centered, then character
            // sprites from ChrSel.wil, then names/level/job and UI controls.
            val background = try { uiAssets?.prgUse(65) } catch (_: Exception) { null }
            if (background != null) {
                canvas.addView(ImageView(this).apply {
                    setImageBitmap(background)
                    scaleType = ImageView.ScaleType.FIT_XY
                }, FrameLayout.LayoutParams(px(background.width), px(background.height),
                    Gravity.CENTER))
            }

            if (selectedServerName.isNotBlank()) {
                canvas.addView(TextView(this).apply {
                    text = selectedServerName
                    textSize = 12f * scale
                    gravity = Gravity.CENTER
                    setTextColor(Color.WHITE)
                    setShadowLayer(1.5f * scale, scale, scale, Color.BLACK)
                }, FrameLayout.LayoutParams(px(800), px(22), Gravity.TOP or Gravity.LEFT).apply {
                    leftMargin = 0; topMargin = px(8)
                })
            }

            fun addInfo(textValue: String, x: Int, y: Int, width: Int) {
                canvas.addView(TextView(this).apply {
                    text = textValue
                    textSize = 13f * scale
                    gravity = Gravity.LEFT or Gravity.CENTER_VERTICAL
                    setTextColor(Color.WHITE)
                    setShadowLayer(1.5f * scale, scale, scale, Color.BLACK)
                    setPadding(0, 0, 0, 0)
                }, FrameLayout.LayoutParams(px(width), px(22), Gravity.TOP or Gravity.LEFT).apply {
                    leftMargin = px(x); topMargin = px(y)
                })
            }

            characterCanvas = canvas
            characterCanvasScale = scale
            for (slot in 0..1) {
                val character = entries.getOrNull(slot) ?: continue
                val state = characterVisuals[slot] ?: CharacterVisualState(
                    freezeState = slot != selectedCharacterSlot,
                    animationTick = android.os.SystemClock.uptimeMillis()
                ).also { characterVisuals[slot] = it }
                val sprite = ImageView(this).apply { scaleType = ImageView.ScaleType.FIT_XY }
                canvas.addView(sprite)
                val shade = View(this).apply {
                    setBackgroundColor(Color.BLACK)
                    visibility = View.GONE
                }
                canvas.addView(shade)
                val effect = ImageView(this).apply {
                    scaleType = ImageView.ScaleType.FIT_XY
                    alpha = 0.9f
                    visibility = View.GONE
                }
                canvas.addView(effect)
                state.sprite = sprite
                state.shade = shade
                state.effect = effect
                renderCharacterVisual(slot)

                val job = character.optInt("job", 0).coerceIn(0, 2)
                val textPositions = if (slot == 0)
                    intArrayOf(136, 476, 136, 513, 136, 548)
                else intArrayOf(586, 476, 666, 513, 638, 548)
                addInfo(character.optString("name"), textPositions[0], textPositions[1], 150)
                addInfo("等级 " + character.optInt("level", 1), textPositions[2], textPositions[3], 100)
                addInfo(arrayOf("战士", "法师", "道士")[job], textPositions[4], textPositions[5], 100)
            }
            startCharacterAnimationLoop()

            // Delphi's selection buttons are baked into Prguse[65]; only the
            // pressed image is blitted over the background (FState / mirgo UI audit).
            addOriginalPressButton(canvas, scale, 66, 134, 454, 76, 33) {
                entries.getOrNull(0)?.let {
                    selectCharacterSlot(0)
                }
            }
            addOriginalPressButton(canvas, scale, 67, 685, 454, 76, 33) {
                entries.getOrNull(1)?.let {
                    selectCharacterSlot(1)
                }
            }
            addOriginalPressButton(canvas, scale, 68, 385, 456, 44, 21) {
                val character = entries.getOrNull(selectedCharacterSlot)
                if (character == null) statusToast("请先创建角色")
                else {
                    pendingName = character.optString("name")
                    if (localMockSession) {
                        playStoneGateAnimation(pendingName, character.optInt("job", 0))
                    } else {
                        connection.send("enterGame", JSONObject()
                            .put("name", pendingName)
                            .put("job", character.optInt("job", 0))
                            .put("sex", character.optInt("sex", 0))
                            .put("hair", character.optInt("hair", 0)))
                        statusToast("正在请求进入游戏…")
                    }
                }
            }
            addOriginalPressButton(canvas, scale, 69, 348, 486, 120, 21) { showCreateDialog(canvas, entries) }
            addOriginalPressButton(canvas, scale, 70, 347, 506, 120, 21) {
                val character = entries.getOrNull(selectedCharacterSlot)
                if (character == null) statusToast("没有可删除的角色")
                else showDeleteConfirmDialog(canvas, character.optString("name"))
            }
            addOriginalPressButton(canvas, scale, 72, 379, 547, 56, 20) {
                connection.close()
                connectedServerUrl = ""
                finish()
            }
        }
    }

    private fun selectCharacterSlot(slot: Int) {
        if (slot !in 0..1 || characters.optJSONObject(slot) == null || slot == selectedCharacterSlot) return
        val now = android.os.SystemClock.uptimeMillis()
        val previous = characterVisuals.getOrNull(selectedCharacterSlot)
        if (previous != null && !previous.freezeState) {
            previous.freezing = true
            previous.unfreezing = false
            previous.animationIndex = 0
            previous.animationTick = now
        }
        selectedCharacterSlot = slot
        selectedName = characters.optJSONObject(slot)?.optString("name").orEmpty()
        val current = characterVisuals[slot] ?: return
        if (current.freezeState) {
            current.unfreezing = true
            current.freezing = false
            current.animationIndex = 0
            current.animationTick = now
            current.darkLevel = 0
        }
        renderCharacterVisual(slot)
    }

    /** Delphi Update: freeze/unfreeze 50ms, selected idle 300ms, shade 25ms, effect 50ms. */
    private fun updateCharacterAnimations() {
        val now = android.os.SystemClock.uptimeMillis()
        for (slot in 0..1) {
            val state = characterVisuals[slot] ?: continue
            if (state.darkLevel > 0 && now - state.darkTick > 25L) {
                state.darkTick = now
                state.darkLevel--
            }
            if (state.unfreezing) {
                if (now - state.animationTick > 50L) {
                    state.animationTick = now
                    state.animationIndex++
                    if (state.animationIndex >= 13) {
                        state.unfreezing = false
                        state.freezeState = false
                        state.animationIndex = 0
                    }
                }
            } else if (state.freezing) {
                if (now - state.animationTick > 50L) {
                    state.animationTick = now
                    state.animationIndex++
                    if (state.animationIndex >= 13) {
                        state.freezing = false
                        state.freezeState = true
                        state.animationIndex = 0
                    }
                }
            } else if (!state.freezeState && slot == selectedCharacterSlot &&
                now - state.animationTick > 300L) {
                state.animationTick = now
                state.animationIndex = (state.animationIndex + 1) % 16
            }
            renderCharacterVisual(slot)
        }
        if (selectedCharacterSlot in 0..1 && characterVisuals[selectedCharacterSlot] != null &&
            now - characterEffectTick > 50L) {
            characterEffectTick = now
            characterEffectIndex = (characterEffectIndex + 1) % 14
            renderCharacterVisual(selectedCharacterSlot)
        }
    }

    private fun startCharacterAnimationLoop() {
        characterAnimationRunnable?.let { characterAnimationHandler.removeCallbacks(it) }
        val task = object : Runnable {
            override fun run() {
                val canvas = characterCanvas
                if (canvas == null || canvas.parent == null || isFinishing || isDestroyed) return
                updateCharacterAnimations()
                characterAnimationHandler.postDelayed(this, 50L)
            }
        }
        characterAnimationRunnable = task
        characterAnimationHandler.postDelayed(task, 50L)
    }

    private fun stopCharacterAnimationLoop() {
        characterAnimationRunnable?.let { characterAnimationHandler.removeCallbacks(it) }
        characterAnimationRunnable = null
    }

    private fun renderCharacterVisual(slot: Int) {
        if (slot !in 0..1) return
        val character = characters.optJSONObject(slot) ?: return
        val state = characterVisuals[slot] ?: return
        val sprite = state.sprite ?: return
        val scale = characterCanvasScale
        if (scale <= 0f) return
        fun px(v: Int) = (v * scale).toInt()
        val job = character.optInt("job", 0).coerceIn(0, 2)
        val sex = character.optInt("sex", 0).coerceIn(0, 1)
        val standing = !state.freezeState && !state.unfreezing && !state.freezing
        val baseX: Int
        val baseY: Int
        val imageIndex: Int
        when {
            state.freezeState || state.freezing -> {
                val frame = if (state.freezing) 12 - state.animationIndex else 0
                imageIndex = 60 + job * 40 + sex * 120 + frame
                val position = characterSlotPosition(job, sex, slot, false)
                baseX = position.first
                baseY = position.second
            }
            state.unfreezing -> {
                imageIndex = 60 + job * 40 + sex * 120 + state.animationIndex
                val position = characterSlotPosition(job, sex, slot, false)
                baseX = position.first
                baseY = position.second
            }
            slot == selectedCharacterSlot -> {
                imageIndex = 40 + job * 40 + sex * 120 + (state.animationIndex % 16)
                val position = characterSlotPosition(job, sex, slot, true)
                baseX = position.first
                baseY = position.second
            }
            else -> {
                imageIndex = 60 + job * 40 + sex * 120
                val position = characterSlotPosition(job, sex, slot, false)
                baseX = position.first
                baseY = position.second
            }
        }
        val bitmap = try { uiAssets?.chrSel(imageIndex) } catch (_: Exception) { null }
        if (bitmap == null) {
            sprite.visibility = View.GONE
            state.shade?.visibility = View.GONE
            state.effect?.visibility = View.GONE
            return
        }
        sprite.visibility = View.VISIBLE
        sprite.setImageBitmap(bitmap)
        sprite.layoutParams = FrameLayout.LayoutParams(px(bitmap.width), px(bitmap.height),
            Gravity.TOP or Gravity.LEFT).apply {
            leftMargin = px(baseX); topMargin = px(baseY)
        }

        val shade = state.shade
        if (shade != null) {
            val alpha = if (standing && slot == selectedCharacterSlot)
                (state.darkLevel / 30f).coerceIn(0f, 1f) else 0f
            shade.visibility = if (alpha > 0f) View.VISIBLE else View.GONE
            shade.alpha = alpha
            shade.layoutParams = FrameLayout.LayoutParams(px(bitmap.width), px(bitmap.height),
                Gravity.TOP or Gravity.LEFT).apply {
                leftMargin = px(baseX); topMargin = px(baseY)
            }
        }

        val effect = state.effect
        if (effect != null && state.unfreezing) {
            val effectBitmap = try { uiAssets?.chrSel(4 + characterEffectIndex) } catch (_: Exception) { null }
            if (effectBitmap != null) {
                effect.visibility = View.VISIBLE
                effect.setImageBitmap(effectBitmap)
                val effectX = if (slot == 0) 90 else 430
                val effectY = if (slot == 0) 58 else 60
                effect.layoutParams = FrameLayout.LayoutParams(px(effectBitmap.width), px(effectBitmap.height),
                    Gravity.TOP or Gravity.LEFT).apply {
                    leftMargin = px(effectX); topMargin = px(effectY)
                }
            } else effect.visibility = View.GONE
        } else effect?.visibility = View.GONE
    }

    private fun characterSlotPosition(job: Int, sex: Int, slot: Int, standing: Boolean): Pair<Int, Int> {
        val positions = arrayOf(
            arrayOf(71 to 52, 65 to 55),
            arrayOf(77 to 46, 171 to 97),
            arrayOf(85 to 63, 164 to 103)
        )
        var x = positions[job][sex].first
        var y = positions[job][sex].second
        if (standing && job == 1 && sex == 1) { x -= 30; y -= 14 }
        if (standing && job == 2 && sex == 1) { x -= 23; y -= 20 }
        if (slot == 1) { x += 340; y += 2 }
        return x to y
    }

    /** Delphi TDButton semantics: show the WIL frame only while pressed; click on release-inside. */
    private fun addOriginalPressButton(
        canvas: FrameLayout, scale: Float, imageIndex: Int, x: Int, y: Int,
        hitWidth: Int = 0, hitHeight: Int = 0, action: () -> Unit
    ) {
        val bitmap = try { uiAssets?.prgUse(imageIndex) } catch (_: Exception) { null } ?: return
        if (scale <= 0f) return
        fun px(v: Int) = (v * scale).toInt()
        val pressed = ImageView(this).apply {
            setImageBitmap(bitmap)
            scaleType = ImageView.ScaleType.FIT_XY
            visibility = View.GONE
            isClickable = false
        }
        canvas.addView(pressed, FrameLayout.LayoutParams(px(bitmap.width), px(bitmap.height),
            Gravity.TOP or Gravity.LEFT).apply {
            leftMargin = px(x); topMargin = px(y)
        })
        val hit = View(this).apply {
            setBackgroundColor(Color.TRANSPARENT)
            isClickable = true
            setOnTouchListener { v, event ->
                when (event.action) {
                    android.view.MotionEvent.ACTION_DOWN -> pressed.visibility = View.VISIBLE
                    android.view.MotionEvent.ACTION_UP -> {
                        pressed.visibility = View.GONE
                        val inside = event.x >= 0f && event.y >= 0f &&
                            event.x < v.width && event.y < v.height
                        if (inside) action()
                        return@setOnTouchListener true
                    }
                    android.view.MotionEvent.ACTION_CANCEL -> pressed.visibility = View.GONE
                }
                true
            }
        }
        // When the original Delphi call site does not provide a separate hit
        // rectangle, use the actual source frame dimensions rather than a guessed
        // fixed size. Explicit hit rectangles remain available for selection controls.
        val effectiveHitWidth = if (hitWidth > 0) hitWidth else bitmap.width
        val effectiveHitHeight = if (hitHeight > 0) hitHeight else bitmap.height
        canvas.addView(hit, FrameLayout.LayoutParams(px(effectiveHitWidth), px(effectiveHitHeight),
            Gravity.TOP or Gravity.LEFT).apply {
            leftMargin = px(x); topMargin = px(y)
        })
    }

    /**
     * Delphi TSelectChrScene.MakeNewChar/SelChrNewOk port.
     * The create window is an overlay on the existing character-select scene,
     * uses the original Prguse frames, and preserves the two-slot/job/sex flow.
     */
    /**
     * Delphi TSelectChrScene.MakeNewChar/SelChrNewOk port.
     * This is an overlay on the existing selection scene, not a replacement screen.
     * Coordinates and baked/selected image behavior follow the ten-year mirgo reference.
     */
    private fun showCreateDialog(canvas: FrameLayout, existing: List<JSONObject>) {
        if (existing.size >= 2) {
            statusToast("每个账号只能创建两个角色")
            return
        }
        val assets = uiAssets ?: return
        val panelBmp = try { assets.prgUse(73) } catch (_: Exception) { null }
        val jobBmps = (74..76).map { try { assets.prgUse(it) } catch (_: Exception) { null } }
        val sexBmps = (77..78).map { try { assets.prgUse(it) } catch (_: Exception) { null } }
        val highlightBmps = (55..59).map { try { assets.prgUse(it) } catch (_: Exception) { null } }
        if (panelBmp == null || jobBmps.any { it == null } || sexBmps.any { it == null } ||
            highlightBmps.any { it == null }) {
            statusToast("原版创角素材不完整：需要 Prguse[55-59/73-78]")
            return
        }

        val scale = minOf(canvas.width / 800f, canvas.height / 600f)
        if (scale <= 0f) return
        fun px(v: Int) = (v * scale).toInt()
        val slot = existing.size
        val panelX = if (slot == 1) 87 else 469
        val panelY = 63
        var selectedJob = 0
        var selectedSex = 0

        // Delphi paintCreatePreview: the empty character slot animates behind
        // the creation panel using ChrSel's selected idle sequence.
        val previewHandler = Handler(mainLooper)
        var previewFrame = 0
        val preview = ImageView(this).apply { scaleType = ImageView.ScaleType.FIT_XY }
        canvas.addView(preview)
        fun updateCreatePreview() {
            val bitmap = try {
                uiAssets?.chrSel(40 + selectedJob * 40 + selectedSex * 120 + previewFrame)
            } catch (_: Exception) { null } ?: return
            preview.setImageBitmap(bitmap)
            val position = characterSlotPosition(selectedJob, selectedSex, slot, true)
            preview.layoutParams = FrameLayout.LayoutParams(px(bitmap.width), px(bitmap.height),
                Gravity.TOP or Gravity.LEFT).apply {
                leftMargin = px(position.first); topMargin = px(position.second)
            }
        }
        updateCreatePreview()
        val previewAnimation = object : Runnable {
            override fun run() {
                if (preview.parent == null || isFinishing || isDestroyed) return
                previewFrame = (previewFrame + 1) % 16
                updateCreatePreview()
                previewHandler.postDelayed(this, 300L)
            }
        }
        previewHandler.postDelayed(previewAnimation, 300L)

        // DCreateChr is an overlay on TSelectChrScene, positioned by the empty slot.
        val overlay = FrameLayout(this)
        canvas.addView(overlay, FrameLayout.LayoutParams(-1, -1))
        overlay.addView(ImageView(this).apply {
            setImageBitmap(panelBmp)
            scaleType = ImageView.ScaleType.FIT_XY
        }, FrameLayout.LayoutParams(px(panelBmp.width), px(panelBmp.height),
            Gravity.TOP or Gravity.LEFT).apply {
            leftMargin = px(panelX); topMargin = px(panelY)
        })

        val name = EditText(this).apply {
            setTextColor(Color.WHITE)
            setHintTextColor(Color.GRAY)
            textSize = 10f
            setSingleLine(true)
            filters = arrayOf(android.text.InputFilter.LengthFilter(14))
            setPadding(0, 0, 0, 0)
            setBackgroundColor(Color.TRANSPARENT)
            imeOptions = android.view.inputmethod.EditorInfo.IME_ACTION_DONE
        }
        // Ten-year Delphi DCreateChr edit position, relative to the panel.
        overlay.addView(name, FrameLayout.LayoutParams(px(128), px(20),
            Gravity.TOP or Gravity.LEFT).apply {
            leftMargin = px(panelX + 62); topMargin = px(panelY + 104)
        })

        val jobHighlights = mutableListOf<ImageView>()
        val sexHighlights = mutableListOf<ImageView>()
        fun addChoice(base: android.graphics.Bitmap, highlight: android.graphics.Bitmap,
                      x: Int, y: Int, selected: Boolean, selectedList: MutableList<ImageView>,
                      selectedIndex: () -> Int, onSelect: () -> Unit) {
            val baseImage = ImageView(this).apply {
                setImageBitmap(base)
                scaleType = ImageView.ScaleType.FIT_XY
                visibility = View.GONE
                isClickable = false
            }
            val hiImage = ImageView(this).apply {
                setImageBitmap(highlight)
                scaleType = ImageView.ScaleType.FIT_XY
                visibility = if (selected) View.VISIBLE else View.GONE
                isClickable = false
            }
            overlay.addView(baseImage, FrameLayout.LayoutParams(px(base.width), px(base.height),
                Gravity.TOP or Gravity.LEFT).apply {
                leftMargin = px(panelX + x); topMargin = px(panelY + y)
            })
            overlay.addView(hiImage, FrameLayout.LayoutParams(px(highlight.width), px(highlight.height),
                Gravity.TOP or Gravity.LEFT).apply {
                leftMargin = px(panelX + x); topMargin = px(panelY + y)
            })
            selectedList.add(hiImage)
            val hit = View(this).apply {
                setBackgroundColor(Color.TRANSPARENT)
                isClickable = true
                setOnTouchListener { v, event ->
                    when (event.action) {
                        android.view.MotionEvent.ACTION_DOWN -> {
                            baseImage.visibility = View.VISIBLE
                            hiImage.visibility = View.GONE
                        }
                        android.view.MotionEvent.ACTION_UP -> {
                            baseImage.visibility = View.GONE
                            val inside = event.x >= 0f && event.y >= 0f &&
                                event.x < v.width && event.y < v.height
                            if (inside) onSelect()
                            else hiImage.visibility =
                                if (selectedList.indexOf(hiImage) == selectedIndex()) View.VISIBLE else View.GONE
                            return@setOnTouchListener true
                        }
                        android.view.MotionEvent.ACTION_CANCEL -> {
                            baseImage.visibility = View.GONE
                            hiImage.visibility =
                                if (selectedList.indexOf(hiImage) == selectedIndex()) View.VISIBLE else View.GONE
                        }
                    }
                    true
                }
            }
            overlay.addView(hit, FrameLayout.LayoutParams(px(base.width), px(base.height),
                Gravity.TOP or Gravity.LEFT).apply {
                leftMargin = px(panelX + x); topMargin = px(panelY + y)
            })
        }

        addChoice(jobBmps[0]!!, highlightBmps[0]!!, 47, 156, true, jobHighlights, { selectedJob }) {
            selectedJob = 0
            updateCreatePreview()
            jobHighlights.forEachIndexed { i, view -> view.visibility = if (i == 0) View.VISIBLE else View.GONE }
        }
        addChoice(jobBmps[1]!!, highlightBmps[1]!!, 92, 156, false, jobHighlights, { selectedJob }) {
            selectedJob = 1
            updateCreatePreview()
            jobHighlights.forEachIndexed { i, view -> view.visibility = if (i == 1) View.VISIBLE else View.GONE }
        }
        addChoice(jobBmps[2]!!, highlightBmps[2]!!, 137, 156, false, jobHighlights, { selectedJob }) {
            selectedJob = 2
            updateCreatePreview()
            jobHighlights.forEachIndexed { i, view -> view.visibility = if (i == 2) View.VISIBLE else View.GONE }
        }
        addChoice(sexBmps[0]!!, highlightBmps[3]!!, 92, 230, true, sexHighlights, { selectedSex }) {
            selectedSex = 0
            updateCreatePreview()
            sexHighlights.forEachIndexed { i, view -> view.visibility = if (i == 0) View.VISIBLE else View.GONE }
        }
        addChoice(sexBmps[1]!!, highlightBmps[4]!!, 137, 230, false, sexHighlights, { selectedSex }) {
            selectedSex = 1
            updateCreatePreview()
            sexHighlights.forEachIndexed { i, view -> view.visibility = if (i == 1) View.VISIBLE else View.GONE }
        }

        fun addHitArea(width: Int, height: Int, x: Int, y: Int, action: () -> Unit) {
            val hit = View(this).apply {
                setBackgroundColor(Color.TRANSPARENT)
                isClickable = true
                setOnTouchListener { v, event ->
                    when (event.action) {
                        android.view.MotionEvent.ACTION_UP -> {
                            val inside = event.x >= 0f && event.y >= 0f &&
                                event.x < v.width && event.y < v.height
                            if (inside) action()
                            return@setOnTouchListener true
                        }
                        android.view.MotionEvent.ACTION_DOWN,
                        android.view.MotionEvent.ACTION_CANCEL -> return@setOnTouchListener true
                    }
                    true
                }
            }
            overlay.addView(hit, FrameLayout.LayoutParams(px(width), px(height),
                Gravity.TOP or Gravity.LEFT).apply {
                leftMargin = px(panelX + x); topMargin = px(panelY + y)
            })
        }
        // Prguse[73] contains the button artwork; Delphi adds transparent hit rectangles.
        addHitArea(90, 29, 95, 359) {
            val characterName = name.text.toString().trim()
            if (characterName.isBlank()) {
                name.requestFocus()
                statusToast("请输入角色名称")
                return@addHitArea
            }
            val randomHair = java.util.Random().nextInt(5) + 1
            val input = getSystemService(INPUT_METHOD_SERVICE) as android.view.inputmethod.InputMethodManager
            input.hideSoftInputFromWindow(name.windowToken, 0)
            previewHandler.removeCallbacks(previewAnimation)
            canvas.removeView(preview)
            canvas.removeView(overlay)
            if (localMockSession) {
                val saved = loadLocalCharacters()
                if (saved.length() >= 2) {
                    statusToast("每个账号最多创建两个角色")
                    applyCharacterList(saved)
                    return@addHitArea
                }
                saved.put(JSONObject().put("name", characterName)
                    .put("job", selectedJob).put("sex", selectedSex)
                    .put("hair", randomHair).put("level", 1))
                persistLocalCharacters(saved)
                selectedName = characterName
                statusToast("模拟服务器：角色创建成功")
                applyCharacterList(saved)
            } else {
                connection.send("createCharacter", JSONObject()
                    .put("name", characterName)
                    .put("job", selectedJob)
                    .put("sex", selectedSex)
                    .put("hair", randomHair))
                status.text = "正在创建角色…"
            }
        }
        addHitArea(18, 20, 246, 30) {
            val input = getSystemService(INPUT_METHOD_SERVICE) as android.view.inputmethod.InputMethodManager
            input.hideSoftInputFromWindow(name.windowToken, 0)
            previewHandler.removeCallbacks(previewAnimation)
            canvas.removeView(preview)
            canvas.removeView(overlay)
        }
        name.requestFocus()
    }

    /** Original DDeletePanel: Prguse[360] plus Yes/No/Cancel button states. */
    private fun showDeleteConfirmDialog(parent: FrameLayout, characterName: String) {
        val assets = uiAssets ?: return
        val panel = try { assets.prgUse(360) } catch (_: Exception) { null }
        val yes = try { assets.prgUse(363) } catch (_: Exception) { null }
        val no = try { assets.prgUse(367) } catch (_: Exception) { null }
        val cancel = try { assets.prgUse(365) } catch (_: Exception) { null }
        if (panel == null || yes == null || no == null || cancel == null) {
            statusToast("原版删除确认素材缺失：Prguse[360/363/365/367]，未使用系统替代对话框")
            return
        }
        parent.post {
            val scale = minOf(parent.width / 800f, parent.height / 600f)
            if (scale <= 0f) return@post
            fun px(v: Int) = (v * scale).toInt()
            val frame = FrameLayout(this)
            parent.addView(frame, FrameLayout.LayoutParams(-1, -1))
            val canvas = FrameLayout(this)
            frame.addView(canvas, FrameLayout.LayoutParams(px(800), px(600), Gravity.CENTER))
            canvas.addView(View(this).apply {
                setBackgroundColor(Color.BLACK)
                alpha = 0.5f
            }, FrameLayout.LayoutParams(-1, -1))
            val panelX = (800 - panel.width) / 2
            val panelY = (600 - panel.height) / 2
            canvas.addView(ImageView(this).apply {
                setImageBitmap(panel)
                scaleType = ImageView.ScaleType.FIT_XY
            }, FrameLayout.LayoutParams(px(panel.width), px(panel.height),
                Gravity.TOP or Gravity.LEFT).apply {
                leftMargin = px(panelX); topMargin = px(panelY)
            })
            canvas.addView(TextView(this).apply {
                text = "确定删除角色 \"$characterName\"？"
                setTextColor(Color.WHITE)
                textSize = 13f * scale
                gravity = Gravity.CENTER_VERTICAL
                setShadowLayer(1.5f * scale, scale, scale, Color.BLACK)
            }, FrameLayout.LayoutParams(px(panel.width - 70), px(32),
                Gravity.TOP or Gravity.LEFT).apply {
                leftMargin = px(panelX + 39); topMargin = px(panelY + 38)
            })

            fun addModalButton(normal: android.graphics.Bitmap, pressed: android.graphics.Bitmap,
                               x: Int, onClick: () -> Unit) {
                val image = ImageView(this).apply {
                    setImageBitmap(normal)
                    scaleType = ImageView.ScaleType.FIT_XY
                }
                canvas.addView(image, FrameLayout.LayoutParams(px(normal.width), px(normal.height),
                    Gravity.TOP or Gravity.LEFT).apply {
                    leftMargin = px(panelX + x); topMargin = px(panelY + 126)
                })
                val hit = View(this).apply {
                    setBackgroundColor(Color.TRANSPARENT)
                    setOnTouchListener { v, event ->
                        when (event.action) {
                            android.view.MotionEvent.ACTION_DOWN -> image.setImageBitmap(pressed)
                            android.view.MotionEvent.ACTION_UP -> {
                                image.setImageBitmap(normal)
                                val inside = event.x >= 0f && event.y >= 0f &&
                                    event.x < v.width && event.y < v.height
                                if (inside) onClick()
                                return@setOnTouchListener true
                            }
                            android.view.MotionEvent.ACTION_CANCEL -> image.setImageBitmap(normal)
                        }
                        true
                    }
                }
                canvas.addView(hit, FrameLayout.LayoutParams(px(normal.width), px(normal.height),
                    Gravity.TOP or Gravity.LEFT).apply {
                    leftMargin = px(panelX + x); topMargin = px(panelY + 126)
                })
            }
            val yesPressed = try { assets.prgUse(364) } catch (_: Exception) { null }
            val noPressed = try { assets.prgUse(368) } catch (_: Exception) { null }
            val cancelPressed = try { assets.prgUse(366) } catch (_: Exception) { null }
            if (yesPressed == null || noPressed == null || cancelPressed == null) {
                parent.removeView(frame)
                statusToast("原版删除确认按钮按下状态素材缺失")
                return@post
            }
            addModalButton(yes, yesPressed, 104) {
                parent.removeView(frame)
                if (localMockSession) {
                    val saved = loadLocalCharacters()
                    val kept = JSONArray()
                    for (i in 0 until saved.length()) {
                        val item = saved.optJSONObject(i) ?: continue
                        if (item.optString("name") != characterName) kept.put(item)
                    }
                    persistLocalCharacters(kept)
                    selectedName = kept.optJSONObject(0)?.optString("name").orEmpty()
                    statusToast("模拟服务器：角色已删除")
                    applyCharacterList(kept)
                } else {
                    connection.send("deleteCharacter", JSONObject().put("name", characterName))
                    statusToast("正在删除角色…")
                    selectedName = ""
                }
            }
            addModalButton(no, noPressed, 214) { parent.removeView(frame) }
            addModalButton(cancel, cancelPressed, 324) { parent.removeView(frame) }
        }
    }

    /** Original DMsgDlg tall notice: Prguse[380] with Prguse[361/362] OK states. */
    private fun showNotice(lines: JSONArray, onAcknowledged: (() -> Unit)? = null) {
        val assets = uiAssets ?: return
        val panel = try { assets.prgUse(380) } catch (_: Exception) { null }
        val ok = try { assets.prgUse(361) } catch (_: Exception) { null }
        val okPressed = try { assets.prgUse(362) } catch (_: Exception) { null }
        val parent = loginCanvas
        if (panel == null || ok == null || okPressed == null || parent == null) {
            statusToast("原版公告对话框素材缺失：Prguse[380/361/362]，未使用系统替代对话框")
            return
        }
        val message = (0 until lines.length()).joinToString("\n") { lines.optString(it) }
            .ifBlank { "欢迎进入游戏" }
        parent.post {
            val scale = minOf(parent.width / 800f, parent.height / 600f)
            if (scale <= 0f) return@post
            fun px(v: Int) = (v * scale).toInt()
            val frame = FrameLayout(this)
            parent.addView(frame, FrameLayout.LayoutParams(-1, -1))
            val canvas = FrameLayout(this)
            frame.addView(canvas, FrameLayout.LayoutParams(px(800), px(600), Gravity.CENTER))
            canvas.addView(View(this).apply {
                setBackgroundColor(Color.BLACK)
                alpha = 0.5f
            }, FrameLayout.LayoutParams(-1, -1))
            val panelX = (800 - panel.width) / 2
            val panelY = (600 - panel.height) / 2
            canvas.addView(ImageView(this).apply {
                setImageBitmap(panel)
                scaleType = ImageView.ScaleType.FIT_XY
            }, FrameLayout.LayoutParams(px(panel.width), px(panel.height),
                Gravity.TOP or Gravity.LEFT).apply {
                leftMargin = px(panelX); topMargin = px(panelY)
            })
            canvas.addView(TextView(this).apply {
                text = message
                setTextColor(Color.WHITE)
                textSize = 12f * scale
                gravity = Gravity.TOP or Gravity.LEFT
                setLineSpacing(0f, 1f)
                setShadowLayer(1.5f * scale, scale, scale, Color.BLACK)
            }, FrameLayout.LayoutParams(px(panel.width - 46), px(panel.height - 82),
                Gravity.TOP or Gravity.LEFT).apply {
                leftMargin = px(panelX + 23); topMargin = px(panelY + 20)
            })
            val button = ImageView(this).apply {
                setImageBitmap(ok)
                scaleType = ImageView.ScaleType.FIT_XY
            }
            canvas.addView(button, FrameLayout.LayoutParams(px(ok.width), px(ok.height),
                Gravity.TOP or Gravity.LEFT).apply {
                leftMargin = px(panelX + 105); topMargin = px(panelY + 305)
            })
            val hit = View(this).apply {
                setBackgroundColor(Color.TRANSPARENT)
                setOnTouchListener { v, event ->
                    when (event.action) {
                        android.view.MotionEvent.ACTION_DOWN -> button.setImageBitmap(okPressed)
                        android.view.MotionEvent.ACTION_UP -> {
                            button.setImageBitmap(ok)
                            val inside = event.x >= 0f && event.y >= 0f &&
                                event.x < v.width && event.y < v.height
                            if (inside) {
                                parent.removeView(frame)
                                if (onAcknowledged != null) {
                                    onAcknowledged.invoke()
                                } else {
                                    connection.send("noticeOk", JSONObject().put("name", pendingName))
                                    status.text = "公告已确认，正在进入游戏…"
                                }
                            }
                            return@setOnTouchListener true
                        }
                        android.view.MotionEvent.ACTION_CANCEL -> button.setImageBitmap(ok)
                    }
                    true
                }
            }
            canvas.addView(hit, FrameLayout.LayoutParams(px(ok.width), px(ok.height),
                Gravity.TOP or Gravity.LEFT).apply {
                leftMargin = px(panelX + 105); topMargin = px(panelY + 305)
            })
        }
    }

    private fun showGame(snapshot: JSONObject) {
        base("东夷蛮荒", "服务端已返回游戏场景快照")
        val player = snapshot.optJSONObject("player") ?: JSONObject()
        val map = snapshot.optJSONObject("map") ?: JSONObject()
        val nearby = snapshot.optJSONArray("nearby") ?: JSONArray()
        val detail = TextView(this).apply {
            textSize = 16f; gravity = Gravity.CENTER; setTextColor(TEXT)
            text = "角色：" + player.optString("name", pendingName) +
                "\n地图：" + map.optString("name", "未知") +
                "\n坐标：" + player.optInt("x") + ", " + player.optInt("y") +
                "\n周围实体：" + nearby.length() +
                "\n\n通信流程已跑通；下一阶段接入原生地图与人物渲染。"
        }
        root.addView(detail, LinearLayout.LayoutParams(-1, dp(190)))
        val inspect = button("查看服务端场景数据")
        root.addView(inspect, row())
        inspect.setOnClickListener {
            AlertDialog.Builder(this).setTitle("enterGame 快照")
                .setMessage(snapshot.toString(2)).setPositiveButton("关闭", null).show()
        }
    }

    override fun onConnected() = runOnUiThread {
        connectedServerUrl = serverUrl
        status.text = "原版 TCP 已连接：$serverUrl"
        val action = pendingAction
        pendingAction = "idle"
        if (action != "idle") sendAccount(action)
    }

    override fun onMessage(message: JSONObject) = runOnUiThread {
        when (message.optString("type")) {
            "registerResult" -> {
                if (message.optBoolean("ok")) {
                    prefillAccountAfterLogin = account
                    showLogin()
                    statusToast("账号注册成功，请牢记账号和密码。")
                } else {
                    showRegisterDialog(pendingAccountPayload)
                    status.text = "注册失败：" + message.optString("error", "未知错误")
                }
            }
            "changePasswordResult" -> {
                showLogin()
                statusToast(if (message.optBoolean("ok")) "密码修改成功" else
                    "密码修改失败：" + message.optString("error", "未知错误"))
            }
            "loginResult" -> {
                if (message.optBoolean("ok")) {
                    status.text = "登录成功，正在加载官方选区…"
                    showServerSelection(message.optJSONArray("servers"))
                } else status.text = "登录失败：" + message.optString("error", "账号或密码错误")
            }
            "characterGateOpening" -> startLoginDoorAnimation()
            "characterList" -> {
                if (!serverChosen) { showServerSelection(); return@runOnUiThread }
                val roster = message.optJSONArray("characters") ?: JSONArray()
                if (!doorAnimationFinished) {
                    pendingCharacterList = roster
                    return@runOnUiThread
                }
                applyCharacterList(roster)
            }
            "characterListFailure" -> {
                val error = message.optString("error", "角色列表查询失败")
                connection.close()
                serverChosen = false
                showLogin()
                statusToast(error)
            }
            "createCharacterResult" -> {
                status.text = if (message.optBoolean("ok")) "创建成功，刷新列表…" else "创建失败：" + message.optString("error")
                connection.send("listCharacters")
            }
            "deleteCharacterResult" -> connection.send("listCharacters")
            "enterGameResult" -> if (!message.optBoolean("ok")) status.text = "进入游戏失败：" + message.optString("error")
            "notice" -> showNotice(message.optJSONArray("lines") ?: JSONArray())
            "enterGame" -> {
                stopCharacterAnimationLoop()
                // Server has acknowledged entry: hand off to the native resource-backed game viewport.
                val player = message.optJSONObject("player") ?: JSONObject()
                val map = message.optJSONObject("map") ?: JSONObject()
                val intent = android.content.Intent(this, Mir2GameActivity::class.java)
                    .putExtra("mir2.enterGame.snapshot", message.toString())
                    .putExtra("mir2.character.name", pendingName)
                    .putExtra("mir2.character.job", player.optInt("job", 0))
                    .putExtra("mir2.player.x", player.optInt("x", -1))
                    .putExtra("mir2.player.y", player.optInt("y", -1))
                    .putExtra("mir2.player.direction", player.optInt("direction", 4))
                    .putExtra("mir2.player.dress", player.optInt("dress", 0))
                    .putExtra("mir2.player.hair", player.optInt("hair", 0))
                    .putExtra("mir2.player.weapon", player.optInt("weapon", 0))
                    .putExtra("mir2.player.sex", player.optInt("sex", 0))
                    .putExtra("mir2.map.name", map.optString("name"))
                startActivity(intent)
            }
            "systemMessage" -> status.text = message.optString("message")
        }
    }

    /** Original LoginScene.OpenLoginDoor: ChrSel[23..32], 10 frames at 300ms, then fade. */
    private fun startLoginDoorAnimation() {
        stopCharacterAnimationLoop()
        characterCanvas = null
        doorRunnable?.let { doorHandler.removeCallbacks(it) }
        doorAnimationFinished = false
        pendingCharacterList = null

        val assets = uiAssets
        val background = try { assets?.chrSel(22) } catch (_: Exception) { null }
        val doorFrames = (23..32).map { index ->
            try { assets?.chrSel(index) } catch (_: Exception) { null }
        }
        if (background == null || doorFrames.any { it == null }) {
            doorAnimationFinished = true
            connection.close()
            serverChosen = false
            showLogin()
            statusToast("原版开门动画素材缺失：需要 ChrSel[22..32]，未使用替代素材")
            return
        }

        val frame = FrameLayout(this).apply { setBackgroundColor(Color.BLACK) }
        setContentView(frame)
        frame.post {
            val scale = minOf(frame.width / 800f, frame.height / 600f)
            if (scale <= 0f) {
                doorAnimationFinished = true
                return@post
            }
            fun px(v: Int) = (v * scale).toInt()
            val canvas = FrameLayout(this)
            frame.addView(canvas, FrameLayout.LayoutParams(px(800), px(600), Gravity.CENTER))
            canvas.addView(ImageView(this).apply {
                setImageBitmap(background)
                scaleType = ImageView.ScaleType.FIT_XY
            }, FrameLayout.LayoutParams(px(800), px(600), Gravity.TOP or Gravity.LEFT))
            val door = ImageView(this).apply {
                setImageBitmap(doorFrames[0])
                scaleType = ImageView.ScaleType.FIT_XY
            }
            canvas.addView(door, FrameLayout.LayoutParams(px(doorFrames[0]!!.width), px(doorFrames[0]!!.height),
                Gravity.TOP or Gravity.LEFT).apply {
                leftMargin = px(152); topMargin = px(96)
            })

            var currentFrame = 0
            val animation = object : Runnable {
                override fun run() {
                    if (isFinishing || isDestroyed || door.parent == null) return
                    if (currentFrame < 9) {
                        currentFrame++
                        val bitmap = doorFrames[currentFrame]!!
                        door.setImageBitmap(bitmap)
                        door.layoutParams = FrameLayout.LayoutParams(px(bitmap.width), px(bitmap.height),
                            Gravity.TOP or Gravity.LEFT).apply {
                            leftMargin = px(152); topMargin = px(96)
                        }
                        doorHandler.postDelayed(this, 300L)
                    } else {
                        // Delphi global fade-out starts after the tenth 300ms door frame.
                        canvas.animate().alpha(0f).setDuration(300L).withEndAction {
                            doorAnimationFinished = true
                            val roster = pendingCharacterList
                            pendingCharacterList = null
                            if (roster != null) applyCharacterList(roster)
                        }.start()
                    }
                }
            }
            doorRunnable = animation
            doorHandler.postDelayed(animation, 300L)
        }
    }

    private fun applyCharacterList(roster: JSONArray) {
        characters = roster
        if ((0 until characters.length()).none { characters.optJSONObject(it)?.optString("name") == selectedName }) {
            val serverSelectedIndex = (0 until characters.length())
                .firstOrNull { characters.optJSONObject(it)?.optBoolean("selected") == true }
            selectedCharacterSlot = serverSelectedIndex
                ?: if (characters.length() > 0) 0 else -1
            selectedName = if (selectedCharacterSlot >= 0)
                characters.optJSONObject(selectedCharacterSlot)?.optString("name").orEmpty() else ""
        } else {
            selectedCharacterSlot = (0 until characters.length())
                .firstOrNull { characters.optJSONObject(it)?.optString("name") == selectedName } ?: -1
        }
        val now = android.os.SystemClock.uptimeMillis()
        for (slot in 0..1) {
            val valid = characters.optJSONObject(slot) != null
            characterVisuals[slot] = if (valid) CharacterVisualState(
                freezeState = slot != selectedCharacterSlot,
                animationTick = now,
                darkTick = now
            ) else null
        }
        characterEffectIndex = 0
        characterEffectTick = now
        showCharacters()
    }

    override fun onDisconnected(reason: String) = runOnUiThread {
        connectedServerUrl = ""
        status.text = "连接断开：" + reason
    }
    override fun onError(reason: String) = runOnUiThread {
        connectedServerUrl = ""
        status.text = "连接失败：" + reason + "；请检查服务器地址、端口及网络"
    }

    private fun serverStatusColor(statusCode: Int): Int = when (statusCode) {
        0 -> Color.rgb(64, 64, 64)
        1 -> Color.rgb(0, 255, 0)
        2 -> Color.rgb(0, 128, 0)
        3 -> Color.rgb(128, 0, 0)
        4 -> Color.rgb(255, 0, 0)
        else -> Color.rgb(255, 255, 0)
    }

    private fun serverDisplayLabel(name: String, statusCode: Int): String {
        val state = when (statusCode) {
            0 -> "维护"
            1 -> "正常"
            2 -> "流畅"
            3 -> "繁忙"
            4 -> "满员"
            else -> "未知"
        }
        return "$name（$state）"
    }

    private fun edit(hintText: String) = EditText(this).apply {
        hint = hintText; setHintTextColor(Color.GRAY); setTextColor(Color.WHITE)
        textSize = 15f; setSingleLine(true); setPadding(dp(12), 0, dp(12), 0)
        setBackgroundColor(Color.rgb(53, 45, 34))
    }
    private fun button(label: String) = Button(this).apply {
        text = label; textSize = 15f; setTextColor(TEXT); setBackgroundColor(Color.rgb(89, 64, 34))
    }
    private fun spinner(values: List<String>) = Spinner(this).apply {
        adapter = ArrayAdapter(this@Mir2LoginActivity, android.R.layout.simple_spinner_dropdown_item, values)
    }
    private fun row() = LinearLayout.LayoutParams(-1, dp(44)).apply { bottomMargin = dp(7) }
    private fun dp(v: Int) = (v * resources.displayMetrics.density).toInt()

    override fun onDestroy() {
        stopCharacterAnimationLoop()
        doorRunnable?.let { doorHandler.removeCallbacks(it) }
        if (::connection.isInitialized) connection.close()
        Mir2GameSession.attach(null)
        Mir2GameSession.reset()
        super.onDestroy()
    }
}
