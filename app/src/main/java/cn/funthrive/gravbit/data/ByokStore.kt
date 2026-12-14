package cn.funthrive.gravbit.data

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import cn.funthrive.gravbit.net.Http
import org.json.JSONObject
import java.io.File

/**
 * BYOK 自带 Key 模式（契约 §5.3，与网页端 family/byok.ts 同语义）：
 * - mode 本地记忆（platform/byok）；Key 仅存本设备私有文件，**不会上传**；
 * - BYOK 聊天/余额直连 api.deepseek.com，所有 gate 请求整体跳过（零外发铁律，含 sync GET）；
 * - 历史/设置与平台模式共用本地库；无计费/无服务器存储/无多端同步；
 * - 公开 id→官方 wire id 映射照抄网页端 publicToWireModel（/pro/i → deepseek-v4-pro，否则 deepseek-flash）。
 */
object ByokStore {

    const val OFFICIAL_BASE = "https://api.deepseek.com"

    var mode by mutableStateOf("platform")
        private set
    var hasKey by mutableStateOf(false)
        private set

    private lateinit var keyFile: File
    private var prefs: android.content.SharedPreferences? = null

    fun init(context: android.content.Context) {
        if (this::keyFile.isInitialized) return
        keyFile = File(context.filesDir, "byok_key")
        prefs = context.getSharedPreferences("gravbit_byok", android.content.Context.MODE_PRIVATE)
        mode = if (prefs?.getString("mode", "platform") == "byok") "byok" else "platform"
        hasKey = keyFile.exists() && runCatching { keyFile.readText().isNotBlank() }.getOrDefault(false)
    }

    val isByok: Boolean get() = mode == "byok"

    fun enter(key: String) {
        keyFile.writeText(key.trim())
        prefs?.edit()?.putString("mode", "byok")?.apply()
        mode = "byok"
        hasKey = true
    }

    /** 退出 BYOK 回平台登录：清 mode+本地 Key；会话数据保留本地库（与网页端一致） */
    fun exit() {
        prefs?.edit()?.putString("mode", "platform")?.apply()
        keyFile.delete()
        mode = "platform"
        hasKey = false
    }

    fun key(): String = if (hasKey) keyFile.readText().trim() else ""

    /** 打码展示：sk-1234…abcd */
    fun keyMasked(): String {
        val k = key()
        if (k.length < 10) return "已保存"
        return k.take(6) + "…" + k.takeLast(4)
    }

    /** 公开 id → 官方 wire id（照抄网页端 family/meta.ts publicToWireModel） */
    fun publicToWireModel(publicId: String): String =
        if (Regex("(?i)pro").containsMatchIn(publicId)) "deepseek-v4-pro" else "deepseek-flash"

    /**
     * 本地余额查询（直连官方 /user/balance，Bearer 本地 Key）：
     * 官方返回形态宽松解析（balance_info[].balance 优先，兼容 balance 字段）；失败返回 null。
     */
    /** 官方 /user/balance：成功返回 "¥<CNY.total_balance>"；401/403 返回「余额不可用」；其余 null（UI 显 —） */
    fun fetchOfficialBalance(): String? { return try {
        val c = java.net.URL("$OFFICIAL_BASE/user/balance").openConnection() as java.net.HttpURLConnection
        c.connectTimeout = 8000
        c.readTimeout = 10000
        c.requestMethod = "GET"
        c.setRequestProperty("Authorization", "Bearer ${key()}")
        val code = c.responseCode
        if (code == 401 || code == 403) return "余额不可用"
        if (code != 200) return null
        val o = JSONObject(c.inputStream.use { it.readBytes().toString(Charsets.UTF_8) })
        // R18：官方返回 balance_infos[]（currency/total_balance），旧代码误读 balance_info/balance
        val infos = o.optJSONArray("balance_infos")
        if (infos != null) {
            var total: String? = null
            for (i in 0 until infos.length()) {
                val it = infos.optJSONObject(i) ?: continue
                if (it.optString("currency").equals("CNY", true)) { total = it.optString("total_balance"); break }
                if (total == null) total = it.optString("total_balance")
            }
            total?.takeIf { it.isNotBlank() }?.let { return "¥" + it }
        }
        o.optString("balance").takeIf { it.isNotBlank() }?.let { return "¥" + it }
        "余额不可用"
    } catch (_: Exception) {
        null
    } }

    /** BYOK 聊天请求端点：官方 anthropic 兼容路径（不经 gate，不发 Cookie） */
    fun chatPath(): String = "$OFFICIAL_BASE/anthropic/v1/messages"
}
