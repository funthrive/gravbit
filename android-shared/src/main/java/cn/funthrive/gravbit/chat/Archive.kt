package cn.funthrive.gravbit.chat

import org.json.JSONArray
import org.json.JSONObject
import java.text.ParseException
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.TimeZone

/**
 * 官方历史归档 v3（export_format_version=3）序列化/反序列化。
 * 字段定义与 chat-demo services/chat/history/format.ts 对齐：
 * SessionFile{id,title,pinned,current_message_id,inserted_at,updated_at,messages[ChatMessage]};
 * 时间为 UTC RFC3339 Z 结尾。未知字段/未知 fragment 类型在导入时忽略（与 web 导入行为一致）。
 */
object Archive {

    /** 当前 epoch 毫秒 → RFC3339（UTC Z） */
    fun nowIso(): String = formatIso(System.currentTimeMillis())

    internal fun splitSourceToJson(source: SplitSource?): JSONObject? = source?.let {
        JSONObject()
            .put("id", it.id)
            .put("name", it.name)
            .put("size", it.sizeBytes)
            .put("can_open_parts", it.canOpenParts)
    }

    internal fun splitSourceFromJson(attachment: JSONObject): SplitSource? {
        val source = attachment.optJSONObject("split_source") ?: return null
        val id = source.optString("id")
        val name = source.optString("name")
        val size = source.optInt("size")
        if (id.isBlank() || name.isBlank() || size <= 0) return null
        return SplitSource(id, name, size, source.optBoolean("can_open_parts"))
    }

    /** R32：附件元数据随归档/同步走（file_id 复用，不重传）；无 file_id 的旧记录不写入 */
    fun imagesToJson(images: List<AttImage>): JSONArray? {
        if (images.isEmpty()) return null
        val arr = JSONArray()
        for (im in images) {
            val ids = im.fileIds.ifEmpty { listOfNotNull(im.fileId) }
            if (ids.isEmpty() && !im.noOriginal) continue
            val o = JSONObject()
                .put("name", im.name)
                .put("size", im.sizeBytes)
                .put("split_source", splitSourceToJson(im.splitSource))
                .put("mime", im.mime)
                .put("is_image", im.isImage)
                .put("local_only", im.localOnly)
                .put("no_original", im.noOriginal)
                .put("historical", ids.isEmpty())
                .put("slices", if (im.slices > 0) im.slices else ids.size)
            if (ids.isNotEmpty()) o.put("file_id", im.fileId ?: ids.first())
            val ia = JSONArray()
            ids.forEach { ia.put(it) }
            o.put("file_ids", ia)
            arr.put(o)
        }
        return if (arr.length() == 0) null else arr
    }

    fun imagesFromJson(fo: JSONObject): MutableList<AttImage> {
        val out = mutableListOf<AttImage>()
        val arr = fo.optJSONArray("images") ?: return out
        for (k in 0 until arr.length()) {
            val o = arr.optJSONObject(k) ?: continue
            val ids = mutableListOf<String>()
            o.optJSONArray("file_ids")?.let { a ->
                for (x in 0 until a.length()) a.optString(x).takeIf { it.isNotBlank() }?.let { ids.add(it) }
            }
            val fid = o.optString("file_id").takeIf { it.isNotBlank() }
            if (ids.isEmpty() && fid != null) ids.add(fid)
            val historical = ids.isEmpty() && o.optBoolean("historical", false)
            if (ids.isEmpty() && !historical) continue
            out.add(
                AttImage(
                    id = java.util.UUID.randomUUID().toString().replace("-", ""),
                    name = o.optString("name", "image"),
                    sizeBytes = o.optInt("size", 0),
                    mime = o.optString("mime", "image/jpeg"),
                    isImage = o.optBoolean("is_image", o.optString("mime", "image/jpeg").startsWith("image/")),
                    localOnly = o.optBoolean("local_only", false) || historical,
                    noOriginal = o.optBoolean("no_original", false) || historical,
                    fileId = if (historical) null else fid ?: ids.first(),
                    fileIds = ids,
                    slices = o.optInt("slices", ids.size),
                    state = "ready",
                    splitSource = splitSourceFromJson(o),
                ),
            )
        }
        return out
    }

    /** 历史 FILE 元数据没有 mime，按文件名补；未知后缀按 is_image 兜底 */
    internal fun mimeFromFilename(name: String, isImage: Boolean): String =
        when (name.substringAfterLast('.', "").lowercase()) {
            "pdf" -> "application/pdf"
            "doc" -> "application/msword"
            "docx" -> "application/vnd.openxmlformats-officedocument.wordprocessingml.document"
            "ppt" -> "application/vnd.ms-powerpoint"
            "pptx" -> "application/vnd.openxmlformats-officedocument.presentationml.presentation"
            "xls" -> "application/vnd.ms-excel"
            "xlsx" -> "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet"
            "txt" -> "text/plain"
            "md" -> "text/markdown"
            "csv" -> "text/csv"
            "zip" -> "application/zip"
            "png" -> "image/png"
            "jpg", "jpeg" -> "image/jpeg"
            "webp" -> "image/webp"
            "gif" -> "image/gif"
            else -> if (isImage) "image/*" else "application/octet-stream"
        }

    fun formatIso(epochMs: Long): String {
        val f = SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ss.SSS'Z'", Locale.US)
        f.timeZone = TimeZone.getTimeZone("UTC")
        return f.format(Date(epochMs))
    }

    /** RFC3339（Z 或 ±hh:mm）→ epoch 毫秒；解析失败返回当前时间 */
    fun parseIso(s: String): Long {
        val clean = s.trim()
        val formats = arrayOf(
            "yyyy-MM-dd'T'HH:mm:ss.SSS'Z'",
            "yyyy-MM-dd'T'HH:mm:ss'Z'",
            "yyyy-MM-dd'T'HH:mm:ss.SSSXXX",
            "yyyy-MM-dd'T'HH:mm:ssXXX",
        )
        for (p in formats) {
            val f = SimpleDateFormat(p, Locale.US)
            f.timeZone = TimeZone.getTimeZone("UTC")
            f.isLenient = true
            try {
                return f.parse(clean)?.time ?: continue
            } catch (_: ParseException) {
            }
        }
        // R31（#038-③）：解析失败返回 0（按最旧处理），绝不伪装成"现在"
        return 0L
    }

    fun toJson(session: ChatSession, localState: Boolean = false): String {
        val msgs = JSONArray()
        for (m in session.messages) {
            val mo = JSONObject()
                .put("id", m.id)
                .put("parent_id", if (m.parentId == null) JSONObject.NULL else m.parentId)
                .put("role", m.role.name)
                .put("status", m.status.name)
                .put("thinking_enabled", m.thinkingEnabled)
                .put("search_enabled", m.searchEnabled)
                .put("accumulated_token_usage", m.accumulatedTokenUsage)
                .put("inserted_at", m.insertedAt)
                .put("latest_reminder", m.latestReminder ?: JSONObject.NULL)
            if (localState) {
                m.pendingRequestId?.let { mo.put("pending_request_id", it) }
                if (m.stopRequested) mo.put("stop_requested", true)
            }
            val frags = JSONArray()
            for (f in m.fragments) {
                val fo = JSONObject()
                when (f) {
                    is Fragment.Request -> {
                        fo.put("type", "REQUEST").put("content", f.content)
                        imagesToJson(f.images)?.let { fo.put("images", it) }
                    }
                    is Fragment.Response -> {
                        fo.put("type", "RESPONSE").put("content", f.content)
                        if (f.citations.isNotEmpty()) {
                            val ca = JSONArray()
                            for (c in f.citations) {
                                ca.put(
                                    JSONObject()
                                        .put("url", c.url)
                                        .put("title", c.title ?: JSONObject.NULL)
                                        .put("cited_text", c.citedText),
                                )
                            }
                            fo.put("citations", ca)
                        }
                    }
                    is Fragment.Think ->
                        fo.put("type", "THINK").put("content", f.content)
                            .put("elapsed_secs", if (f.elapsedSecs == null) JSONObject.NULL else f.elapsedSecs)
                    is Fragment.TemplateResponse -> fo.put("type", "TEMPLATE_RESPONSE").put("content", f.content)
                    is Fragment.ContentRisk -> fo.put("type", "CONTENT_RISK").put("content", f.content).put("style", f.style)
                    is Fragment.Tip -> fo.put("type", "TIP").put("content", f.content).put("style", f.style)
                    is Fragment.ToolOpen -> fo.put("type", "TOOL_OPEN")
                        .put("status", f.status)
                        .put("url", f.url ?: JSONObject.NULL)
                        .put("title", f.title ?: JSONObject.NULL)
                        .put("snippet", f.snippet ?: JSONObject.NULL)
                        .put("site_name", f.siteName ?: JSONObject.NULL)
                        .put("published_at", f.publishedAt ?: JSONObject.NULL)
                        .put("stage_id", f.stageId ?: JSONObject.NULL)
                    is Fragment.ToolFind -> fo.put("type", "TOOL_FIND").put("status", f.status).put("pattern", f.pattern)
                    is Fragment.PartialFileRead -> fo.put("type", "PARTIAL_FILE_READ").put("ratio", f.ratio)
                    is Fragment.ToolSearch -> {
                        fo.put("type", "TOOL_SEARCH").put("status", f.status)
                            .put("stage_id", f.stageId ?: JSONObject.NULL)
                        fo.put("queries", JSONArray(f.queries))
                        val rs = JSONArray()
                        for (r in f.results) {
                            rs.put(
                                JSONObject()
                                    .put("url", r.url)
                                    .put("title", r.title)
                                    .put("snippet", r.snippet)
                                    .put("published_at", r.publishedAt ?: JSONObject.NULL)
                                    .put("site_name", r.siteName ?: JSONObject.NULL)
                                    .put("site_icon", r.siteIcon)
                            )
                        }
                        fo.put("results", rs)
                    }
                    is Fragment.ReadLink -> {
                        fo.put("type", "READ_LINK")
                        val rs = JSONArray()
                        for (r in f.results) {
                            rs.put(
                                JSONObject()
                                    .put("url", r.url ?: JSONObject.NULL)
                                    .put("title", r.title ?: JSONObject.NULL)
                                    .put("signature", r.signature)
                                    .put("tool_use_json", r.toolUseJson)
                                    .put("result_json", r.resultJson)
                            )
                        }
                        fo.put("results", rs)
                    }
                }
                frags.put(fo)
            }
            if (m.variants.isNotEmpty()) {
                val va = JSONArray()
                for (v in m.variants) va.put(JSONObject().put("q", v.q).put("a", v.a))
                mo.put("gravbit_variants", va)
            }
            mo.put("fragments", frags)
            msgs.put(mo)
        }
        val doc = JSONObject()
            .put("id", session.id)
            .put("title", session.title ?: JSONObject.NULL)
            .put("pinned", session.pinned)
            .put("current_message_id", session.currentMessageId)
            .put("inserted_at", session.insertedAt)
            .put("updated_at", session.updatedAt)
            .put("messages", msgs)
        if (localState) doc.put("server_version", session.serverVersion)
        return doc.toString()
    }

    /** 解析会话 JSON；结构级损坏返回 null（导入端按条目容错） */
    fun fromJson(text: String, localState: Boolean = false): ChatSession? {
        return try {
            val o = JSONObject(text)
            val id = o.optString("id", "")
            if (id.isBlank()) return null
            val now = System.currentTimeMillis()
            val msgs = ArrayList<ChatMessage>()
            val arr = o.optJSONArray("messages") ?: JSONArray()
            val archiveIds = HashSet<Long>()
            val hasDuplicateIds = (0 until arr.length()).any { index ->
                val message = arr.optJSONObject(index) ?: return@any false
                val role = message.optString("role")
                (role == "USER" || role == "ASSISTANT") && !archiveIds.add(message.optLong("id", index + 1L))
            }
            // 只对编号冲突的会话重新编号，父引用指向归档中最近的前一条同编号消息。
            val remappedIds = if (hasDuplicateIds) HashMap<Long, Long>() else null
            var lastArchivedId = 0L
            for (i in 0 until arr.length()) {
                val mo = arr.optJSONObject(i) ?: continue
                val role = when (mo.optString("role")) {
                    "ASSISTANT" -> Role.ASSISTANT
                    "USER" -> Role.USER
                    else -> continue
                }
                val archivedId = mo.optLong("id", i + 1L)
                val messageId = if (remappedIds == null) archivedId else msgs.size + 1L
                val archivedParent = if (mo.isNull("parent_id")) null else mo.optLong("parent_id")
                val parentId = if (remappedIds == null) archivedParent else archivedParent?.let(remappedIds::get)
                val status = runCatching { MsgStatus.valueOf(mo.optString("status", "FINISHED")) }
                    .getOrDefault(MsgStatus.FINISHED)
                val variants = ArrayList<QaVariant>()
                mo.optJSONArray("gravbit_variants")?.let { arr ->
                    for (k in 0 until arr.length()) {
                        val vo = arr.optJSONObject(k) ?: continue
                        variants.add(QaVariant(vo.optString("q"), vo.optString("a")))
                    }
                }
                val latestReminder = if (mo.isNull("latest_reminder")) null else mo.optString("latest_reminder").takeIf { it.isNotBlank() }
                // 先收集 FILE 片段（web 导入的附件组），再挂到同一条 user 消息的 REQUEST 上；
                // FILE 可能排在 REQUEST 前面，不能边遍历边挂。
                val fileAtts = ArrayList<AttImage>()
                val fa = mo.optJSONArray("fragments") ?: JSONArray()
                for (j in 0 until fa.length()) {
                    val fo = fa.optJSONObject(j) ?: continue
                    if (fo.optString("type") != "FILE") continue
                    val files = fo.optJSONArray("files") ?: continue
                    for (k in 0 until files.length()) {
                        val f = files.optJSONObject(k) ?: continue
                        val fid = f.optString("id", "").ifBlank { "file-hist-" + i + "-" + k }
                        val name = f.optString("file_name", f.optString("name", "附件-" + (k + 1)))
                        val isImg = f.optBoolean("is_image", false)
                        fileAtts.add(
                            AttImage(
                                id = "hist_" + mo.optString("id") + "_" + k,
                                name = name,
                                sizeBytes = f.optInt("file_size", f.optInt("size", 0)),
                                mime = mimeFromFilename(name, isImg),
                                isImage = isImg,
                                noOriginal = true,
                                localOnly = true,
                                fileId = null,
                                fileIds = mutableListOf(),
                                slices = 1,
                                state = "ready",
                            ),
                        )
                    }
                }
                val frags = ArrayList<Fragment>()
                for (j in 0 until fa.length()) {
                    val fo = fa.optJSONObject(j) ?: continue
                    when (fo.optString("type")) {
                        "REQUEST" -> {
                            val imgs = imagesFromJson(fo)
                            imgs.addAll(fileAtts)
                            frags.add(Fragment.Request(fo.optString("content"), imgs))
                        }
                        "RESPONSE" -> {
                            val cits = ArrayList<Citation>()
                            fo.optJSONArray("citations")?.let { ca ->
                                for (k in 0 until ca.length()) {
                                    val co = ca.optJSONObject(k) ?: continue
                                    val url = co.optString("url", "")
                                    if (url.isBlank()) continue
                                    cits.add(
                                        Citation(
                                            url = url,
                                            title = co.optString("title", "").takeIf { it.isNotBlank() },
                                            citedText = co.optString("cited_text", ""),
                                        ),
                                    )
                                }
                            }
                            frags.add(Fragment.Response(fo.optString("content"), cits))
                        }
                        "THINK" -> frags.add(
                            Fragment.Think(
                                fo.optString("content"),
                                if (fo.isNull("elapsed_secs")) null else fo.optInt("elapsed_secs"),
                            )
                        )
                        "TEMPLATE_RESPONSE" -> frags.add(Fragment.TemplateResponse(fo.optString("content")))
                        "CONTENT_RISK" -> frags.add(Fragment.ContentRisk(fo.optString("content"), fo.optString("style", "INFO")))
                        "TIP" -> frags.add(Fragment.Tip(fo.optString("content"), fo.optString("style", "INFO")))
                        "TOOL_OPEN" -> frags.add(
                            Fragment.ToolOpen(
                                status = fo.optString("status", "FINISHED"),
                                url = if (fo.isNull("url")) null else fo.optString("url"),
                                title = if (fo.isNull("title")) null else fo.optString("title"),
                                snippet = if (fo.isNull("snippet")) null else fo.optString("snippet"),
                                siteName = if (fo.isNull("site_name")) null else fo.optString("site_name"),
                                publishedAt = if (fo.isNull("published_at")) null else fo.optString("published_at"),
                                stageId = if (fo.isNull("stage_id")) null else fo.optString("stage_id"),
                            )
                        )
                        "TOOL_FIND" -> frags.add(Fragment.ToolFind(fo.optString("status", "FINISHED"), fo.optString("pattern")))
                        "PARTIAL_FILE_READ" -> frags.add(Fragment.PartialFileRead(fo.optInt("ratio", 100)))
                        "TOOL_SEARCH" -> {
                            val rs = ArrayList<SearchResult>()
                            val ra = fo.optJSONArray("results") ?: JSONArray()
                            for (k in 0 until ra.length()) {
                                val ro = ra.optJSONObject(k) ?: continue
                                rs.add(
                                    SearchResult(
                                        url = ro.optString("url"),
                                        title = ro.optString("title"),
                                        snippet = ro.optString("snippet"),
                                        publishedAt = if (ro.isNull("published_at")) null else ro.optString("published_at"),
                                        siteName = if (ro.isNull("site_name")) null else ro.optString("site_name"),
                                        siteIcon = ro.opt("site_icon") as? String,
                                    )
                                )
                            }
                            val queries = ArrayList<String>()
                            val qa = fo.optJSONArray("queries") ?: JSONArray()
                            for (k in 0 until qa.length()) queries.add(qa.optString(k))
                            frags.add(
                                Fragment.ToolSearch(
                                    queries, rs, fo.optString("status", "FINISHED"),
                                    if (fo.isNull("stage_id")) null else fo.optString("stage_id"),
                                )
                            )
                        }
                        "READ_LINK" -> {
                            val rs = ArrayList<ReadLinkResult>()
                            val ra = fo.optJSONArray("results") ?: JSONArray()
                            for (k in 0 until ra.length()) {
                                val ro = ra.optJSONObject(k) ?: continue
                                rs.add(
                                    ReadLinkResult(
                                        url = if (ro.isNull("url")) null else ro.optString("url"),
                                        title = if (ro.isNull("title")) null else ro.optString("title"),
                                        signature = ro.optString("signature"),
                                        toolUseJson = ro.optString("tool_use_json"),
                                        resultJson = ro.optString("result_json"),
                                    )
                                )
                            }
                            frags.add(Fragment.ReadLink(rs))
                        }
                        else -> {
                            // 未知 fragment：TIP/FILE/TOOL_OPEN 等按 web 导入行为丢弃
                        }
                    }
                }
                msgs.add(
                    ChatMessage(
                        id = messageId,
                        parentId = parentId,
                        role = role,
                        status = status,
                        thinkingEnabled = mo.optBoolean("thinking_enabled", false),
                        searchEnabled = mo.optBoolean("search_enabled", false),
                        accumulatedTokenUsage = mo.optLong("accumulated_token_usage", 0L),
                        insertedAt = mo.optString("inserted_at").ifBlank { Archive.nowIso() },
                        fragments = java.util.concurrent.CopyOnWriteArrayList(frags),
                    ).apply {
                        this.variants = variants
                        this.latestReminder = latestReminder
                        if (localState && role == Role.ASSISTANT) {
                            stopRequested = mo.optBoolean("stop_requested")
                            if (status == MsgStatus.WIP || (status == MsgStatus.INCOMPLETE && stopRequested)) {
                                pendingRequestId = mo.optString("pending_request_id")
                                    .takeIf { requestId -> requestId.matches(Regex("[a-f0-9-]{36}")) }
                            }
                        }
                    }
                )
                remappedIds?.put(archivedId, messageId)
                lastArchivedId = archivedId
            }
            val archivedCurrentId = o.optLong("current_message_id", lastArchivedId)
            val currentMessageId = if (remappedIds != null && archivedCurrentId != 0L) {
                remappedIds[archivedCurrentId] ?: msgs.last().id
            } else {
                archivedCurrentId
            }
            ChatSession(
                id = id,
                title = if (o.isNull("title")) null else o.optString("title").ifBlank { null },
                pinned = o.optBoolean("pinned", false),
                currentMessageId = currentMessageId,
                insertedAt = o.optString("inserted_at").ifBlank { Archive.formatIso(now) },
                updatedAt = o.optString("updated_at").ifBlank { Archive.formatIso(now) },
                messages = msgs,
            ).also { if (localState) it.serverVersion = o.optLong("server_version", 0L) }
        } catch (e: Exception) {
            android.util.Log.d("GravbitArchive", "fromJson fail ${e.javaClass.simpleName}: ${e.message} chars=${text.length}")
            null
        }
    }

    /** 提问文本（用户消息首个 REQUEST） */
    fun questionText(m: ChatMessage): String =
        m.fragments.filterIsInstance<Fragment.Request>().firstOrNull()?.content ?: ""

    /** 助手正文（全部 RESPONSE 拼接，用于复制/上下文） */
    fun replyText(m: ChatMessage): String =
        m.fragments.filterIsInstance<Fragment.Response>().joinToString("") { it.content }
}
