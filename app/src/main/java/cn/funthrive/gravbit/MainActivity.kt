package cn.funthrive.gravbit

import kotlinx.coroutines.launch

import android.app.DownloadManager
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.core.content.ContextCompat
import cn.funthrive.gravbit.chat.AppChat
import cn.funthrive.gravbit.data.CookieStore
import cn.funthrive.gravbit.data.SettingsStore
import cn.funthrive.gravbit.net.Http
import cn.funthrive.gravbit.net.Updater
import cn.funthrive.gravbit.ui.AppRoot
import cn.funthrive.gravbit.ui.Session
import cn.funthrive.gravbit.ui.theme.GravbitTheme
import java.io.File

/** Gravbit 家人版（原生 Compose）：单 Activity；服务器地址编译期固定（Http.BASE） */
class MainActivity : ComponentActivity() {

    // 系统下载结束时通知更新器刷新状态，安装仍由用户点击。
    private val downloadReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent) {
            val id = intent.getLongExtra(DownloadManager.EXTRA_DOWNLOAD_ID, -1)
            Updater.onDownloadComplete(id)
        }
    }

    private val versionName: String
        get() = try {
            packageManager.getPackageInfo(packageName, 0).versionName ?: "?"
        } catch (_: Exception) {
            "?"
        }

    override fun onStart() {
        super.onStart()
        LifecycleGrace.onForeground()
        cn.funthrive.gravbit.net.Presence.onVisible()
        // R24（令 #024-A）：启动 + 回前台拉公告（BYOK/未登录零请求，失败静默）
        cn.funthrive.gravbit.net.Notices.refresh(this)
        // R25（令 #026-B）：回前台刷新今日/余额胶囊
        cn.funthrive.gravbit.ui.BalanceCaps.refresh()
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        // targetSdk 35 强制 edge-to-edge：insets 由各屏自行消化（登录页 systemBars/imePadding，主界面 Scaffold）
        enableEdgeToEdge()
        super.onCreate(savedInstanceState)
        // #107：所有隐藏取证/自测 extra 只在 debug 构建生效；release 包忽略旧 extra。
        val debugHooks = BuildConfig.DEBUG
        if (debugHooks) {
            cn.funthrive.gravbit.ui.DebugFaults.failUpload =
                intent?.getBooleanExtra("force-upload-fail", false) == true
            val b64 = intent?.getStringExtra("input-prefill")
                ?: intent?.getStringExtra("input-prefill-file")?.let { p ->
                    runCatching { java.io.File(p).readText().trim() }.getOrNull()
                }
            b64?.let {
                runCatching {
                    cn.funthrive.gravbit.ui.ComposerPrefill.text =
                        String(android.util.Base64.decode(it, android.util.Base64.DEFAULT), Charsets.UTF_8)
                }
            }
        }
        Http.clientVersion = versionName
        // 顺序要求：ByokStore 必须先于 Session.init——boot() 依 mode 决定入口页（重启免 gate）；
        // R38（#050-①）：AppChat/SettingsStore 必须先于 Session.init，否则 validate 异步返回时
        // switchAccount/switchScope 会踩 lateinit（离线启动实测崩溃）
        cn.funthrive.gravbit.data.ByokStore.init(this)
        AppChat.init(filesDir)
        SettingsStore.init(this)
        cn.funthrive.gravbit.data.ComposerStore.init(this)
        cn.funthrive.gravbit.net.Sync.initSettingsPrefs(this)
        cn.funthrive.gravbit.net.Notices.init(this)
        Updater.init(this)
        // 主线程预热更新弹窗的 Compose 状态，避免后台检查先触碰导致快照读崩溃
        cn.funthrive.gravbit.ui.UpdaterPrompt.warmUp()
        // Cookie 持久化文件在 App 私有目录（allowBackup=false，不进云备份；进程内单例，旋转/重建复用）
        Session.init(CookieStore(File(filesDir, "cookies.dat")), this)
        // 本地更新 mock（仅 debug 显式 extra）
        if (debugHooks) intent?.getStringExtra("stable-json")?.let { Updater.debugStableJson = it }
        // 冷启动恢复下载中/待安装状态
        if (Updater.downloadState != Updater.DownloadState.Idle) {
            cn.funthrive.gravbit.ui.UpdaterPrompt.maybeShow()
        }
        // 同步 v2 turns 解析自测钩子（隐藏；仅显式 extra）
        if (debugHooks && intent?.getBooleanExtra("sync-turns-selftest", false) == true) {
            val sample = """{"title":"Native attachments","pinned":true,"turns":[{"role":"user","text":"[图片]","at":"2026-11-22T04:00:00Z","content":[{"type":"text","text":"look"},{"type":"image","source":{"type":"file","file_id":"f1"},"name":"a.jpg","mime":"image/jpeg","size":12}],"attachments":[{"type":"image","file_id":"f1","name":"a.jpg","mime":"image/jpeg","size":12},{"type":"image","file_id":"f2","name":"a.jpg","mime":"image/jpeg","size":12}]},{"role":"assistant","text":"partial","at":"2026-11-22T04:00:01Z","stopped":true}]}"""
            android.util.Log.d("GravbitSync", "turns selftest " + cn.funthrive.gravbit.net.Sync.debugParseConversation(sample))
        }
        // 邀请 link 形状解析自测（隐藏；仅显式 extra）
        if (debugHooks && intent?.getBooleanExtra("invite-parse-selftest", false) == true) {
            android.util.Log.d(
                "GravbitInvite",
                "invite parse selftest " + cn.funthrive.gravbit.net.Api.selftestInviteParse(),
            )
        }
        // 同步墓碑双库自测（隐藏；仅显式 extra）
        if (debugHooks && intent?.getBooleanExtra("sync-delete-selftest", false) == true) {
            android.util.Log.d(
                "GravbitSync",
                "delete selftest " + cn.funthrive.gravbit.net.Sync.selftestTombstones(this),
            )
        }
        // 更新可视化/DownloadManager 自测钩子（隐藏；仅显式 extra）
        if (debugHooks && intent?.getBooleanExtra("updater-enqueue-selftest", false) == true) {
            android.os.Handler(mainLooper).postDelayed({
                android.util.Log.d("GravbitUpd", "selftest " + Updater.debugEnqueueVisibility(applicationContext))
            }, 1200)
        }
        // 启动静默检查更新（UPDATE-UX：不弹任何提示，只在头像红点/用户页体现；BYOK 零 gate 跳过）
        if (!cn.funthrive.gravbit.data.ByokStore.isByok && Session.cookies.hasSession()) {
            Updater.check(this, silent = true) { _ ->
                // 有更新或已有下载中/待安装状态都恢复弹窗
                cn.funthrive.gravbit.ui.UpdaterPrompt.maybeShow()
            }
        }
        try {
            ContextCompat.registerReceiver(
                this, downloadReceiver, IntentFilter(DownloadManager.ACTION_DOWNLOAD_COMPLETE),
                ContextCompat.RECEIVER_EXPORTED,
            )
        } catch (_: Exception) {
        }
        val iconPreview = debugHooks && intent?.getBooleanExtra("preview-icons", false) == true
        // 拥挤提示取证钩子（隐藏开关，正常启动无效果）：模拟 gate error.notice
        if (debugHooks && intent?.getBooleanExtra("busy-preview", false) == true) {
            android.os.Handler(mainLooper).postDelayed({
                if (Session.booted) {
                    Session.navigate(cn.funthrive.gravbit.ui.Screen.Home)
                    if (AppChat.activeSession() == null) AppChat.newSession()
                    val notice = if (intent.getBooleanExtra("busy-no-notice", false)) {
                        null
                    } else {
                        cn.funthrive.gravbit.chat.ErrorNotice(
                            color = intent.getStringExtra("busy-color")
                                ?: intent.getStringExtra("busy-tone")
                                ?: "gray",
                            closePill = if (intent.hasExtra("busy-close-pill")) {
                                intent.getBooleanExtra("busy-close-pill", false)
                            } else {
                                intent.getBooleanExtra("busy-dismissible", false)
                            },
                        )
                    }
                    AppChat.lastError = cn.funthrive.gravbit.chat.ChatError(
                        code = "SERVER_BUSY",
                        message = intent.getStringExtra("busy-message").orEmpty(),
                        notice = notice,
                    )
                }
            }, 1500)
        }
        // 支付宝在线充值取证钩子（隐藏；admin #069 未上线时验证 UI 链路）
        val alipayPreview = debugHooks && intent?.getBooleanExtra("alipay-preview", false) == true
        cn.funthrive.gravbit.net.RechargePreview.enabled = alipayPreview
        cn.funthrive.gravbit.net.RechargePreview.forceOffline =
            debugHooks && intent?.getBooleanExtra("alipay-offline", false) == true
        if (alipayPreview) {
            cn.funthrive.gravbit.net.RechargePreview.failCreate = intent?.getBooleanExtra("alipay-fail", false) == true
            cn.funthrive.gravbit.net.RechargePreview.paidAfterMs = intent?.getLongExtra("alipay-paid-ms", 6_000L) ?: 6_000L
            cn.funthrive.gravbit.net.RechargePreview.reset()
            android.os.Handler(mainLooper).postDelayed({
                if (Session.booted) Session.navigate(cn.funthrive.gravbit.ui.Screen.Account)
            }, 1500)
        }
        // R53 注册倒计时重置取证钩子（隐藏；仅显式 extra）
        if (debugHooks && intent?.getBooleanExtra("register-preview", false) == true) {
            cn.funthrive.gravbit.ui.RegisterPreview.enabled = true
            cn.funthrive.gravbit.ui.RegisterPreview.email =
                intent.getStringExtra("register-email") ?: "new@example.com"
            cn.funthrive.gravbit.ui.RegisterPreview.sentEmail =
                intent.getStringExtra("register-sent-email") ?: "old@example.com"
            cn.funthrive.gravbit.ui.RegisterPreview.emailCode =
                intent.getStringExtra("register-code") ?: "123456"
            cn.funthrive.gravbit.ui.RegisterPreview.cooldown =
                intent.getIntExtra("register-cooldown", 50)
            val age = intent.getLongExtra("register-age-ms", 30_000L)
            cn.funthrive.gravbit.ui.RegisterPreview.sentAt = System.currentTimeMillis() - age
            android.os.Handler(mainLooper).postDelayed({
                if (Session.booted) Session.navigate(cn.funthrive.gravbit.ui.Screen.Register)
            }, 1500)
        }
        // 公式四定界符取证钩子（隐藏，正常启动无效果）
        if (debugHooks && intent?.getBooleanExtra("math-preview", false) == true) {
            android.os.Handler(mainLooper).postDelayed({
                if (Session.booted) {
                    val id = AppChat.newSession()
                    val session = AppChat.activeSession()
                    if (session != null) {
                        val now = cn.funthrive.gravbit.chat.Archive.nowIso()
                        val user = cn.funthrive.gravbit.chat.ChatMessage(
                            id = session.nextMessageId(), parentId = null,
                            role = cn.funthrive.gravbit.chat.Role.USER,
                            status = cn.funthrive.gravbit.chat.MsgStatus.FINISHED,
                            thinkingEnabled = false, searchEnabled = false,
                            accumulatedTokenUsage = 0L, insertedAt = now,
                            fragments = java.util.concurrent.CopyOnWriteArrayList(
                                listOf(cn.funthrive.gravbit.chat.Fragment.Request("公式预览", mutableListOf()))
                            ),
                        )
                        val text = "行内 " + "\$" + "x^2" + "\$" + " 与 " + "\\(" + "a+b" + "\\)" + "。\n\n" +
                            "块级：\n" +
                            "\\[" + "\\lim_{x\\to0}\\frac{e^x-1-x}{x^2}" + "\\]" + "\n\n" +
                            "\$\$" + "\\int_0^1 x^2 dx=\\frac{1}{3}" + "\$\$" + "\n\n结束。"
                        session.messages.add(user)
                        val asst = cn.funthrive.gravbit.chat.ChatMessage(
                            id = session.nextMessageId(), parentId = user.id,
                            role = cn.funthrive.gravbit.chat.Role.ASSISTANT,
                            status = cn.funthrive.gravbit.chat.MsgStatus.FINISHED,
                            thinkingEnabled = false, searchEnabled = false,
                            accumulatedTokenUsage = 0L, insertedAt = now,
                            fragments = java.util.concurrent.CopyOnWriteArrayList(
                                listOf(cn.funthrive.gravbit.chat.Fragment.Response(text))
                            ),
                        )
                        session.messages.add(asst)
                        session.title = "公式预览"
                        session.updatedAt = now
                        AppChat.storeForSync().save(session)
                        AppChat.reloadSessions()
                        AppChat.open(id)
                        Session.navigate(cn.funthrive.gravbit.ui.Screen.Home)
                    }
                }
            }, 1500)
        }
        // 全局更新对话框取证钩子（隐藏；构造一条假更新，不请求 gate）
        if (debugHooks && intent?.getBooleanExtra("update-preview", false) == true) {
            android.os.Handler(mainLooper).postDelayed({
                Updater.hasUpdate = true
                Updater.remoteVersionCode = 6L
                Updater.remoteVersionName = "1.3.2"
                Updater.remoteNotes = "修复更新下载 visibility；全局更新入口与账户页样式统一"
                cn.funthrive.gravbit.ui.UpdaterPrompt.show()
            }, 2500)
        }
        // 账户页样式取证钩子（隐藏；假 me/余额，不请求 gate）
        if (debugHooks && intent?.getBooleanExtra("account-preview", false) == true) {
            cn.funthrive.gravbit.ui.AccountPreview.enabled = true
            android.os.Handler(mainLooper).postDelayed({
                if (Session.booted) {
                    Session.me = cn.funthrive.gravbit.net.Api.Me(
                        id = "u_preview",
                        email = "family@example.com",
                        role = "user",
                        balanceMicro = 50_000_000L,
                        createdAt = "",
                        nickname = "家人",
                        avatarUrl = "",
                        payRef = "GBPREVIEW",
                    )
                    Session.navigate(cn.funthrive.gravbit.ui.Screen.Account)
                }
            }, 6000)
        }
        // 流式滚动取证钩子（隐藏；本地模拟长文本，不请求 gate）
        if (debugHooks && intent?.getBooleanExtra("stream-preview", false) == true) {
            android.os.Handler(mainLooper).postDelayed({
                if (Session.booted) {
                    AppChat.newSession()
                    AppChat.debugStreamPreview()
                    Session.navigate(cn.funthrive.gravbit.ui.Screen.Home)
                }
            }, 3000)
        }
        // R9-7 自测钩子②：导入 filesDir/import_test.zip（官方样本验证用）
        if (debugHooks && intent?.getBooleanExtra("history-import-selftest", false) == true) {
            cn.funthrive.gravbit.chat.AppChat.ioScope.launch(kotlinx.coroutines.Dispatchers.IO) {
                try {
                    val f = java.io.File(filesDir, "import_test.zip")
                    val res = f.inputStream().use {
                        cn.funthrive.gravbit.chat.HistoryArchive.importZip(it, cn.funthrive.gravbit.chat.AppChat.storeForSync())
                    }
                    android.util.Log.d("GravbitHist", "import-official added=" + res.addedSessions + " merged=" + res.mergedMessages + " skipped=" + res.skipped)
                } catch (e: Exception) {
                    android.util.Log.e("GravbitHist", "import-official fail", e)
                }
            }
        }
        // R9-7 自测钩子（自动化取证用）：导出当前会话→回环导入→logcat 报数
        if (debugHooks && intent?.getBooleanExtra("history-selftest", false) == true) {
            cn.funthrive.gravbit.chat.AppChat.ioScope.launch(kotlinx.coroutines.Dispatchers.IO) {
                try {
                    val f = cn.funthrive.gravbit.chat.HistoryArchive.exportZip(
                        java.io.File(cacheDir, "exports"),
                        cn.funthrive.gravbit.chat.AppChat.sessions,
                    )
                    val res = f.inputStream().use {
                        cn.funthrive.gravbit.chat.HistoryArchive.importZip(it, cn.funthrive.gravbit.chat.AppChat.storeForSync())
                    }
                    android.util.Log.d("GravbitHist", "selftest export=" + f.name + " added=" + res.addedSessions + " merged=" + res.mergedMessages + " skipped=" + res.skipped)
                } catch (e: Exception) {
                    android.util.Log.e("GravbitHist", "selftest fail", e)
                }
            }
        }
        // R20 自测钩子：图片预处理（长图切分 / 普通图 2048 压缩）——读 filesDir/imgprep_*.png
        if (debugHooks && intent?.getBooleanExtra("imgprep-selftest", false) == true) {
            cn.funthrive.gravbit.chat.AppChat.ioScope.launch(kotlinx.coroutines.Dispatchers.IO) {
                for (name in listOf("imgprep_long.png", "imgprep_photo.png", "imgprep_wide.png")) {
                    try {
                        val f = java.io.File(filesDir, name)
                        if (!f.exists()) {
                            android.util.Log.e("GravbitImgPrep", "selftest missing $name")
                            continue
                        }
                        val uri = android.net.Uri.fromFile(f)
                        val batch = cn.funthrive.gravbit.chat.ImagePrep.prepareBatch(this@MainActivity, uri, 1)
                        val dims = batch.mapIndexed { i, p ->
                            val o = android.graphics.BitmapFactory.Options().apply { inJustDecodeBounds = true }
                            android.graphics.BitmapFactory.decodeByteArray(p.bytes, 0, p.bytes.size, o)
                            "" + i + ":" + o.outWidth + "x" + o.outHeight + "/" + p.bytes.size
                        }
                        android.util.Log.d(
                            "GravbitImgPrep",
                            "selftest " + name + " slices=" + batch.size + " mime=" + batch.first().mime + " dims=" + dims.joinToString(";"),
                        )
                    } catch (e: Exception) {
                        android.util.Log.e("GravbitImgPrep", "selftest $name fail", e)
                    }
                }
            }
        }
        // R22 自测钩子：导入→push-chunk→清本地→全量拉回（模拟新设备）
        if (debugHooks && intent?.getBooleanExtra("sync-push-selftest", false) == true) {
            cn.funthrive.gravbit.chat.AppChat.ioScope.launch(kotlinx.coroutines.Dispatchers.IO) {
                try {
                    val store = cn.funthrive.gravbit.chat.AppChat.storeForSync()
                    val f = java.io.File(filesDir, "import_test.zip")
                    val res = f.inputStream().use { cn.funthrive.gravbit.chat.HistoryArchive.importZip(it, store) }
                    android.util.Log.d("GravbitSync", "selftest import added=" + res.addedSessions + " merged=" + res.mergedMessages + " changed=" + res.changedIds)
                    val pr = cn.funthrive.gravbit.net.Sync.pushSessions(store, res.changedIds)
                    android.util.Log.d("GravbitSync", "selftest push pushed=" + pr.pushed + " failed=" + pr.failed)
                    runOnUiThread { cn.funthrive.gravbit.chat.AppChat.reloadSessions() }
                    store.deleteAll()
                    runOnUiThread { cn.funthrive.gravbit.chat.AppChat.reloadSessions() }
                    android.util.Log.d("GravbitSync", "selftest local-cleared (new-device simulation)")
                    val pull = cn.funthrive.gravbit.net.Sync.syncOnce(store)
                    val ids = store.list().map { it.id }
                    android.util.Log.d(
                        "GravbitSync",
                        "selftest pull=$pull sessions=" + ids.size + " containsTarget=" + ids.contains("r22push01") + " ids=" + ids,
                    )
                } catch (e: Exception) {
                    android.util.Log.e("GravbitSync", "selftest fail", e)
                }
            }
        }
        // R23 自测钩子：presence 两态 + 更新源两分支计时
        if (debugHooks && intent?.getBooleanExtra("presence-update-selftest", false) == true) {
            cn.funthrive.gravbit.chat.AppChat.ioScope.launch(kotlinx.coroutines.Dispatchers.IO) {
                try {
                    android.util.Log.d("GravbitPresence", "selftest begin")
                    cn.funthrive.gravbit.net.Presence.debugPost("idle")
                    cn.funthrive.gravbit.net.Presence.debugPost("chatting")
                    val a = cn.funthrive.gravbit.net.Updater.probeForTest(
                        cn.funthrive.gravbit.net.Updater.CAMPUS_DEFAULT,
                        cn.funthrive.gravbit.net.Updater.PUBLIC_DEFAULT,
                    )
                    android.util.Log.d("GravbitUpd", "selftest branchA chosen=" + a.first + " ms=" + a.second)
                    val b = cn.funthrive.gravbit.net.Updater.probeForTest(
                        "http://192.0.2.1/dl/gravbit/gravbit.apk",
                        cn.funthrive.gravbit.net.Updater.PUBLIC_DEFAULT,
                    )
                    android.util.Log.d("GravbitUpd", "selftest branchB chosen=" + b.first + " ms=" + b.second)
                    // branchC：可达源（stand-in 可访问 URL）→应选 campus 分支
                    val c = cn.funthrive.gravbit.net.Updater.probeForTest(
                        "https://chatbot.gravbit.invalid/dl/gravbit",
                        cn.funthrive.gravbit.net.Updater.PUBLIC_DEFAULT,
                    )
                    android.util.Log.d("GravbitUpd", "selftest branchC chosen=" + c.first + " ms=" + c.second)
                } catch (e: Exception) {
                    android.util.Log.e("GravbitPresence", "selftest fail", e)
                }
            }
        }
        // R24 自测钩子：公告拉取（debugFetch 摘要 + enqueue 弹窗）
        if (debugHooks && intent?.getBooleanExtra("notices-selftest", false) == true) {
            cn.funthrive.gravbit.chat.AppChat.ioScope.launch(kotlinx.coroutines.Dispatchers.IO) {
                try {
                    cn.funthrive.gravbit.net.Notices.debugFetch()
                    cn.funthrive.gravbit.net.Notices.refresh(this@MainActivity)
                } catch (e: Exception) {
                    android.util.Log.e("GravbitNotices", "selftest fail", e)
                }
            }
        }
        // R24 自测钩子：取首条未读→ack→回读（证明 per-user 一次性）
        if (debugHooks && intent?.getBooleanExtra("notices-ack-selftest", false) == true) {
            cn.funthrive.gravbit.chat.AppChat.ioScope.launch(kotlinx.coroutines.Dispatchers.IO) {
                try {
                    cn.funthrive.gravbit.net.Notices.debugAckFirstAndRefetch()
                } catch (e: Exception) {
                    android.util.Log.e("GravbitNotices", "selftest-ack fail", e)
                }
            }
        }
        // R24 自测钩子：本地预览弹窗（仅 debug；不请求/不 ack，用于版式取证）
        if (debugHooks && intent?.getBooleanExtra("notices-preview", false) == true &&
            (applicationInfo.flags and android.content.pm.ApplicationInfo.FLAG_DEBUGGABLE) != 0
        ) {
            cn.funthrive.gravbit.net.Notices.debugPreview()
        }
        setContent {
            // 外观三态：跟随系统/浅色/深色（设置里切换，重启即时生效于组合）
            val darkTheme = when (SettingsStore.themePreference) {
                "dark" -> true
                "light" -> false
                else -> isSystemInDarkTheme()
            }
            GravbitTheme(darkTheme = darkTheme) {
                if (iconPreview) {
                    cn.funthrive.gravbit.ui.IconPreviewScreen()
                } else {
                    AppRoot()
                }
            }
        }
    }

    override fun onResume() {
        super.onResume()
        // 回前台拉一次远端（M5 只拉不推）；启动 30s 循环（syncOnce 内部自判登录/开关/单飞）
        if (Session.booted && !cn.funthrive.gravbit.data.ByokStore.isByok && Session.cookies.hasSession()) {
            AppChat.syncSoon()
            AppChat.startSyncLoop()
            // 回前台复查更新：发现即弹全局对话框（不再要求进账户页）
            cn.funthrive.gravbit.net.Updater.check(this, silent = true) { outcome ->
                if (outcome == cn.funthrive.gravbit.net.Updater.CheckOutcome.UPDATE) {
                    cn.funthrive.gravbit.ui.UpdaterPrompt.maybeShow()
                }
            }
        }
    }

    override fun onStop() {
        super.onStop()
        // #107：不立即停 presence/持久化；45s 内回前台由 LifecycleGrace 取消，超时才静默收尾。
        LifecycleGrace.onBackground()
    }

    override fun onDestroy() {
        try {
            unregisterReceiver(downloadReceiver)
        } catch (_: Exception) {
        }
        super.onDestroy()
    }
}
