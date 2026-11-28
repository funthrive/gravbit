package cn.funthrive.gravbit.net

import android.content.Context
import android.os.Build
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import org.json.JSONObject

/**
 * R24（令 #024-A / 契约 §6.6）：公告 / 更新说明一次性弹窗。
 * - platform 模式登录后：启动 + 回前台 GET /api/v1/notices?platform=android（X-Client-Version 由 Http 统一带）；
 * - 服务端只返回本人未 ack 的生效条目 → **per-user 跨设备只弹一次**（任一设备「知道了」即全端不再弹）；
 * - 多条按发布顺序排队，一条一弹；网络失败静默（不打扰）；BYOK / 无 Cookie 零请求；
 * - release 类型按 min_version_code 门槛本地再滤一层（版本不足不弹、不 ack）。
 */
object Notices {

    data class Notice(
        val id: String,
        val type: String,
        val title: String,
        val body: String,
        val minVersionCode: Int,
    )

    /** 当前弹窗（队列头）；null=不显示 */
    var current by mutableStateOf<Notice?>(null)
        private set

    private val queue = ArrayDeque<Notice>()
    private val known = mutableSetOf<String>()
    @Volatile private var fetching = false
    @Volatile private var appContext: Context? = null
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    fun init(context: Context) {
        appContext = context.applicationContext
    }

    /** 启动 + 回前台调用；BYOK / 无登录 Cookie 直接返回（零请求） */
    fun refresh(context: Context? = null) {
        val ctx = context ?: appContext ?: return
        if (cn.funthrive.gravbit.data.ByokStore.isByok) {
            android.util.Log.d("GravbitNotices", "skip byok (zero request)")
            return
        }
        if (Http.authCookie.isNullOrBlank()) {
            android.util.Log.d("GravbitNotices", "skip no-cookie (zero request)")
            return
        }
        if (fetching) return
        fetching = true
        scope.launch {
            try {
                val vc = versionCode(ctx)
                val r = Http.requestJson("/api/v1/notices?platform=android&v=$vc", readTimeoutMs = 8_000)
                if (r.status != 200) {
                    android.util.Log.d("GravbitNotices", "fetch status=${r.status} (silent)")
                    return@launch
                }
                val arr = JSONObject(r.text()).optJSONArray("items") ?: return@launch
                var added = 0
                for (i in 0 until arr.length()) {
                    val o = arr.optJSONObject(i) ?: continue
                    val id = o.optString("id")
                    val title = o.optString("title")
                    val body = o.optString("body")
                    if (id.isBlank() || title.isBlank()) continue
                    val type = o.optString("type", "announcement")
                    val minVc = o.optInt("min_version_code", 0)
                    // release 门槛：目标版本高于本机时不弹；announcement 不受限
                    if (type == "release" && minVc > 0 && vc < minVc) {
                        android.util.Log.d("GravbitNotices", "skip release id=$id min=$minVc vc=$vc")
                        continue
                    }
                    if (enqueue(Notice(id, type, title, body, minVc))) added++
                }
                android.util.Log.d(
                    "GravbitNotices",
                    "fetch status=${r.status} items=${arr.length()} added=$added vc=$vc current=${current?.id ?: "-"}",
                )
            } catch (e: Exception) {
                // 网络失败静默：不提示、不重试
                android.util.Log.d("GravbitNotices", "fetch fail silent: ${e.javaClass.simpleName}")
            } finally {
                fetching = false
            }
        }
    }

    @Synchronized
    private fun enqueue(n: Notice): Boolean {
        if (!known.add(n.id)) return false
        queue.addLast(n)
        pump()
        return true
    }

    @Synchronized
    private fun pump() {
        if (current == null) current = queue.removeFirstOrNull()
    }

    /** 「知道了」：先本端出队（立即弹下一条），ack 幂等静默（失败不打扰，下次启动服务端仍返回） */
    @Synchronized
    fun ack(n: Notice) {
        if (current?.id == n.id) current = queue.removeFirstOrNull()
        // 本地预览条目（debug UI 取证，id 前缀 preview-）不落服务端 ack 表
        if (n.id.startsWith("preview-")) {
            android.util.Log.d("GravbitNotices", "ack local-preview id=${n.id} (no network)")
            return
        }
        val json = JSONObject().put("id", n.id).toString()
        scope.launch {
            try {
                val r = Http.requestJson("/api/v1/notices/ack", method = "POST", json = json, readTimeoutMs = 8_000)
                android.util.Log.d("GravbitNotices", "ack id=${n.id} status=${r.status}")
            } catch (e: Exception) {
                android.util.Log.d("GravbitNotices", "ack fail silent: ${e.javaClass.simpleName}")
            }
        }
    }

    fun versionCode(ctx: Context): Int = try {
        val pi = ctx.packageManager.getPackageInfo(ctx.packageName, 0)
        if (Build.VERSION.SDK_INT >= 28) pi.longVersionCode.toInt() else @Suppress("DEPRECATION") pi.versionCode
    } catch (_: Exception) {
        1
    }

    /** 自测钩子（仅 debug UI 取证）：注入本地预览公告，不请求、不 ack 服务端。 */
    fun debugPreview() {
        enqueue(
            Notice(
                id = "preview-debug-1",
                type = "announcement",
                title = "更新说明 预览",
                body = "这是一条本地预览公告，用于检查弹窗版式与长正文滚动。\n\n- 圆角 18dp，居中\n- 标题 + 正文 + 知道了\n- 多条排队，一条一弹\n\n这一段用于验证正文较长时的内部滚动与整体高度上限，不会上传、不会 ack，也不会影响任何真实公告。",
                minVersionCode = 0,
            ),
        )
    }

    /** 自测钩子（仅取证）：同步拉一次并返回 status/items 摘要（不弹窗、不 ack）。 */
    suspend fun debugFetch(): String {
        if (cn.funthrive.gravbit.data.ByokStore.isByok) return "skipped(byok)"
        if (Http.authCookie.isNullOrBlank()) return "skipped(no-cookie)"
        val ctx = appContext ?: return "skipped(no-context)"
        val vc = versionCode(ctx)
        val r = runCatching {
            Http.requestJson("/api/v1/notices?platform=android&v=$vc", readTimeoutMs = 8_000)
        }.getOrNull() ?: return "error(network)"
        val ids = try {
            val arr = JSONObject(r.text()).optJSONArray("items")
            (0 until (arr?.length() ?: 0)).mapNotNull { i ->
                arr?.optJSONObject(i)?.let { o -> o.optString("id") + ":" + o.optString("type") }
            }
        } catch (_: Exception) {
            emptyList()
        }
        val msg = "status=${r.status} count=${ids.size} ids=$ids vc=$vc"
        android.util.Log.d("GravbitNotices", "selftest $msg")
        return msg
    }

    /** 自测钩子（仅取证）：ack 指定 id 后立即回读剩余数量，证明服务端 per-user 去重。 */
    suspend fun debugAckAndRefetch(id: String): String {
        if (cn.funthrive.gravbit.data.ByokStore.isByok) return "skipped(byok)"
        val json = JSONObject().put("id", id).toString()
        val r1 = runCatching {
            Http.requestJson("/api/v1/notices/ack", method = "POST", json = json, readTimeoutMs = 8_000)
        }.getOrNull()
        val after = debugFetch()
        val msg = "ack=$id status=${r1?.status ?: -1} refetch[$after]"
        android.util.Log.d("GravbitNotices", "selftest-ack $msg")
        return msg
    }

    /** 自测钩子（仅取证）：取首条未读 → ack → 回读（证明跨设备/跨启动一次性）。 */
    suspend fun debugAckFirstAndRefetch(): String {
        if (cn.funthrive.gravbit.data.ByokStore.isByok) return "skipped(byok)"
        if (Http.authCookie.isNullOrBlank()) return "skipped(no-cookie)"
        val ctx = appContext ?: return "skipped(no-context)"
        val vc = versionCode(ctx)
        val first = runCatching {
            val r = Http.requestJson("/api/v1/notices?platform=android&v=$vc", readTimeoutMs = 8_000)
            val arr = JSONObject(r.text()).optJSONArray("items")
            if (arr == null || arr.length() == 0) "" else arr.getJSONObject(0).optString("id")
        }.getOrNull() ?: return "error(network)"
        if (first.isBlank()) {
            android.util.Log.d("GravbitNotices", "selftest-ack no-notices")
            return "no-notices"
        }
        return debugAckAndRefetch(first)
    }
}
