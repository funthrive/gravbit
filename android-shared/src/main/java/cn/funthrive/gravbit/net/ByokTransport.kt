package cn.funthrive.gravbit.net

import java.net.HttpURLConnection
import java.net.URL

internal object ByokTransport {
    fun activeKey(isActive: () -> Boolean, readKey: () -> String): String? {
        if (!isActive()) return null
        val key = runCatching(readKey).getOrNull()?.takeIf { it.isNotBlank() } ?: return null
        return key.takeIf { isActive() }
    }

    fun isProviderEndpoint(url: URL): Boolean =
        url.protocol.equals("https", ignoreCase = true) &&
            url.host.equals("api.deepseek.com", ignoreCase = true) &&
            (url.port == -1 || url.port == 443) &&
            url.userInfo == null && url.query == null && url.ref == null &&
            url.path in setOf("/anthropic/v1/messages", "/anthropic/v1/files", "/user/balance", "/v1/tools/asr", "/v1/tools/tts")

    fun pin(connection: HttpURLConnection): HttpURLConnection {
        require(isProviderEndpoint(connection.url)) { "Invalid DeepSeek API endpoint" }
        connection.instanceFollowRedirects = false
        return connection
    }
}
