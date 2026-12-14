package cn.funthrive.gravbit.chat

import cn.funthrive.gravbit.data.ByokStore
import cn.funthrive.gravbit.net.Http
import cn.funthrive.gravbit.net.SseDecoder
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.ensureActive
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

    /** 品牌定案（统括裁决 2026-11-20）：模型自称 Gravbit，不出现 DeepSeek 字样 */
    const val SYSTEM_PROMPT = "你是 Gravbit 助手，由 Gravbit 提供服务。"

    // 属主定案 2026-11-20：模型公共 id 即全名（服务端 modelMap 已同步）；与 SettingsStore 常量保持一致
    const val MODEL_STANDARD = "DeepSeek-V4-Flash"
    const val MODEL_FLAGSHIP = "DeepSeek-V4-Pro"



    /** 构造成对轮次 + 本轮提问的 messages 数组（失败/无回答轮次不进上下文） */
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

    /** assistant 历史块：文本（相邻拼接/被非文本隔开加空行）+ read_link 工具块（保留 signature） */
    private fun assistantParam(a: ChatMessage): JSONObject {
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
        for (i in 0 until content.length()) {
            val o = content.optJSONObject(i) ?: continue
            if (o.optString("type") == "text" && o.optString("text").isBlank()) continue
            filtered.put(o)
        }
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

    private fun buildMessages(
        session: ChatSession,
        question: String,
        images: List<AttImage>,
        prefix: String?,
        model: String,
    ): JSONArray {
        val allowReminder = model !in NO_REMINDER_MODELS
        val arr = JSONArray()
        var previousReminder: String? = null
        var i = 0
        val msgs = session.messages
        while (i + 1 < msgs.size) {
            val u = msgs[i]
            val a = msgs[i + 1]
            val usable = a.role == Role.ASSISTANT &&
                (a.status == MsgStatus.FINISHED || a.status == MsgStatus.INCOMPLETE) &&
                Archive.replyText(a).isNotBlank()
            val uImgs = u.fragments.filterIsInstance<Fragment.Request>().firstOrNull()?.images ?: emptyList()
            val hasUserContent = Archive.questionText(u).isNotBlank() ||
                uImgs.any { it.state == "ready" && (it.noOriginal || it.fileIds.isNotEmpty() || !it.fileId.isNullOrBlank()) }
            if (u.role == Role.USER && usable && hasUserContent) {
                val rem = a.latestReminder
                if (allowReminder && !rem.isNullOrBlank() && rem != previousReminder) {
                    arr.put(JSONObject().put("role", "latest_reminder").put("content", rem))
                    previousReminder = rem
                }
                arr.put(userParam(Archive.questionText(u), uImgs, includeLocalOnly = false))
                arr.put(assistantParam(a))
                i += 2
            } else {
                i++
            }
        }
        val rem = latestReminder()
        if (allowReminder && rem != previousReminder) {
            arr.put(JSONObject().put("role", "latest_reminder").put("content", rem))
        }
        arr.put(userParam(question, images))
        if (!prefix.isNullOrBlank()) {
            arr.put(
                JSONObject().put("role", "assistant").put(
                    "content",
                    JSONArray().put(JSONObject().put("type", "text").put("text", prefix)),
                ),
            )
        }
        return arr
    }

    private data class BuiltBody(val json: String, val hasFileBlocks: Boolean)

    private fun buildBody(
        session: ChatSession,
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
        val msgs = buildMessages(session, question, images, prefix, model)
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
        val onStart: () -> Boolean,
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
    fun send(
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
    ) = scope.launch(start = CoroutineStart.LAZY) {
        streamOnce(session, question, model, thinking, search, images, appendUser, prefix, byok, cookie, requestId, 0, cb)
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
            ).also { session.messages.add(it) }
        } else {
            session.messages.lastOrNull { it.role == Role.USER } ?: run {
                cb.onError(0, "MISSING_QUESTION", "未找到要发送的提问", null)
                return@withContext false
            }
        }
        val assistant = ChatMessage(
            id = session.nextMessageId(),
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
        session.messages.add(assistant)
        session.currentMessageId = assistant.id
        if (appendUser && session.title.isNullOrBlank()) session.title = question.take(24)
        session.updatedAt = now
        if (!cb.onStart()) {
            assistant.pendingRequestId = null
            assistant.status = MsgStatus.FAILED
            cb.onError(0, "LOCAL_SAVE", "会话保存失败，请重试", null)
            return@withContext false
        }

        // #137 A11：流式状态提前声明，catch 里也能冲刷缓冲（try 内局部函数在 catch 不可见）。
        var currentResponse: Fragment.Response? = null
        var currentThink: Fragment.Think? = null
        var respFragIdx = -1
        var thinkFragIdx = -1
        var thinkStartAt = 0L
        val respBuf = StringBuilder()
        val thinkBuf = StringBuilder()
        val frameCadence = StreamFrameCadence()
        var visibleTextPublished = false

        fun publishDelta(text: String): Boolean {
            val now = android.os.SystemClock.elapsedRealtime()
            val hasVisibleText = frameCadence.addText(text)
            if (frameCadence.deadline(now, urgent = hasVisibleText && !visibleTextPublished) > now) return false
            visibleTextPublished = visibleTextPublished || hasVisibleText
            frameCadence.published(now)
            currentResponse?.let { r ->
                if (respBuf.length != r.content.length) {
                    val next = r.copy(content = respBuf.toString())
                    currentResponse = next
                    if (respFragIdx in assistant.fragments.indices) assistant.fragments[respFragIdx] = next
                }
            }
            currentThink?.let { t ->
                if (thinkBuf.length != t.content.length) {
                    val next = t.copy(content = thinkBuf.toString())
                    currentThink = next
                    if (thinkFragIdx in assistant.fragments.indices) assistant.fragments[thinkFragIdx] = next
                }
            }
            assistant.rev.intValue += 1
            return true
        }

        fun finalizeBlocks() {
            // 先冲刷增量缓冲，block stop 时最后一小段不能丢。
            currentResponse = currentResponse?.copy(content = respBuf.toString())
            currentThink = currentThink?.copy(content = thinkBuf.toString())
            currentResponse?.let { r ->
                if (respFragIdx in assistant.fragments.indices) assistant.fragments[respFragIdx] = r
                else assistant.fragments.add(r)
            }
            currentResponse = null
            respFragIdx = -1
            assistant.rev.intValue += 1
            currentThink?.let { t ->
                val fin = t.copy(elapsedSecs = ((System.currentTimeMillis() - thinkStartAt) / 1000).toInt().coerceAtLeast(1))
                if (thinkFragIdx in assistant.fragments.indices) assistant.fragments[thinkFragIdx] = fin
                else assistant.fragments.add(fin)
            }
            currentThink = null
            thinkFragIdx = -1
            assistant.rev.intValue += 1
        }

        var conn: java.net.HttpURLConnection? = null
        try {
            coroutineContext.ensureActive()
            val built = buildBody(session, question, model, thinking, search, isFirstRound, byok, images, prefix)
            val body = built.json
            val url = if (byok) ByokStore.chatPath() else Http.BASE + "/anthropic/v1/messages"
            val c = java.net.URL(url).openConnection()
                as java.net.HttpURLConnection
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
                c.setRequestProperty("x-api-key", ByokStore.key())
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
            c.outputStream.use { it.write(body.toByteArray(Charsets.UTF_8)) }
            val t0 = System.currentTimeMillis()
            var firstTokenAt = 0L

            val status = c.responseCode
            if (status == 409) {
                val msg = c.errorStream?.use { String(it.readBytes(), Charsets.UTF_8) } ?: ""
                android.util.Log.d("GravbitSync", "chat 409 conflict body=${msg.take(200)}")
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
                val (code, msg) = Http.errorBody(Http.Resp(status, errBytes, c.contentType))
                val notice = parseErrorNotice(errBytes)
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

            // SSE 流式归并（currentResponse/currentThink 与 finalizeBlocks 已在 try 外声明）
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
                loop@ while (true) {
                    coroutineContext.ensureActive()
                    val n = reader.read(buf)
                    if (n < 0) break
                    // R6-2 取证埋点：网络块到达节奏（logcat -s GravbitStream）
                    android.util.Log.d("GravbitStream", "chunk t=${System.currentTimeMillis() - t0}ms bytes=$n")
                    for (ev in decoder.push(String(buf, 0, n))) {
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
                            val msg = errObj?.optString("message", "生成失败") ?: "生成失败"
                            val notice = errorNoticeOf(errObj)
                            finalizeBlocks()
                            assistant.pendingRequestId = null
                            assistant.status = MsgStatus.FAILED
                            assistant.fragments.add(Fragment.TemplateResponse(msg))
                            session.updatedAt = Archive.nowIso()
                            cb.onUpdate()
                            cb.onError(500, "STREAM_ERROR", msg, notice)
                            return@withContext false
                        }
                        if (ev.event == "message_stop" || obj?.optString("type") == "message_stop" || data == "[DONE]") {
                            receivedStop = true
                            break@loop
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
                                        val block = obj?.optJSONObject("content_block") ?: continue@loop
                                        when (block.optString("type")) {
                                            "text" -> {
                                                finalizeBlocks()
                                                respBuf.setLength(0)
                                                respBuf.append(block.optString("text", ""))
                                                currentResponse = Fragment.Response(respBuf.toString())
                                                respFragIdx = assistant.fragments.size
                                                assistant.fragments.add(currentResponse!!)
                                            }
                                            "thinking" -> {
                                                finalizeBlocks()
                                                thinkStartAt = System.currentTimeMillis()
                                                thinkBuf.setLength(0)
                                                thinkBuf.append(block.optString("thinking", ""))
                                                currentThink = Fragment.Think(thinkBuf.toString())
                                                thinkFragIdx = assistant.fragments.size
                                                assistant.fragments.add(currentThink!!)
                                            }
                                            "server_tool_use" -> {
                                                finalizeBlocks()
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
                                                finalizeBlocks()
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
                                                        )
                                                    )
                                                }
                                                assistant.fragments.add(
                                                    Fragment.ToolSearch(
                                                        pendingSearchQueries ?: emptyList(),
                                                        rs,
                                                        if (rs.isEmpty()) "FAILED" else "FINISHED",
                                                        pendingStageId,
                                                    )
                                                )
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
                                        val delta = obj?.optJSONObject("delta") ?: continue@loop
                                        var notifyUpdate = true
                                        when (delta.optString("type")) {
                                            "text_delta" -> currentResponse?.let {
                                                val text = delta.optString("text")
                                                respBuf.append(text)
                                                notifyUpdate = publishDelta(text)
                                            }
                                            "thinking_delta" -> currentThink?.let {
                                                val text = delta.optString("thinking")
                                                thinkBuf.append(text)
                                                notifyUpdate = publishDelta(text)
                                            }
                                            "citations_delta" -> {
                                                val cit = delta.optJSONObject("citation")
                                                val url = cit?.optString("url")
                                                if (currentResponse != null && !url.isNullOrBlank()) {
                                                    val cur = currentResponse!!
                                                    val contentNow = respBuf.toString()
                                                    currentResponse = cur.copy(
                                                        content = contentNow,
                                                        citations = cur.citations + Citation(
                                                            url = url,
                                                            title = cit?.optString("title", "")?.ifBlank { null },
                                                            citedText = cit?.optString("cited_text") ?: "",
                                                        ),
                                                        // 项1：引用落点=抵达时正文长度（官方 s_028 段末小数字）
                                                        citePositions = cur.citePositions + contentNow.length,
                                                    )
                                                    if (respFragIdx in assistant.fragments.indices) assistant.fragments[respFragIdx] = currentResponse!!
                                                    assistant.rev.intValue += 1
                                                }
                                            }
                                            // signature_delta：归档不保留签名，忽略
                                        }
                                        if (!notifyUpdate) continue@loop
                                    }
                                    "content_block_stop" -> finalizeBlocks()
                                    "message_delta" -> {
                                        val delta = obj?.optJSONObject("delta")
                                        stopReason = delta?.optString("stop_reason", stopReason ?: "")
                                        val title = delta?.optString("title", "")?.trim()
                                        if (!title.isNullOrBlank() && session.title.isNullOrBlank()) {
                                            autoTitle = title
                                            session.title = title
                                        }
                                        // R17-4：usage.output_tokens（累计值）
                                        val u = obj?.optJSONObject("usage")
                                        if (u != null) outputTokens = u.optLong("output_tokens", outputTokens)
                                    }
                                }
                            }
                        }
                        cb.onUpdate()
                    }
                }
            }

            finalizeBlocks()
            if (pendingReadLink.isNotEmpty()) {
                assistant.fragments.add(Fragment.ReadLink(pendingReadLink.toList()))
            }
            coroutineContext.ensureActive()
            assistant.accumulatedTokenUsage = inputTokens + outputTokens
            session.updatedAt = Archive.nowIso()
            if (!receivedStop && requestId != null) {
                cb.onDetached()
                return@withContext false
            }
            assistant.pendingRequestId = null
            assistant.rev.intValue += 1
            assistant.status = statusOfStopReason(if (receivedStop) stopReason ?: "end_turn" else stopReason)
            cb.onUpdate()
            cb.onDone(autoTitle)
            return@withContext true
        } catch (e: CancellationException) {
            if (requestId == null) {
                try { finalizeBlocks() } catch (_: Exception) {}
                assistant.fragments.removeAll { it is Fragment.Think && it.content.isBlank() }
                if (assistant.status == MsgStatus.WIP) assistant.status = MsgStatus.INCOMPLETE
                if (Archive.replyText(assistant).isBlank() && assistant.fragments.isEmpty()) {
                    session.messages.remove(assistant)
                }
                session.updatedAt = Archive.nowIso()
                cb.onUpdate()
            }
            throw e
        } catch (e: Exception) {
            coroutineContext.ensureActive()
            try { finalizeBlocks() } catch (_: Exception) {}
            if (assistant.pendingRequestId != null && e is java.io.IOException) {
                session.updatedAt = Archive.nowIso()
                cb.onDetached()
                return@withContext false
            }
            assistant.pendingRequestId = null
            val timedOut = e is java.net.SocketTimeoutException
            val hasText = Archive.replyText(assistant).isNotBlank()
            assistant.status = if (timedOut && hasText) MsgStatus.INCOMPLETE else MsgStatus.FAILED
            if (!timedOut || !hasText) {
                assistant.fragments.add(
                    Fragment.TemplateResponse(
                        if (timedOut) "连接超时，请重试" else "网络错误：${e.message ?: e.javaClass.simpleName}"
                    )
                )
            }
            session.updatedAt = Archive.nowIso()
            cb.onUpdate()
            cb.onError(
                if (timedOut) 504 else 0,
                if (timedOut) "TIMEOUT" else "NETWORK",
                if (timedOut) {
                    if (hasText) "连接超时，已保留已收内容" else "连接超时，请重试"
                } else e.message ?: "网络错误",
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
