package cn.funthrive.gravbit.chat

import android.os.SystemClock
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.referentialEqualityPolicy
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshots.Snapshot
import cn.funthrive.gravbit.data.ByokStore
import cn.funthrive.gravbit.data.ComposerStore
import cn.funthrive.gravbit.data.SessionStore
import cn.funthrive.gravbit.net.Http
import cn.funthrive.gravbit.net.Sync
import java.io.File
import java.net.HttpURLConnection
import java.util.concurrent.CopyOnWriteArrayList
import kotlin.coroutines.coroutineContext
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull

/**
 * 聊天状态层：会话列表/当前会话/流式任务，落盘节流 500ms。
 * 流式错误（402 余额不足/401 过期）暴露给 UI 横幅处理。
 */
object AppChat {

    val ioScope = CoroutineScope(Dispatchers.IO + SupervisorJob())

    @Volatile
    lateinit var store: SessionStore
        private set

    // 发布新索引后，即使顺序不变，观察者也应看到会话对象上更新的标题和时间。
    var sessions by mutableStateOf<List<ChatSession>>(emptyList(), referentialEqualityPolicy())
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
    private var streamConnection: HttpURLConnection? = null
    private var foregroundProbe: Job? = null
    private var lastStreamFrameAt = 0L
    private var lastSaveAt = 0L
    private val shareImportMutex = Mutex()
    private val accountStoreLock = Any()
    private class PendingStop(val sessionId: String, val result: Deferred<Boolean>)
    private val pendingStops = mutableMapOf<String, PendingStop>()
    private val accountFiles = Mutex()
    private val sessionReload = Mutex()
    private val recoveryWake = Channel<Unit>(Channel.CONFLATED)
    private var accountChange = 0L
    private var accountLoaded = false

    private lateinit var rootDir: File

    fun init(filesDir: File) {
        if (this::store.isInitialized) return
        rootDir = filesDir
        store = SessionStore(File(filesDir, "accounts/guest"))
    }

    /** 先在 IO 准备独立账号的历史，再一起发布账号和会话列表。 */
    suspend fun switchAccount(scope: String): Boolean {
        val change = synchronized(accountStoreLock) {
            if (!this::rootDir.isInitialized) return false
            ++accountChange
        }
        return accountFiles.withLock {
            synchronized(accountStoreLock) {
                if (change != accountChange) return false
                if (accountLoaded && scope == accountScope) return true
            }
            val (source, loaded) = withContext(Dispatchers.IO) {
                val target = File(rootDir, "accounts/$scope")
                if (scope != "guest" && scope != "byok") migrateLegacySessions(target)
                val source = SessionStore(target)
                val loaded = sortSessions(source.list())
                recoverInterrupted(source, loaded)
                source to loaded
            }
            withContext(Dispatchers.Main.immediate) {
                synchronized(accountStoreLock) {
                    if (change != accountChange) return@synchronized false
                    Snapshot.withMutableSnapshot {
                        detachLocalStream()
                        clearPendingStops()
                        ComposerStore.switchOwner(scope)
                        store = source
                        accountScope = scope
                        sessions = loaded
                        activeId = loaded.firstOrNull { pendingAnswer(it) != null }?.id
                        accountLoaded = true
                    }
                    true
                }
            }
        }
    }

    private fun migrateLegacySessions(target: File) {
        val dst = File(target, "sessions")
        val legacy = File(rootDir, "sessions")
        if (!legacy.exists()) return
        if (!dst.exists()) {
            runCatching {
                dst.mkdirs()
                legacy.listFiles()?.forEach { file -> file.copyTo(File(dst, file.name), overwrite = true) }
            }
        }
        // 只允许迁移一次，防止登出后重新导入旧的全局记录。
        runCatching { legacy.deleteRecursively() }
    }

    /** 老记录和自带 Key 的回答没有服务端请求 ID。保留已收内容。 */
    private fun recoverInterrupted(source: SessionStore, loaded: List<ChatSession>) {
        for (s in loaded) {
            var dirty = false
            for (m in s.messages) {
                if (m.role == Role.ASSISTANT && m.status == MsgStatus.WIP &&
                    (m.pendingRequestId == null || m.stopRequested)
                ) {
                    m.status = MsgStatus.INCOMPLETE
                    dirty = true
                }
            }
            if (dirty) source.save(s)
        }
    }

    /** 登出清理：删除该账号本地会话（服务器为准），内存清空 */
    suspend fun clearAccount(scope: String) {
        synchronized(accountStoreLock) { accountChange++ }
        accountFiles.withLock {
            withContext(Dispatchers.Main.immediate) {
                synchronized(accountStoreLock) {
                    Snapshot.withMutableSnapshot {
                        detachLocalStream()
                        clearPendingStops()
                        ComposerStore.clearOwner(scope)
                        ComposerStore.switchOwner("guest")
                        accountScope = "guest"
                        store = SessionStore(File(rootDir, "accounts/guest"))
                        sessions = emptyList()
                        activeId = null
                        accountLoaded = false
                    }
                }
            }
            withContext(Dispatchers.IO) {
                runCatching { File(rootDir, "accounts/$scope/sessions").deleteRecursively() }
                runCatching { File(rootDir, "sessions").deleteRecursively() }
            }
        }
    }

    /** 视觉批 Round 3：置顶优先，其余按更新时间（官方抽屉形态；pinned 已随归档 v3 字段持久化） */
    private fun sortSessions(list: List<ChatSession>): List<ChatSession> = list
        .map { it to Archive.parseIso(it.updatedAt) }
        .sortedWith(compareByDescending<Pair<ChatSession, Long>> { it.first.pinned }.thenByDescending { it.second })
        .map { it.first }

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
            val source = store
            ioScope.launch {
                if (source !== store) return@launch
                runCatching { Sync.pushSessions(source, listOf(id)) }
                runCatching { Sync.syncOnce(source, force = true) }
                reloadSessions(source)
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
        reloadSessions(source)
        withContext(Dispatchers.Main) {
            synchronized(accountStoreLock) {
                checkAccount()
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

    fun newSession(): String = createSession(saveEmpty = true).id

    private fun createSession(saveEmpty: Boolean): ChatSession {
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
        if (saveEmpty) store.save(s)
        sessions = sortSessions(listOf(s) + sessions)
        activeId = s.id
        return s
    }

    fun open(id: String) {
        // #137 F2：流式中允许切走查看其它会话，后台继续收流；发送仍被 streamingId 挡住。
        lastError = null
        activeId = id
    }

    fun delete(id: String) = synchronized(accountStoreLock) {
        if (streamingId == id) detachLocalStream()
        val stopIds = pendingStops.filterValues { it.sessionId == id }.keys
        for (requestId in stopIds) pendingStops.remove(requestId)?.result?.cancel()
        store.delete(id)
        sessions = sessions.filterNot { it.id == id }
        if (activeId == id) activeId = null
        // R31（#038-②）：本地删除写墓碑并通知服务端，防 30s pull 复活
        ioScope.launch { cn.funthrive.gravbit.net.Sync.deleteRemote(id) }
    }

    fun deleteAllLocal() = synchronized(accountStoreLock) {
        detachLocalStream()
        clearPendingStops()
        store.deleteAll()
        sessions = emptyList()
        activeId = null
    }

    private val localFixtureOnNextSend = java.util.concurrent.atomic.AtomicBoolean(false)

    internal fun useLocalFixtureOnNextSend() {
        if (cn.funthrive.gravbit.BuildConfig.DEBUG) localFixtureOnNextSend.set(true)
    }

    /** 发送本轮提问；流式回答写回 session 并经 onUpdate 回调驱动 UI/落盘 */
    fun send(
        text: String, model: String, thinking: Boolean, search: Boolean,
        images: List<AttImage> = emptyList(), appendUser: Boolean = true, prefix: String? = null,
        onAccepted: () -> Unit = {},
    ) = startAnswer(
        text, model, thinking, search, images, appendUser, prefix,
        preview = if (cn.funthrive.gravbit.BuildConfig.DEBUG && ByokStore.isByok &&
            localFixtureOnNextSend.getAndSet(false)
        ) DebugSsePreview(math = true) else null,
        onAccepted = onAccepted,
    )

    private fun startAnswer(
        text: String, model: String, thinking: Boolean, search: Boolean, images: List<AttImage>,
        appendUser: Boolean, prefix: String?, preview: DebugSsePreview? = null,
        onAccepted: () -> Unit = {},
    ): Unit = synchronized(accountStoreLock) {
        if (preview == null && !ByokStore.hasKey) return
        if (streamingId != null || (text.isBlank() && images.none { it.state == "ready" })) return
        // ChatEngine saves the first turn before starting the request.
        val previousSession = activeSession()
        val s = previousSession ?: createSession(saveEmpty = false)
        val source = store
        val byok = ByokStore.isByok
        val cookie = if (byok) null else Http.authCookie?.takeIf { it.isNotBlank() }
        if (cookie != null) resumeStops(s, cookie)
        val precedingStops = if (cookie == null) emptyList() else pendingStops.values
            .filter { it.sessionId == s.id }.map { it.result }
        val requestId = cookie?.let { java.util.UUID.randomUUID().toString() }
        val owner = Any()
        var publishedTitle = s.title
        streamOwner = owner
        lastError = null
        streamingId = s.id
        val confirmation = cn.funthrive.gravbit.data.ConfirmedDraftSend()
        val task = ChatEngine.send(
            ioScope,
            s, text.trim(), model, thinking, search, images, appendUser, prefix, byok, cookie, requestId,
            cb = ChatEngine.Callbacks(
                onStart = { record ->
                    synchronized(accountStoreLock) {
                        if (streamOwner !== owner) return@synchronized false
                        val previousMessages = s.messages.toList()
                        val previousCurrent = s.currentMessageId
                        val previousTitle = s.title
                        val previousUpdated = s.updatedAt
                        record()
                        if (source.save(s)) {
                            confirmation.recordStorageResult(true)
                            s.bumpRevision()
                            publishedTitle = s.title
                            refresh(s)
                            true
                        } else {
                            s.replaceMessages(previousMessages)
                            s.currentMessageId = previousCurrent
                            s.title = previousTitle
                            s.updatedAt = previousUpdated
                            false
                        }
                    }
                },
                beforeRequest = {
                    val owned = withContext(Dispatchers.Main.immediate) {
                        synchronized(accountStoreLock) {
                            val current = streamOwner === owner && source === store
                            confirmation.acknowledge(current, onAccepted)
                            confirmation.canDispatch(current)
                        }
                    }
                    // Only the network requests for the same conversation need to be ordered.
                    owned && (precedingStops.isEmpty() || withTimeoutOrNull(8_000L) {
                        precedingStops.awaitAll().all { it }
                    } == true)
                },
                onConnection = { connection ->
                    synchronized(accountStoreLock) {
                        if (streamOwner !== owner) return@synchronized false
                        streamConnection = connection
                        true
                    }
                },
                onUpdate = {
                    synchronized(accountStoreLock) {
                        if (streamOwner === owner) {
                            lastStreamFrameAt = SystemClock.elapsedRealtime()
                            preview?.recordFrame(s.messages.lastOrNull())
                            persistThrottled(s)
                            // 标题可能由 SSE 补齐。更新时间在开始与结束时发布。
                            if (s.title != publishedTitle) {
                                publishedTitle = s.title
                                sessions = sessions.toList()
                            }
                        }
                    }
                },
                onDone = {
                    synchronized(accountStoreLock) {
                        if (streamOwner !== owner) return@synchronized
                        preview?.recordCompletion(s.messages.lastOrNull())
                        persistNow(s)
                        clearStreamState()
                        if (cookie != null && Http.authCookie == cookie && source === store) syncAccountHistory(source)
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
                        if (code != "LOCAL_SAVE") persistNow(s)
                        else if (previousSession == null && s.messages.isEmpty()) {
                            sessions = sessions.filterNot { it.id == s.id }
                            if (activeId == s.id) activeId = null
                        }
                        clearStreamState()
                        if (status == 401 && code != "BYOK_NO_KEY" && !byok && Http.authCookie == cookie) {
                            cn.funthrive.gravbit.ui.Session.handleAuthExpired()
                        } else {
                            val issue = if (byok || code == "BYOK_NO_KEY") cn.funthrive.gravbit.data.ByokIssue.classify(status, code) else null
                            val effectiveCode = issue?.let { "BYOK_" + it.name }
                                ?: if (status == 429 || status == 503) "SERVER_BUSY" else code
                            lastError = ChatError(
                                code = effectiveCode,
                                message = if (status == 401 && byok) "API Key 无效，请在自带 Key 模式更换" else message,
                                notice = if (issue == null) notice else null,
                            )
                        }
                    }
                },
            ),
            preview = preview,
        )
        job = task
        task.start()
    }

    internal fun debugSsePreview(math: Boolean = false): Boolean = synchronized(accountStoreLock) {
        if (!cn.funthrive.gravbit.BuildConfig.DEBUG || streamingId != null ||
            accountScope != "guest" || ByokStore.isByok || !Http.authCookie.isNullOrBlank()
        ) return false
        newSession()
        startAnswer(
            if (math) "演示思考中的连续公式" else "展示一段长思考和快速输出",
            "deepseek-flash", true, false, emptyList(), true, null,
            DebugSsePreview(math),
        )
        true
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
            }
            asst.fragments[0] = Fragment.Response(body)
            asst.status = MsgStatus.FINISHED
            streamingId = null
            persistNow(s)
        }
    }

    /** R9-7 前置：重扫本地会话库（下拉刷新/BYOK 共用） */
    /** 下拉刷新用：暴露 store（仅 sync 调用） */
    fun storeForSync(): SessionStore = store

    suspend fun reloadSessions(source: SessionStore = store) = sessionReload.withLock {
        while (source === store) {
            val revision = source.revision
            val saved = withContext(Dispatchers.IO) { sortSessions(source.list()) }
            val finished = withContext(Dispatchers.Main.immediate) {
                synchronized(accountStoreLock) {
                    if (source !== store) return@synchronized true
                    if (source.revision != revision) return@synchronized false
                    val liveIds = pendingStops.values.mapTo(mutableSetOf()) { it.sessionId }
                    streamingId?.let { liveIds.add(it) }
                    val live = sessions.filter { it.id in liveIds }
                    sessions = if (live.isEmpty()) saved else sortSessions(saved.filterNot { it.id in liveIds } + live)
                    true
                }
            }
            if (finished) break
        }
    }

    /** R9-4 编辑已发送用户消息：截断该条之后全部上下文→改写内容→重新发送（官方编辑语义=替换式；R9-修正2 支持附图） */
    fun editResend(msgId: Long, newText: String, images: List<AttImage> = emptyList()) {
        if (!ByokStore.hasKey || streamingId != null) return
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
        if (!ByokStore.hasKey || streamingId != null) return
        val s = activeSession() ?: return
        val idx = s.messages.indexOfFirst { it.id == msgId && it.role == Role.ASSISTANT }
        if (idx < 0) return
        // R38（#050-③）：只允许最后一条 assistant，避免误删更新回答
        if (s.messages.drop(idx + 1).any { it.role == Role.ASSISTANT }) return
        val userMsg = s.messages.getOrNull(idx - 1)?.takeIf { it.role == Role.USER } ?: return
        val question = Archive.questionText(userMsg)
        val imgs = userMsg.fragments.filterIsInstance<Fragment.Request>().firstOrNull()?.images ?: emptyList()
        if (question.isBlank() && imgs.none { it.state == "ready" }) return
        // 保留旧回答为分支变体（‹n/N› 可回看）
        val oldAnswer = s.messages[idx].let { m ->
            m.fragments.filterIsInstance<Fragment.Response>().joinToString("\n\n") { it.content }
        }
        if (oldAnswer.isNotBlank()) userMsg.variants.add(QaVariant(question, oldAnswer))
        while (s.messages.size > idx) s.messages.removeAt(s.messages.size - 1)
        s.updatedAt = Archive.nowIso()
        send(question, model, thinking, search, images = imgs, appendUser = false)
    }

    fun stop(): Unit = synchronized(accountStoreLock) {
        val s = sessions.firstOrNull { it.id == streamingId } ?: return@synchronized
        val source = store
        val answer = if (recoveringAnswer) pendingAnswer(s) else s.messages.lastOrNull()?.takeIf {
            it.role == Role.ASSISTANT && it.status == MsgStatus.WIP && it.id == s.currentMessageId
        }
        val requestId = if (recoveringAnswer || streamConnection != null) answer?.pendingRequestId else null
        val cookie = if (ByokStore.isByok) null else Http.authCookie?.takeIf { it.isNotBlank() }
        val frozen = Snapshot.withMutableSnapshot {
            val frozen = detachedSession(s)
            if (answer != null) {
                val stopped = answer.copy(
                    status = MsgStatus.INCOMPLETE,
                    fragments = CopyOnWriteArrayList(answer.fragments),
                ).also {
                    it.latestReminder = answer.latestReminder
                    it.variants = answer.variants
                    it.pendingRequestId = requestId
                    it.stopRequested = true
                }
                frozen.replaceMessages(frozen.messages.map { if (it === answer) stopped else it })
            }
            // Cancel the reader immediately. A recovery poll may be blocked on an old GET.
            detachLocalStream()
            refresh(frozen)
            frozen
        }
        if (requestId != null && cookie != null) queueStop(s.id, requestId, cookie)
        ioScope.launch {
            synchronized(accountStoreLock) {
                if (source === store && sessions.any { it === frozen }) persistNow(frozen)
            }
        }
        Unit
    }

    private fun resumeStops(session: ChatSession, cookie: String) {
        for (message in session.messages) {
            if (!message.stopRequested) continue
            val requestId = message.pendingRequestId ?: continue
            queueStop(session.id, requestId, cookie)
        }
    }

    private fun queueStop(sessionId: String, requestId: String, cookie: String) {
        if (requestId in pendingStops) return
        val source = store
        val task = ioScope.async(start = CoroutineStart.LAZY) {
            try {
                finishStop(sessionId, requestId, cookie, source)
            } finally {
                synchronized(accountStoreLock) {
                    if (pendingStops[requestId]?.result === coroutineContext[Job]) pendingStops.remove(requestId)
                }
            }
        }
        pendingStops[requestId] = PendingStop(sessionId, task)
        task.start()
    }

    private suspend fun finishStop(sessionId: String, requestId: String, cookie: String, source: SessionStore): Boolean {
        fun belongsToAccount() = source === store && Http.authCookie == cookie && !ByokStore.isByok
        val started = SystemClock.elapsedRealtime()
        var missingSince: Long? = null
        var backoff = 150L
        var acknowledged = false
        while (belongsToAccount() && SystemClock.elapsedRealtime() - started < 30_000L) {
            if (!acknowledged) acknowledged = ChatStreamRecovery.stop(sessionId, requestId, cookie)
            coroutineContext.ensureActive()
            val result = ChatStreamRecovery.fetch(sessionId, requestId, cookie)
            coroutineContext.ensureActive()
            val now = SystemClock.elapsedRealtime()
            missingSince = if (result?.state == ChatStreamRecovery.State.MISSING) missingSince ?: now else null
            // A stop can arrive before the original request. Give that request time to register.
            val absent = missingSince?.let { now - it >= 1_500L } == true
            if (result != null && (result.state.isTerminal || absent)) {
                return synchronized(accountStoreLock) {
                    if (!belongsToAccount()) return@synchronized false
                    val current = sessions.firstOrNull { it.id == sessionId } ?: return@synchronized true
                    current.serverVersion = maxOf(current.serverVersion, result.version)
                    current.messages.firstOrNull { it.stopRequested && it.pendingRequestId == requestId }
                        ?.let { it.pendingRequestId = null }
                    source.save(current)
                    true
                }
            }
            delay(backoff)
            backoff = (backoff * 2).coerceAtMost(if (result == null) 2_000L else 500L)
        }
        return false
    }

    private fun clearPendingStops() {
        pendingStops.values.forEach { it.result.cancel() }
        pendingStops.clear()
    }

    // A blocking read can outlive cancellation. Publish into a new session so late writes stay private.
    private fun detachedSession(s: ChatSession) = ChatSession(
        s.id, s.title, s.pinned, s.currentMessageId, s.insertedAt, s.updatedAt, s.messages,
    ).also { it.serverVersion = s.serverVersion }

    private fun clearStreamState() {
        foregroundProbe?.cancel()
        foregroundProbe = null
        streamOwner = null
        streamConnection = null
        lastStreamFrameAt = 0L
        job = null
        recoveringAnswer = false
        streamingId = null
    }

    private fun detachLocalStream() {
        val previous = job
        val connection = streamConnection
        clearStreamState()
        previous?.cancel()
        if (connection != null) ioScope.launch { runCatching { connection.disconnect() } }
    }

    private fun pendingAnswer(s: ChatSession): ChatMessage? =
        s.messages.lastOrNull {
            it.role == Role.ASSISTANT && it.status == MsgStatus.WIP && !it.stopRequested && it.pendingRequestId != null
        }

    private fun recoverPendingAnswer(): Unit = synchronized(accountStoreLock) {
        if (streamingId != null || ByokStore.isByok || !Sync.canReadAccountHistory) return
        if (accountScope == "guest" || accountScope == "byok") return
        val cookie = Http.authCookie?.takeIf { it.isNotBlank() } ?: return
        val s = sessions.firstOrNull { pendingAnswer(it) != null } ?: return
        val answer = pendingAnswer(s) ?: return
        val requestId = answer.pendingRequestId ?: return
        val owner = Any()
        val source = store
        streamOwner = owner
        recoveringAnswer = true
        streamingId = s.id
        recoveryWake.tryReceive()
        job = ioScope.launch {
            var missingSince: Long? = null
            var failures = 0
            while (true) {
                synchronized(accountStoreLock) {
                    if (streamOwner !== owner) return@launch
                    if (source !== store || cookie != Http.authCookie || !Sync.canReadAccountHistory || ByokStore.isByok) {
                        clearStreamState()
                        return@launch
                    }
                }
                val result = ChatStreamRecovery.fetch(s.id, requestId, cookie)
                val now = SystemClock.elapsedRealtime()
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
                failures = if (result == null) minOf(failures + 1, 4) else 0
                val waitMs = if (failures == 0) 1_000L else 500L shl failures
                withTimeoutOrNull(waitMs) { recoveryWake.receive() }
            }
            recoverPendingAnswer()
            if (source === store) syncImmediately()
        }
    }

    fun checkForegroundStream(): Unit = synchronized(accountStoreLock) {
        if (foregroundProbe?.isActive == true || recoveringAnswer || !Sync.canReadAccountHistory || ByokStore.isByok) return
        val owner = streamOwner ?: return
        val source = store
        val cookie = Http.authCookie?.takeIf { it.isNotBlank() } ?: return
        val s = sessions.firstOrNull { it.id == streamingId } ?: return
        val requestId = pendingAnswer(s)?.pendingRequestId ?: return
        foregroundProbe = ioScope.launch {
            fun isCurrent() = isActive && streamOwner === owner && cookie == Http.authCookie &&
                source === store && Sync.canReadAccountHistory && !ByokStore.isByok

            var waitMs = 0L
            while (isActive) {
                if (waitMs > 0L) delay(waitMs)
                val lastFrame = synchronized(accountStoreLock) {
                    if (!isCurrent()) return@launch
                    lastStreamFrameAt
                }
                if (waitMs > 0L && SystemClock.elapsedRealtime() - lastFrame < 1_000L) {
                    waitMs = 1_000L
                    continue
                }
                val result = ChatStreamRecovery.fetch(s.id, requestId, cookie)
                val applied = synchronized(accountStoreLock) {
                    if (!isCurrent()) return@launch
                    val pending = pendingAnswer(s)?.takeIf { it.pendingRequestId == requestId }
                    val stillReceiving = SystemClock.elapsedRealtime() - lastStreamFrameAt < 1_000L
                    if (pending == null || result == null || !result.state.isTerminal || stillReceiving) {
                        false
                    } else {
                        Snapshot.withMutableSnapshot {
                            val restored = detachedSession(s)
                            ChatStreamRecovery.applyResult(restored, pending, result)
                            foregroundProbe = null
                            detachLocalStream()
                            persistNow(restored)
                        }
                        true
                    }
                }
                if (applied) {
                    syncImmediately()
                    return@launch
                }
                waitMs = (waitMs * 2).coerceIn(1_000L, 4_000L)
            }
        }
    }

    fun pauseForegroundStreamCheck() = synchronized(accountStoreLock) {
        foregroundProbe?.cancel()
        foregroundProbe = null
    }

    private fun refresh(s: ChatSession) {
        sessions = sortSessions(
            sessions.map { if (it.id == s.id) s else it }
                .let { list -> if (list.any { it.id == s.id }) list else listOf(s) + list }
        )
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
                    val source = store
                    if (Sync.syncOnce(source) == "pulled") reloadSessions(source)
                } catch (_: Exception) {
                }
            }
        }
    }

    fun syncImmediately() {
        synchronized(accountStoreLock) {
            if (Sync.canReadAccountHistory && !ByokStore.isByok) {
                Http.authCookie?.takeIf { it.isNotBlank() }?.let { cookie ->
                    sessions.forEach { resumeStops(it, cookie) }
                }
            }
            if (recoveringAnswer) recoveryWake.trySend(Unit) else recoverPendingAnswer()
        }
        syncAccountHistory(store)
    }

    private fun syncAccountHistory(source: SessionStore) {
        ioScope.launch {
            for (waitMs in listOf(0L, 750L, 2_000L)) {
                if (waitMs > 0) delay(waitMs)
                if (source !== store || !Sync.canReadAccountHistory || ByokStore.isByok) return@launch
                if (streamingId != null) return@launch // 回答结束或恢复完成时会再同步
                when (Sync.syncOnce(source)) {
                    "pulled" -> {
                        reloadSessions(source)
                        return@launch
                    }
                    "uptodate" -> return@launch
                }
            }
        }
    }

    fun syncSoon() = syncImmediately()
}
