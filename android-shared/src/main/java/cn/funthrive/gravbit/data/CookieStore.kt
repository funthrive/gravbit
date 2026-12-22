package cn.funthrive.gravbit.data

import java.io.File

/**
 * 自管持久化 Cookie（服务端 cb_sess 为 HttpOnly，原生自管）。
 *
 * 不用 java.net.CookieHandler/CookieManager：它会把 version-0 cookie 回发成
 * RFC2965 version-1 形态（cb_sess="值" 带引号 + $Path/$Domain 属性），Node 服务端
 * 解析后拿到带引号的值导致签名验证失败（401）。因此 Cookie 头由 Http 层手动注入，
 * 这里只负责值的持久化与失效清理。
 */
class CookieStore(private val file: File) {

    /** 当前会话 cookie 的 name=value 片段（仅 cb_sess），空表示未登录 */
    @Volatile
    var sessionCookie: String? = null
        private set

    fun load() {
        sessionCookie = if (file.exists()) {
            try {
                file.readText().trim().ifBlank { null }
            } catch (_: Exception) {
                null
            }
        } else {
            null
        }
    }

    fun persist() {
        try {
            file.parentFile?.mkdirs()
            if (sessionCookie.isNullOrBlank()) {
                file.delete()
            } else {
                file.writeText(sessionCookie ?: "")
            }
        } catch (_: Exception) {
        }
    }

    /** 由 Http 层在收到 Set-Cookie 时调用；存完整 name=value 片段（供 Cookie 头直用），登出的空值即清除 */
    fun update(rawSetCookie: String?) {
        if (rawSetCookie.isNullOrBlank()) return
        val first = rawSetCookie.split(";").firstOrNull()?.trim() ?: return
        val eq = first.indexOf('=')
        if (eq <= 0) return
        val name = first.substring(0, eq).trim()
        val value = first.substring(eq + 1).trim()
        if (name != "cb_sess") return
        sessionCookie = if (value.isBlank()) null else first
        persist()
    }

    fun clear() {
        sessionCookie = null
        file.delete()
    }

    /** 是否已有会话 cookie（有效性由 /api/v1/me 校验） */
    fun hasSession(): Boolean = !sessionCookie.isNullOrBlank()
}
