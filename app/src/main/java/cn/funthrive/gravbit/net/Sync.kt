package cn.funthrive.gravbit.net

import cn.funthrive.gravbit.chat.Archive
import cn.funthrive.gravbit.chat.AppChat
import cn.funthrive.gravbit.chat.Fragment
import cn.funthrive.gravbit.chat.MsgStatus
import cn.funthrive.gravbit.chat.Role
import cn.funthrive.gravbit.chat.ShareImport
import cn.funthrive.gravbit.data.SessionStore
import cn.funthrive.gravbit.data.SettingsStore
import org.json.JSONArray
import org.json.JSONObject
import android.content.Context
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import java.io.ByteArrayInputStream
import java.util.zip.ZipInputStream

/**
 * 三端共享历史 · 增量同步（对齐 chat-demo syncRemote 语义，服务端 sync 冻结区端点）。
 * **属主口径（2026-11-20）：只拉不推**——本地会话不推送、不发墓碑（等管理端服务端累加接口后再开推）；
 * zip=官方归档 v3 明文（E2E 暂缓定案）；后保存者胜（毫秒 updatedAt）。
 * 注意：Kotlin 块注释可嵌套，注释文案禁写斜杠星序列（三坑①）。
 */
object Sync {

    @Volatile
    private var syncing = false
    private val pullLock = Any()
    @Volatile private var accountEpoch = 0L

    /** R38（#050-②）：登录后才允许同步；换号/登出清同步态 */
    @Volatile private var accountReady = false
    val canReadAccountHistory: Boolean get() = accountReady

    fun onLogin() { accountReady = true }

    fun reset() {
        synchronized(pullLock) {
            accountReady = false
            accountEpoch++
        }
        pendingPushIds.clear()
        tombstones.clear()
        savePending()
        saveTombstones()
    }

    /** 删除数据前先停同步（含等待在途请求结束）；余额/账号不受影响 */
    suspend fun pauseAndWait(timeoutMs: Long = 3_000L) {
        kotlinx.coroutines.withContext(Dispatchers.IO) {
            synchronized(pullLock) {
                accountReady = false
                accountEpoch++
            }
        }
        val deadline = System.currentTimeMillis() + timeoutMs
        while (syncing && System.currentTimeMillis() < deadline) {
            kotlinx.coroutines.delay(25L)
        }
    }

    /** 单飞：并发调用直接 skipped；账号模式恒开（无用户关闭入口） */
    suspend fun syncOnce(store: SessionStore, force: Boolean = false): String = kotlinx.coroutines.withContext(Dispatchers.IO) {
        // BYOK 零外发铁律：mode=byok 时所有 gate 请求整体跳过（含 sync manifest/chunk GET）
        if (cn.funthrive.gravbit.data.ByokStore.isByok) return@withContext "skipped"
        if (!accountReady) return@withContext "skipped"
        if (cn.funthrive.gravbit.chat.AppChat.streamingId != null) return@withContext "skipped"
        val pull = synchronized(pullLock) {
            val cookie = Http.authCookie
            if (syncing || !accountReady || cookie.isNullOrBlank() || store !== AppChat.storeForSync()) {
                return@withContext "skipped"
            }
            syncing = true
            AccountPull(store, cookie, accountEpoch)
        }
        android.util.Log.d("GravbitSync", "sync once start force=$force")
        try {
            val pulled = pullChanged(pull, force)
            try {
                settingsPullStep(pull)
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
            }
            val result = if (pulled > 0) "pulled" else "uptodate"
            android.util.Log.d("GravbitSync", "sync once result=$result pulled=$pulled")
            result
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            android.util.Log.d("GravbitSync", "sync once result=error")
            "error"
        } finally {
            syncing = false
        }
    }

    private class AccountPull(val store: SessionStore, val cookie: String, val epoch: Long) {
        fun current(): Boolean = accountReady && accountEpoch == epoch && Http.authCookie == cookie &&
            store === AppChat.storeForSync()

        fun commit(write: () -> Boolean): Boolean = synchronized(pullLock) { current() && write() }
    }

    private suspend fun manifest(cookie: String): JSONObject? = kotlinx.coroutines.withContext(Dispatchers.IO) {
        val resp = Http.requestJson("/sync/manifest?lite=1", sessionCookie = cookie)
        // 404=远端尚无全量基线（owner 新账号常见），401=未登录：均为正常语义，静默跳过
        if (resp.status == 404 || resp.status == 401) {
            android.util.Log.d("GravbitSync", "manifest ${resp.status} no-baseline (silent skip)")
            return@withContext null
        }
        if (resp.status != 200) throw Exception("manifest HTTP ${resp.status}")
        val obj = JSONObject(resp.text())
        android.util.Log.d("GravbitSync", "manifest status=200 sessions=" + (obj.optJSONObject("sessions")?.length() ?: 0))
        obj
    }

    /**
     * 服务端聊天记录列表（v2 会话由 chat 端点自动落库，但当前 manifest.sessions 只含历史 chunk 会话）。
     * 用列表兜底发现新会话，避免 B 设备登录后漏掉 A 刚发的会话；元数据统一成 manifest 形状。
     */
    private suspend fun conversationMetas(cookie: String): Map<String, JSONObject> = kotlinx.coroutines.withContext(Dispatchers.IO) {
        val out = LinkedHashMap<String, JSONObject>()
        val resp = Http.requestJson("/api/v1/me/conversations?lite=1", sessionCookie = cookie)
        if (resp.status != 200) throw IllegalStateException("conversation list HTTP ${resp.status}")
        val items = JSONObject(resp.text()).getJSONArray("items")
        for (i in 0 until items.length()) {
            val it = items.optJSONObject(i) ?: continue
            val id = it.optString("id", "")
            if (!Regex("^[A-Za-z0-9_-]{1,80}$").matches(id)) continue
            out[id] = JSONObject()
                .put("updatedAt", it.optString("updated_at", it.optString("updatedAt", "")))
                .put("version", it.optLong("version", -1))
                .put("pinned", it.optBoolean("pinned", false))
                .put("title", it.optString("title", ""))
        }
        out
    }

    /** 导入必须读到已落库的归档；普通同步和 409 恢复兼容 v2 文档和 zip chunk。 */
    suspend fun fetchSession(
        id: String,
        versionHint: Long = -1L,
        importCookie: String? = null,
        sessionCookie: String? = null,
        strict: Boolean = false,
    ): cn.funthrive.gravbit.chat.ChatSession? =
        kotlinx.coroutines.withContext(Dispatchers.IO) {
            if (!Regex("^[A-Za-z0-9_-]{1,80}$").matches(id)) return@withContext null
            val imported = ShareImport.isImportedSessionId(id)
            if (importCookie != null) {
                return@withContext if (imported) fetchSessionChunk(id, versionHint, importCookie) else null
            }
            val rich = if (imported) fetchSessionChunk(id, versionHint, sessionCookie = sessionCookie) else null
            val resp = Http.requestJson(
                "/api/v1/me/conversations/" + java.net.URLEncoder.encode(id, "UTF-8"),
                sessionCookie = sessionCookie,
            )
            if (resp.status == 200) {
                val session = if (rich == null) {
                    sessionFromConversation(JSONObject(resp.text()), id, versionHint)
                } else {
                    runCatching { sessionFromConversation(JSONObject(resp.text()), id, versionHint) }.getOrNull()
                }
                if (session != null) {
                    enrichAttachmentMeta(session, sessionCookie)
                    if (rich != null) {
                        mergeRemoteMessages(rich, session)
                        rich.serverVersion = maxOf(rich.serverVersion, session.serverVersion)
                        if (Archive.parseIso(session.updatedAt) >= Archive.parseIso(rich.updatedAt)) {
                            rich.updatedAt = session.updatedAt
                            rich.title = session.title?.takeIf { it.isNotBlank() } ?: rich.title
                            rich.pinned = session.pinned
                        }
                        return@withContext rich
                    }
                    android.util.Log.d("GravbitSync", "fetchSession $id via conversations ok=true")
                    return@withContext session
                }
            }
            if (strict && resp.status != 200 && resp.status != 404) {
                throw IllegalStateException("conversation detail HTTP ${resp.status}")
            }
            if (imported) rich else fetchSessionChunk(id, versionHint, sessionCookie = sessionCookie)
        }

    private fun fetchSessionChunk(
        id: String,
        versionHint: Long,
        importCookie: String? = null,
        sessionCookie: String? = null,
    ): cn.funthrive.gravbit.chat.ChatSession? {
        val chunk = Http.request(
            "/sync/chunk?id=" + java.net.URLEncoder.encode(id, "UTF-8"),
            readTimeoutMs = 20_000,
            followRedirects = importCookie == null,
            sessionCookie = importCookie ?: sessionCookie,
        )
        if (chunk.status != 200) return null
        val imported = ShareImport.isImportedSessionId(id)
        val session = unzipSession(chunk.body, id, requireVersion3 = importCookie != null) ?: return null
        if (imported && (session.id != id || session.messages.isEmpty())) return null
        if (versionHint >= 0) session.serverVersion = versionHint
        return session
    }

    /** 服务端 turns → 本地线性会话（只保留 user/assistant；409 恢复用） */
    private fun sessionFromConversation(
        doc: JSONObject,
        id: String,
        versionHint: Long,
    ): cn.funthrive.gravbit.chat.ChatSession? {
        val turns = doc.optJSONArray("turns") ?: return null
        val now = Archive.nowIso()
        val messages = ArrayList<cn.funthrive.gravbit.chat.ChatMessage>()
        var parent: Long? = null
        var nextId = 1L
        for (i in 0 until turns.length()) {
            val t = turns.optJSONObject(i) ?: continue
            val role = t.optString("role", "")
            if (role != "user" && role != "assistant") continue
            val text = turnText(t)
            val images = if (role == "user") turnAttachments(t, nextId) else mutableListOf()
            if (text.isBlank() && images.isEmpty()) continue
            val mid = nextId++
            val at = t.optString("at", "").ifBlank { doc.optString("updated_at", now) }
            val stopped = t.optBoolean("stopped", false)
            val frag = if (role == "user") {
                cn.funthrive.gravbit.chat.Fragment.Request(text, images)
            } else {
                cn.funthrive.gravbit.chat.Fragment.Response(text)
            }
            messages.add(
                cn.funthrive.gravbit.chat.ChatMessage(
                    id = mid,
                    parentId = parent,
                    role = if (role == "user") cn.funthrive.gravbit.chat.Role.USER else cn.funthrive.gravbit.chat.Role.ASSISTANT,
                    status = if (stopped || t.optBoolean("incomplete")) cn.funthrive.gravbit.chat.MsgStatus.INCOMPLETE
                    else cn.funthrive.gravbit.chat.MsgStatus.FINISHED,
                    thinkingEnabled = false,
                    searchEnabled = false,
                    accumulatedTokenUsage = 0L,
                    insertedAt = at,
                    fragments = java.util.concurrent.CopyOnWriteArrayList(listOf(frag)),
                ).also { it.stopRequested = stopped }
            )
            parent = mid
        }
        if (messages.isEmpty()) return null
        val updated = doc.optString("updated_at", "").ifBlank { messages.last().insertedAt }
        return cn.funthrive.gravbit.chat.ChatSession(
            id = id,
            title = doc.optString("title", ""),
            pinned = doc.optBoolean("pinned", false),
            currentMessageId = messages.last().id,
            insertedAt = messages.first().insertedAt,
            updatedAt = updated,
            messages = messages,
        ).also { it.serverVersion = maxOf(0L, versionHint, doc.optLong("version")) }
    }

    /** turn 文本：优先 text；缺失时拼接 content[].type=text */
    private fun turnText(t: JSONObject): String {
        val direct = t.optString("text", "")
        if (direct.isNotBlank()) return direct
        val arr = t.optJSONArray("content") ?: return ""
        val sb = StringBuilder()
        for (i in 0 until arr.length()) {
            val b = arr.optJSONObject(i) ?: continue
            if (b.optString("type") == "text") {
                val s = b.optString("text", "")
                if (s.isNotBlank()) {
                    if (sb.isNotEmpty()) sb.append('\n')
                    sb.append(s)
                }
            }
        }
        return sb.toString()
    }

    /** content/attachments → AttImage；同 name 的多个 file_id 合并为长图切片 */
    private fun turnAttachments(t: JSONObject, turnId: Long): MutableList<cn.funthrive.gravbit.chat.AttImage> {
        val out = LinkedHashMap<String, cn.funthrive.gravbit.chat.AttImage>()
        fun add(type: String, fileId: String, name: String, mime: String, size: Int, localOnly: Boolean = false) {
            if (fileId.isBlank()) return
            val key = (if (name.isBlank()) fileId else name) + "|" + mime
            val existing = out[key] ?: out.values.firstOrNull { it.fileIds.contains(fileId) }
            if (existing != null) {
                if (existing.fileIds.none { it == fileId }) existing.fileIds.add(fileId)
                existing.slices = existing.fileIds.size
                if (existing.fileId.isNullOrBlank()) existing.fileId = fileId
                if (localOnly) existing.localOnly = true
                if (name.isNotBlank() && (existing.name.isBlank() || existing.name.startsWith("image-") || existing.name.startsWith("document-"))) {
                    existing.name = name
                }
                if (size > 0 && existing.sizeBytes <= 0) existing.sizeBytes = size
                if (mime.isNotBlank() && existing.mime.isBlank()) existing.mime = mime
                if (type == "image") existing.isImage = true
            } else {
                val ids = mutableListOf(fileId)
                out[key] = cn.funthrive.gravbit.chat.AttImage(
                    id = "sync_" + turnId + "_" + out.size,
                    name = name.ifBlank { type + "-" + out.size },
                    sizeBytes = size,
                    mime = mime.ifBlank { if (type == "image") "image/*" else "application/octet-stream" },
                    isImage = type == "image",
                    localOnly = localOnly,
                    fileId = fileId,
                    fileIds = ids,
                    slices = 1,
                    state = "ready",
                )
            }
        }
        val content = t.optJSONArray("content")
        if (content != null) for (i in 0 until content.length()) {
            val b = content.optJSONObject(i) ?: continue
            val type = b.optString("type", "")
            if (type != "image" && type != "document") continue
            val src = b.optJSONObject("source")
            val fid = src?.optString("file_id", "")?.takeIf { it.isNotBlank() }
                ?: b.optString("file_id", "")
            add(type, fid, b.optString("name", ""), b.optString("mime", ""), b.optInt("size", 0), b.optBoolean("local_only", false))
        }
        val atts = t.optJSONArray("attachments")
        if (atts != null) for (i in 0 until atts.length()) {
            val a = atts.optJSONObject(i) ?: continue
            val type = a.optString("type", "")
            val fid = a.optString("file_id", "")
            add(type, fid, a.optString("name", ""), a.optString("mime", ""), a.optInt("size", 0), a.optBoolean("local_only", false))
        }
        return out.values.toMutableList()
    }

    /**
     * 服务端 content/attachments 只保证 file_id；名称/字节数可从 Files API 元数据补回。
     * 旧会话缺 name/size 时，用 `GET /files/<id>` 的 filename/bytes 还原附件卡显示。
     */
    private fun enrichAttachmentMeta(session: cn.funthrive.gravbit.chat.ChatSession, sessionCookie: String?) {
        for (m in session.messages) {
            for (f in m.fragments) {
                if (f !is cn.funthrive.gravbit.chat.Fragment.Request) continue
                for (im in f.images) {
                    val placeholder = im.name.startsWith("image-") || im.name.startsWith("document-")
                    if (!placeholder && im.sizeBytes > 0) continue
                    var total = 0
                    var name = ""
                    var mime = ""
                    for (fid in im.fileIds.ifEmpty { listOfNotNull(im.fileId) }) {
                        val resp = runCatching {
                            Http.requestJson("/files/" + java.net.URLEncoder.encode(fid, "UTF-8"), sessionCookie = sessionCookie)
                        }.getOrNull() ?: continue
                        if (resp.status != 200) continue
                        val o = runCatching { JSONObject(resp.text()) }.getOrNull() ?: continue
                        if (name.isBlank()) name = o.optString("filename", "")
                        total += o.optLong("bytes", 0L).toInt()
                        val mt = o.optString("mime", o.optString("content_type", ""))
                        if (mt.isNotBlank()) mime = mt
                    }
                    if (name.isNotBlank() && placeholder) im.name = name
                    if (total > 0) im.sizeBytes = total
                    if (mime.isNotBlank()) im.mime = mime
                    im.rev.intValue++
                }
            }
        }
    }

    /** 隐藏自测：用 v2 turns JSON 走同一 sessionFromConversation，返回摘要 */
    fun debugParseConversation(json: String): String {
        return try {
            val s = sessionFromConversation(JSONObject(json), "selftest", -1) ?: return "null"
            val user = s.messages.firstOrNull { it.role == cn.funthrive.gravbit.chat.Role.USER }
            val req = user?.fragments?.filterIsInstance<cn.funthrive.gravbit.chat.Fragment.Request>()?.firstOrNull()
            val imgs = req?.images ?: emptyList()
            val stopped = s.messages.firstOrNull { it.role == cn.funthrive.gravbit.chat.Role.ASSISTANT }?.status == cn.funthrive.gravbit.chat.MsgStatus.INCOMPLETE
            "pinned=" + s.pinned + " images=" + imgs.size + " fileIds=" + imgs.joinToString(";") { it.fileIds.joinToString(",") } +
                " slices=" + imgs.joinToString(";") { it.slices.toString() } + " stopped=" + stopped + " title=" + s.title
        } catch (e: Exception) {
            "FAIL " + e.javaClass.simpleName + ": " + e.message
        }
    }

    /** manifest session 的更新时间兼容 camel/snake/字符串/millis；缺失返回 0 */
    private fun remoteUpdatedMs(meta: JSONObject?): Long {
        meta ?: return 0L
        val v = meta.opt("updatedAt") ?: meta.opt("updated_at") ?: meta.opt("updated_at_ms") ?: return 0L
        return when (v) {
            is Number -> v.toLong()
            is String -> v.toLongOrNull() ?: Archive.parseIso(v)
            else -> 0L
        }
    }

    /** manifest/list doc 的 title/pinned/updatedAt 应用到本地；返回是否有变化 */
    private fun applyRemoteMeta(meta: JSONObject?, s: cn.funthrive.gravbit.chat.ChatSession): Boolean {
        meta ?: return false
        var changed = false
        if (meta.has("pinned") && s.pinned != meta.optBoolean("pinned", s.pinned)) {
            s.pinned = meta.optBoolean("pinned", s.pinned)
            changed = true
        }
        val title = meta.optString("title", "")
        if (title.isNotBlank() && title != s.title) {
            s.title = title
            changed = true
        }
        // #136 A6：远端扁平 doc 只推进时间戳，不替换本地 messages；时间只前进不后退。
        val remoteMs = remoteUpdatedMs(meta)
        val localMs = Archive.parseIso(s.updatedAt)
        if (remoteMs > 0L && remoteMs > localMs) {
            s.updatedAt = Archive.formatIso(remoteMs)
            changed = true
        }
        return changed
    }

    /** 远端扁平消息的主文本：user=REQUEST，assistant=所有 RESPONSE 拼接 */
    private fun messagePlainText(m: cn.funthrive.gravbit.chat.ChatMessage): String {
        if (m.role == cn.funthrive.gravbit.chat.Role.USER) {
            return (m.fragments.filterIsInstance<cn.funthrive.gravbit.chat.Fragment.Request>()
                .firstOrNull()?.content ?: "").trim()
        }
        return assistantText(m).trim()
    }

    private fun assistantText(m: cn.funthrive.gravbit.chat.ChatMessage): String = buildString {
        for (fragment in m.fragments) {
            if (fragment is Fragment.Response) append(fragment.content)
        }
    }

    /**
     * 账号模式流式被系统杀掉后，本地最后一条 assistant 可能只有前缀；远端 doc 完成时补全正文，
     * 保留本地 Think/ToolSearch/citations/variants。
     */
    private fun fillAssistantSuffix(
        local: cn.funthrive.gravbit.chat.ChatMessage,
        remoteText: String,
        remoteStatus: cn.funthrive.gravbit.chat.MsgStatus,
    ): Boolean {
        val prefix = assistantText(local).trimStart()
        val completed = remoteText.trimStart()
        if (completed.length <= prefix.length || !completed.startsWith(prefix)) return false
        val lastResponse = local.fragments.indexOfLast { it is Fragment.Response }
        if (lastResponse < 0) {
            local.fragments.add(Fragment.Response(remoteText))
        } else {
            val current = local.fragments[lastResponse] as Fragment.Response
            local.fragments[lastResponse] = current.copy(content = current.content + completed.substring(prefix.length))
        }
        // #141：后端续跑完成后远端状态=FINISHED；本地前缀补全必须同步收尾状态，不能停在 INCOMPLETE。
        if (local.status != remoteStatus) local.status = remoteStatus
        local.rev.intValue++
        return true
    }

    /**
     * #136 A6：把远端扁平 turns 合并进本地会话。
     * 本地消息按 role + 主文本顺序对齐保留（富 fragments/citations/variants 不动）；
     * 远端多出的 turn 追加为扁平消息。远端更少/更旧不会删除本地消息。
     */
    internal fun mergeRemoteMessages(
        local: cn.funthrive.gravbit.chat.ChatSession,
        remote: cn.funthrive.gravbit.chat.ChatSession,
    ): Int {
        val remoteMsgs = remote.messages
        if (remoteMsgs.isEmpty()) return 0
        val localMsgs = local.messages
        val matched = BooleanArray(localMsgs.size)
        val extra = ArrayList<cn.funthrive.gravbit.chat.ChatMessage>()
        var filled = 0
        var from = 0
        var previousLocalIndex = -1
        for (rm in remoteMsgs) {
            val text = messagePlainText(rm)
            val nextLocal = previousLocalIndex + 1
            val localReply = localMsgs.getOrNull(nextLocal)
            val localQuestion = localMsgs.getOrNull(previousLocalIndex)?.takeIf { it.role == Role.USER }
            if (rm.role == Role.ASSISTANT && localReply?.role == Role.ASSISTANT && localReply.stopRequested &&
                localQuestion != null && localReply.parentId == localQuestion.id
            ) {
                val frozen = messagePlainText(localReply)
                if (text.startsWith(frozen) || frozen.startsWith(text)) {
                    // The server can have received more tokens before the explicit stop reached it.
                    matched[nextLocal] = true
                    from = nextLocal + 1
                    previousLocalIndex = nextLocal
                    continue
                }
            }
            var found = -1
            for (i in from until localMsgs.size) {
                if (matched[i]) continue
                val lm = localMsgs[i]
                if (lm.role == rm.role && messagePlainText(lm) == text) {
                    found = i
                    break
                }
            }
            // 只补已对应到同一提问的最后一轮，避免把其他轮次的回答填进空壳。
            val li = localMsgs.lastIndex
            if (rm.role == Role.ASSISTANT && previousLocalIndex in 0 until li && !matched[li]) {
                val lm = localMsgs[li]
                val parent = localMsgs[previousLocalIndex]
                if (lm.role == Role.ASSISTANT && !lm.stopRequested && parent.role == Role.USER && lm.parentId == parent.id) {
                    val localText = messagePlainText(lm)
                    if (found == li && text.isNotEmpty() && rm.status == MsgStatus.FINISHED &&
                        (lm.status == MsgStatus.WIP || lm.status == MsgStatus.INCOMPLETE)
                    ) {
                        lm.status = rm.status
                        lm.rev.intValue++
                        filled++
                    } else if (found < 0 && fillAssistantSuffix(lm, assistantText(rm), rm.status)) {
                        found = li
                        filled++
                    } else if (found < 0 && text.isNotEmpty() && localText.startsWith(text)) {
                        // 较短的远端前缀保留本地正文与状态。
                        found = li
                    }
                }
            }
            previousLocalIndex = found
            if (found >= 0) {
                matched[found] = true
                from = found + 1
            } else {
                extra.add(rm)
            }
        }
        if (extra.isNotEmpty()) {
            var parentId = localMsgs.lastOrNull()?.id
            var nextId = local.nextMessageId()
            for (rm in extra) {
                val copy = cn.funthrive.gravbit.chat.ChatMessage(
                    id = nextId++,
                    parentId = parentId,
                    role = rm.role,
                    status = rm.status,
                    thinkingEnabled = rm.thinkingEnabled,
                    searchEnabled = rm.searchEnabled,
                    accumulatedTokenUsage = rm.accumulatedTokenUsage,
                    insertedAt = rm.insertedAt,
                    fragments = rm.fragments.toMutableList(),
                )
                copy.stopRequested = rm.stopRequested
                localMsgs.add(copy)
                parentId = copy.id
            }
            local.currentMessageId = parentId ?: local.currentMessageId
        }
        return extra.size + filled
    }

    /** 拉缺失/更新的会话 + 应用远端墓碑；返回拉取数 */
    private suspend fun pullChanged(pull: AccountPull, force: Boolean): Int = kotlinx.coroutines.withContext(Dispatchers.IO) {
        val store = pull.store
        val conversationList = async { conversationMetas(pull.cookie) }
        val remote = manifest(pull.cookie) ?: JSONObject()
        val listed = conversationList.await()
        // deleted / deleted_sessions 都先落 tombstone 并删本地，避免后续 merged 循环再把已删会话拉回
        var pulled = synchronized(pullLock) {
            if (!pull.current()) return@withContext 0
            applyRemoteDeletes(store, remote)
        }
        val remoteSessions = remote.optJSONObject("sessions") ?: JSONObject()
        // manifest.sessions 目前只覆盖 sync chunk 会话；chat 自动记录的会话只在 conversation 列表里，
        // 不合并会导致 B 设备首次登录看不到 A 刚发的会话（含附件/停止/置顶元数据）。
        val merged = LinkedHashMap<String, JSONObject>()
        val manifestKeys = remoteSessions.keys()
        while (manifestKeys.hasNext()) {
            val id = manifestKeys.next()
            if (Regex("^[A-Za-z0-9_-]{1,80}$").matches(id)) remoteSessions.optJSONObject(id)?.let { merged[id] = it }
        }
        for ((id, meta) in listed) {
            if (id !in merged || remoteUpdatedMs(meta) >= remoteUpdatedMs(merged[id])) {
                merged[id] = meta
            }
        }
        android.util.Log.d("GravbitSync", "pull merged manifest=" + merged.size + " list=" + listed.size)
        val activeId = AppChat.activeId
        val ordered = merged.entries.sortedWith(
            compareByDescending<Map.Entry<String, JSONObject>> { it.key == activeId }
                .thenByDescending { remoteUpdatedMs(it.value) },
        )
        var failed = false
        suspend fun fetchDetail(id: String) = try {
            fetchSession(id, sessionCookie = pull.cookie, strict = true)
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            failed = true
            null
        }
        for ((id, meta) in ordered) {
            if (!pull.current()) break
            if (isTombstoned(id)) continue
            val remoteMs = remoteUpdatedMs(meta)
            val local = store.load(id)
            val previousUpdatedAt = local?.updatedAt
            val previousVersion = local?.serverVersion
            val localMs = Archive.parseIso(previousUpdatedAt.orEmpty())
            if (local != null) {
                if (local.messages.any { it.pendingRequestId != null }) continue
                val newerVersion = meta.optLong("version", -1) > local.serverVersion
                // 远端元数据缺时间或比本地旧：不降级；本地消息/标题/置顶都不动。
                if (!newerVersion && (remoteMs <= 0L || remoteMs < localMs)) {
                    android.util.Log.d("GravbitSync", "pull skip-older id=$id remote=$remoteMs local=$localMs")
                    continue
                }
                // #136 A6：只 pull 远端新增 turn；本地富消息按 role/text 对齐保留。
                // 旧版可能已推进时间戳却未补回正文。手动刷新时允许重新拉取这样的尾消息。
                val tail = local.messages.lastOrNull()
                val retryTail = force && tail?.role == Role.ASSISTANT &&
                    (tail.status == MsgStatus.WIP || tail.status == MsgStatus.INCOMPLETE || assistantText(tail).isBlank())
                val needsDetail = remoteMs > localMs || newerVersion || retryTail
                val session = if (needsDetail) {
                    fetchDetail(id) ?: continue
                } else null
                val sessionMs = session?.let { Archive.parseIso(it.updatedAt) } ?: 0L
                if (session != null && session.serverVersion <= local.serverVersion && sessionMs > 0L && sessionMs < localMs) {
                    android.util.Log.d("GravbitSync", "pull skip-older-doc id=$id doc=$sessionMs local=$localMs")
                    continue
                }
                var changed = applyRemoteMeta(meta, local)
                if (session != null) {
                    val appended = mergeRemoteMessages(local, session)
                    if (session.serverVersion > local.serverVersion) {
                        local.serverVersion = session.serverVersion
                        changed = true
                    }
                    if (appended > 0) {
                        changed = true
                        android.util.Log.d("GravbitSync", "pull merge id=$id appended=$appended")
                    }
                    if (sessionMs > 0L && sessionMs > Archive.parseIso(local.updatedAt)) {
                        local.updatedAt = Archive.formatIso(sessionMs)
                        changed = true
                    }
                }
                if (changed && pull.commit { store.savePulled(local, previousUpdatedAt, previousVersion) }) pulled++
                continue
            }
            // 本地无此会话：无论 manifest 是否给 updatedAt 都必须拉详情；否则新设备首登会漏会话
            val session = fetchDetail(id)
            // manifest 的 updatedAt 可能比 zip 内 updated_at 早几毫秒（push-chunk 两次取时），
            // 不能用 remoteMs 卡 zip；只拒绝比本地更旧的详情，避免网页改名/置顶永远拉不下来。
            val sessionMs = session?.let { Archive.parseIso(it.updatedAt) } ?: 0L
            if (session != null && (sessionMs <= 0L || sessionMs >= localMs) && !isTombstoned(id)) {
                applyRemoteMeta(meta, session)
                if (pull.commit { store.savePulled(session, null, null) }) pulled++
            }
        }
        if (failed && pulled == 0) throw IllegalStateException("conversation detail fetch failed")
        pulled
    }

    /**
     * 合并 manifest 的 deleted / deleted_sessions 到本地 tombstone：
     * - deleted 为 {id: ms}；deleted_sessions 兼容数组、对象、字符串列表；
     * - 删除本地 session JSON + meta（附件元数据随 session JSON）；
     * - tombstone 持久化，后续 pull 跳过、push 拒绝复活。
     */
    internal fun applyRemoteDeletes(store: SessionStore, remote: JSONObject): Int {
        val ids = LinkedHashSet<String>()
        fun addId(raw: String?) {
            val id = raw?.trim().orEmpty()
            if (Regex("^[A-Za-z0-9_-]{1,80}$").matches(id)) ids.add(id)
        }
        fun addObject(obj: JSONObject?) {
            val keys = obj?.keys() ?: return
            while (keys.hasNext()) addId(keys.next())
        }
        fun addArray(arr: JSONArray?) {
            if (arr == null) return
            for (i in 0 until arr.length()) {
                when (val v = arr.opt(i)) {
                    is String -> addId(v)
                    is JSONObject -> addId(
                        v.optString("id").ifBlank {
                            v.optString("session_id").ifBlank { v.optString("sessionId") }
                        },
                    )
                    else -> Unit
                }
            }
        }
        addObject(remote.optJSONObject("deleted"))
        when (val ds = remote.opt("deleted_sessions")) {
            is JSONObject -> addObject(ds)
            is JSONArray -> addArray(ds)
            is String -> addId(ds)
        }
        if (ids.isEmpty()) return 0
        for (id in ids) {
            tombstones.add(id)
            pendingPushIds.remove(id)
            store.delete(id)
        }
        saveTombstones()
        android.util.Log.d("GravbitSync", "deleted applied=${ids.size} ids=$ids")
        return ids.size
    }

    /** 供自测：已 tombstone 的 id 不应再被 push。 */
    internal fun pushWouldSkip(id: String): Boolean = isTombstoned(id)

    /**
     * 本地自测（隐藏 extra 触发）：两个临时 SessionStore 模拟 A/B 两库。
     * A 删除 → B 从 manifest 收到 deleted / deleted_sessions → B 本地消失；
     * 已 tombstone 的 id 在 B 再 push 时被跳过；A 重复删除幂等。
     */
    internal fun selftestTombstones(context: Context): String {
        val root = java.io.File(context.cacheDir, "sync_tombstone_selftest")
        root.deleteRecursively()
        val aDir = java.io.File(root, "a")
        val bDir = java.io.File(root, "b")
        val storeA = SessionStore(aDir)
        val storeB = SessionStore(bDir)
        val now = Archive.nowIso()
        val id1 = "delprobeA" + System.currentTimeMillis()
        val id2 = "delprobeB" + System.currentTimeMillis()
        fun session(id: String) = cn.funthrive.gravbit.chat.ChatSession(
            id = id, title = "tombstone probe", pinned = false, currentMessageId = 0L,
            insertedAt = now, updatedAt = now, messages = mutableListOf(),
        )
        storeA.save(session(id1)); storeB.save(session(id1))
        storeA.save(session(id2)); storeB.save(session(id2))
        // A 本地删除 + tombstone
        storeA.delete(id1)
        storeA.delete(id2)
        tombstones.add(id1); tombstones.add(id2)
        saveTombstones()
        // B 拉 manifest：一个走 deleted 对象，一个走 deleted_sessions 数组
        val remote = JSONObject()
            .put("deleted", JSONObject().put(id1, 0L))
            .put("deleted_sessions", JSONArray().put(id2))
        val applied = applyRemoteDeletes(storeB, remote)
        val bGone = storeB.load(id1) == null && storeB.load(id2) == null
        val pushSkipped = pushWouldSkip(id1) && pushWouldSkip(id2)
        // A 本地再次删除应幂等（不抛异常）
        val idempotent = runCatching { storeA.delete(id1); storeA.delete(id2) }.isSuccess
        val aStillDeleted = storeA.load(id1) == null && storeA.load(id2) == null
        tombstones.remove(id1); tombstones.remove(id2)
        saveTombstones()
        root.deleteRecursively()
        val ok = applied == 2 && bGone && pushSkipped && idempotent && aStillDeleted
        return (if (ok) "PASS" else "FAIL") +
            " applied=$applied bGone=$bGone pushSkipped=$pushSkipped idempotent=$idempotent aStillDeleted=$aStillDeleted"
    }

    /* ── 设置 blob：只拉（应用远端认识的键），不推送 ── */

    private const val KEY_LAST_APPLIED = "sync_settings_last_applied"

    private var settingsPrefs: android.content.SharedPreferences? = null

    private val tombstones = linkedSetOf<String>()
    private fun saveTombstones() {
        runCatching {
            settingsPrefs?.edit()?.putString("local_tombstones", org.json.JSONArray(tombstones.toList()).toString())?.apply()
        }
    }

    fun isTombstoned(id: String): Boolean = tombstones.contains(id)

    /** 本地删除：写墓碑并通知服务端删除（失败保留墓碑，防 pull 复活） */
    suspend fun deleteRemote(id: String) = kotlinx.coroutines.withContext(Dispatchers.IO) {
        tombstones.add(id)
        saveTombstones()
        if (cn.funthrive.gravbit.data.ByokStore.isByok || Http.authCookie.isNullOrBlank()) return@withContext
        for (attempt in 1..2) {
            val r = runCatching {
                Http.request("/sync/delete-chunk?id=" + java.net.URLEncoder.encode(id, "UTF-8"), method = "POST")
            }.getOrNull()
            android.util.Log.d("GravbitSync", "delete id=$id status=${r?.status ?: -1}")
            if (r != null && r.status in 200..299) return@withContext
            kotlinx.coroutines.delay(400L * attempt)
        }
    }

    fun initSettingsPrefs(context: android.content.Context) {
        settingsPrefs = context.getSharedPreferences("gravbit_sync", Context.MODE_PRIVATE)
        // 本地墓碑（删除后防 pull 复活）
        tombstones.clear()
        runCatching {
            val arr = org.json.JSONArray(settingsPrefs?.getString("local_tombstones", "[]") ?: "[]")
            for (i in 0 until arr.length()) arr.optString(i).takeIf { it.isNotBlank() }?.let { tombstones.add(it) }
        }
        // R22：跨重启保留「未同步」会话 id
        pendingPushIds.clear()
        runCatching {
            val arr = org.json.JSONArray(settingsPrefs?.getString("pending_push", "[]") ?: "[]")
            for (i in 0 until arr.length()) arr.optString(i).takeIf { it.isNotBlank() }?.let { pendingPushIds.add(it) }
        }
    }

    /** R22：失败重试 3 次后仍未上传的会话（DataControls 显示数量+手动重试） */
    val pendingPushIds = androidx.compose.runtime.mutableStateListOf<String>()

    private fun savePending() {
        runCatching {
            settingsPrefs?.edit()?.putString("pending_push", org.json.JSONArray(pendingPushIds.toList()).toString())?.apply()
        }
    }

    data class PushResult(val pushed: Int, val failed: List<String>)

    /**
     * R22：对变更会话一次性 POST /sync/push-chunk（官方单会话 zip；失败重试 3 次）。
     * 仅 platform 模式（BYOK 纯本地）；不发墓碑（删除走既有语义）。
     */
    suspend fun pushSessions(store: SessionStore, ids: List<String>): PushResult =
        kotlinx.coroutines.withContext(Dispatchers.IO) {
            if (cn.funthrive.gravbit.data.ByokStore.isByok) return@withContext PushResult(0, emptyList())
            if (Http.authCookie.isNullOrBlank()) return@withContext PushResult(0, ids)
            var pushed = 0
            val failed = ArrayList<String>()
            for (id in ids.distinct()) {
                if (isTombstoned(id)) {
                    pendingPushIds.remove(id)
                    android.util.Log.d("GravbitSync", "push skip tombstoned id=$id")
                    continue
                }
                if (!Regex("^[A-Za-z0-9_-]{1,80}$").matches(id)) {
                    android.util.Log.e("GravbitSync", "push skip invalid id=$id")
                    failed.add(id)
                    continue
                }
                val s = store.load(id) ?: continue
                val zip = runCatching { cn.funthrive.gravbit.chat.HistoryArchive.exportSessionZip(s, metaFirst = true) }.getOrNull()
                if (zip == null) {
                    failed.add(id)
                    continue
                }
                var ok = false
                var lastStatus = -1
                // 服务端 updatedAt 期望 epoch 毫秒（Number()），传 ISO 会被判无效 404
                val updatedAtMs = cn.funthrive.gravbit.chat.Archive.parseIso(s.updatedAt)
                if (updatedAtMs <= 0L) {
                    android.util.Log.e("GravbitSync", "push skip id=$id invalid updatedAt=${s.updatedAt}")
                    failed.add(id)
                    if (!pendingPushIds.contains(id)) pendingPushIds.add(id)
                    continue
                }
                for (attempt in 1..3) {
                    val r = runCatching {
                        val title = s.title?.takeIf { it.isNotBlank() }?.let {
                            "&title=" + java.net.URLEncoder.encode(it, "UTF-8")
                        } ?: ""
                        val url = "/sync/push-chunk?id=" + java.net.URLEncoder.encode(id, "UTF-8") +
                            "&updatedAt=" + updatedAtMs + title
                        Http.request(url, method = "POST", bodyBytes = zip, contentType = "application/zip")
                    }.getOrNull()
                    lastStatus = r?.status ?: -1
                    if (r != null && r.status in 200..299) {
                        ok = true
                        break
                    }
                    kotlinx.coroutines.delay(400L * attempt)
                }
                android.util.Log.d("GravbitSync", "push id=$id updatedAt=$updatedAtMs ok=$ok status=$lastStatus")
                if (ok) {
                    pushed++
                    pendingPushIds.remove(id)
                } else {
                    failed.add(id)
                    if (!pendingPushIds.contains(id)) pendingPushIds.add(id)
                }
            }
            savePending()
            PushResult(pushed, failed)
        }

    private suspend fun settingsPullStep(pull: AccountPull): Unit = kotlinx.coroutines.withContext(Dispatchers.IO) {
        if (!pull.current()) return@withContext
        val prefs = settingsPrefs ?: return@withContext
        val resp = Http.requestJson("/sync/settings", sessionCookie = pull.cookie)
        if (resp.status != 200) return@withContext
        val o = JSONObject(resp.text())
        val updatedAt = o.optString("updatedAt", "")
        val remoteBlob = o.optJSONObject("blob") ?: return@withContext
        synchronized(pullLock) {
            if (!pull.current() || updatedAt.isBlank() || updatedAt == prefs.getString(KEY_LAST_APPLIED, null)) {
                return@withContext
            }
            // 只动本端认识的键（与 web 的 applySettingsBlob 同语义）
            remoteBlob.optString("model").takeIf { it in setOf(SettingsStore.MODEL_STANDARD, SettingsStore.MODEL_FLAGSHIP) }
                ?.let { SettingsStore.updateModel(it) }
            if (remoteBlob.has("thinking")) SettingsStore.updateThinking(remoteBlob.optBoolean("thinking"))
            if (remoteBlob.has("search")) SettingsStore.updateSearch(remoteBlob.optBoolean("search"))
            remoteBlob.optString("themePreference").takeIf { it in setOf("system", "light", "dark") }
                ?.let { SettingsStore.updateThemePreference(it) }
            prefs.edit().putString(KEY_LAST_APPLIED, updatedAt).apply()
        }
    }

    /* ── 官方归档 v3 zip 提取（pull 用；条目顺序与 web exportArchive 一致：manifest 首条目） ── */

    /** 从归档 zip 提取会话（找 chat_sessions/{id}.json；忽略 manifest/index/user/图片条目）。
     *  注意：web/gate 归档的 STORED 条目带 data descriptor，ZipInputStream 只能识别首条目；
     *  落临时文件后用 ZipFile 走中央目录，兼容 STORED/deflate 与任意条目顺序。 */
    fun unzipSession(
        zip: ByteArray,
        expectedId: String,
        requireVersion3: Boolean = false,
    ): cn.funthrive.gravbit.chat.ChatSession? {
        val tmp = try {
            java.io.File.createTempFile("gravbit-sync-", ".zip")
        } catch (e: Exception) {
            android.util.Log.d("GravbitSync", "unzip tmp fail ${e.javaClass.simpleName}")
            return null
        }
        return try {
            tmp.writeBytes(zip)
            java.util.zip.ZipFile(tmp).use { zf ->
                if (requireVersion3) {
                    val manifest = zf.getEntry("manifest.json") ?: return null
                    if (manifest.size !in 1L..64_000L) return null
                    val metadata = zf.getInputStream(manifest).use { JSONObject(it.reader(Charsets.UTF_8).readText()) }
                    if (metadata.optInt("export_format_version") != 3) return null
                }
                val entry = zf.getEntry("chat_sessions/$expectedId.json")
                if (entry == null) {
                    android.util.Log.d("GravbitSync", "unzip no-entry id=$expectedId size=${zip.size}")
                    return null
                }
                val text = zf.getInputStream(entry).use { it.readBytes().toString(Charsets.UTF_8) }
                val parsed = Archive.fromJson(text)
                if (parsed == null) android.util.Log.d("GravbitSync", "unzipSession parse null id=$expectedId chars=${text.length}")
                parsed
            }
        } catch (e: Exception) {
            android.util.Log.d("GravbitSync", "unzip fail id=$expectedId ${e.javaClass.simpleName}: ${e.message}")
            null
        } finally {
            runCatching { tmp.delete() }
        }
    }
}
