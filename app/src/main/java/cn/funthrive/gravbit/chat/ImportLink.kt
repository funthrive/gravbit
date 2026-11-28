package cn.funthrive.gravbit.chat

/** R14：官方预签名下载链接导入（仅 https + 白名单 *.myhuaweicloud.com；超时/大小上限/过期提示） */
object ImportLink {

    private val ALLOW = Regex("^([a-z0-9-]+\\.)*myhuaweicloud\\.com$", RegexOption.IGNORE_CASE)
    private const val MAX_BYTES = 200L * 1024 * 1024
    private const val MAX_REDIRECTS = 3

    sealed class Result {
        data class Ok(val bytes: ByteArray) : Result()
        data class Err(val userMsg: String) : Result()
    }

    fun download(rawUrl: String): Result {
        var urlStr = rawUrl.trim()
        var hops = 0
        while (hops <= MAX_REDIRECTS) {
            val uri = runCatching { java.net.URI(urlStr) }.getOrNull() ?: return Result.Err("链接无效")
            if (uri.scheme?.equals("https", true) != true) return Result.Err("仅支持 HTTPS 链接")
            val host = uri.host?.lowercase() ?: return Result.Err("链接无效")
            if (!ALLOW.matches(host)) return Result.Err("仅支持 DeepSeek 官方导出链接")
            var c: java.net.HttpURLConnection? = null
            try {
                c = java.net.URL(urlStr).openConnection() as java.net.HttpURLConnection
                c.connectTimeout = 20000
                c.readTimeout = 30000
                c.instanceFollowRedirects = false
                c.setRequestProperty("User-Agent", "Mozilla/5.0 (Android) Gravbit/1.0")
                val code = c.responseCode
                if (code in 300..399) {
                    val loc = c.getHeaderField("Location") ?: return Result.Err("下载失败，重定向无效")
                    c.disconnect()
                    urlStr = uri.resolve(loc).toString()
                    hops++
                    continue
                }
                if (code == 403 || code == 404 || code == 410) return Result.Err("链接已过期，请在 DeepSeek 重新导出")
                if (code != 200) return Result.Err("下载失败，状态码 " + code + "）")
                val len = c.contentLengthLong
                if (len > MAX_BYTES) return Result.Err("文件超过 200MB")
                val out = java.io.ByteArrayOutputStream()
                c.inputStream.use { ins ->
                    val buf = ByteArray(64 * 1024)
                    var total = 0L
                    while (true) {
                        val n = ins.read(buf)
                        if (n < 0) break
                        total += n
                        if (total > MAX_BYTES) return Result.Err("文件超过 200MB")
                        out.write(buf, 0, n)
                    }
                }
                return Result.Ok(out.toByteArray())
            } catch (e: Exception) {
                return Result.Err("下载失败，请检查网络或链接")
            } finally {
                c?.disconnect()
            }
        }
        return Result.Err("重定向次数过多")
    }
}
