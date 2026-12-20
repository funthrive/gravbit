package cn.funthrive.gravbit.chat

import cn.funthrive.gravbit.data.SessionStore
import org.json.JSONArray
import org.json.JSONObject
import java.io.BufferedInputStream
import java.io.BufferedOutputStream
import java.io.File
import java.io.FileOutputStream
import java.io.InputStream
import java.util.zip.ZipEntry
import java.util.zip.ZipInputStream
import java.util.zip.ZipOutputStream

/**
 * R9-7 官方历史 zip 导入导出（基准=归档字段对齐基准表 v1.1）。
 * 导出：manifest.json 首条目 {export_format_version:3} + chat_sessions/{id}.json；
 *  - 消息 id 线性重编号 1..n（父节点优先，保证 parent_id<id）；current_message_id 同步映射；
 *  - accumulated_token_usage：user 恒 0（本地已符合）；
 *  - RESPONSE 相邻同类合并（导出保险，本地多为单块）；
 *  - 时间戳=本地即 UTC 毫秒 Z 格式，无需转换；
 *  - gravbit_variants 私有键随消息带出（官方忽略未知字段）。
 * 导入：严格校验 manifest 版本=3；会话容器宽容解析（未知片段类型丢弃）；不解压图片二进制（缺原件只存名，官方同义）。
 */
object HistoryArchive {

    /** R14：addedSessions=新增会话数；mergedMessages=合并进既有会话的消息增量；skipped=无法解析的会话数 */
    data class ImportResult(
        val addedSessions: Int,
        val mergedMessages: Int,
        val skipped: Int,
        /** R22：本次导入变更的会话 id（供 platform 模式 push-chunk） */
        val changedIds: List<String> = emptyList(),
        val writeFailures: Int = 0,
    ) {
        @Suppress("unused")
        val imported: Int get() = addedSessions
    }

    fun exportZip(dir: File, sessions: List<ChatSession>, namePrefix: String = "deepseek_data"): File {
        dir.mkdirs()
        val ts = Archive.formatIso(System.currentTimeMillis()).replace(":", "").replace("-", "")
        val f = File(dir, "$namePrefix-$ts.zip")
        ZipOutputStream(BufferedOutputStream(FileOutputStream(f))).use { z ->
            z.putNextEntry(ZipEntry("manifest.json"))
            z.write("{\"export_format_version\":3}".toByteArray(Charsets.UTF_8))
            z.closeEntry()
            val index = JSONArray()
            for (s in sessions) {
                z.putNextEntry(ZipEntry("chat_sessions/${s.id}.json"))
                z.write(sessionToArchiveJson(s).toByteArray(Charsets.UTF_8))
                z.closeEntry()
                index.put(
                    JSONObject()
                        .put("id", s.id)
                        .put("title", s.title ?: JSONObject.NULL)
                        .put("pinned", s.pinned)
                        .put("message_count", s.messages.size)
                        .put("inserted_at", Archive.formatIso(isoToMs(s.insertedAt)))
                        .put("updated_at", Archive.formatIso(isoToMs(s.updatedAt))),
                )
            }
            // A-14：#017 审计补齐——官方 v3 索引（与 Web chat_session_index.json 同字段）
            z.putNextEntry(ZipEntry("chat_session_index.json"))
            z.write(index.toString().toByteArray(Charsets.UTF_8))
            z.closeEntry()
        }
        return f
    }

    /**
     * R22：单会话官方归档 zip（push-chunk 载荷，结构同 Web exportOneSession）。
     * metaFirst=true 时把会话 JSON 放首条：服务端 push-chunk 读 title/pinned 时可能只看首个
     * JSON/会话条目，官方默认顺序先命中 manifest.json，导致置顶/标题不落库。
     */
    fun exportSessionZip(s: ChatSession, metaFirst: Boolean = false): ByteArray {
        val bos = java.io.ByteArrayOutputStream()
        ZipOutputStream(BufferedOutputStream(bos)).use { z ->
            fun put(name: String, text: String) {
                z.putNextEntry(ZipEntry(name))
                z.write(text.toByteArray(Charsets.UTF_8))
                z.closeEntry()
            }
            val idx = JSONArray().put(
                JSONObject()
                    .put("id", s.id)
                    .put("title", s.title ?: JSONObject.NULL)
                    .put("pinned", s.pinned)
                    .put("message_count", s.messages.size)
                    .put("inserted_at", Archive.formatIso(isoToMs(s.insertedAt)))
                    .put("updated_at", Archive.formatIso(isoToMs(s.updatedAt))),
            ).toString()
            val manifest = "{\"export_format_version\":3}"
            val sessionJson = sessionToArchiveJson(s)
            if (metaFirst) {
                // 首条必须是会话 JSON：服务端 push-chunk 取 title/pinned 时可能只认它
                put("chat_sessions/${s.id}.json", sessionJson)
                put("chat_session_index.json", idx)
                put("manifest.json", manifest)
            } else {
                put("manifest.json", manifest)
                put("chat_sessions/${s.id}.json", sessionJson)
                put("chat_session_index.json", idx)
            }
        }
        return bos.toByteArray()
    }

    /** 会话→官方归档 JSON：id 重编号/父链映射/相邻 RESPONSE 合并/[citation:N] 剥除 */
    fun sessionToArchiveJson(s: ChatSession): String {
        val msgs = JSONArray()
        // 线性重编号（父节点优先：本地链天然有序，parent<id 保证）
        val idMap = HashMap<Long, Int>()
        var n = 0
        val ordered = s.messages.sortedBy { it.id }
        // 保证父先于子：迭代稳定排序即可（本地链 id 单调递增）
        for (m in ordered) {
            n += 1
            idMap[m.id] = n
        }
        for (m in ordered) {
            val mo = JSONObject()
            mo.put("id", idMap[m.id]!!)
            mo.put("parent_id", m.parentId?.let { idMap[it] } ?: JSONObject.NULL)
            mo.put("role", m.role.name)
            mo.put("status", m.status.name)
            mo.put("thinking_enabled", m.thinkingEnabled)
            mo.put("search_enabled", m.searchEnabled)
            mo.put("accumulated_token_usage", if (m.role == Role.USER) 0L else m.accumulatedTokenUsage)
            mo.put("inserted_at", Archive.formatIso(isoToMs(m.insertedAt)))
            val frags = JSONArray()
            // 相邻 RESPONSE 合并 + [citation:N] 剥除
            var pendingResponse: StringBuilder? = null
            val pendingCitations = ArrayList<Citation>()
            fun flushResponse() {
                pendingResponse?.let { sb ->
                    val o = JSONObject().put("type", "RESPONSE").put("content", CITATION_TAG.replace(sb.toString(), ""))
                    if (pendingCitations.isNotEmpty()) {
                        val citations = JSONArray()
                        for (citation in pendingCitations) {
                            citations.put(JSONObject()
                                .put("url", citation.url)
                                .put("title", citation.title ?: JSONObject.NULL)
                                .put("cited_text", citation.citedText))
                        }
                        o.put("citations", citations)
                    }
                    frags.put(o)
                }
                pendingResponse = null
                pendingCitations.clear()
            }
            for (f in m.fragments) {
                if (f is Fragment.Response) {
                    if (pendingResponse == null) pendingResponse = StringBuilder()
                    pendingResponse!!.append(f.content)
                    pendingCitations.addAll(f.citations)
                    continue
                }
                flushResponse()
                when (f) {
                    is Fragment.Request -> {
                        val ro = JSONObject().put("type", "REQUEST").put("content", f.content)
                        Archive.imagesToJson(f.images)?.let { ro.put("images", it) }
                        frags.put(ro)
                    }
                    is Fragment.Think -> frags.put(
                        JSONObject().put("type", "THINK").put("content", f.content)
                            .put("elapsed_secs", f.elapsedSecs ?: JSONObject.NULL)
                    )
                    is Fragment.TemplateResponse -> frags.put(JSONObject().put("type", "TEMPLATE_RESPONSE").put("content", f.content))
                    is Fragment.ContentRisk -> frags.put(JSONObject().put("type", "CONTENT_RISK").put("content", f.content).put("style", f.style))
                    is Fragment.Tip -> frags.put(JSONObject().put("type", "TIP").put("content", f.content).put("style", f.style))
                    is Fragment.PartialFileRead -> frags.put(JSONObject().put("type", "PARTIAL_FILE_READ").put("ratio", f.ratio))
                    is Fragment.ToolOpen -> frags.put(
                        JSONObject().put("type", "TOOL_OPEN")
                            .put("status", f.status)
                            .put("url", f.url ?: JSONObject.NULL)
                            .put("title", f.title ?: JSONObject.NULL)
                            .put("snippet", f.snippet ?: JSONObject.NULL)
                            .put("site_name", f.siteName ?: JSONObject.NULL)
                            .put("published_at", f.publishedAt ?: JSONObject.NULL)
                            .put("stage_id", f.stageId ?: JSONObject.NULL)
                    )
                    is Fragment.ToolFind -> frags.put(JSONObject().put("type", "TOOL_FIND").put("status", f.status).put("pattern", f.pattern))
                    is Fragment.ToolSearch -> {
                        val rs = JSONArray()
                        for (r in f.results) {
                            rs.put(
                                JSONObject().put("url", r.url).put("title", r.title)
                                    .put("snippet", r.snippet).put("site_name", r.siteName ?: JSONObject.NULL)
                                    .put("published_at", r.publishedAt ?: JSONObject.NULL)
                                    .put("site_icon", r.siteIcon)
                            )
                        }
                        frags.put(
                            JSONObject().put("type", "TOOL_SEARCH").put("status", f.status)
                                .put("queries", JSONArray(f.queries)).put("results", rs)
                                .put("stage_id", f.stageId ?: JSONObject.NULL)
                        )
                    }
                    is Fragment.ReadLink -> {
                        // 基准表 v1.1：READ_LINK 有标题即保留（不再全空丢弃）
                        val keep = f.results.any { !it.title.isNullOrBlank() || !it.url.isNullOrBlank() }
                        if (keep) {
                            val rs = JSONArray()
                            for (r in f.results) {
                                if (r.title.isNullOrBlank() && r.url.isNullOrBlank()) continue
                                rs.put(JSONObject().put("url", r.url ?: JSONObject.NULL).put("title", r.title ?: JSONObject.NULL).put("signature", r.signature))
                            }
                            frags.put(JSONObject().put("type", "READ_LINK").put("results", rs))
                        }
                    }
                    is Fragment.Response -> { /* handled above */ }
                }
            }
            flushResponse()
            mo.put("fragments", frags)
            if (m.variants.isNotEmpty()) {
                val va = JSONArray()
                for (v in m.variants) va.put(JSONObject().put("q", v.q).put("a", v.a))
                mo.put("gravbit_variants", va)
            }
            msgs.put(mo)
        }
        return JSONObject()
            .put("id", s.id)
            .put("title", s.title ?: JSONObject.NULL)
            .put("pinned", s.pinned)
            .put("current_message_id", idMap[s.currentMessageId] ?: 0)
            .put("inserted_at", Archive.formatIso(isoToMs(s.insertedAt)))
            .put("updated_at", Archive.formatIso(isoToMs(s.updatedAt)))
            .put("messages", msgs)
            .toString()
    }

    private val CITATION_TAG = Regex("\\[citation:\\d+]")

    private fun isoToMs(iso: String): Long = Archive.parseIso(iso)

    /** 导入：manifest 版本严格=3；会话宽容解析（未知片段丢弃）；返回（导入数, 跳过数） */
    fun importZip(input: InputStream, store: SessionStore, onProgress: (Int) -> Unit = {}): ImportResult {
        var added = 0
        var mergedMsgs = 0
        var skipped = 0
        var writeFailures = 0
        var manifestOk = false
        val changedIds = ArrayList<String>()
        var processed = 0
        ZipInputStream(BufferedInputStream(input)).use { z ->
            var entry: ZipEntry? = z.nextEntry
            while (entry != null) {
                val name = entry.name
                when {
                    name == "manifest.json" -> {
                        val txt = z.readBytes().toString(Charsets.UTF_8)
                        val v = runCatching { JSONObject(txt).optInt("export_format_version", -1) }.getOrDefault(-1)
                        if (v != 3) throw IllegalArgumentException("unsupported export_format_version=$v")
                        manifestOk = true
                    }
                    name.startsWith("chat_sessions/") && name.endsWith(".json") && !name.contains("_files/") -> {
                        val txt = z.readBytes().toString(Charsets.UTF_8)
                        val ses = runCatching { Archive.fromJson(txt) }.getOrNull()
                        if (ses != null && ses.id.isNotBlank()) {
                            // R14：按时间整合（merge 非覆盖）——本地既有内容保留，同会话按消息时间合并去重
                            val local = store.load(ses.id)
                            if (local == null) {
                                if (store.save(ses)) {
                                    added += 1
                                    changedIds.add(ses.id)
                                } else writeFailures += 1
                            } else {
                                val (m, addCnt) = mergeSession(local, ses)
                                if (store.save(m)) {
                                    mergedMsgs += addCnt
                                    if (addCnt > 0) changedIds.add(ses.id)
                                } else writeFailures += 1
                            }
                        } else skipped += 1
                    }
                    else -> {
                        // 图片等条目：本批不解压（缺原件只存名，官方同义）
                    }
                }
                z.closeEntry()
                processed += 1
                onProgress(processed)
                entry = z.nextEntry
            }
        }
        if (!manifestOk) throw IllegalArgumentException("manifest missing")
        return ImportResult(added, mergedMsgs, skipped, changedIds, writeFailures)
    }

    internal class LocalZipLimitException : IllegalArgumentException("ZIP import exceeds local limits")

    // BYOK: validate and stage the complete local input before touching existing sessions.
    // This is not a transaction: a storage failure after commit starts may leave earlier successes.
    internal fun importValidatedLocalZip(
        input: InputStream,
        store: SessionStore,
        checkActive: () -> Unit = {},
        onProgress: (Int) -> Unit = {},
    ): ImportResult {
        val pending = ArrayList<ChatSession>()
        var skipped = 0
        var manifestSeen = false
        var archiveBytes = 0L
        var jsonBytes = 0L
        val buf = ByteArray(16 * 1024)
        var entries = 0
        ZipInputStream(BufferedInputStream(input)).use { z ->
            var e = z.nextEntry
            while (e != null) {
                checkActive()
                if (++entries > 20_000) throw LocalZipLimitException()
                val name = e.name
                val manifest = name == "manifest.json"
                val session = name.startsWith("chat_sessions/") && name.endsWith(".json") &&
                    !name.contains("_files/")
                if (manifest && manifestSeen) throw IllegalArgumentException("duplicate manifest")
                val payload = if (manifest || session) java.io.ByteArrayOutputStream() else null
                while (true) {
                    checkActive()
                    val count = z.read(buf)
                    if (count < 0) break
                    archiveBytes += count
                    if (archiveBytes > 512L * 1024 * 1024) throw LocalZipLimitException()
                    if (payload != null) {
                        jsonBytes += count
                        if ((manifest && payload.size() + count > 128 * 1024) ||
                            (session && payload.size() + count > 12 * 1024 * 1024) ||
                            jsonBytes > 48L * 1024 * 1024) {
                            throw LocalZipLimitException()
                        }
                        payload.write(buf, 0, count)
                    }
                }
                if (manifest) {
                    val value = JSONObject(checkNotNull(payload).toString("UTF-8")).opt("export_format_version")
                    if (value !is Number || value.toDouble() != 3.0) throw IllegalArgumentException("unsupported export format")
                    manifestSeen = true
                } else if (session) {
                    val parsed = Archive.fromJson(checkNotNull(payload).toString("UTF-8"))
                    if (parsed == null || parsed.id.isBlank()) skipped += 1 else pending.add(parsed)
                }
                z.closeEntry()
                onProgress(entries)
                checkActive()
                e = z.nextEntry
            }
        }
        if (!manifestSeen) throw IllegalArgumentException("manifest missing")
        if (pending.isEmpty()) throw IllegalArgumentException("no valid conversations")
        checkActive()
        var added = 0
        var merged = 0
        var failed = 0
        val changed = LinkedHashSet<String>()
        for (s in pending) {
            checkActive()
            val existing = store.load(s.id)
            val (next, count) = if (existing == null) (s to s.messages.size) else mergeSession(existing, s)
            if (existing != null && count == 0) continue
            checkActive()
            if (!store.save(next)) {
                failed += 1
                continue
            }
            if (existing == null) added += 1 else merged += count
            changed.add(s.id)
        }
        return ImportResult(added, merged, skipped, changed.toList(), failed)
    }

    private fun sha1(s: String): String = try {
        java.security.MessageDigest.getInstance("SHA-1").digest(s.toByteArray(Charsets.UTF_8))
            .joinToString("") { "%02x".format(it) }
    } catch (_: Exception) {
        s.hashCode().toString()
    }

    /** R14 同会话合并：本地+导入按 inserted_at 排序，按 (role,时间,内容前缀) 去重；id 线性重映射、父链重建。 */
    fun mergeSession(local: ChatSession, incoming: ChatSession): Pair<ChatSession, Int> {
        val all = (local.messages + incoming.messages)
            .sortedWith(compareBy({ isoToMs(it.insertedAt) }, { it.id }))
        val seen = HashSet<String>()
        val uniq = ArrayList<ChatMessage>()
        for (m in all) {
            val texts = m.fragments.joinToString("") { f ->
                when (f) {
                    is Fragment.Request -> "Q:" + f.content
                    is Fragment.Response -> "A:" + f.content
                    is Fragment.Think -> "T:" + f.content
                    else -> f.javaClass.simpleName
                }
            }
            // 令#017-7：dedupe key 统一=role + 时间戳(ms) + 文本前160字符 sha1（与 Web 同键）
            val key = m.role.name + "|" + isoToMs(m.insertedAt) + "|" + sha1(texts.take(160))
            if (seen.add(key)) uniq.add(m)
        }
        var prev: Long? = null
        val out = ArrayList<ChatMessage>(uniq.size)
        for ((i, m) in uniq.withIndex()) {
            val nid = (i + 1).toLong()
            val nm = m.copy(id = nid, parentId = prev)
            nm.variants = m.variants
            out.add(nm)
            prev = nid
        }
        val merged = ChatSession(
            id = local.id,
            title = local.title ?: incoming.title,
            pinned = local.pinned || incoming.pinned,
            currentMessageId = out.lastOrNull()?.id ?: 0L,
            insertedAt = if (isoToMs(local.insertedAt) <= isoToMs(incoming.insertedAt)) local.insertedAt else incoming.insertedAt,
            updatedAt = if (isoToMs(local.updatedAt) >= isoToMs(incoming.updatedAt)) local.updatedAt else incoming.updatedAt,
            messages = out,
        )
        return merged to (out.size - local.messages.size).coerceAtLeast(0)
    }
}
