package cn.funthrive.gravbit.chat

import cn.funthrive.gravbit.net.Http
import org.json.JSONObject
import java.util.concurrent.CopyOnWriteArrayList

internal object ChatStreamRecovery {
    enum class State {
        RUNNING, MISSING, FINISHED, STOPPED, FAILED;

        val isTerminal: Boolean get() = this != RUNNING && this != MISSING
    }

    data class Result(
        val state: State,
        val text: String = "",
        val stopReason: String? = null,
        val version: Long = 0L,
        val title: String = "",
        val updatedAt: String = "",
    )

    fun fetch(sessionId: String, requestId: String, cookie: String): Result? {
        if (!sessionId.matches(Regex("[A-Za-z0-9_-]{1,80}")) ||
            !requestId.matches(Regex("[a-f0-9-]{36}"))) return null
        val response = Http.request(
            "/api/v1/me/conversations/$sessionId/requests/$requestId",
            sessionCookie = cookie,
            followRedirects = false,
            connectTimeoutMs = 2_500,
            readTimeoutMs = 3_000,
            logPath = "/api/v1/me/conversations/[id]/requests/[id]",
        )
        if (response.status == 404) return Result(State.MISSING)
        if (response.status != 200) return null
        return runCatching {
            val body = JSONObject(response.text())
            val state = when (body.getString("state")) {
                "running" -> State.RUNNING
                "finished" -> State.FINISHED
                "stopped" -> State.STOPPED
                "failed" -> State.FAILED
                else -> return null
            }
            Result(
                state, body.optString("text"), body.optString("stop_reason").ifBlank { null },
                body.optLong("version"), body.optString("title"), body.optString("updated_at"),
            )
        }.getOrNull()
    }

    fun stop(sessionId: String, requestId: String, cookie: String): Boolean {
        val body = JSONObject().put("session_id", sessionId).put("request_id", requestId)
        val response = Http.request(
            "/api/v1/chat/stop", method = "POST", bodyBytes = body.toString().toByteArray(Charsets.UTF_8),
            contentType = "application/json", sessionCookie = cookie, followRedirects = false,
            connectTimeoutMs = 2_500, readTimeoutMs = 3_000,
        )
        return response.status == 200 &&
            runCatching { JSONObject(response.text()).optBoolean("stopped") }.getOrDefault(false)
    }

    fun applyResult(session: ChatSession, pending: ChatMessage, result: Result) {
        val fragments = pending.fragments.toMutableList()
        val localText = Archive.replyText(pending)
        if (result.text.isNotBlank() && result.text != localText) {
            val lastResponse = fragments.indexOfLast { it is Fragment.Response }
            if (result.text.startsWith(localText) && lastResponse >= 0) {
                val response = fragments[lastResponse] as Fragment.Response
                fragments[lastResponse] = response.copy(content = response.content + result.text.substring(localText.length))
            } else {
                val firstResponse = fragments.indexOfFirst { it is Fragment.Response }
                fragments.removeAll { it is Fragment.Response }
                fragments.add(if (firstResponse >= 0) firstResponse else fragments.size, Fragment.Response(result.text))
            }
        }
        val explicitlyStopped = result.state == State.STOPPED ||
            (result.state == State.MISSING && pending.stopRequested)
        val hasText = localText.isNotBlank() || result.text.isNotBlank()
        val refused = result.state == State.FINISHED && result.stopReason == "refusal"
        val status = when {
            !hasText && !refused && (result.state == State.FAILED || result.state == State.FINISHED) -> {
                fragments.add(Fragment.TemplateResponse(ChatEngine.EMPTY_REPLY_MESSAGE))
                MsgStatus.FAILED
            }
            result.state == State.FINISHED -> ChatEngine.statusOfStopReason(result.stopReason ?: "end_turn")
            else -> MsgStatus.INCOMPLETE
        }
        val answer = pending.copy(status = status, fragments = CopyOnWriteArrayList(fragments)).also {
            it.latestReminder = pending.latestReminder
            it.variants = pending.variants
            it.stopRequested = explicitlyStopped
        }
        session.replaceMessages(session.messages.map { if (it === pending) answer else it })
        session.serverVersion = maxOf(session.serverVersion, result.version)
        result.title.takeIf { it.isNotBlank() }?.let { session.title = it }
        if (Archive.parseIso(result.updatedAt) > Archive.parseIso(session.updatedAt)) session.updatedAt = result.updatedAt
    }
}
