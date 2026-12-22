package cn.funthrive.gravbit.net

import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder

/** 独立版只向已验证的模型服务地址发送文件。 */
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

    // 共享页面保留原调用签名，账号接口在独立版中直接返回不可用。
    @Suppress("UNUSED_PARAMETER")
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
    ): Resp = Resp(0, ByteArray(0), null)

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

    private fun providerConnection(absoluteUrl: String, headers: Map<String, String>): HttpURLConnection {
        val url = URL(absoluteUrl)
        require(ByokTransport.isProviderEndpoint(url))
        require(headers.keys.none { it.equals("Cookie", ignoreCase = true) })
        val connection = ByokTransport.pin(url.openConnection() as HttpURLConnection)
        for ((name, value) in headers) connection.setRequestProperty(name, value)
        return connection
    }

    fun requestFull(
        absoluteUrl: String,
        method: String,
        bodyBytes: ByteArray?,
        contentType: String? = null,
        extraHeaders: Map<String, String> = emptyMap(),
        readTimeoutMs: Int = 60_000,
    ): Resp = try {
        requestFullImpl(absoluteUrl, method, bodyBytes, contentType, extraHeaders, readTimeoutMs)
    } catch (e: Exception) {
        android.util.Log.d("GravbitNet", "requestFull fail ${e.javaClass.simpleName}")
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
        onProgress: ((Long) -> Unit)? = null,
        onUploadComplete: (() -> Unit)? = null,
    ): Resp = try {
        val conn = providerConnection(absoluteUrl, extraHeaders)
        conn.connectTimeout = 10_000
        conn.readTimeout = readTimeoutMs
        conn.requestMethod = "POST"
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
                    "requestMultipartFile body write failed and no response",
                )
                return Resp(0, ByteArray(0), null)
            }
            throw e
        }
        val stream = if (status in 200..299) conn.inputStream else conn.errorStream
        val body = try { stream?.use { it.readBytes() } ?: ByteArray(0) } catch (_: IOException) { ByteArray(0) }
        Resp(status, body, conn.contentType)
    } catch (e: Exception) {
        android.util.Log.d("GravbitNet", "requestMultipartFile fail ${e.javaClass.simpleName}")
        Resp(0, ByteArray(0), null)
    }

    private fun requestFullImpl(
        absoluteUrl: String,
        method: String,
        bodyBytes: ByteArray?,
        contentType: String? = null,
        extraHeaders: Map<String, String> = emptyMap(),
        readTimeoutMs: Int = 60_000,
    ): Resp {
        val conn = providerConnection(absoluteUrl, extraHeaders)
        conn.connectTimeout = 10_000
        conn.readTimeout = readTimeoutMs
        conn.requestMethod = method
        if (bodyBytes != null) {
            conn.doOutput = true
            if (contentType != null) conn.setRequestProperty("Content-Type", contentType)
            conn.outputStream.use { it.write(bodyBytes) }
        }
        val status = conn.responseCode
        val stream = if (status in 200..299) conn.inputStream else conn.errorStream
        val body = try { stream?.use { it.readBytes() } ?: ByteArray(0) } catch (_: IOException) { ByteArray(0) }
        return Resp(status, body, conn.contentType)
    }

}
