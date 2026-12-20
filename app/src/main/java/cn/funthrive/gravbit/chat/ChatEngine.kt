package cn.funthrive.gravbit.chat

import android.os.SystemClock
import cn.funthrive.gravbit.BuildConfig
import cn.funthrive.gravbit.data.ByokStore
import cn.funthrive.gravbit.net.Http
import cn.funthrive.gravbit.net.SseDecoder
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.CoroutineScope
import org.json.JSONArray
import org.json.JSONObject
import kotlin.coroutines.coroutineContext

/**
 * 聊天引擎：构造 /anthropic/v1/messages SSE 请求（协议对齐 chat-demo reply.ts），
 * 事件归并进 ChatMessage，直接改写 session.messages 并回调刷新。
 *
 * 已知限制（P0 记档）：READ_LINK 历史不回传（归档无 tool_use_id，无法构造合法调用对），
 * 跨轮网页上下文恢复弱化；历史 THINK/搜索结果不回传（与 web 行为一致）。
 */
object ChatEngine {

    internal const val EMPTY_REPLY_MESSAGE = "未收到回答，请点「重新生成」"

    /** 品牌定案（统括裁决 2026-11-20）：模型自称 Gravbit，不出现 DeepSeek 字样 */
    const val SYSTEM_PROMPT = "你是 Gravbit 助手，由 Gravbit 提供服务。"

    // 属主定案 2026-11-20：模型公共 id 即全名（服务端 modelMap 已同步）；与 SettingsStore 常量保持一致
    const val MODEL_STANDARD = "DeepSeek-V4-Flash"
    const val MODEL_FLAGSHIP = "DeepSeek-V4-Pro"

    /** user 参数：有就绪附件=image 块（detail high 吃满定案）+文本；无附件=纯文本 */
    private fun userParam(question: String, images: List<AttImage>, includeLocalOnly: Boolean = true): JSONObject {
        val ready = images.filter {
            it.state == "ready" && (it.noOriginal || it.fileIds.isNotEmpty() || !it.fileId.isNullOrBlank())
        }
        if (ready.isEmpty()) return JSONObject().put("role", "user").put("content", question)
        val blocks = org.json.JSONArray()
        for (im in ready) {
            val ids = if (im.fileIds.isNotEmpty()) im.fileIds else listOfNotNull(im.fileId)
            if (ids.isEmpty()) {
                blocks.put(JSONObject().put("type", "text").put("text", "附件 " + im.name + "（仅有分享元数据，无原件）"))
                continue
            }
            if (!im.isImage || im.localOnly) {
                if (im.localOnly && !includeLocalOnly) {
                    // 续聊历史：不再带 file_id，避免 local-only 被误当普通文档发往上游。
                    blocks.put(JSONObject().put("type", "text").put("text", "附件 " + im.name + " 仅存储，模型不解析"))
                    continue
                }
                val fid = ids.firstOrNull() ?: continue
                val b = JSONObject()
                    .put("type", "document")
                    .put("source", JSONObject().put("type", "file").put("file_id", fid))
                    .put("name", im.name)
                    .put("mime", im.mime)
                    .put("size", im.sizeBytes)
                if (im.localOnly) b.put("local_only", true)
                blocks.put(b)
                // gate 转发上游前会剔除 local-only block；保留一句说明，避免上游收到空 content。
                if (im.localOnly) {
                    blocks.put(JSONObject().put("type", "text").put("text", "附件 " + im.name + " 仅存储，模型不解析"))
                }
                continue
            }
            // R20：长图逐片 image 块（普通图=单元素）
            for (fid in ids) {
                blocks.put(
                    JSONObject()
                        .put("type", "image")
                        .put("source", JSONObject().put("type", "file").put("file_id", fid))
                        .put("detail", "high")
                        .put("name", im.name)
                        .put("mime", im.mime)
                        .put("size", im.sizeBytes),
                )
            }
        }
        if (question.isNotBlank()) blocks.put(JSONObject().put("type", "text").put("text", question))
        return JSONObject().put("role", "user").put("content", blocks)
    }

    /** demo 同款 latest_reminder 快照：日期,星期,,Web,中文 */
    private fun latestReminder(): String {
        val now = java.util.Date()
        val date = java.text.SimpleDateFormat("yyyy-MM-dd", java.util.Locale.CHINA).format(now)
        val week = java.text.SimpleDateFormat("EEEE", java.util.Locale.CHINA).format(now)
        return "$date,$week,,Web,中文"
    }

    private const val DSML_MARKER = "[|｜]\\s*DSML\\s*[|｜]\\s*"
    private const val DSML_TAG = "calls|tool_calls|function_calls|invoke|parameter"
    private val dsmlBlock = Regex("""(?is)<\s*$DSML_MARKER($DSML_TAG)\b[^>]*>.*?(?:<\s*/\s*$DSML_MARKER\1\s*>|\z)""")
    private val dsmlTag = Regex("""(?i)<\s*/?\s*$DSML_MARKER(?:$DSML_TAG)\b[^>]*(?:>|\z)""")

    // Older replies may contain leaked tool protocol. Strip it only from outgoing assistant text.
    private fun assistantHistoryText(text: String): String = dsmlTag.replace(dsmlBlock.replace(text, ""), "")

    /** 非空正文（相邻拼接）+ read_link 工具块（保留 signature） */
    private fun assistantParam(a: ChatMessage): JSONObject? {
        val content = JSONArray()
        var text: JSONObject? = null
        for (f in a.fragments) {
            when (f) {
                is Fragment.Response -> {
                    if (text != null) {
                        text!!.put("text", text!!.optString("text") + f.content)
                    } else {
                        val sep = if (content.length() > 0) "\n\n" else ""
                        text = JSONObject().put("type", "text").put("text", sep + f.content)
                        content.put(text)
                    }
                }
                is Fragment.ReadLink -> {
                    text = null
                    for (r in f.results) {
                        if (r.signature.isBlank() || r.toolUseJson.isBlank() || r.resultJson.isBlank()) continue
                        runCatching { content.put(JSONObject(r.toolUseJson)) }
                        runCatching { content.put(JSONObject(r.resultJson)) }
                    }
                }
                else -> text = null // 思考/搜索/其他工具历史不回传（与 demo 一致）
            }
        }
        val filtered = JSONArray()
        var hasText = false
        for (i in 0 until content.length()) {
            val o = content.optJSONObject(i) ?: continue
            if (o.optString("type") == "text") {
                val cleaned = assistantHistoryText(o.optString("text"))
                if (cleaned.isBlank()) continue
                o.put("text", cleaned)
                hasText = true
            }
            filtered.put(o)
        }
        if (!hasText) return null
        return JSONObject().put("role", "assistant").put("content", filtered)
    }

    private fun fileIdsOf(images: List<AttImage>): Set<String> =
        images.flatMap { im ->
            if (im.fileIds.isNotEmpty()) im.fileIds else listOfNotNull(im.fileId)
        }.filter { it.isNotBlank() }.toSet()

    /** 409 拉回的最新会话若已含同一条提问，勿再追加本地气泡 */
    private fun sameUserRequest(m: ChatMessage?, question: String, images: List<AttImage>): Boolean {
        if (m?.role != Role.USER) return false
        val req = m.fragments.filterIsInstance<Fragment.Request>().firstOrNull() ?: return false
        return req.content.trim() == question.trim() && fileIdsOf(req.images) == fileIdsOf(images)
    }

    // #279 核验：deepseek-v4-pro 上游拒绝 latest_reminder 块（400 invalid_request_error，
    // 仅 deepseek-flash 支持）——这些模型不发提醒块
    private val NO_REMINDER_MODELS = setOf("DeepSeek-V4-Pro")

    internal fun buildMessages(
        session: ChatSession,
        currentUserId: Long,
        question: String,
        images: List<AttImage>,
        prefix: String?,
        model: String,
    ): JSONArray {
        val allowReminder = model !in NO_REMINDER_MODELS
        val arr = JSONArray()
        var previousReminder: String? = null
        val msgs = session.messages.toTypedArray()
        for ((index, user) in msgs.withIndex()) {
            // The current question is appended separately with the current attachment options.
            if (user.id == currentUserId) break
            if (user.role != Role.USER) continue
            val reply = msgs.getOrNull(index + 1)?.takeIf { it.role == Role.ASSISTANT }
            // Keep refused turns out of the context so a follow-up does not resubmit the refused text.
            if (reply?.status == MsgStatus.CONTENT_FILTER) continue
            val request = user.fragments.firstNotNullOfOrNull { it as? Fragment.Request } ?: continue
            val userMessage = userParam(request.content, request.images, includeLocalOnly = false)
            val userContent = userMessage.get("content")
            if (userContent is String && userContent.isBlank()) continue

            val assistant = reply?.takeIf {
                it.status == MsgStatus.FINISHED || it.status == MsgStatus.INCOMPLETE
            }
            val assistantMessage = assistant?.let(::assistantParam)
            val rem = assistant?.latestReminder
            if (allowReminder && assistantMessage != null && !rem.isNullOrBlank() && rem != previousReminder) {
                arr.put(JSONObject().put("role", "latest_reminder").put("content", rem))
                previousReminder = rem
            }
            arr.put(userMessage)
            if (assistantMessage != null) arr.put(assistantMessage)
        }
        val rem = latestReminder()
        if (allowReminder && rem != previousReminder) {
            arr.put(JSONObject().put("role", "latest_reminder").put("content", rem))
        }
        arr.put(userParam(question, images))
        val cleanPrefix = prefix?.let {
            val cleaned = assistantHistoryText(it)
            if (cleaned == it) cleaned else cleaned.trimEnd()
        }
        if (!cleanPrefix.isNullOrBlank()) {
            arr.put(
                JSONObject().put("role", "assistant").put(
                    "content",
                    JSONArray().put(JSONObject().put("type", "text").put("text", cleanPrefix)),
                ),
            )
        }
        return arr
    }

    private data class BuiltBody(val json: String, val hasFileBlocks: Boolean)

    private fun buildBody(
        session: ChatSession,
        currentUserId: Long,
        question: String,
        model: String,
        thinking: Boolean,
        search: Boolean,
        askTitle: Boolean,
        byok: Boolean,
        images: List<AttImage>,
        prefix: String? = null,
    ): BuiltBody {
        val tools = JSONArray().put(
            JSONObject().put("type", "deepseek_read_url").put("name", "deepseek_read_url")
        )
        if (search) {
            tools.put(JSONObject().put("type", "deepseek_web_search").put("name", "deepseek_web_search"))
        }
        val msgs = buildMessages(session, currentUserId, question, images, prefix, model)
        // R44 自证：只记角色/块类型，不记正文（避免日志泄漏）
        runCatching {
            val roles = ArrayList<String>()
            val types = ArrayList<String>()
            for (i in 0 until msgs.length()) {
                val m = msgs.optJSONObject(i) ?: continue
                roles.add(m.optString("role"))
                val c = m.opt("content")
                if (c is JSONArray) for (k in 0 until c.length()) {
                    types.add(c.optJSONObject(k)?.optString("type", "?") ?: "?")
                }
            }
            android.util.Log.d("GravbitReq", "roles=$roles blocks=$types")
        }
        val body = JSONObject()
            .put("model", if (byok) ByokStore.publicToWireModel(model) else model)
            .put("system", SYSTEM_PROMPT)
            .put("messages", msgs)
            .put("thinking", JSONObject().put("type", if (thinking) "enabled" else "disabled"))
            .put("safety_check", JSONObject().put("level", "high")) // 属主定案：安全审核强制 high，UI 不暴露开关
            .put("tools", tools)
            .put("stream", true)
        if (askTitle && !byok) body.put("title", JSONObject().put("enabled", true))
        // Files API beta 头按最终请求体判断：历史轮次里的 image/document 也会带 file_id
        var hasFileBlocks = false
        for (i in 0 until msgs.length()) {
            val c = msgs.optJSONObject(i)?.opt("content")
            if (c !is JSONArray) continue
            for (k in 0 until c.length()) {
                val b = c.optJSONObject(k) ?: continue
                val type = b.optString("type", "")
                if (type != "image" && type != "document") continue
                if (!b.optJSONObject("source")?.optString("file_id").isNullOrBlank()) hasFileBlocks = true
            }
        }
        return BuiltBody(body.toString(), hasFileBlocks)
    }

    class Callbacks(
        /** 本地请求记录必须先于网络请求完成。 */
        val onStart: (record: () -> Unit) -> Boolean,
        val beforeRequest: suspend () -> Boolean,
        val onConnection: (java.net.HttpURLConnection) -> Boolean,
        /** 每次内容变化（UI 刷新/落盘节流由调用方决定） */
        val onUpdate: () -> Unit,
        /** 流正常结束（含 stop_reason），assistant 消息已写回 session */
        val onDone: (title: String?) -> Unit,
        val onDetached: () -> Unit,
        /** 失败：code 为契约错误码（INSUFFICIENT_BALANCE/UNAUTHORIZED/…），message 展示文本；notice=gate error.notice */
        val onError: (status: Int, code: String, message: String, notice: ErrorNotice?) -> Unit,
    )

    /**
     * 发送一轮对话：追加 user 消息 + 流式 assistant 消息（WIP→收尾），全程在回调线程外改写。
     * 返回管理用 Job（cancel 即停止，保留已收文本为 INCOMPLETE）。
     */
    internal fun send(
        scope: CoroutineScope,
        session: ChatSession,
        question: String,
        model: String,
        thinking: Boolean,
        search: Boolean,
        images: List<AttImage>,
        appendUser: Boolean = true,
        prefix: String? = null,
        byok: Boolean,
        cookie: String?,
        requestId: String?,
        cb: Callbacks,
        preview: DebugSsePreview? = null,
    ) = scope.launch(start = CoroutineStart.LAZY) {
        streamOnce(
            session, question, model, thinking, search, images, appendUser, prefix, byok, cookie, requestId, 0, cb,
            if (BuildConfig.DEBUG) preview else null,
        )
    }

    private suspend fun streamOnce(
        session: ChatSession,
        question: String,
        model: String,
        thinking: Boolean,
        search: Boolean,
        images: List<AttImage>,
        appendUser: Boolean,
        prefix: String?,
        byok: Boolean,
        cookie: String?,
        requestId: String?,
        retryCount: Int,
        cb: Callbacks,
        preview: DebugSsePreview? = null,
    ): Boolean? = withContext(Dispatchers.IO) {
        val now = Archive.nowIso()
        val isFirstRound = session.messages.none { it.role == Role.ASSISTANT && Archive.replyText(it).isNotBlank() }
        // R16-2：重生成（appendUser=false）复用上一条用户消息，不产生新气泡
        val userMsg = if (appendUser) {
            ChatMessage(
                id = session.nextMessageId(),
                parentId = session.messages.lastOrNull()?.id,
                role = Role.USER,
                status = MsgStatus.FINISHED,
                thinkingEnabled = thinking,
                searchEnabled = search,
                accumulatedTokenUsage = 0L,
                insertedAt = now,
                fragments = java.util.concurrent.CopyOnWriteArrayList(listOf(Fragment.Request(question, images.toMutableList()))),
            )
        } else {
            session.messages.lastOrNull { it.role == Role.USER } ?: run {
                cb.onError(0, "MISSING_QUESTION", "未找到要发送的提问", null)
                return@withContext false
            }
        }
        val assistant = ChatMessage(
            id = if (appendUser) userMsg.id + 1 else session.nextMessageId(),
            parentId = userMsg.id,
            role = Role.ASSISTANT,
            status = MsgStatus.WIP,
            thinkingEnabled = thinking,
            searchEnabled = search,
            accumulatedTokenUsage = 0L,
            insertedAt = Archive.nowIso(),
            fragments = java.util.concurrent.CopyOnWriteArrayList(),
        )
        assistant.latestReminder = latestReminder()
        assistant.pendingRequestId = requestId
        val recorded = cb.onStart {
            if (appendUser) session.messages.add(userMsg)
            session.messages.add(assistant)
            session.currentMessageId = assistant.id
            if (appendUser && session.title.isNullOrBlank()) session.title = question.take(24)
            session.updatedAt = now
        }
        if (!recorded) {
            assistant.pendingRequestId = null
            assistant.status = MsgStatus.FAILED
            cb.onError(0, "LOCAL_SAVE", "Could not save this turn locally; your draft was kept. / 无法保存本轮对话，草稿仍在。", null)
            return@withContext false
        }

        // Keep protocol mutations private until a complete frame can be published.
        val streamScope = CoroutineScope(coroutineContext)
        val frameLock = Any()
        val fragments = ArrayList<Fragment>()
        var activeIndex = -1
        var thinkStartedAt = 0L
        val activeText = StringBuilder()
        val frameCadence = StreamFrameCadence()
        var frameDirty = false
        var frameUrgent = false
        var activeThinking = false
        var lastVisibleThinking: Boolean? = null
        var scheduledFrame: Job? = null
        var scheduledFrameAt = Long.MIN_VALUE

        fun addFragment(fragment: Fragment) {
            fragments.add(fragment)
            frameDirty = true
        }

        fun appendText(text: String) {
            if (text.isEmpty()) return
            activeText.append(text)
            frameDirty = true
            if (frameCadence.addText(text) && lastVisibleThinking != activeThinking) {
                lastVisibleThinking = activeThinking
                frameUrgent = true
            }
        }

        fun materializeActive(finished: Boolean = false) {
            when (val fragment = fragments.getOrNull(activeIndex)) {
                is Fragment.Response -> {
                    if (fragment.content.length != activeText.length) {
                        fragments[activeIndex] = fragment.copy(content = activeText.toString())
                    }
                }
                is Fragment.Think -> {
                    if (finished || fragment.content.length != activeText.length) {
                        val seconds = if (finished) {
                            ((SystemClock.elapsedRealtime() - thinkStartedAt) / 1000).toInt().coerceAtLeast(1)
                        } else null
                        fragments[activeIndex] = fragment.copy(content = activeText.toString(), elapsedSecs = seconds)
                        frameDirty = true
                        if (finished) frameUrgent = true
                    }
                }
                else -> Unit
            }
        }

        fun finalizeBlock() {
            materializeActive(finished = true)
            activeIndex = -1
        }

        fun beginTextBlock(fragment: Fragment, initialText: String) {
            finalizeBlock()
            activeIndex = fragments.size
            activeText.clear()
            activeThinking = fragment is Fragment.Think
            if (activeThinking && lastVisibleThinking != true) frameUrgent = true
            addFragment(fragment)
            appendText(initialText)
        }

        fun publishFrame(force: Boolean = false) {
            if (!frameDirty && !force) return
            materializeActive()
            assistant.publishFragments(fragments)
            frameDirty = false
            frameUrgent = false
            frameCadence.published(SystemClock.elapsedRealtime())
            cb.onUpdate()
        }

        fun cancelScheduledFrame() {
            scheduledFrame?.cancel()
            scheduledFrame = null
        }

        fun requestFrame() {
            if (!frameDirty) return
            val now = SystemClock.elapsedRealtime()
            val deadline = frameCadence.deadline(now, frameUrgent)
            if (deadline <= now) {
                cancelScheduledFrame()
                publishFrame()
                return
            }
            if (scheduledFrame != null && scheduledFrameAt == deadline) return
            cancelScheduledFrame()
            scheduledFrameAt = deadline
            scheduledFrame = streamScope.launch {
                delay(deadline - SystemClock.elapsedRealtime())
                synchronized(frameLock) {
                    if (scheduledFrame !== coroutineContext[Job] || !isActive) return@synchronized
                    scheduledFrame = null
                    publishFrame()
                }
            }
        }

        fun stopFrames() {
            cancelScheduledFrame()
            finalizeBlock()
        }

        fun finishCancelledStream(): Unit = synchronized(frameLock) {
            stopFrames()
            if (requestId == null) {
                fragments.removeAll { it is Fragment.Think && it.content.isBlank() }
                if (assistant.status == MsgStatus.WIP) assistant.status = MsgStatus.INCOMPLETE
                if (fragments.isEmpty()) session.messages.remove(assistant)
                session.updatedAt = Archive.nowIso()
                publishFrame(force = true)
            } else if (session.messages.any { it === assistant }) {
                publishFrame()
            }
        }

        var conn: java.net.HttpURLConnection? = null
        try {
            if (!cb.beforeRequest()) {
                val message = "上一条回答尚未停止，请重试"
                assistant.pendingRequestId = null
                assistant.status = MsgStatus.FAILED
                assistant.fragments.add(Fragment.TemplateResponse(message))
                session.updatedAt = Archive.nowIso()
                cb.onUpdate()
                cb.onError(0, "STOP_PENDING", message, null)
                return@withContext false
            }
            coroutineContext.ensureActive()
            val providerKey = ByokStore.activeRequestKey { byok && coroutineContext.isActive }.orEmpty()
            coroutineContext.ensureActive()
            if (preview == null && providerKey.isBlank()) {
                assistant.pendingRequestId = null
                assistant.status = MsgStatus.FAILED
                cb.onUpdate()
                cb.onError(401, "BYOK_NO_KEY", "Save a DeepSeek API key before sending.", null)
                return@withContext false
            }
            val built = buildBody(session, userMsg.id, question, model, thinking, search, isFirstRound, byok, images, prefix)
            val body = built.json
            val url = if (byok) ByokStore.chatPath() else Http.BASE + "/anthropic/v1/messages"
            val c = preview?.openConnection()
                ?: java.net.URL(url).openConnection() as java.net.HttpURLConnection
            if (byok && preview == null) cn.funthrive.gravbit.net.ByokTransport.pin(c)
            conn = c
            c.connectTimeout = 10_000
            // #137 F3：60s 无字节即判上游停滞，不再等 10 分钟；已收内容按 INCOMPLETE 收尾。
            c.readTimeout = 60_000
            c.requestMethod = "POST"
            c.setRequestProperty("Content-Type", "application/json; charset=utf-8")
            c.setRequestProperty("Accept", "text/event-stream")
            // R32：请求体（含历史轮次）引用 Files API file_id 时必须带 beta 头，否则上游返回 Missing anthropic-beta
            if (built.hasFileBlocks) {
                c.setRequestProperty("anthropic-beta", "files-api-2025-04-14")
            }
            android.util.Log.d("GravbitReq", "files beta header=" + built.hasFileBlocks)
            if (byok) {
                // BYOK 直连官方：本地 Key、零 gate 痕迹（不发 Cookie/统计头）
                c.setRequestProperty("x-api-key", providerKey)
            } else {
                c.setRequestProperty("x-api-key", Http.PLACEHOLDER_KEY)
                c.setRequestProperty("X-Jingliao-Session", session.id)
                c.setRequestProperty("X-Client", Http.CLIENT_ANDROID)
                c.setRequestProperty("X-Client-Version", Http.clientVersion)
                cookie?.let { c.setRequestProperty("Cookie", it) }
            }
            if (!byok) {
                // R45（#064）：同步 v2 版本/请求 id（legacy 服务端忽略；409 时按契约重试）
                c.setRequestProperty("X-Gravbit-Session-Version", session.serverVersion.toString())
                requestId?.let { c.setRequestProperty("X-Gravbit-Request-Id", it) }
                // #141：账号模式允许 App 被杀/断网后 gate 继续生成并落库；显式停止走 /api/v1/chat/stop。
                c.setRequestProperty("X-Gravbit-Continue-On-Disconnect", "1")
            }
            c.doOutput = true
            if (!cb.onConnection(c)) return@withContext false
            coroutineContext.ensureActive()
            c.outputStream.use { it.write(body.toByteArray(Charsets.UTF_8)) }
            val t0 = System.currentTimeMillis()
            var firstTokenAt = 0L

            val status = c.responseCode
            coroutineContext.ensureActive()
            if (status == 409 && !byok) {
                val msg = c.errorStream?.use { String(it.readBytes(), Charsets.UTF_8) } ?: ""
                android.util.Log.d("GravbitSync", "chat conflict status=409")
                val err = runCatching { org.json.JSONObject(msg) }.getOrNull()
                val duplicate = err?.optBoolean("duplicate", false) == true
                val serverVer = err?.optLong("server_version", -1L) ?: -1L
                if (duplicate && requestId != null) {
                    cb.onDetached()
                    return@withContext false
                }
                if (!byok && retryCount == 0 && err?.optBoolean("generation_in_progress") != true &&
                    cookie == Http.authCookie) {
                    // 契约 §6.1：拉最新会话 → 追加本地新问题 → 用新版本重试一次
                    val fresh = cn.funthrive.gravbit.net.Sync.fetchSession(session.id, serverVer)
                    if (fresh != null) {
                        coroutineContext.ensureActive()
                        session.replaceMessages(fresh.messages)
                        session.serverVersion = fresh.serverVersion
                        session.title = fresh.title ?: session.title
                        val lastUser = session.messages.lastOrNull { it.role == Role.USER }
                        val last = session.messages.lastOrNull()
                        val same = sameUserRequest(lastUser, question, images)
                        android.util.Log.d("GravbitSync", "409 recovery sameUser=$same lastRole=${last?.role}")
                        // 服务端已记录且已回答：直接收尾，避免重复气泡/重复回答
                        if (appendUser && same && last?.role == Role.ASSISTANT) {
                            session.updatedAt = Archive.nowIso()
                            cb.onUpdate()
                            cb.onDone(session.title)
                            return@withContext true
                        }
                        if (appendUser && !same) {
                            val u = ChatMessage(
                                id = session.nextMessageId(),
                                parentId = session.messages.lastOrNull()?.id,
                                role = Role.USER,
                                status = MsgStatus.FINISHED,
                                thinkingEnabled = thinking,
                                searchEnabled = search,
                                accumulatedTokenUsage = 0L,
                                insertedAt = Archive.nowIso(),
                                fragments = java.util.concurrent.CopyOnWriteArrayList(
                                    listOf(Fragment.Request(question, images.toMutableList()))
                                ),
                            )
                            session.messages.add(u)
                            session.currentMessageId = u.id
                        } else if (lastUser != null) {
                            // 已有同一条提问（可能是服务端幽灵 user turn）：直接续写，不再追加气泡
                            session.currentMessageId = lastUser.id
                        }
                        session.updatedAt = Archive.nowIso()
                        return@withContext streamOnce(
                            session, question, model, thinking, search, images,
                            appendUser = false, prefix = prefix, byok = byok, cookie = cookie,
                            requestId = requestId, retryCount = 1, cb = cb,
                        )
                    }
                }
                assistant.pendingRequestId = null
                assistant.status = MsgStatus.FAILED
                val conflict = if (err?.optBoolean("generation_in_progress") == true) {
                    "这段会话仍在其他设备生成回答，请稍后再试"
                } else "同步冲突，请重试"
                assistant.fragments.add(Fragment.TemplateResponse(conflict))
                session.updatedAt = Archive.nowIso()
                cb.onUpdate()
                cb.onError(409, "SYNC_CONFLICT", conflict, null)
                return@withContext false
            }
            if (status != 200) {
                val errBytes = c.errorStream?.use { it.readBytes() } ?: ByteArray(0)
                val (code, msg) = if (byok) {
                    val safe = cn.funthrive.gravbit.data.byokProviderFailure(status)
                    safe.code to safe.message
                } else Http.errorBody(Http.Resp(status, errBytes, c.contentType))
                val notice = if (byok) null else parseErrorNotice(errBytes)
                assistant.pendingRequestId = null
                assistant.status = MsgStatus.FAILED
                assistant.fragments.add(Fragment.TemplateResponse(msg.ifBlank { "请求失败，状态码 $status" }))
                session.updatedAt = Archive.nowIso()
                cb.onUpdate()
                cb.onError(status, code, msg, notice)
                return@withContext false
            }

            // 同步 v2：成功响应头携带新版本，落回会话，避免下一轮再次 409
            c.getHeaderField("X-Gravbit-Session-Version")?.toLongOrNull()?.let { v ->
                session.serverVersion = v
                android.util.Log.d("GravbitSync", "chat version=$v")
            }

            // Drain each decoded network chunk before allowing its next frame to publish.
            val decoder = SseDecoder()
            var pendingSearchQueries: List<String>? = null
            var pendingStageId: String? = null  // v1.1 §8：TOOL_SEARCH stage_id 可选保真
            var pendingReadLink = mutableListOf<ReadLinkResult>()
            var pendingReadToolUse: org.json.JSONObject? = null
            var stopReason: String? = null
            var receivedStop = false
            var autoTitle: String? = null

            var inputTokens = 0L
            var outputTokens = 0L
            c.inputStream.buffered().use { input ->
                val reader = input.reader(Charsets.UTF_8)
                val buf = CharArray(4096)
                while (true) {
                    coroutineContext.ensureActive()
                    val n = reader.read(buf)
                    if (n < 0) break
                    // R6-2 取证埋点：网络块到达节奏（logcat -s GravbitStream）
                    android.util.Log.d("GravbitStream", "chunk t=${System.currentTimeMillis() - t0}ms bytes=$n")
                    val events = decoder.push(String(buf, 0, n))
                    if (events.isEmpty()) continue
                    synchronized(frameLock) {
                        for (ev in events) {
                            coroutineContext.ensureActive()
                            val data = ev.data
                            val obj: JSONObject? = try {
                                JSONObject(data)
                            } catch (_: Exception) {
                                null
                            }
                            // 错误帧：无名 data 只含 error 对象；notice 可随 error 下发
                            if (obj?.has("error") == true && obj.optJSONObject("error") != null) {
                                val errObj = obj.optJSONObject("error")
                                val msg = if (byok) cn.funthrive.gravbit.data.byokProviderFailure(500).message
                                  else errObj?.optString("message", "生成失败") ?: "生成失败"
                                val notice = if (byok) null else errorNoticeOf(errObj)
                                stopFrames()
                                assistant.pendingRequestId = null
                                val interrupted = errObj?.optString("type") == "upstream_error"
                                val hasBody = fragments.any { it is Fragment.Response && it.content.isNotBlank() }
                                assistant.status = if (interrupted && hasBody) MsgStatus.INCOMPLETE else MsgStatus.FAILED
                                addFragment(Fragment.TemplateResponse(msg))
                                session.updatedAt = Archive.nowIso()
                                publishFrame()
                                cb.onError(500, "STREAM_ERROR", msg, notice)
                                return@withContext false
                            }
                            if (ev.event == "message_stop" || obj?.optString("type") == "message_stop" || data == "[DONE]") {
                                receivedStop = true
                                break
                            }
                            when (ev.event.ifBlank { "message" }) {
                                "ping" -> {}
                                else -> {
                                    val type = obj?.optString("type") ?: ""
                                    when (type) {
                                        "message_start" -> {
                                            val u = obj?.optJSONObject("message")?.optJSONObject("usage")
                                            if (u != null) inputTokens = u.optLong("input_tokens", 0L)
                                        }
                                        "content_block_start" -> {
                                            val block = obj?.optJSONObject("content_block") ?: continue
                                            when (block.optString("type")) {
                                                "text" -> {
                                                    val content = block.optString("text", "")
                                                    beginTextBlock(Fragment.Response(content, appendStream = Any()), content)
                                                }
                                                "thinking" -> {
                                                    val content = block.optString("thinking", "")
                                                    beginTextBlock(Fragment.Think(content, appendStream = Any()), content)
                                                    thinkStartedAt = SystemClock.elapsedRealtime()
                                                }
                                                "server_tool_use" -> {
                                                    finalizeBlock()
                                                    val input = block.optJSONObject("input")
                                                    val name = block.optString("name")
                                                    if (name == "deepseek_web_search") {
                                                        val qs = ArrayList<String>()
                                                        input?.optString("query")?.takeIf { it.isNotBlank() }?.let { qs.add(it) }
                                                        val qa = input?.optJSONArray("queries")
                                                        if (qa != null) for (k in 0 until qa.length()) {
                                                            val q = qa.optString(k)
                                                            if (q.isNotBlank()) qs.add(q)
                                                        }
                                                        pendingSearchQueries = qs
                                                        pendingStageId = input?.optString("stage_id")?.takeIf { it.isNotBlank() }
                                                    } else if (name == "deepseek_read_url") {
                                                        // read_link 调用：等结果块配对（保留原始块供多轮回传）
                                                        pendingReadToolUse = block
                                                    }
                                                }
                                                "web_search_tool_result" -> {
                                                    finalizeBlock()
                                                    val rs = ArrayList<SearchResult>()
                                                    val ca = block.optJSONArray("content") ?: JSONArray()
                                                    for (k in 0 until ca.length()) {
                                                        val ro = ca.optJSONObject(k) ?: continue
                                                        if (ro.optString("type") != "web_search_result") continue
                                                        rs.add(
                                                            SearchResult(
                                                                url = ro.optString("url"),
                                                                title = ro.optString("title"),
                                                                snippet = ro.optString("snippet"),
                                                                publishedAt = if (ro.isNull("page_age")) null else ro.optString("page_age"),
                                                                siteName = if (ro.isNull("site_name")) null else ro.optString("site_name"),
                                                                siteIcon = ro.opt("site_icon") as? String,
                                                            )
                                                        )
                                                    }
                                                    addFragment(
                                                        Fragment.ToolSearch(
                                                            pendingSearchQueries ?: emptyList(),
                                                            rs,
                                                            if (rs.isEmpty()) "FAILED" else "FINISHED",
                                                            pendingStageId,
                                                        )
                                                    )
                                                    frameUrgent = true
                                                    pendingSearchQueries = null
                                                    pendingStageId = null
                                                }
                                                "web_fetch_tool_result" -> {
                                                    val content = block.optJSONObject("content")
                                                    if (content != null && content.optString("type") == "web_fetch_result") {
                                                        pendingReadLink.add(
                                                            ReadLinkResult(
                                                                url = content.optString("url"),
                                                                title = content.optString("title", "").ifBlank { null },
                                                                signature = block.optString("signature", ""),
                                                                toolUseJson = pendingReadToolUse?.toString() ?: "",
                                                                resultJson = block.toString(),
                                                            )
                                                        )
                                                        pendingReadToolUse = null
                                                    }
                                                }
                                                // 客户端工具等不支持的块忽略
                                            }
                                        }
                                        "content_block_delta" -> {
                                            if (firstTokenAt == 0L) {
                                                firstTokenAt = System.currentTimeMillis()
                                                android.util.Log.d(
                                                    "GravbitPerf",
                                                    "first-token=${firstTokenAt - t0}ms (byok=$byok model=$model thinking=$thinking)",
                                                )
                                            }
                                            val delta = obj?.optJSONObject("delta") ?: continue
                                            val active = fragments.getOrNull(activeIndex)
                                            when (delta.optString("type")) {
                                                "text_delta" -> if (active is Fragment.Response) appendText(delta.optString("text"))
                                                "thinking_delta" -> if (active is Fragment.Think) appendText(delta.optString("thinking"))
                                                "citations_delta" -> {
                                                    val cit = delta.optJSONObject("citation")
                                                    val url = cit?.optString("url")
                                                    if (active is Fragment.Response && !url.isNullOrBlank()) {
                                                        fragments[activeIndex] = active.copy(
                                                            citations = active.citations + Citation(
                                                                url = url,
                                                                title = cit?.optString("title", "")?.ifBlank { null },
                                                                citedText = cit?.optString("cited_text") ?: "",
                                                            ),
                                                            // 项1：引用落点=抵达时正文长度（官方 s_028 段末小数字）
                                                            citePositions = active.citePositions + activeText.length,
                                                        )
                                                        frameDirty = true
                                                        frameUrgent = true
                                                    }
                                                }
                                                // signature_delta：归档不保留签名，忽略
                                            }
                                        }
                                        "content_block_stop" -> finalizeBlock()
                                        "message_delta" -> {
                                            val delta = obj?.optJSONObject("delta")
                                            stopReason = delta?.optString("stop_reason", stopReason ?: "")
                                            val title = delta?.optString("title", "")?.trim()
                                            if (!title.isNullOrBlank() && session.title.isNullOrBlank()) {
                                                autoTitle = title
                                                session.title = title
                                                frameDirty = true
                                            }
                                            // R17-4：usage.output_tokens（累计值）
                                            val u = obj?.optJSONObject("usage")
                                            if (u != null) outputTokens = u.optLong("output_tokens", outputTokens)
                                        }
                                    }
                                }
                            }
                        }
                        if (!receivedStop) requestFrame()
                    }
                    if (receivedStop) break
                }
            }

            coroutineContext.ensureActive()
            val detached = !receivedStop && requestId != null
            var emptyReply = false
            synchronized(frameLock) {
                stopFrames()
                if (pendingReadLink.isNotEmpty()) addFragment(Fragment.ReadLink(pendingReadLink.toList()))
                assistant.accumulatedTokenUsage = inputTokens + outputTokens
                session.updatedAt = Archive.nowIso()
                if (!detached) {
                    assistant.pendingRequestId = null
                    emptyReply = stopReason != "refusal" &&
                        fragments.none { it is Fragment.Response && it.content.isNotBlank() }
                    assistant.status = if (emptyReply) {
                        addFragment(Fragment.TemplateResponse(EMPTY_REPLY_MESSAGE))
                        MsgStatus.FAILED
                    } else {
                        statusOfStopReason(if (receivedStop) stopReason ?: "end_turn" else stopReason)
                    }
                }
                publishFrame(force = true)
            }
            if (detached) {
                cb.onDetached()
                return@withContext false
            }
            cb.onDone(autoTitle)
            return@withContext !emptyReply
        } catch (e: CancellationException) {
            finishCancelledStream()
            throw e
        } catch (e: Exception) {
            if (!isActive) finishCancelledStream()
            coroutineContext.ensureActive()
            val detached = assistant.pendingRequestId != null && e is java.io.IOException
            val timedOut = e is java.net.SocketTimeoutException
            val hasText = synchronized(frameLock) {
                stopFrames()
                val hasBody = fragments.any { it is Fragment.Response && it.content.isNotBlank() }
                if (!detached) {
                    assistant.pendingRequestId = null
                    assistant.status = if (timedOut && hasBody) MsgStatus.INCOMPLETE else MsgStatus.FAILED
                    if (!timedOut || !hasBody) {
                        addFragment(
                            Fragment.TemplateResponse(
                                if (byok) cn.funthrive.gravbit.data.byokProviderFailure(if (timedOut) 504 else 0).message
                                else if (timedOut) "连接超时，请重试" else "网络错误：${e.message ?: e.javaClass.simpleName}"
                            )
                        )
                    }
                }
                session.updatedAt = Archive.nowIso()
                publishFrame(force = true)
                hasBody
            }
            if (detached) {
                cb.onDetached()
                return@withContext false
            }
            cb.onError(
                if (timedOut) 504 else 0,
                if (timedOut) "TIMEOUT" else "NETWORK",
                if (timedOut) {
                    if (hasText) "连接超时，已保留已收内容" else "连接超时，请重试"
                } else if (byok) cn.funthrive.gravbit.data.byokProviderFailure(0).message else e.message ?: "网络错误",
                null,
            )
            return@withContext false
        } finally {
            conn?.disconnect()
        }
    }

    internal fun statusOfStopReason(reason: String?): MsgStatus = when (reason) {
        "end_turn", "stop_sequence" -> MsgStatus.FINISHED
        "refusal" -> MsgStatus.CONTENT_FILTER
        else -> MsgStatus.INCOMPLETE
    }
}

/** HTTP error body 的 error.notice 解析；非 JSON/无 notice 返回 null */
private fun parseErrorNotice(bytes: ByteArray): ErrorNotice? {
    if (bytes.isEmpty()) return null
    val obj = runCatching { JSONObject(String(bytes, Charsets.UTF_8)) }.getOrNull() ?: return null
    return errorNoticeOf(obj)
}

/** 兼容 error.notice 与顶层 notice；颜色只认灰/绿/红/黄，未知回落灰 */
private fun errorNoticeOf(root: JSONObject?): ErrorNotice? {
    if (root == null) return null
    val err = root.optJSONObject("error") ?: root
    val n = err.optJSONObject("notice") ?: root.optJSONObject("notice") ?: return null
    val color = n.optString("color", "gray").trim().lowercase(java.util.Locale.ROOT)
    val safeColor = if (color in setOf("gray", "green", "red", "yellow")) color else "gray"
    return ErrorNotice(color = safeColor, closePill = n.optBoolean("close_pill", false))
}
