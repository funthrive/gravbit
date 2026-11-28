package cn.funthrive.gravbit.data

import android.content.Context
import android.content.SharedPreferences
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import cn.funthrive.gravbit.chat.ChatEngine

/**
 * 本机设置（SharedPreferences + Compose state）。键与 web settings blob 对齐
 * （model/thinking/search/themePreference），M5 同步时直接映射；
 * themePreference ∈ system/light/dark（外观三态，M3 先支持 system+手动跟随判断）。
 */
object SettingsStore {

    // 属主定案 2026-11-20：模型公共 id 即全名（服务端 modelMap 已同步），UI 显示同名
    const val MODEL_STANDARD = "DeepSeek-V4-Flash"
    const val MODEL_FLAGSHIP = "DeepSeek-V4-Pro"

    var model by mutableStateOf(ChatEngine.MODEL_STANDARD)
        private set
    var thinking by mutableStateOf(false)
        private set
    var search by mutableStateOf(false)
        private set
    var themePreference by mutableStateOf("system")
    /** R6-②：字号三档（simple/small/large），键与 web settings blob 对齐 */
    var fontScale by mutableStateOf("simple")
        private set
    /** R49（#043）：思考结束自动折叠（默认开；关闭保持展开） */
    var thinkAutoCollapse by mutableStateOf(true)
        private set

    private lateinit var prefs: SharedPreferences
    private lateinit var appCtx: Context
    private var scope: String = "guest"

    fun init(context: Context) {
        if (this::prefs.isInitialized) return
        appCtx = context.applicationContext
        loadScope("guest")
    }

    /** R32（#041-①）：设置按账号隔离；scope=guest/byok/<uid> */
    fun switchScope(scope: String) {
        if (this::prefs.isInitialized && this.scope == scope) return
        loadScope(scope)
        android.util.Log.d("GravbitAcct", "settings scope=$scope")
    }

    private fun loadScope(scope: String) {
        this.scope = scope
        prefs = appCtx.getSharedPreferences("gravbit_$scope", Context.MODE_PRIVATE)
        model = prefs.getString("model", null)?.takeIf { it == MODEL_STANDARD || it == MODEL_FLAGSHIP }
            ?: MODEL_STANDARD
        thinking = prefs.getBoolean("thinking", false)
        search = prefs.getBoolean("search", false)
        themePreference = prefs.getString("themePreference", null)
            ?.takeIf { it == "system" || it == "light" || it == "dark" } ?: "system"
        fontScale = prefs.getString("fontScale", null)
            ?.takeIf { it == "simple" || it == "small" || it == "large" } ?: "simple"
        thinkAutoCollapse = prefs.getBoolean("think_auto_collapse", true)
    }

    fun clearScope(scope: String) {
        appCtx.getSharedPreferences("gravbit_$scope", Context.MODE_PRIVATE).edit().clear().commit()
    }

    fun updateModel(v: String) {
        model = v
        prefs.edit().putString("model", v).apply()
    }

    fun updateThinking(v: Boolean) {
        thinking = v
        prefs.edit().putBoolean("thinking", v).apply()
    }

    fun updateSearch(v: Boolean) {
        search = v
        prefs.edit().putBoolean("search", v).apply()
    }


    fun updateThemePreference(v: String) {
        themePreference = v
        prefs.edit().putString("themePreference", v).apply()
    }
    fun updateFontScale(v: String) {
        fontScale = v
        prefs.edit().putString("fontScale", v).apply()
    }

    fun updateThinkAutoCollapse(v: Boolean) {
        thinkAutoCollapse = v
        prefs.edit().putBoolean("think_auto_collapse", v).apply()
    }
}
