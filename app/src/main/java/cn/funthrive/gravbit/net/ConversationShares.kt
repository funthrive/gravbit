package cn.funthrive.gravbit.net

import cn.funthrive.gravbit.chat.Archive
import cn.funthrive.gravbit.data.ByokStore
import org.json.JSONObject

internal object ConversationShares {
    private const val PATH = "/api/v1/conversation-shares"
    private val shareId = Regex("[A-Za-z0-9_-]{32}")

    data class Link(val id: String, val expiresAtMs: Long) {
        val url: String get() = "${Http.BASE}/share/$id"
    }

    data class Owned(val link: Link, val question: String, val createdAtMs: Long)

    fun create(cookie: String, question: String, answer: String): Api.Result<Link> {
        val payload = JSONObject().put("question", question).put("answer", answer)
        val response = request(cookie, PATH, "POST", payload)
        if (response.status != 201) return failure(response)
        val link = response.objectBody()?.let(::parseLink) ?: return invalidResponse()
        return Api.Result.Ok(link)
    }

    fun list(cookie: String): Api.Result<List<Owned>> {
        val response = request(cookie, PATH, "GET")
        if (response.status != 200) return failure(response)
        val items = response.objectBody()?.optJSONArray("shares") ?: return invalidResponse()
        val shares = ArrayList<Owned>(items.length())
        for (index in 0 until items.length()) {
            val item = items.optJSONObject(index) ?: return invalidResponse()
            val link = parseLink(item) ?: return invalidResponse()
            val question = item.opt("question") as? String ?: return invalidResponse()
            val createdAt = parseDate(item, "createdAt") ?: return invalidResponse()
            shares += Owned(link, question, createdAt)
        }
        return Api.Result.Ok(shares)
    }

    fun revoke(cookie: String, id: String): Api.Result<Unit> {
        if (!shareId.matches(id)) return invalidResponse()
        val response = request(cookie, "$PATH/$id", "DELETE")
        if (response.status != 200) return failure(response)
        if (response.objectBody()?.opt("ok") != true) return invalidResponse()
        return Api.Result.Ok(Unit)
    }

    private fun request(
        cookie: String,
        path: String,
        method: String,
        body: JSONObject? = null,
    ): Http.Resp {
        if (ByokStore.isByok || cookie.isBlank() || Http.authCookie != cookie) {
            return Http.Resp(401, ByteArray(0), null)
        }
        return Http.request(
            path = path,
            method = method,
            bodyBytes = body?.toString()?.toByteArray(Charsets.UTF_8),
            contentType = "application/json; charset=utf-8",
            followRedirects = false,
            extraHeaders = mapOf("Cookie" to cookie),
            logPath = PATH,
        )
    }

    private fun parseLink(body: JSONObject): Link? {
        val id = body.opt("id") as? String ?: return null
        if (!shareId.matches(id)) return null
        val expiresAt = parseDate(body, "expiresAt") ?: return null
        return Link(id, expiresAt)
    }

    private fun parseDate(body: JSONObject, key: String): Long? =
        (body.opt(key) as? String)?.let(Archive::parseIso)?.takeIf { it > 0 }

    private fun Http.Resp.objectBody(): JSONObject? = runCatching { JSONObject(text()) }.getOrNull()

    private fun failure(response: Http.Resp) = Api.Result.Err(response.status, "CONVERSATION_SHARE_FAILED", "")

    private fun invalidResponse() = Api.Result.Err(0, "CONVERSATION_SHARE_INVALID_RESPONSE", "")
}
