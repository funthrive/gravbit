package cn.funthrive.gravbit.net

import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder

/**
 * 网络层统一入口。Cookie 完全自管（见 CookieStore 注释：java.net.CookieManager 会把
 * version-0 cookie 回发成 RFC2965 带引号形态导致服务端 401），每个请求手动注入 Cookie 头，
 * 并从响应 Set-Cookie 里回写 cb_sess。
 */
object Http {

    /** 服务器编译期固定（章程：不显示、不可改，防钓鱼） */
    const val BASE = "https://chatbot.gravbit.invalid"

    /** 聊天占位 Key：服务端会 strip 客户端 key，用 cookie 鉴权后注入真实 Key */
    const val PLACEHOLDER_KEY = "sk-gravbit-family"

    /** 契约 §1 客户端标识 */
    const val CLIENT_ANDROID = "android"

    var clientVersion: String = "1.0"

    /** 会话 cookie 写入口（CookieStore 持久化），由 App 装配层设置 */
    @Volatile
    var onSetCookie: ((rawHeader: String) -> Unit)? = null

    /** 当前会话 cookie 的 name=value 片段，由 CookieStore 提供 */
    @Volatile
    var authCookie: String? = null

    class Resp(
        val status: Int,
        val body: ByteArray,
        val contentType: String?,
        val retryAfter: String? = null,
    ) {
        fun text(): String = String(body, Charsets.UTF_8)
    }

    fun request(
        path: String,
        method: String = "GET",
        bodyBytes: ByteArray? = null,
        contentType: String? = null,
        followRedirects: Boolean = true,
        connectTimeoutMs: Int = 8_000,
        readTimeoutMs: Int = 15_000,
        extraHeaders: Map<String, String> = emptyMap(),
        logPath: String = path,
        sessionCookie: String? = null,
    ): Resp = try {
        requestImpl(path, method, bodyBytes, contentType, followRedirects, connectTimeoutMs, readTimeoutMs, extraHeaders, sessionCookie)
    } catch (e: Exception) {
        // R38（#050-①）：断网/DNS/TLS/5xx 读取异常一律转为可处理状态，绝不让启动路径崩
        android.util.Log.d("GravbitNet", "request fail ${e.javaClass.simpleName} path=$logPath")
        Resp(0, ByteArray(0), null)
    }

    private fun requestImpl(
        path: String,
        method: String = "GET",
        bodyBytes: ByteArray? = null,
        contentType: String? = null,
        followRedirects: Boolean = true,
        connectTimeoutMs: Int = 8_000,
        readTimeoutMs: Int = 15_000,
        extraHeaders: Map<String, String> = emptyMap(),
        sessionCookie: String? = null,
    ): Resp {
        // This standalone client has no hosted account or service gateway.
        if (URL(BASE).host.endsWith(".invalid")) return Resp(0, ByteArray(0), null)
        if (sessionCookie != null && (sessionCookie.isBlank() || authCookie != sessionCookie)) {
            return Resp(401, ByteArray(0), null)
        }
        val conn = URL(BASE + path).openConnection() as HttpURLConnection
        conn.connectTimeout = connectTimeoutMs
        conn.readTimeout = readTimeoutMs
        conn.requestMethod = method
        conn.instanceFollowRedirects = followRedirects
        conn.setRequestProperty("X-Client", CLIENT_ANDROID)
        conn.setRequestProperty("X-Client-Version", clientVersion)
        // 手动注入会话 cookie（不经过 CookieHandler，规避 RFC2965 引号改写）
        val cookie = sessionCookie ?: authCookie
        if (!cookie.isNullOrBlank()) conn.setRequestProperty("Cookie", cookie)
        for ((k, v) in extraHeaders) conn.setRequestProperty(k, v)
        if (bodyBytes != null) {
            conn.doOutput = true
            if (contentType != null) conn.setRequestProperty("Content-Type", contentType)
            conn.outputStream.use { it.write(bodyBytes) }
        }
        val status = conn.responseCode
        // 回写 Set-Cookie（cb_sess；登出响应的 Max-Age=0 空值即清除）
        if (sessionCookie == null) {
            for (h in conn.headerFields["Set-Cookie"].orEmpty()) {
                onSetCookie?.invoke(h)
            }
        }
        val stream = if (status in 200..299) conn.inputStream else conn.errorStream
        val body = try {
            stream?.use { it.readBytes() } ?: ByteArray(0)
        } catch (_: IOException) {
            ByteArray(0)
        }
        return Resp(status, body, conn.contentType, conn.getHeaderField("Retry-After"))
    }

    fun requestJson(
        path: String,
        method: String = "GET",
        json: String? = null,
        readTimeoutMs: Int = 15_000,
        sessionCookie: String? = null,
    ): Resp = request(
        path, method,
        bodyBytes = json?.toByteArray(Charsets.UTF_8),
        contentType = "application/json; charset=utf-8",
        readTimeoutMs = readTimeoutMs,
        sessionCookie = sessionCookie,
    )

    /** 表单 POST（注册过渡端点）：不跟随重定向，成功时由 302 判定 */
    fun requestForm(path: String, form: Map<String, String>): Resp {
        val enc = form.entries.joinToString("&") { (k, v) ->
            "${URLEncoder.encode(k, "UTF-8")}=${URLEncoder.encode(v, "UTF-8")}"
        }
        return request(
            path, "POST",
            bodyBytes = enc.toByteArray(Charsets.UTF_8),
            contentType = "application/x-www-form-urlencoded",
            followRedirects = false,
        )
    }

    /** 解析契约统一错误体 {"error":{"code","message"}}；解析失败回退 HTTP 状态文本 */
    fun errorBody(resp: Resp): Pair<String, String> {
        return try {
            val obj = org.json.JSONObject(resp.text())
            val err = obj.optJSONObject("error")
            if (err != null) {
                (err.optString("code", "UNKNOWN")) to (err.optString("message", resp.status.toString()))
            } else {
                "UNKNOWN" to resp.text().take(200)
            }
        } catch (_: Exception) {
            "UNKNOWN" to (resp.text().take(200).ifBlank { "HTTP ${resp.status}" })
        }
    }

    /** HTML 错误提示提取（服务端渲染页 `<div class="msg">…</div>`，注册表单过渡期用） */
    fun htmlMsg(html: String): String? {
        val re = Regex("""<div class="msg">(.*?)</div>""", RegexOption.DOT_MATCHES_ALL)
        val m = re.find(html) ?: return null
        return unescape(m.groupValues[1].trim()).ifBlank { null }
    }

    private fun unescape(s: String): String = s
        .replace("&amp;", "&")
        .replace("&lt;", "<")
        .replace("&gt;", ">")
        .replace("&quot;", "\"")
        .replace("&#39;", "'")

    /** 完整自定义请求（Files API 等）：绝对 URL、可控 Cookie */
    fun requestFull(
        absoluteUrl: String,
        method: String,
        bodyBytes: ByteArray?,
        contentType: String? = null,
        extraHeaders: Map<String, String> = emptyMap(),
        readTimeoutMs: Int = 60_000,
        useCookie: Boolean = true,
    ): Resp = try {
        requestFullImpl(absoluteUrl, method, bodyBytes, contentType, extraHeaders, readTimeoutMs, useCookie)
    } catch (e: Exception) {
        android.util.Log.d("GravbitNet", "requestFull fail ${e.javaClass.simpleName} url=$absoluteUrl")
        Resp(0, ByteArray(0), null)
    }

    /**
     * multipart 大文件请求：fixed-length 流式写 header + 文件 + footer，
     * 不在内存里复制整份文件（49MiB 上限附件必需）。
     */
    fun requestMultipartFile(
        absoluteUrl: String,
        headerBytes: ByteArray,
        file: java.io.File,
        footerBytes: ByteArray,
        contentType: String,
        extraHeaders: Map<String, String> = emptyMap(),
        readTimeoutMs: Int = 120_000,
        useCookie: Boolean = true,
        onProgress: ((Long) -> Unit)? = null,
        onUploadComplete: (() -> Unit)? = null,
    ): Resp = try {
        val conn = URL(absoluteUrl).openConnection() as HttpURLConnection
        conn.connectTimeout = 10_000
        conn.readTimeout = readTimeoutMs
        conn.requestMethod = "POST"
        for ((k, v) in extraHeaders) conn.setRequestProperty(k, v)
        if (useCookie) {
            conn.setRequestProperty("X-Client", CLIENT_ANDROID)
            conn.setRequestProperty("X-Client-Version", clientVersion)
            val cookie = authCookie
            if (!cookie.isNullOrBlank()) conn.setRequestProperty("Cookie", cookie)
        }
        conn.doOutput = true
        conn.setFixedLengthStreamingMode(headerBytes.size.toLong() + file.length() + footerBytes.size)
        conn.setRequestProperty("Content-Type", contentType)
        var bodyWriteFailed: IOException? = null
        try {
            conn.outputStream.use { out ->
                out.write(headerBytes)
                file.inputStream().use { input ->
                    val buf = ByteArray(64 * 1024)
                    var sent = 0L
                    while (true) {
                        val n = input.read(buf)
                        if (n < 0) break
                        out.write(buf, 0, n)
                        sent += n
                        onProgress?.invoke(sent)
                    }
                }
                out.write(footerBytes)
            }
            onUploadComplete?.invoke()
        } catch (e: IOException) {
            // #189：服务端可能在收完请求体前就拒绝（429 限流 / 413 超限）并提前关连接；
            // 不能把明确的 4xx 丢成 HTTP 0 —— 继续尝试读取响应码与错误体。
            bodyWriteFailed = e
        }
        val status = try {
            conn.responseCode
        } catch (e: IOException) {
            if (bodyWriteFailed != null) {
                android.util.Log.d(
                    "GravbitNet",
                    "requestMultipartFile body write failed and no response url=$absoluteUrl",
                )
                return Resp(0, ByteArray(0), null)
            }
            throw e
        }
        val stream = if (status in 200..299) conn.inputStream else conn.errorStream
        val body = try { stream?.use { it.readBytes() } ?: ByteArray(0) } catch (_: IOException) { ByteArray(0) }
        for (h in conn.headerFields["Set-Cookie"].orEmpty()) {
            if (useCookie) onSetCookie?.invoke(h)
        }
        Resp(status, body, conn.contentType)
    } catch (e: Exception) {
        android.util.Log.d("GravbitNet", "requestMultipartFile fail ${e.javaClass.simpleName} url=$absoluteUrl")
        Resp(0, ByteArray(0), null)
    }

    private fun requestFullImpl(
        absoluteUrl: String,
        method: String,
        bodyBytes: ByteArray?,
        contentType: String? = null,
        extraHeaders: Map<String, String> = emptyMap(),
        readTimeoutMs: Int = 60_000,
        useCookie: Boolean = true,
    ): Resp {
        val conn = URL(absoluteUrl).openConnection() as HttpURLConnection
        conn.connectTimeout = 10_000
        conn.readTimeout = readTimeoutMs
        conn.requestMethod = method
        for ((k, v) in extraHeaders) conn.setRequestProperty(k, v)
        if (useCookie) {
            conn.setRequestProperty("X-Client", CLIENT_ANDROID)
            conn.setRequestProperty("X-Client-Version", clientVersion)
            val cookie = authCookie
            if (!cookie.isNullOrBlank()) conn.setRequestProperty("Cookie", cookie)
        }
        if (bodyBytes != null) {
            conn.doOutput = true
            if (contentType != null) conn.setRequestProperty("Content-Type", contentType)
            conn.outputStream.use { it.write(bodyBytes) }
        }
        val status = conn.responseCode
        val stream = if (status in 200..299) conn.inputStream else conn.errorStream
        val body = try { stream?.use { it.readBytes() } ?: ByteArray(0) } catch (_: IOException) { ByteArray(0) }
        for (h in conn.headerFields["Set-Cookie"].orEmpty()) {
            if (useCookie) onSetCookie?.invoke(h)
        }
        return Resp(status, body, conn.contentType)
    }

}
