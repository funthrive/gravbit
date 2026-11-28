package cn.funthrive.gravbit.chat

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import cn.funthrive.gravbit.data.ByokStore
import cn.funthrive.gravbit.data.ComposerStore
import cn.funthrive.gravbit.data.SessionStore
import cn.funthrive.gravbit.net.Http
import cn.funthrive.gravbit.net.Sync
import kotlinx.coroutines.Job
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

/**
 * 聊天状态层：会话列表/当前会话/流式任务，落盘节流 500ms。
 * 流式错误（402 余额不足/401 过期）暴露给 UI 横幅处理。
 */
object AppChat {

    val ioScope = CoroutineScope(Dispatchers.IO + SupervisorJob())

    @Volatile
    lateinit var store: SessionStore
        private set

    var sessions by mutableStateOf<List<ChatSession>>(emptyList())
        private set
    var activeId by mutableStateOf<String?>(null)
    var accountScope by mutableStateOf("guest")
        private set
    var streamingId by mutableStateOf<String?>(null)
        private set
    var recoveringAnswer by mutableStateOf(false)
        private set
    var lastError by mutableStateOf<ChatError?>(null)

    private var job: Job? = null
    private var streamOwner: Any? = null
    private var lastSaveAt = 0L
    private var lastRefreshAt = 0L
    private val shareImportMutex = Mutex()
    private val accountStoreLock = Any()

    private lateinit var rootDir: java.io.File

    fun init(filesDir: java.io.File) {
        if (this::store.isInitialized) return
        rootDir = filesDir
        store = SessionStore(java.io.File(filesDir, "accounts/guest"))
        sessions = sortSessions(store.list())
        recoverInterrupted()
    }

    /** R32（#041-①）：历史按账号隔离——切换会话库（guest/byok/<uid>），旧库不串号 */
    fun switchAccount(scope: String): Unit = synchronized(accountStoreLock) {
        if (!this::rootDir.isInitialized) {
            android.util.Log.e("GravbitAcct", "switch before init ignored scope=$scope")
            return
        }
        if (scope == accountScope) return
        detachLocalStream()
        activeId = null
        ComposerStore.switchOwner(scope)
        accountScope = scope
        val target = java.io.File(rootDir, "accounts/$scope")
        // 兼容迁移：旧版全局 sessions 首次迁入真实账号
        if (scope != "guest" && scope != "byok") {
            val dst = java.io.File(target, "sessions")
            val legacy = java.io.File(rootDir, "sessions")
            if (legacy.exists()) {
                if (!dst.exists()) {
                    runCatching {
                        dst.mkdirs()
                        legacy.listFiles()?.forEach { f -> f.copyTo(java.io.File(dst, f.name), overwrite = true) }
                    }
                    android.util.Log.d("GravbitAcct", "migrate legacy sessions -> $scope")
                }
                // 旧全局目录只允许存在一次，任何情况下都删除，防止登出后复活
                runCatching { legacy.deleteRecursively() }
            }
        }
        store = SessionStore(target)
        sessions = sortSessions(store.list())
        recoverInterrupted()
        activeId = sessions.firstOrNull { pendingAnswer(it) != null }?.id
        android.util.Log.d("GravbitAcct", "switch scope=$scope sessions=${sessions.size}")
    }

    /** 老记录和自带 Key 的回答没有服务端请求 ID。保留已收内容。 */
    private fun recoverInterrupted() {
        if (streamingId != null) return
        var changed = 0
        for (s in sessions) {
            var dirty = false
            for (m in s.messages) {
                if (m.role == Role.ASSISTANT && m.status == MsgStatus.WIP && m.pendingRequestId == null) {
                    m.status = MsgStatus.INCOMPLETE
                    dirty = true
                    changed++
                }
            }
            if (dirty) store.save(s)
        }
        if (changed > 0) {
            sessions = sortSessions(sessions.toList())
            android.util.Log.d("GravbitChat", "recover interrupted assistants=$changed")
        }
    }

    /** 登出清理：删除该账号本地会话（服务器为准），内存清空 */
    fun clearAccount(scope: String): Unit = synchronized(accountStoreLock) {
        detachLocalStream()
        ComposerStore.clearOwner(scope)
        ComposerStore.switchOwner("guest")
        accountScope = "guest"
        runCatching { java.io.File(rootDir, "accounts/$scope/sessions").deleteRecursively() }
        runCatching { java.io.File(rootDir, "sessions").deleteRecursively() }
        store = SessionStore(java.io.File(rootDir, "accounts/guest"))
        sessions = emptyList()
        activeId = null
        android.util.Log.d("GravbitAcct", "clear scope=$scope")
    }

    /** 视觉批 Round 3：置顶优先，其余按更新时间（官方抽屉形态；pinned 已随归档 v3 字段持久化） */
    private fun sortSessions(list: List<ChatSession>): List<ChatSession> =
        list.sortedWith(compareByDescending<ChatSession> { it.pinned }.thenByDescending { Archive.parseIso(it.updatedAt) })

    /** 置顶/取消置顶（长按底部弹层入口）；platform 模式异步 push，其他设备按服务端 pinned 对齐 */
    fun setPinned(id: String, value: Boolean) {
        val s = sessions.firstOrNull { it.id == id } ?: return
        s.pinned = value
        s.updatedAt = Archive.nowIso()
        store.save(s)
        sessions = sortSessions(sessions)
        if (!cn.funthrive.gravbit.data.ByokStore.isByok && !Http.authCookie.isNullOrBlank()) {
            ioScope.launch { cn.funthrive.gravbit.net.Sync.pushSessions(store, listOf(id)) }
        }
    }

    /** 长按会话重命名；空标题回落“新对话”，platform 模式异步 push 标题 */
    fun rename(id: String, title: String) {
        val s = sessions.firstOrNull { it.id == id } ?: return
        val t = title.trim().take(80)
        s.title = t.ifBlank { null }
        s.updatedAt = Archive.nowIso()
        store.save(s)
        // 本地立即替换该行（不等待网络），再静默 push + 拉齐
        sessions = sortSessions(sessions.toList())
        if (!cn.funthrive.gravbit.data.ByokStore.isByok && !Http.authCookie.isNullOrBlank()) {
            ioScope.launch {
                runCatching { cn.funthrive.gravbit.net.Sync.pushSessions(store, listOf(id)) }
                runCatching { cn.funthrive.gravbit.net.Sync.syncOnce(store, force = true) }
                reloadSessions()
            }
        }
    }

    fun activeSession(): ChatSession? = sessions.firstOrNull { it.id == activeId }

    suspend fun importDeepSeekShare(rawUrl: String): ShareImportResult = shareImportMutex.withLock {
        if (streamingId != null) throw ShareImportException(ShareImportErrorKind.BUSY)
        val (source, byok, cookie) = synchronized(accountStoreLock) { Triple(store, ByokStore.isByok, Http.authCookie) }
        fun checkAccount() {
            if (store !== source || ByokStore.isByok != byok || (!byok && Http.authCookie != cookie)) {
                throw ShareImportException(ShareImportErrorKind.BUSY)
            }
        }
        val (imported, result) = withContext(Dispatchers.IO) {
            val (session, platformResult) = try {
                checkAccount()
                if (byok) {
                    ShareImport.fetch(rawUrl) to null
                } else {
                    val platform = ShareImport.requestPlatform(rawUrl, cookie)
                    checkAccount()
                    val confirmed = Sync.fetchSession(platform.sessionId, importCookie = checkNotNull(cookie))
                        ?: throw ShareImportException(ShareImportErrorKind.CLOUD_LOAD)
                    confirmed to platform.result
                }
            } catch (error: ShareImportException) {
                checkAccount()
                throw error
            }
            synchronized(accountStoreLock) {
                checkAccount()
                if (streamingId != null) throw ShareImportException(ShareImportErrorKind.BUSY)
                val local = ShareImport.persist(source, session)
                session to (platformResult ?: local)
            }
        }
        withContext(Dispatchers.Main) {
            synchronized(accountStoreLock) {
                checkAccount()
                reloadSessions()
                open(imported.id)
            }
        }
        result
    }

    /** #158：+ 只进入欢迎态，不落空会话；首条发送时才 newSession()。 */
    fun enterNewChat() {
        lastError = null
        activeId = null
    }

    fun newSession(): String {
        lastError = null
        val now = Archive.nowIso()
        val s = ChatSession(
            id = store.newId(),
            title = null,
            pinned = false,
            currentMessageId = 0L,
            insertedAt = now,
            updatedAt = now,
            messages = mutableListOf(),
        )
        store.save(s)
        sessions = sortSessions(listOf(s) + sessions)
        activeId = s.id
        return s.id
    }

    fun open(id: String) {
        // #137 F2：流式中允许切走查看其它会话，后台继续收流；发送仍被 streamingId 挡住。
        lastError = null
        activeId = id
    }

    fun delete(id: String) = synchronized(accountStoreLock) {
        if (streamingId == id) detachLocalStream()
        store.delete(id)
        sessions = sessions.filterNot { it.id == id }
        if (activeId == id) activeId = null
        // R31（#038-②）：本地删除写墓碑并通知服务端，防 30s pull 复活
        ioScope.launch { cn.funthrive.gravbit.net.Sync.deleteRemote(id) }
    }

    fun deleteAllLocal() = synchronized(accountStoreLock) {
        detachLocalStream()
        store.deleteAll()
        sessions = emptyList()
        activeId = null
    }

    /** 发送本轮提问；流式回答写回 session 并经 onUpdate 回调驱动 UI/落盘 */
    fun send(text: String, model: String, thinking: Boolean, search: Boolean, images: List<AttImage> = emptyList(), appendUser: Boolean = true, prefix: String? = null): Unit = synchronized(accountStoreLock) {
        if (streamingId != null || (text.isBlank() && images.none { it.state == "ready" })) return
        val s = activeSession() ?: newSession().let { activeSession() } ?: return
        val source = store
        val byok = ByokStore.isByok
        val cookie = if (byok) null else Http.authCookie?.takeIf { it.isNotBlank() }
        val requestId = cookie?.let { java.util.UUID.randomUUID().toString() }
        val owner = Any()
        streamOwner = owner
        lastError = null
        streamingId = s.id
        val task = ChatEngine.send(
            ioScope,
            s, text.trim(), model, thinking, search, images, appendUser, prefix, byok, cookie, requestId,
            cb = ChatEngine.Callbacks(
                onStart = {
                    synchronized(accountStoreLock) {
                        streamOwner === owner && source.save(s).also {
                            // 两条新消息入列后通知会话视图，流式增量仍只刷新对应的回答。
                            s.bumpRevision()
                            refresh(s)
                        }
                    }
                },
                onUpdate = {
                    synchronized(accountStoreLock) {
                        if (streamOwner === owner) {
                            persistThrottled(s)
                            refreshStreaming(s)
                        }
                    }
                },
                onDone = {
                    synchronized(accountStoreLock) {
                        if (streamOwner !== owner) return@synchronized
                        persistNow(s)
                        clearStreamState()
                        if (cookie != null && Http.authCookie == cookie) ioScope.launch { Sync.syncOnce(source) }
                    }
                },
                onDetached = {
                    synchronized(accountStoreLock) {
                        if (streamOwner !== owner) return@synchronized
                        persistNow(s)
                        clearStreamState()
                        recoverPendingAnswer()
                    }
                },
                onError = { status, code, message, notice ->
                    synchronized(accountStoreLock) {
                        if (streamOwner !== owner) return@synchronized
                        persistNow(s)
                        clearStreamState()
                        if (status == 401 && !byok && Http.authCookie == cookie) {
                            cn.funthrive.gravbit.ui.Session.handleAuthExpired()
                        } else {
                            val effectiveCode = if (status == 429 || status == 503) "SERVER_BUSY" else code
                            lastError = ChatError(
                                code = effectiveCode,
                                message = if (status == 401 && byok) "API Key 无效，请在自带 Key 模式更换" else message,
                                notice = notice,
                            )
                        }
                    }
                },
            ),
        )
        job = task
        task.start()
    }

    /** 隐藏取证：本地模拟长文本流式（无网络），验证发送留白/不追底/下箭头胶囊 */
    fun debugStreamPreview() {
        val s = activeSession() ?: return
        val now = Archive.nowIso()
        val userId = s.nextMessageId()
        val user = ChatMessage(
            id = userId, parentId = null, role = Role.USER,
            status = MsgStatus.FINISHED, thinkingEnabled = false, searchEnabled = false,
            accumulatedTokenUsage = 0L, insertedAt = now,
            fragments = java.util.concurrent.CopyOnWriteArrayList(
                listOf(Fragment.Request("流式滚动预览", mutableListOf()))
            ),
        )
        val asst = ChatMessage(
            id = userId + 1, parentId = user.id, role = Role.ASSISTANT,
            status = MsgStatus.WIP, thinkingEnabled = false, searchEnabled = false,
            accumulatedTokenUsage = 0L, insertedAt = now,
            fragments = java.util.concurrent.CopyOnWriteArrayList(listOf(Fragment.Response(""))),
        )
        s.messages.add(user)
        s.messages.add(asst)
        s.currentMessageId = asst.id
        s.updatedAt = now
        store.save(s)
        refresh(s)
        streamingId = s.id
        val body = buildString {
            append("流式滚动预览。")
            repeat(28) { append("这是第 ").append(it + 1).append(" 行，用于验证发送后消息置顶、下方留白、越界不追底与下箭头胶囊。\n") }
            append("生成完毕。")
        }
        job = ioScope.launch {
            val step = 6
            for (end in step..body.length step step) {
                delay(70)
                asst.fragments[0] = Fragment.Response(body.substring(0, end))
                asst.rev.intValue += 1
                persistThrottled(s)
                refresh(s)
            }
            asst.fragments[0] = Fragment.Response(body)
            asst.status = MsgStatus.FINISHED
            streamingId = null
            persistNow(s)
            refresh(s)
        }
    }

    /** R9-7 前置：重扫本地会话库（下拉刷新/BYOK 共用） */
    /** 下拉刷新用：暴露 store（仅 sync 调用） */
    fun storeForSync(): SessionStore = store

    fun reloadSessions() = synchronized(accountStoreLock) {
        if (!this::store.isInitialized) return@synchronized
        val live = sessions.firstOrNull { it.id == streamingId }
        val saved = store.list()
        sessions = sortSessions(if (live == null) saved else saved.filterNot { it.id == live.id } + live)
    }

    /** R9-4 编辑已发送用户消息：截断该条之后全部上下文→改写内容→重新发送（官方编辑语义=替换式；R9-修正2 支持附图） */
    fun editResend(msgId: Long, newText: String, images: List<AttImage> = emptyList()) {
        if (streamingId != null) return
        val s = activeSession() ?: return
        val idx = s.messages.indexOfFirst { it.id == msgId }
        if (idx < 0) return
        // R9-4 官方分支语义：旧 QA 对留档（切换器可回看），不硬删
        val userMsg = s.messages[idx]
        val oldQ = Archive.questionText(userMsg)
        val nextA = s.messages.getOrNull(idx + 1)
            ?.takeIf { it.role == Role.ASSISTANT }
            ?.let { Archive.replyText(it) } ?: ""
        userMsg.variants.add(QaVariant(oldQ, nextA))
        while (s.messages.size > idx + 1) s.messages.removeAt(s.messages.size - 1)
        val m = s.messages[idx]
        m.fragments.clear()
        m.fragments.add(Fragment.Request(newText, images.toMutableList()))
        m.status = MsgStatus.FINISHED
        s.updatedAt = Archive.nowIso()
        store.save(s)
        refresh(s)
        // A-01：#017 审计修复——复用被编辑的 user 消息，不再追加同文本新气泡
        send(newText, cn.funthrive.gravbit.data.SettingsStore.model, cn.funthrive.gravbit.data.SettingsStore.thinking, cn.funthrive.gravbit.data.SettingsStore.search, images, appendUser = false)
    }

    /** 重新生成：按 assistant 消息 id 操作（仅最后一条），旧回答入 variants 可回看 */
    fun regenerate(msgId: Long, model: String, thinking: Boolean, search: Boolean) {
        if (streamingId != null) return
        val s = activeSession() ?: return
        val idx = s.messages.indexOfFirst { it.id == msgId && it.role == Role.ASSISTANT }
        if (idx < 0) return
        // R38（#050-③）：只允许最后一条 assistant，避免误删更新回答
        if (s.messages.drop(idx + 1).any { it.role == Role.ASSISTANT }) return
        val userMsg = s.messages.getOrNull(idx - 1)?.takeIf { it.role == Role.USER } ?: return
        val question = Archive.questionText(userMsg)
        if (question.isBlank()) return
        val imgs = userMsg.fragments.filterIsInstance<Fragment.Request>().firstOrNull()?.images ?: emptyList()
        // 保留旧回答为分支变体（‹n/N› 可回看）
        val oldAnswer = s.messages[idx].let { m ->
            m.fragments.filterIsInstance<Fragment.Response>().joinToString("\n\n") { it.content }
        }
        userMsg.variants.add(QaVariant(question, oldAnswer))
        while (s.messages.size > idx) s.messages.removeAt(s.messages.size - 1)
        s.updatedAt = Archive.nowIso()
        // R44（#061）：对齐 demo——assistant prefix 预填续写，而非清空重发
        send(question, model, thinking, search, images = imgs, appendUser = false, prefix = oldAnswer)
    }

    fun stop() = synchronized(accountStoreLock) {
        val s = sessions.firstOrNull { it.id == streamingId } ?: return@synchronized
        val answer = s.messages.lastOrNull { it.role == Role.ASSISTANT && it.status == MsgStatus.WIP }
        answer?.stopRequested = true
        if (answer?.pendingRequestId != null) {
            persistNow(s)
            if (recoveringAnswer) return@synchronized
        } else if (answer != null) {
            answer.status = MsgStatus.INCOMPLETE
            persistNow(s)
        }
        detachLocalStream()
        recoverPendingAnswer()
    }

    private fun clearStreamState() {
        streamOwner = null
        job = null
        recoveringAnswer = false
        streamingId = null
    }

    private fun detachLocalStream() {
        val previous = job
        clearStreamState()
        previous?.cancel()
    }

    private fun pendingAnswer(s: ChatSession): ChatMessage? =
        s.messages.lastOrNull { it.role == Role.ASSISTANT && it.status == MsgStatus.WIP && it.pendingRequestId != null }

    private fun recoverPendingAnswer(): Unit = synchronized(accountStoreLock) {
        if (streamingId != null || ByokStore.isByok || !Sync.canReadAccountHistory) return
        if (Http.authCookie.isNullOrBlank() || accountScope == "guest" || accountScope == "byok") return
        val s = sessions.firstOrNull { pendingAnswer(it) != null } ?: return
        val answer = pendingAnswer(s) ?: return
        val requestId = answer.pendingRequestId ?: return
        val owner = Any()
        val source = store
        streamOwner = owner
        recoveringAnswer = true
        streamingId = s.id
        job = ioScope.launch {
            var missingSince: Long? = null
            var stopSent = false
            while (true) {
                val cookie = synchronized(accountStoreLock) {
                    if (streamOwner !== owner || !Sync.canReadAccountHistory || ByokStore.isByok) null
                    else Http.authCookie
                }
                if (cookie.isNullOrBlank()) {
                    synchronized(accountStoreLock) { if (streamOwner === owner) clearStreamState() }
                    return@launch
                }

                val result = ChatStreamRecovery.fetch(s.id, requestId, cookie)
                val shouldStop = synchronized(accountStoreLock) {
                    streamOwner === owner && cookie == Http.authCookie && Sync.canReadAccountHistory &&
                        !ByokStore.isByok && answer.stopRequested
                }
                if (result?.state == ChatStreamRecovery.State.RUNNING && shouldStop && !stopSent) {
                    stopSent = ChatStreamRecovery.stop(s.id, requestId, cookie)
                }
                val now = android.os.SystemClock.elapsedRealtime()
                missingSince = if (result?.state == ChatStreamRecovery.State.MISSING) missingSince ?: now else null
                val expired = missingSince?.let { now - it >= 8_000 } == true
                val finished = synchronized(accountStoreLock) {
                    if (streamOwner !== owner) return@launch
                    if (cookie == Http.authCookie && Sync.canReadAccountHistory && result != null &&
                        (result.state.isTerminal || expired)) {
                        ChatStreamRecovery.applyResult(s, answer, result)
                        persistNow(s)
                        clearStreamState()
                        true
                    } else false
                }
                if (finished) break
                delay(if (result == null) 4_000 else 1_500)
            }
            recoverPendingAnswer()
            if (source === store) syncImmediately()
        }
    }

    private fun refresh(s: ChatSession) {
        lastRefreshAt = System.currentTimeMillis()
        sessions = sortSessions(
            sessions.map { if (it.id == s.id) s else it }
                .let { list -> if (list.any { it.id == s.id }) list else listOf(s) + list }
        )
    }

    /** #137 D2：SSE 每个事件都排序全会话会拖垮长列表；流式期间最多 5 次/秒。 */
    private fun refreshStreaming(s: ChatSession) {
        val now = System.currentTimeMillis()
        if (now - lastRefreshAt < 200) return
        refresh(s)
    }

    private fun persistThrottled(s: ChatSession) {
        val now = System.currentTimeMillis()
        if (now - lastSaveAt >= 500) {
            lastSaveAt = now
            store.save(s)
        }
    }

    private fun persistNow(s: ChatSession) {
        lastSaveAt = System.currentTimeMillis()
        store.save(s)
        refresh(s)
    }

    /* ── 同步（M5 只拉不推）：登录后循环 30s 单飞；回前台由 MainActivity 触发 syncSoon ── */

    private var syncLoopStarted = false

    fun startSyncLoop() {
        if (syncLoopStarted) return
        syncLoopStarted = true
        CoroutineScope(Dispatchers.IO + SupervisorJob()).launch {
            while (true) {
                delay(30_000)
                try {
                    if (cn.funthrive.gravbit.net.Sync.syncOnce(store) == "pulled") {
                        android.os.Handler(android.os.Looper.getMainLooper()).post { reloadSessions() }
                    }
                } catch (_: Exception) {
                }
            }
        }
    }

    /** 登录成功/会话恢复：立即拉一次；失败/被单飞跳过 2s 后重试一次（不等 30s tick） */
    fun syncImmediately() {
        recoverPendingAnswer()
        ioScope.launch {
            fun apply(result: String) {
                android.util.Log.d("GravbitSync", "login immediate result=$result")
                if (result == "pulled") {
                    android.os.Handler(android.os.Looper.getMainLooper()).post { reloadSessions() }
                }
            }
            val first = cn.funthrive.gravbit.net.Sync.syncOnce(store)
            apply(first)
            if (first == "error" || first == "skipped") {
                delay(2_000)
                apply(cn.funthrive.gravbit.net.Sync.syncOnce(store))
            }
        }
    }

    fun syncSoon() {
        recoverPendingAnswer()
        CoroutineScope(Dispatchers.IO + SupervisorJob()).launch {
            delay(800)
            try {
                if (cn.funthrive.gravbit.net.Sync.syncOnce(store) == "pulled") {
                    android.os.Handler(android.os.Looper.getMainLooper()).post { reloadSessions() }
                }
            } catch (_: Exception) {
            }
        }
    }
}
