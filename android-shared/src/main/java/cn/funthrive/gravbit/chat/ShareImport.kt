package cn.funthrive.gravbit.chat

import cn.funthrive.gravbit.data.SessionStore
import cn.funthrive.gravbit.net.Http
import cn.funthrive.gravbit.net.Sync

import org.json.JSONArray
import org.json.JSONObject
import java.io.ByteArrayOutputStream
import java.net.HttpURLConnection
import java.net.SocketTimeoutException
import java.net.URI
import java.net.URL
import java.net.URLEncoder
import java.text.ParsePosition
import java.text.SimpleDateFormat
import java.time.Instant
import java.time.OffsetDateTime
import java.util.Locale
import java.util.TimeZone
import java.util.concurrent.CopyOnWriteArrayList
import java.util.zip.GZIPInputStream

enum class ShareImportErrorKind {
    INVALID_LINK, AUTH_REQUIRED, NOT_FOUND, UNAVAILABLE, NETWORK, TIMEOUT, RETRY,
    TOO_LARGE, INVALID_DATA, UPSTREAM, UPSTREAM_BUSY, RATE_LIMITED, IMPORT_DELETED,
    IMPORT_RESET, CLOUD_LOAD, STORAGE, BUSY,
}

class ShareImportException(
    val kind: ShareImportErrorKind,
    cause: Throwable? = null,
    val retryAfterSeconds: Long? = null,
) : Exception(kind.name, cause)

data class ShareImportResult(val changed: Boolean, val addedMessages: Int)

object ShareImport {
    private const val HOST = "chat.deepseek.com"
    private const val MAX_BYTES = 5 * 1024 * 1024
    private const val MAX_MESSAGES = 1000
    private const val MAX_FRAGMENTS = 10_000
    private const val DEFAULT_RETRY_SECONDS = 20L
    private val httpDatePatterns = listOf(
        "EEE, dd MMM yyyy HH:mm:ss 'GMT'",
        "EEEE, dd-MMM-yy HH:mm:ss 'GMT'",
        "EEE MMM d HH:mm:ss yyyy",
    )
    private val shareIdPattern = Regex("^[A-Za-z0-9_-]{1,80}$")
    private val importedSessionIdPattern = Regex("deepseek-share-[A-Za-z0-9_-]{1,65}|deepseek-sharehash-[0-9a-f]{61}")
    private val referencePattern = Regex("\\[reference:(\\d+)]")
    private val statuses = MsgStatus.entries.toSet()

    fun parseLink(raw: String): String {
        val uri = runCatching { URI(raw.trim()) }.getOrNull() ?: invalid(ShareImportErrorKind.INVALID_LINK)
        val path = uri.rawPath.orEmpty()
        val match = Regex("^/share/([A-Za-z0-9_-]{1,80})$").matchEntire(path)
        val id = match?.groupValues?.get(1)
        if (
            !uri.scheme.equals("https", ignoreCase = true) || !uri.host.equals(HOST, ignoreCase = true) ||
            uri.port != -1 || uri.rawUserInfo != null || uri.rawQuery != null || uri.rawFragment != null ||
            id == null || !shareIdPattern.matches(id)
        ) {
            invalid(ShareImportErrorKind.INVALID_LINK)
        }
        return id
    }

    fun fetch(raw: String): ChatSession = fetchWith(raw) { url ->
        url.openConnection() as HttpURLConnection
    }

    internal fun isImportedSessionId(id: String): Boolean = importedSessionIdPattern.matches(id)

    internal data class PlatformImport(val sessionId: String, val result: ShareImportResult)

    internal fun requestPlatform(raw: String, cookie: String?): PlatformImport {
        val shareId = parseLink(raw)
        if (cookie.isNullOrBlank()) invalid(ShareImportErrorKind.AUTH_REQUIRED)
        val response = Http.request(
            path = "/api/v1/share/import",
            method = "POST",
            bodyBytes = JSONObject().put("share_id", shareId).toString().toByteArray(Charsets.UTF_8),
            contentType = "application/json; charset=utf-8",
            followRedirects = false,
            readTimeoutMs = 40_000,
            sessionCookie = cookie,
        )
        return parsePlatformResponse(response.status, response.text(), response.retryAfter)
    }

    internal fun parsePlatformResponse(status: Int, body: String, retryAfter: String? = null): PlatformImport {
        when (status) {
            200 -> Unit
            400 -> invalid(ShareImportErrorKind.INVALID_LINK)
            401 -> invalid(ShareImportErrorKind.AUTH_REQUIRED)
            404 -> invalid(ShareImportErrorKind.NOT_FOUND)
            409 -> invalid(when (platformErrorCode(body)) {
                "SHARE_IMPORT_DELETED" -> ShareImportErrorKind.IMPORT_DELETED
                "SHARE_IMPORT_RESET" -> ShareImportErrorKind.IMPORT_RESET
                else -> ShareImportErrorKind.NETWORK
            })
            410 -> invalid(ShareImportErrorKind.UNAVAILABLE)
            413 -> invalid(ShareImportErrorKind.TOO_LARGE)
            429 -> {
                val kind = if (platformErrorCode(body) == "UPSTREAM_BUSY") ShareImportErrorKind.UPSTREAM_BUSY
                else ShareImportErrorKind.RATE_LIMITED
                throw rateLimit(kind, retryAfter)
            }
            503, 504 -> invalid(ShareImportErrorKind.RETRY)
            502 -> invalid(ShareImportErrorKind.UPSTREAM)
            else -> invalid(ShareImportErrorKind.NETWORK)
        }
        val json = runCatching { JSONObject(body) }.getOrNull() ?: invalid(ShareImportErrorKind.INVALID_DATA)
        val id = (json.opt("session_id") as? String)?.takeIf(::isImportedSessionId)
            ?: invalid(ShareImportErrorKind.INVALID_DATA)
        val changed = json.opt("changed") as? Boolean ?: invalid(ShareImportErrorKind.INVALID_DATA)
        val added = (json.opt("added_messages") as? Number)?.toString()?.toIntOrNull()
            ?.takeIf { it >= 0 } ?: invalid(ShareImportErrorKind.INVALID_DATA)
        return PlatformImport(id, ShareImportResult(changed, added))
    }

    private fun platformErrorCode(body: String): String? =
        runCatching { JSONObject(body).optJSONObject("error")?.optString("code") }.getOrNull()

    private fun rateLimit(kind: ShareImportErrorKind, retryAfter: String?): ShareImportException =
        ShareImportException(kind, retryAfterSeconds = parseRetryAfter(retryAfter) ?: DEFAULT_RETRY_SECONDS)

    internal fun parseRetryAfter(value: String?, nowMs: Long = System.currentTimeMillis()): Long? {
        val raw = value?.trim()?.takeIf { it.isNotEmpty() } ?: return null
        if (raw.all { it in '0'..'9' }) return raw.trimStart('0').ifEmpty { "0" }.toLongOrNull()
        for (pattern in httpDatePatterns) {
            val format = SimpleDateFormat(pattern, Locale.US).apply {
                timeZone = TimeZone.getTimeZone("GMT")
                isLenient = false
            }
            val position = ParsePosition(0)
            val date = format.parse(raw, position) ?: continue
            if (position.index == raw.length) {
                val remainingMs = (date.time - nowMs).coerceAtLeast(0L)
                return remainingMs / 1000L + if (remainingMs % 1000L == 0L) 0L else 1L
            }
        }
        return null
    }

    internal fun fetchWith(raw: String, connectionFactory: (java.net.URL) -> HttpURLConnection): ChatSession {
        val id = parseLink(raw)
        val encoded = URLEncoder.encode(id, "UTF-8")
        val connection = connectionFactory(URL("https://$HOST/api/v0/share/content?share_id=$encoded"))
        connection.requestMethod = "GET"
        connection.instanceFollowRedirects = false
        connection.useCaches = false
        connection.connectTimeout = 10_000
        connection.readTimeout = 30_000
        connection.setRequestProperty("Accept", "application/json")
        connection.setRequestProperty("Accept-Encoding", "identity")
        val deadline = System.nanoTime() + 30_000_000_000L
        try {
            val status = connection.responseCode
            if (status == 429) throw rateLimit(ShareImportErrorKind.UPSTREAM_BUSY, connection.getHeaderField("Retry-After"))
            if (status == 404) throw ShareImportException(ShareImportErrorKind.NOT_FOUND)
            if (status == 410) throw ShareImportException(ShareImportErrorKind.UNAVAILABLE)
            if (status !in 200..299) throw ShareImportException(ShareImportErrorKind.UPSTREAM)
            val length = connection.getHeaderField("Content-Length")?.toLongOrNull() ?: 0L
            if (length > MAX_BYTES) throw ShareImportException(ShareImportErrorKind.TOO_LARGE)
            val stream = connection.inputStream
            val bytes = stream.use { rawInput ->
                val input = if (connection.contentEncoding.equals("gzip", ignoreCase = true)) {
                    GZIPInputStream(rawInput)
                } else rawInput
                input.use {
                    val output = ByteArrayOutputStream()
                    val buffer = ByteArray(16 * 1024)
                    var total = 0L
                    while (true) {
                        val remaining = deadline - System.nanoTime()
                        if (remaining <= 0) throw ShareImportException(ShareImportErrorKind.TIMEOUT)
                        connection.readTimeout = (remaining / 1_000_000L).coerceAtLeast(1L).toInt()
                        val count = it.read(buffer)
                        if (count < 0) break
                        total += count
                        if (total > MAX_BYTES) throw ShareImportException(ShareImportErrorKind.TOO_LARGE)
                        output.write(buffer, 0, count)
                    }
                    output.toByteArray()
                }
            }
            val payload = runCatching { JSONObject(bytes.toString(Charsets.UTF_8)) }
                .getOrNull() ?: invalid(ShareImportErrorKind.INVALID_DATA)
            val data = payload.optJSONObject("data") ?: invalid(ShareImportErrorKind.INVALID_DATA)
            if (payload.optInt("code", -1) != 0 || data.optInt("biz_code", -1) != 0) {
                throw ShareImportException(businessError(data.optInt("biz_code", -1)))
            }
            return parse(id, data.opt("biz_data") ?: JSONObject.NULL)
        } catch (error: ShareImportException) {
            throw error
        } catch (error: SocketTimeoutException) {
            throw ShareImportException(ShareImportErrorKind.TIMEOUT, error)
        } catch (error: Exception) {
            throw ShareImportException(ShareImportErrorKind.NETWORK, error)
        } finally {
            connection.disconnect()
        }
    }

    private fun businessError(code: Int): ShareImportErrorKind = when (code) {
        1 -> ShareImportErrorKind.NOT_FOUND
        2, 3 -> ShareImportErrorKind.UNAVAILABLE
        else -> ShareImportErrorKind.INVALID_DATA
    }

    internal fun persist(source: SessionStore, imported: ChatSession): ShareImportResult {
        val existing = source.load(imported.id)
        val merged = existing ?: imported
        val changed = existing?.let { Sync.mergeRemoteMessages(it, imported) }
            ?: imported.messages.size
        if (changed > 0) {
            source.save(merged)
            val persisted = source.load(merged.id)
            if (persisted == null || Archive.toJson(persisted) != Archive.toJson(merged)) {
                throw ShareImportException(ShareImportErrorKind.STORAGE)
            }
        }
        return ShareImportResult(changed > 0, changed)
    }

    fun parse(shareId: String, payload: Any): ChatSession {
        if (!shareIdPattern.matches(shareId)) invalid(ShareImportErrorKind.INVALID_LINK)
        val data = payload as? JSONObject ?: invalid(ShareImportErrorKind.INVALID_DATA)
        val rawMessages = data.optJSONArray("messages") ?: invalid(ShareImportErrorKind.INVALID_DATA)
        if (rawMessages.length() == 0 || rawMessages.length() > MAX_MESSAGES) invalid(ShareImportErrorKind.INVALID_DATA)
        val byId = HashMap<Long, RawMessage>()
        val children = HashMap<Long, MutableList<RawMessage>>()
        val validated = ArrayList<RawMessage>(rawMessages.length())
        var fragmentCount = 0
        for (index in 0 until rawMessages.length()) {
            val value = rawMessages.opt(index)
            val message = value as? JSONObject ?: invalid(ShareImportErrorKind.INVALID_DATA)
            val id = message.long("message_id") ?: invalid(ShareImportErrorKind.INVALID_DATA)
            val parent = if (message.isNull("parent_id")) null else message.long("parent_id")
            val role = message.string("role")
            val status = message.string("status")?.let { runCatching { MsgStatus.valueOf(it) }.getOrNull() }
            val insertedAt = epochMillis(message.opt("inserted_at"))
            val fragments = message.optJSONArray("fragments")
            if (
                !message.has("parent_id") || (parent == null && !message.isNull("parent_id")) ||
                byId.containsKey(id) || (role != Role.USER.name && role != Role.ASSISTANT.name) ||
                status !in statuses || insertedAt == null || fragments == null
            ) {
                invalid(ShareImportErrorKind.INVALID_DATA)
            }
            fragmentCount += fragments.length()
            if (fragmentCount > MAX_FRAGMENTS) invalid(ShareImportErrorKind.INVALID_DATA)
            val raw = RawMessage(id, parent, Role.valueOf(role!!), status!!, insertedAt, fragments, message)
            validated.add(raw)
            byId[id] = raw
            if (parent != null) children.getOrPut(parent) { mutableListOf() }.add(raw)
        }
        val roots = validated.filter { it.parentId == null || !byId.containsKey(it.parentId) }
        val root = roots.singleOrNull()?.takeIf { it.role == Role.USER } ?: invalid(ShareImportErrorKind.INVALID_DATA)
        val path = ArrayList<RawMessage>()
        val visited = HashSet<Long>()
        var current: RawMessage? = root
        while (current != null) {
            if (!visited.add(current.id)) invalid(ShareImportErrorKind.INVALID_DATA)
            path.add(current)
            current = children[current.id]?.firstOrNull()
        }
        if (path.size > MAX_MESSAGES || path.last().role != Role.ASSISTANT) invalid(ShareImportErrorKind.INVALID_DATA)
        path.forEachIndexed { index, message ->
            if (message.role != if (index % 2 == 0) Role.USER else Role.ASSISTANT) invalid(ShareImportErrorKind.INVALID_DATA)
        }

        val sources = collectSources(path)
        var previous = 0L
        var title = ""
        val messages = ArrayList<ChatMessage>(path.size)
        for ((index, raw) in path.withIndex()) {
            val files = parseFiles(raw.fragments)
            val fragments = parseFragments(raw.fragments, sources, files)
            if (index == 0) {
                title = fragments.filterIsInstance<Fragment.Request>().joinToString(" ") { it.content }
                    .trim().replace(Regex("\\s+"), " ").take(120)
            }
            val createdAt = maxOf(raw.insertedAt, previous + 1)
            previous = createdAt
            messages.add(
                ChatMessage(
                    id = (index + 1).toLong(),
                    parentId = if (index == 0) null else index.toLong(),
                    role = raw.role,
                    status = raw.status,
                    thinkingEnabled = raw.value.optBoolean("thinking_enabled", false),
                    searchEnabled = raw.value.optBoolean("search_enabled", false),
                    accumulatedTokenUsage = raw.value.optLong("accumulated_token_usage", 0L),
                    insertedAt = Archive.formatIso(createdAt),
                    fragments = CopyOnWriteArrayList(fragments),
                ),
            )
        }
        val first = messages.first()
        val last = messages.last()
        return ChatSession(
            id = "deepseek-share-$shareId",
            title = title,
            pinned = false,
            currentMessageId = last.id,
            insertedAt = first.insertedAt,
            updatedAt = last.insertedAt,
            messages = messages,
        )
    }

    private data class RawMessage(
        val id: Long,
        val parentId: Long?,
        val role: Role,
        val status: MsgStatus,
        val insertedAt: Long,
        val fragments: JSONArray,
        val value: JSONObject,
    )

    private data class Source(val url: String, val title: String?)

    private fun collectSources(path: List<RawMessage>): Map<Long, Source> {
        val sources = HashMap<Long, Source>()
        for (message in path) {
            for (index in 0 until message.fragments.length()) {
                val fragment = message.fragments.optJSONObject(index) ?: continue
                val id = fragment.long("id") ?: continue
                when (fragment.string("type")) {
                    "TOOL_OPEN" -> {
                        val result = fragment.optJSONObject("result")
                        val url = webUrl(result?.opt("url"))
                        if (url != null) sources[id] = Source(url, result?.nullableString("title"))
                    }
                    "TOOL_SEARCH" -> {
                        val urls = fragment.optJSONArray("references")
                        if (urls != null) {
                            for (referenceIndex in 0 until urls.length()) {
                                val reference = urls.optJSONObject(referenceIndex) ?: continue
                                if (reference.long("id") == id) {
                                    val url = reference.optJSONArray("urls")?.let { array ->
                                        (0 until array.length()).firstNotNullOfOrNull { webUrl(array.opt(it)) }
                                    }
                                    if (url != null) sources[id] = Source(url, null)
                                }
                            }
                        }
                    }
                }
            }
        }
        return sources
    }

    private fun parseFiles(fragments: JSONArray): List<AttImage> {
        val files = ArrayList<AttImage>()
        for (index in 0 until fragments.length()) {
            val fragment = fragments.optJSONObject(index) ?: continue
            if (fragment.string("type") != "FILE") continue
            val entries = fragment.optJSONArray("files") ?: invalid(ShareImportErrorKind.INVALID_DATA)
            if (entries.length() > 100) invalid(ShareImportErrorKind.INVALID_DATA)
            for (fileIndex in 0 until entries.length()) {
                val file = entries.optJSONObject(fileIndex) ?: invalid(ShareImportErrorKind.INVALID_DATA)
                val id = file.string("id")?.takeIf { it.isNotEmpty() && shareIdPattern.matches("f-$it") }
                    ?: invalid(ShareImportErrorKind.INVALID_DATA)
                val name = file.string("file_name") ?: invalid(ShareImportErrorKind.INVALID_DATA)
                val size = file.number("file_size")?.takeIf { it.isFinite() && it >= 0 }
                    ?: invalid(ShareImportErrorKind.INVALID_DATA)
                isoValue(file.opt("inserted_at") ?: JSONObject.NULL) ?: invalid(ShareImportErrorKind.INVALID_DATA)
                files.add(
                    AttImage(
                        id = "share-$id",
                        name = name,
                        sizeBytes = size.toInt().coerceAtMost(Int.MAX_VALUE),
                        mime = Archive.mimeFromFilename(name, file.optBoolean("is_image", false)),
                        isImage = file.optBoolean("is_image", false),
                        localOnly = true,
                        noOriginal = true,
                        state = "ready",
                    ),
                )
            }
        }
        return files
    }

    private fun parseFragments(fragments: JSONArray, sources: Map<Long, Source>, files: List<AttImage>): List<Fragment> {
        if (fragments.length() > 1000) invalid(ShareImportErrorKind.INVALID_DATA)
        val parsed = ArrayList<Fragment>()
        for (index in 0 until fragments.length()) {
            val value = fragments.opt(index)
            val fragment = value as? JSONObject ?: invalid(ShareImportErrorKind.INVALID_DATA)
            when (fragment.string("type")) {
                "REQUEST" -> parsed.add(Fragment.Request(fragment.string("content") ?: invalid(ShareImportErrorKind.INVALID_DATA), files.toMutableList()))
                "RESPONSE" -> parsed.add(response(fragment, sources))
                "TEMPLATE_RESPONSE" -> parsed.add(Fragment.TemplateResponse(fragment.string("content") ?: invalid(ShareImportErrorKind.INVALID_DATA)))
                "THINK" -> {
                    val elapsed = fragment.opt("elapsed_secs")
                    if (elapsed != null && elapsed != JSONObject.NULL && elapsed !is Number) invalid(ShareImportErrorKind.INVALID_DATA)
                    parsed.add(Fragment.Think(
                        fragment.string("content") ?: invalid(ShareImportErrorKind.INVALID_DATA),
                        (elapsed as? Number)?.toInt(),
                    ))
                }
                "TOOL_SEARCH" -> parsed.add(toolSearch(fragment))
                // #12 修正：DeepSeek 会下发 status=FINISHED 但 result:null 的 TOOL_OPEN
                // （工具打开未产出内容，如被拦截/空抓取）。此类片段无正文可展示，跳过即可，
                // 不得因单条片段把整条分享判成“格式异常”。
                "TOOL_OPEN" -> toolOpen(fragment)?.let { parsed.add(it) }
                "TIP", "CONTENT_RISK" -> {
                    val content = fragment.string("content") ?: invalid(ShareImportErrorKind.INVALID_DATA)
                    val style = fragment.string("style") ?: "INFO"
                    if (style !in setOf("INFO", "WARNING", "CAUTION")) invalid(ShareImportErrorKind.INVALID_DATA)
                    if (fragment.string("type") == "TIP") parsed.add(Fragment.Tip(content, style))
                    else parsed.add(Fragment.ContentRisk(content, style))
                }
                "FILE", null -> Unit
                else -> Unit
            }
        }
        return parsed
    }

    private fun response(fragment: JSONObject, sources: Map<Long, Source>): Fragment.Response {
        val content = fragment.string("content") ?: invalid(ShareImportErrorKind.INVALID_DATA)
        val references = fragment.optJSONArray("references") ?: JSONArray()
        if (references.length() > 500) invalid(ShareImportErrorKind.INVALID_DATA)
        val citations = ArrayList<Citation>()
        var referenceIndex = 0
        var cursor = 0
        val output = StringBuilder()
        for (match in referencePattern.findAll(content)) {
            output.append(content, cursor, match.range.first)
            val reference = references.optJSONObject(referenceIndex)
            val sourceId = reference?.long("id")
            val source = when (reference?.string("type")) {
                "TOOL_OPEN" -> sourceId?.let(sources::get)
                "TOOL_SEARCH" -> {
                    val url = reference.optJSONArray("urls")?.let { urls ->
                        (0 until urls.length()).firstNotNullOfOrNull { webUrl(urls.opt(it)) }
                    }
                    url?.let { Source(it, null) }
                }
                else -> null
            }
            if (source != null) {
                output.append("[").append(match.groupValues[1].toInt() + 1).append("](")
                    .append(markdownUrl(source.url)).append(")")
                citations.add(Citation(source.url, source.title, content.substring(0, match.range.first).trim()))
            } else {
                output.append(match.value)
            }
            cursor = match.range.last + 1
            referenceIndex++
        }
        output.append(content.substring(cursor))
        return Fragment.Response(output.toString(), citations)
    }

    private fun toolSearch(fragment: JSONObject): Fragment.ToolSearch {
        val queryValues = fragment.optJSONArray("queries") ?: invalid(ShareImportErrorKind.INVALID_DATA)
        if (queryValues.length() > 100) invalid(ShareImportErrorKind.INVALID_DATA)
        val queries = ArrayList<String>(queryValues.length())
        for (index in 0 until queryValues.length()) {
            val value = queryValues.opt(index)
            val query = value as? String ?: (value as? JSONObject)?.string("query")
            queries.add(query ?: invalid(ShareImportErrorKind.INVALID_DATA))
        }
        val status = fragment.string("status") ?: "FINISHED"
        if (status !in setOf("WIP", "FINISHED", "FAILED")) invalid(ShareImportErrorKind.INVALID_DATA)
        val resultValues = fragment.optJSONArray("results") ?: invalid(ShareImportErrorKind.INVALID_DATA)
        if (resultValues.length() > 500) invalid(ShareImportErrorKind.INVALID_DATA)
        val results = ArrayList<SearchResult>(resultValues.length())
        for (index in 0 until resultValues.length()) {
            val result = resultValues.optJSONObject(index) ?: invalid(ShareImportErrorKind.INVALID_DATA)
            val url = webUrl(result.opt("url")) ?: invalid(ShareImportErrorKind.INVALID_DATA)
            val title = result.string("title") ?: invalid(ShareImportErrorKind.INVALID_DATA)
            val snippet = result.string("snippet") ?: invalid(ShareImportErrorKind.INVALID_DATA)
            results.add(SearchResult(
                url = url,
                title = title,
                snippet = snippet,
                publishedAt = result.opt("published_at")?.takeIf { it != JSONObject.NULL }?.let { isoValue(it) },
                siteName = result.nullableString("site_name"),
                siteIcon = result.opt("site_icon") as? String,
            ))
        }
        return Fragment.ToolSearch(queries, results, status, fragment.long("stage_id")?.toString())
    }

    /** #12 修正：result 缺失/为 null 的 TOOL_OPEN 返回 null（跳过），不再整条判 INVALID_DATA。 */
    private fun toolOpen(fragment: JSONObject): Fragment.ToolOpen? {
        val result = fragment.optJSONObject("result") ?: return null
        val status = fragment.string("status") ?: "FINISHED"
        if (status !in setOf("WIP", "FINISHED", "FAILED")) invalid(ShareImportErrorKind.INVALID_DATA)
        val url = webUrl(result.opt("url"))
        if (status == "FINISHED" && url == null) invalid(ShareImportErrorKind.INVALID_DATA)
        return Fragment.ToolOpen(
            status = status,
            url = url,
            title = result.nullableString("title"),
            snippet = result.nullableString("snippet"),
            siteName = result.nullableString("site_name"),
            publishedAt = result.opt("published_at")?.takeIf { it != JSONObject.NULL }?.let { isoValue(it) },
            stageId = fragment.long("stage_id")?.toString(),
        )
    }

    private fun webUrl(value: Any?): String? {
        val text = value as? String ?: return null
        val url = runCatching { URL(text) }.getOrNull() ?: return null
        return text.takeIf { url.protocol.equals("https", true) || url.protocol.equals("http", true) }
    }

    private fun markdownUrl(url: String): String = url.map { char ->
        if (char in "<>() \t\r\n") "%" + char.code.toString(16).uppercase().padStart(2, '0') else char.toString()
    }.joinToString("")

    private fun epochMillis(value: Any?): Long? = when (value) {
        is Number -> value.toDouble().takeIf { it.isFinite() && it > 0 }?.let { java.lang.Math.round(it * 1000.0) }
        is String -> iso(value)
        else -> null
    }

    private fun isoValue(value: Any): String? = epochMillis(value)?.let { Archive.formatIso(it) }

    private fun iso(value: String): Long? = runCatching { Instant.parse(value).toEpochMilli() }
        .recoverCatching { OffsetDateTime.parse(value).toInstant().toEpochMilli() }
        .getOrNull()

    private fun JSONObject.string(key: String): String? = opt(key) as? String
    private fun JSONObject.nullableString(key: String): String? = if (isNull(key)) null else string(key)
    private fun JSONObject.number(key: String): Double? = (opt(key) as? Number)?.toDouble()
    private fun JSONObject.long(key: String): Long? = (opt(key) as? Number)?.toDouble()
        ?.takeIf { it.isFinite() && it % 1.0 == 0.0 && it in Long.MIN_VALUE.toDouble()..Long.MAX_VALUE.toDouble() }
        ?.toLong()

    private fun invalid(kind: ShareImportErrorKind): Nothing = throw ShareImportException(kind)
}
