package cn.funthrive.gravbit.net

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import org.json.JSONObject
import java.util.Calendar
import java.util.TimeZone

/**
 * 模型/价格元信息（GET /api/v1/meta，契约 §3 定稿形状）：
 * - models = 公开 id/name（下拉必须 meta 驱动，禁硬编码上游 id——审计曾发现 Pro 被静默降级 Flash）；
 * - prices = **扁平单值** `{[modelId]: micro/1K}`，unit=micro_yuan_per_1k；不再解析旧 input/cached/output 三分量；
 * - peak 下发普通和会员的峰闲价格倍数；
 * - 用户可见单价口径=每 K 三位小数、¥/K（令 #104 属主真机定案，取代 11-20 的四位去尾零）：
 *   ≥0.005 按 0.005 步进四舍五入，<0.005 按 0.001 步进，最低 0.001；7046→¥0.005/K、26364→¥0.025/K。
 */
object Meta {

    data class ModelInfo(val id: String, val name: String, val vision: Boolean)

    /** 客户端内部使用 ISO 星期编号，1 为周一，7 为周日。 */
    data class PeakWindow(val startMinute: Int, val endMinute: Int)
    data class PeakSchedule(
        val tz: String,
        val days: Set<Int>,
        val windows: List<PeakWindow>,
        val display: String = "",
    )

    val DEFAULT_PEAK_SCHEDULE = PeakSchedule(
        tz = "Asia/Shanghai",
        days = setOf(1, 2, 3, 4, 5),
        windows = listOf(PeakWindow(9 * 60, 12 * 60), PeakWindow(14 * 60, 18 * 60)),
    )

    var models by mutableStateOf<List<ModelInfo>>(emptyList())
        private set
    var prices by mutableStateOf<Map<String, Long>>(emptyMap())
        private set
    private var peakPrices by mutableStateOf("")
    var uploadLimits by mutableStateOf<UploadLimits?>(null)
        private set

    data class UploadLimits(val direct: Long, val split: Long)
    var peakSchedule by mutableStateOf(DEFAULT_PEAK_SCHEDULE)
        private set
    var loaded by mutableStateOf(false)
        private set

    private val io = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    fun load(force: Boolean = false) {
        if (loaded && !force) return
        if (cn.funthrive.gravbit.data.ByokStore.isByok && cn.funthrive.gravbit.data.ByokStore.hasKey) return // 铁律：使用中零 gate
        io.launch {
            try {
                val resp = Http.requestJson("/api/v1/meta")
                if (resp.status != 200) return@launch
                val o = JSONObject(resp.text())
                val ms = ArrayList<ModelInfo>()
                val arr = o.optJSONArray("models")
                if (arr != null) {
                    for (i in 0 until arr.length()) {
                        val m = arr.optJSONObject(i) ?: continue
                        ms.add(ModelInfo(m.optString("id"), m.optString("name"), m.optBoolean("vision")))
                    }
                }
                val pm = HashMap<String, Long>()
                val pricesObj = o.optJSONObject("prices")
                if (pricesObj != null) {
                    val keys = pricesObj.keys()
                    while (keys.hasNext()) {
                        val k = keys.next()
                        // 只认扁平数字值；非数字（旧嵌套对象）直接忽略不解析
                        if (pricesObj.opt(k) is Number) pm[k] = pricesObj.getLong(k)
                    }
                }
                models = ms
                prices = pm
                val peakObj = o.optJSONObject("peak")
                val peakDisplay = peakObj?.optString("display").orEmpty()
                peakSchedule = parseSchedule(peakObj?.optJSONObject("schedule"), peakDisplay)
                val factors = listOf("multiplier", "offpeakMultiplier", "memberPeakMultiplier", "memberOffpeakMultiplier")
                    .map { key -> (peakObj?.opt(key) as? Number)?.toDouble()?.takeIf { it.isFinite() && it > 0 } }
                val (peak, offpeak, memberPeak, memberOffpeak) = factors
                peakPrices = if (peak != null && offpeak != null && memberPeak != null && memberOffpeak != null) {
                    "普通高峰 ×${factorText(peak)}、闲时 ×${factorText(offpeak)}\n会员高峰 ×${factorText(memberPeak)}、闲时 ×${factorText(memberOffpeak)}"
                } else ""
                uploadLimits = o.optJSONObject("uploads")?.let {
                    val direct = it.optLong("direct_max_bytes")
                    val split = it.optLong("split_max_bytes")
                    if (direct > 0 && split >= direct) UploadLimits(direct, split) else null
                }
                loaded = true
            } catch (_: Exception) {
            }
        }
    }

    /** 展示名：meta 驱动；未加载时回退显示 id 本身（当前公开 id 即全名，语义一致） */
    fun displayName(id: String): String = models.firstOrNull { it.id == id }?.name ?: id.removePrefix("DeepSeek-")

    /** 每 K 三位小数、¥/K：≥0.005 按 0.005 步进四舍五入；<0.005 按 0.001 步进（最低 0.001）。 */
    fun priceText(microPer1k: Long): String {
        val micro = microPer1k.coerceAtLeast(0L)
        val step = if (micro >= 5_000L) 5_000L else 1_000L
        val rounded = (((micro + step / 2) / step) * step).coerceAtLeast(1_000L)
        val yuan = rounded / 1_000_000.0
        return "¥" + String.format(java.util.Locale.US, "%.3f", yuan) + "/K"
    }

    /** 当前模型价（未命中返回 null 隐藏价格行，不猜价） */
    fun priceOf(modelId: String): String? = prices[modelId]?.let { priceText(it) }

    fun peakText(): String = listOf(peakSchedule.display, peakPrices).filter { it.isNotBlank() }.joinToString("\n")

    private fun factorText(value: Double): String =
        java.math.BigDecimal.valueOf(value).round(java.math.MathContext(10)).stripTrailingZeros().toPlainString()

    private fun parseClock(v: String): Int? {
        val p = v.trim().split(':')
        if (p.size != 2) return null
        val h = p[0].toIntOrNull() ?: return null
        val m = p[1].toIntOrNull() ?: return null
        if (h !in 0..23 || m !in 0..59) return null
        return h * 60 + m
    }

    /** 解析服务端 schedule；字段缺失/畸形时整体回退默认（不混用半套配置）。 */
    internal fun parseSchedule(o: JSONObject?, display: String = ""): PeakSchedule {
        val tz = o?.optString("tz", "")?.takeIf { it.isNotBlank() }
        val configuredDays = o?.optJSONArray("days")
        val configuredWindows = o?.optJSONArray("windows")
        if (tz == null || configuredDays == null || configuredWindows == null) {
            return DEFAULT_PEAK_SCHEDULE.copy(display = display)
        }
        val days = linkedSetOf<Int>()
        for (i in 0 until configuredDays.length()) {
            val day = configuredDays.optInt(i, -1)
            if (day in 0..7) days.add(if (day == 0) 7 else day)
        }
        val windows = ArrayList<PeakWindow>()
        for (i in 0 until configuredWindows.length()) {
            val w = configuredWindows.optJSONArray(i) ?: continue
            val s = parseClock(w.optString(0, "")) ?: continue
            val e = parseClock(w.optString(1, "")) ?: continue
            if (s < e) windows.add(PeakWindow(s, e))
        }
        return PeakSchedule(tz, days, windows, display)
    }

    /** 当前是否高峰：按 schedule 的 tz/days/windows 本地计算（end 边界为闲时）。 */
    fun isPeakAt(epochMs: Long, schedule: PeakSchedule = peakSchedule): Boolean {
        val cal = Calendar.getInstance(TimeZone.getTimeZone(schedule.tz))
        cal.timeInMillis = epochMs
        val isoDay = if (cal.get(Calendar.DAY_OF_WEEK) == Calendar.SUNDAY) 7
        else cal.get(Calendar.DAY_OF_WEEK) - 1
        if (isoDay !in schedule.days) return false
        val minute = cal.get(Calendar.HOUR_OF_DAY) * 60 + cal.get(Calendar.MINUTE)
        return schedule.windows.any { w ->
            if (w.startMinute <= w.endMinute) minute in w.startMinute until w.endMinute
            else minute >= w.startMinute || minute < w.endMinute
        }
    }

    fun isPeakNow(): Boolean = isPeakAt(System.currentTimeMillis())

    /** 下一个会改变峰谷状态的边界（窗口起止/跨天/周末），用于精确 delay，不做轮询。 */
    fun nextPeakBoundaryMs(epochMs: Long, schedule: PeakSchedule = peakSchedule): Long {
        val tz = TimeZone.getTimeZone(schedule.tz)
        val nowCal = Calendar.getInstance(tz).apply { timeInMillis = epochMs }
        val candidates = ArrayList<Long>()
        for (offset in -1..8) {
            val day = Calendar.getInstance(tz).apply {
                timeInMillis = epochMs
                add(Calendar.DAY_OF_YEAR, offset)
                set(Calendar.HOUR_OF_DAY, 0)
                set(Calendar.MINUTE, 0)
                set(Calendar.SECOND, 0)
                set(Calendar.MILLISECOND, 0)
            }
            candidates.add(day.timeInMillis) // 跨天/周末状态切换
            for (w in schedule.windows) {
                for (m in intArrayOf(w.startMinute, w.endMinute)) {
                    val c = day.clone() as Calendar
                    c.set(Calendar.HOUR_OF_DAY, m / 60)
                    c.set(Calendar.MINUTE, m % 60)
                    candidates.add(c.timeInMillis)
                }
            }
        }
        return candidates.filter { it > epochMs }.minOrNull()
            ?: (nowCal.timeInMillis + 24L * 60 * 60 * 1000)
    }
}
