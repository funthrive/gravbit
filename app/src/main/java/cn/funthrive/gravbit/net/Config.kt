package cn.funthrive.gravbit.net

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import org.json.JSONObject

/**
 * 公开运行时配置（GET /api/v1/config，无敏感、免登录）：
 * `{require_invite, signup_bonus_micro, signup_bonus_display, currency, unit, byok}`。
 * 注册页邀请码必填/可选与 BYOK 入口显隐由此驱动（契约 §3；缺省 fail-closed=必填）。
 */
/** 认证方式：off/optional/required；enabled=false 一律视为 off。 */
data class AuthMethod(val mode: String = "off", val enabled: Boolean = false) {
    val available: Boolean get() = enabled && mode != "off"
    val required: Boolean get() = enabled && mode == "required"
    val optional: Boolean get() = enabled && mode == "optional"
}

data class AuthConfig(
    val registerEmail: AuthMethod = AuthMethod("required", true),
    val registerPhone: AuthMethod = AuthMethod("off", false),
    val registerQq: AuthMethod = AuthMethod("off", false),
    val loginEmail: AuthMethod = AuthMethod("required", true),
    val loginPhone: AuthMethod = AuthMethod("off", false),
    val loginQq: AuthMethod = AuthMethod("off", false),
    val phoneEnabled: Boolean = false,
) {
    val regPhoneAvailable: Boolean get() = registerPhone.available && phoneEnabled
    val loginPhoneAvailable: Boolean get() = loginPhone.available && phoneEnabled
}

object Config {

    var auth by mutableStateOf(AuthConfig())

    var requireInvite by mutableStateOf(true)
        private set
    // fail-open：入口默认显示（BYOK 公开可用无需注册）；config 明确 byok=false 才隐藏。
    // 此前初值 false 致网络抖动/时序问题时登录页「自带 Key」入口消失（2026-11-21 批复 bug）。
    var byokEnabled by mutableStateOf(true)
        private set
    var loaded by mutableStateOf(false)
        private set

    private val io = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    fun load(force: Boolean = false) {
        if (loaded && !force) return
        // 铁律只约束「正在使用 BYOK」（mode+Key 齐）；mode 残留但无 Key 时登录页仍需 config 展示自带 Key 入口
        if (cn.funthrive.gravbit.data.ByokStore.isByok && cn.funthrive.gravbit.data.ByokStore.hasKey) return
        io.launch {
            try {
                val resp = Http.requestJson("/api/v1/config")
                if (resp.status != 200) return@launch
                val o = JSONObject(resp.text())
                requireInvite = o.optBoolean("require_invite", true)
                byokEnabled = o.optBoolean("byok", true)
                auth = parseAuth(o)
                loaded = true
            } catch (_: Exception) {
            }
        }
    }

    private fun parseAuth(root: JSONObject): AuthConfig {
        val a = root.optJSONObject("auth") ?: return AuthConfig()
        fun method(parent: JSONObject?, key: String, def: AuthMethod): AuthMethod {
            val rawVal = parent?.opt(key) ?: return def
            // #263-B：兼容扁平布尔下发（live /api/v1/config auth.login={"email":true,"phone":true,"qq":false}）
            // ——布尔 true=该方式开启（不强制的语义），false=关闭；对象形态走原 {mode,enabled} 解析
            if (rawVal is Boolean) {
                return AuthMethod(if (rawVal) "optional" else "off", rawVal)
            }
            if (rawVal !is org.json.JSONObject) return def
            val j = rawVal
            val raw = j.optString("mode", def.mode).lowercase()
            val mode = if (raw in setOf("off", "optional", "required")) raw else def.mode
            return AuthMethod(mode, j.optBoolean("enabled", def.enabled))
        }
        val reg = a.optJSONObject("register")
        val log = a.optJSONObject("login")
        val phoneEnabled = a.optJSONObject("phone")?.optBoolean("enabled", false) ?: false
        return AuthConfig(
            registerEmail = method(reg, "email", AuthMethod("required", true)),
            registerPhone = method(reg, "phone", AuthMethod("off", false)),
            registerQq = method(reg, "qq", AuthMethod("off", false)),
            loginEmail = method(log, "email", AuthMethod("required", true)),
            loginPhone = method(log, "phone", AuthMethod("off", false)),
            loginQq = method(log, "qq", AuthMethod("off", false)),
            phoneEnabled = phoneEnabled,
        )
    }
}
