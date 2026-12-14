package cn.funthrive.gravbit.net

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/**
 * R23（令 #023-A / 契约 §6.5）：在线状态心跳。
 * - 仅 platform 模式且已登录、App 可见期间每 30s POST /api/v1/presence {state:"idle"|"chatting"}；
 * - 页面隐藏/关闭立即停止（服务端 60s TTL 自然过期）；BYOK 零请求（契约零外发铁律）；
 * - SSE/对话进行中服务端判定优先（chatting）；本端仅在流式开始/结束时即时切换。
 */
object Presence {

    private const val INTERVAL_MS = 30_000L

    @Volatile private var visible = false
    @Volatile private var chatting = false
    @Volatile private var job: Job? = null
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    fun onVisible() {
        visible = true
        // R31（#038-④）：幂等——已可见但 job 未启动（登录前调用/被取消）时要能补启动
        if (!eligible()) return
        if (job?.isActive == true) return
        job = scope.launch {
            while (visible) {
                sendNow()
                delay(INTERVAL_MS)
            }
        }
    }

    fun onHidden() {
        visible = false
        job?.cancel()
        job = null
    }

    /** 对话开始/结束即时切换（异步发送，不阻塞 UI） */
    fun setChatting(value: Boolean) {
        if (chatting == value) return
        chatting = value
        if (visible && eligible()) scope.launch { sendNow() }
    }

    private fun eligible(): Boolean =
        !cn.funthrive.gravbit.data.ByokStore.isByok && !Http.authCookie.isNullOrBlank()

    private suspend fun sendNow() {
        if (!eligible()) return
        val state = if (chatting) "chatting" else "idle"
        val t0 = System.currentTimeMillis()
        val r = runCatching {
            Http.requestJson("/api/v1/presence", method = "POST", json = "{\"state\":\"" + state + "\"}")
        }.getOrNull()
        android.util.Log.d(
            "GravbitPresence",
            "post state=" + state + " status=" + (r?.status ?: -1) + " ms=" + (System.currentTimeMillis() - t0),
        )
    }

    /** 自测钩子：直接发一次并返回状态字符串。 */
    suspend fun debugPost(state: String): String {
        if (!eligible()) return "skipped(byok/no-cookie)"
        val r = runCatching {
            Http.requestJson("/api/v1/presence", method = "POST", json = "{\"state\":\"" + state + "\"}")
        }.getOrNull()
        val msg = "state=" + state + " status=" + (r?.status ?: -1)
        android.util.Log.d("GravbitPresence", "selftest " + msg)
        return msg
    }
}
