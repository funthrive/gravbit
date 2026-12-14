package cn.funthrive.gravbit.ui

import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import cn.funthrive.gravbit.data.ByokStore
import cn.funthrive.gravbit.net.Api
import cn.funthrive.gravbit.net.Http
import cn.funthrive.gravbit.net.Meta
import cn.funthrive.gravbit.ui.theme.LocalGravbitDark
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import java.util.Calendar
import java.util.TimeZone

/**
 * R25（令 #026-B）：会话页顶栏三枚状态胶囊（峰谷 / 今日 / 余额）。
 * - platform：GET /api/v1/me/balance（进入会话页一次 + 每条回复完成 + 回前台；失败静默用旧值）；
 * - BYOK：**零 gate 请求**；峰谷照显，今日/余额显示「—」；
 * - 峰谷=本地判断（工作日 9-12 / 14-18，Asia/Shanghai；周末=错峰）；
 * - 余额不足（≤0）红字「余额不足」。
 */
object BalanceCaps {

    var todayDisplay by mutableStateOf("—")
        private set
    var balanceDisplay by mutableStateOf("—")
        private set
    /** -1=未知（BYOK/未拉到）；0=余额耗尽 */
    var balanceMicro by mutableStateOf(-1L)
        private set
    private var flashAvailableUntil by mutableStateOf(0L)

    val hasFlashTokens: Boolean
        get() = flashAvailableUntil > System.currentTimeMillis()

    // R27（令 #030）：BYOK 本地今日 tokens + 官方余额（直连 api.deepseek.com，缓存 5 分钟）
    var byokTodayTokens by mutableStateOf(0L)
        private set
    var byokBalanceDisplay by mutableStateOf("—")
        private set
    var byokLoading by mutableStateOf(false)
        private set
    @Volatile private var byokBalanceAt = 0L
    @Volatile private var byokFetching = false
    private const val BYOK_BALANCE_TTL_MS = 5 * 60_000L

    @Volatile private var fetching = false
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    fun refresh() {
        if (ByokStore.isByok) {
            // R27：BYOK 零 gate；今日=本地会话汇总，余额=官方 /user/balance（仅 api.deepseek.com）
            byokTodayTokens = computeByokTodayTokens()
            if (!ByokStore.hasKey) {
                byokBalanceDisplay = "—"
                android.util.Log.d("GravbitCaps", "byok refresh tokens=$byokTodayTokens no-key balance=—")
                return
            }
            val now = System.currentTimeMillis()
            if (now - byokBalanceAt < BYOK_BALANCE_TTL_MS) {
                android.util.Log.d("GravbitCaps", "byok refresh tokens=$byokTodayTokens balance=${byokBalanceDisplay} (cache)")
                return
            }
            if (byokFetching) return
            byokFetching = true
            byokLoading = true
            scope.launch {
                try {
                    val v = ByokStore.fetchOfficialBalance()
                    byokBalanceDisplay = v ?: "—"
                    byokBalanceAt = System.currentTimeMillis()
                    android.util.Log.d(
                        "GravbitCaps",
                        "byok refresh tokens=$byokTodayTokens balance=${byokBalanceDisplay} (official api.deepseek.com)",
                    )
                } catch (e: Exception) {
                    byokBalanceDisplay = "—"
                    android.util.Log.d("GravbitCaps", "byok balance fail silent: ${e.javaClass.simpleName}")
                } finally {
                    byokFetching = false
                    byokLoading = false
                    byokBalanceAt = System.currentTimeMillis()
                }
            }
            return // never touch gate in BYOK
        }
        if (Http.authCookie.isNullOrBlank()) {
            android.util.Log.d("GravbitCaps", "skip no-cookie (zero request)")
            return
        }
        if (fetching) return
        fetching = true
        scope.launch {
            try {
                when (val r = Api.balance()) {
                    is Api.Result.Ok -> {
                        todayDisplay = r.data.todayCostDisplay
                        balanceDisplay = r.data.balanceDisplay
                        balanceMicro = r.data.balanceMicro
                        flashAvailableUntil = if (r.data.tempFlashTokens > 0L) r.data.tempExpiresMs ?: 0L else 0L
                        android.util.Log.d(
                            "GravbitCaps",
                            "refresh today=${r.data.todayCostDisplay} balance=${r.data.balanceDisplay} micro=${r.data.balanceMicro}",
                        )
                    }
                    is Api.Result.Err -> android.util.Log.d("GravbitCaps", "refresh err=${r.status} (silent)")
                }
            } catch (e: Exception) {
                android.util.Log.d("GravbitCaps", "refresh fail silent: ${e.javaClass.simpleName}")
            } finally {
                fetching = false
            }
        }
    }

    /** 换 Key 后失效缓存（下次进页立即重查官方余额） */
    fun invalidateByokBalance() {
        byokBalanceAt = 0L
        byokBalanceDisplay = "—"
    }

    /** 进入 BYOK 模式后清展示（避免残留平台账户数字） */
    fun clearForByok() {
        todayDisplay = "—"
        balanceDisplay = "—"
        balanceMicro = -1L
        flashAvailableUntil = 0L
    }
}

/** 今日 tokens 格式化：<1000 整数；<1M → x.xK；≥1M → x.xxM */
fun fmtTokens(n: Long): String = when {
    n <= 0L -> "0"
    n < 1_000L -> n.toString()
    n < 999_950L -> String.format(java.util.Locale.US, "%.1fK", n / 1000.0)
    else -> String.format(java.util.Locale.US, "%.2fM", n / 1_000_000.0)
}

/** R27：BYOK 本地今日 tokens —— 全部会话中 assistant 消息 accumulatedTokenUsage 按 Asia/Shanghai 当日汇总 */
fun computeByokTodayTokens(): Long {
    val fmt = java.text.SimpleDateFormat("yyyy-MM-dd", java.util.Locale.US).apply {
        timeZone = TimeZone.getTimeZone("Asia/Shanghai")
    }
    val today = fmt.format(java.util.Date(System.currentTimeMillis()))
    var sum = 0L
    try {
        for (s in cn.funthrive.gravbit.chat.AppChat.sessions) {
            for (m in s.messages) {
                if (m.role != cn.funthrive.gravbit.chat.Role.ASSISTANT) continue
                val ts = cn.funthrive.gravbit.chat.Archive.parseIso(m.insertedAt)
                if (ts > 0L && fmt.format(java.util.Date(ts)) == today) sum += m.accumulatedTokenUsage
            }
        }
    } catch (_: Exception) {
        // 会话列表并发变更时静默（下次刷新再算）
    }
    return sum
}

/** 峰谷本地判断的默认基线（自定义 schedule 由 Meta 提供）；保留供单测。 */
internal fun isPeakAt(epochMs: Long): Boolean = Meta.isPeakAt(epochMs, Meta.DEFAULT_PEAK_SCHEDULE)

fun isPeakNow(): Boolean = Meta.isPeakAt(System.currentTimeMillis())

/**
 * #235：会员态来源（登录态启动/ON_RESUME 拉 me/membership）。
 * 缓存上次成功结果；失败静默回退非会员态（峰谷胶囊宁可不显示会员价）；BYOK 恒非会员。
 */
object MemberCaps {

    var active by mutableStateOf(false)
        private set

    @Volatile private var fetching = false
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    fun refresh() {
        if (fetching) return
        if (ByokStore.isByok || Http.authCookie.isNullOrBlank()) {
            if (active) active = false
            return
        }
        fetching = true
        scope.launch {
            try {
                when (val r = Api.membershipStatus()) {
                    is Api.Result.Ok -> {
                        active = r.data.active
                        android.util.Log.d("GravbitCaps", "member refresh active=${r.data.active}")
                    }
                    is Api.Result.Err -> {
                        if (active) active = false
                        android.util.Log.d("GravbitCaps", "member refresh err=${r.status} (silent → 非会员态)")
                    }
                }
            } catch (e: Exception) {
                if (active) active = false
                android.util.Log.d("GravbitCaps", "member refresh fail silent: ${e.javaClass.simpleName}")
            } finally {
                fetching = false
            }
        }
    }

    /** 退出登录/进入 BYOK 时清会员态 */
    fun reset() {
        if (active) active = false
    }
}

/** #235：峰谷胶囊第四态——会员 && 高峰 → 「会员价」（teal 翠绿系，与闲时价绿色区分）；纯函数供单测。 */
internal fun peakCapsText(member: Boolean, peak: Boolean): String = when {
    member && peak -> "会员价"
    peak -> "高峰价"
    else -> "闲时价"
}

/** #235：会员价 teal 配色（亮/暗两套）；与闲时价绿（E7F5EC/1A7F37）色相可区分。 */
internal fun peakCapsColors(member: Boolean, peak: Boolean, dark: Boolean): Pair<Color, Color> = when {
    member && peak -> if (dark) Color(0xFF06302E) to Color(0xFF5EEAD4) else Color(0xFFD9F2F0) to Color(0xFF0F766E)
    peak -> if (dark) Color(0xFF4D3F00) to Color(0xFFFFD66B) else Color(0xFFFFE9A8) to Color(0xFF8A6D00)
    else -> if (dark) Color(0xFF17341F) to Color(0xFF7BD99A) else Color(0xFFE7F5EC) to Color(0xFF1A7F37)
}

@Composable
fun StatusCapsules(onBalanceClick: (() -> Unit)? = null, showPeak: Boolean = true) {
    val dark = LocalGravbitDark.current
    // 峰谷每分钟自刷新（跨时段自动切换）
    val peak by rememberPeak()
    val byok = ByokStore.isByok
    val empty = !byok && BalanceCaps.balanceMicro == 0L && !BalanceCaps.hasFlashTokens
    // #235：会员态（启动/ON_RESUME 拉 me/membership；BYOK 恒非会员）
    LaunchedEffect(Unit) { MemberCaps.refresh() }
    val owner = androidx.compose.ui.platform.LocalLifecycleOwner.current
    androidx.compose.runtime.DisposableEffect(owner) {
        val obs = androidx.lifecycle.LifecycleEventObserver { _, event ->
            if (event == androidx.lifecycle.Lifecycle.Event.ON_RESUME) MemberCaps.refresh()
        }
        owner.lifecycle.addObserver(obs)
        onDispose { owner.lifecycle.removeObserver(obs) }
    }
    val member = !byok && MemberCaps.active

    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        if (showPeak) {
            val (bg, fg) = peakCapsColors(member, peak, dark)
            Capsule(
                text = peakCapsText(member, peak),
                bg = bg,
                fg = fg,
                bold = true,
            )
        }
        if (byok) {
            // R27（令 #030）：今日=本地 tokens；余额=官方直连（5 分钟缓存，401/403=余额不可用）
            Capsule("今日 ${fmtTokens(BalanceCaps.byokTodayTokens)} tokens", MaterialTheme.colorScheme.surfaceVariant, MaterialTheme.colorScheme.onSurfaceVariant)
            val bal = BalanceCaps.byokBalanceDisplay
            val balText = when {
                bal == "—" -> "余额 —"
                bal.startsWith("¥") -> "余额 $bal"
                else -> bal // 余额不可用
            }
            Capsule(
                text = balText,
                bg = MaterialTheme.colorScheme.surfaceVariant,
                fg = if (bal == "余额不可用") MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant,
                onClick = onBalanceClick,
            )
        } else {
            Capsule("今日 ¥${BalanceCaps.todayDisplay}", MaterialTheme.colorScheme.surfaceVariant, MaterialTheme.colorScheme.onSurfaceVariant)
            val balText = if (empty) "余额不足" else "余额 ¥${BalanceCaps.balanceDisplay}"
            Capsule(
                text = balText,
                bg = MaterialTheme.colorScheme.surfaceVariant,
                fg = if (empty) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant,
                onClick = onBalanceClick,
            )
        }
    }
}

@Composable
private fun rememberPeak(): androidx.compose.runtime.State<Boolean> {
    val schedule = Meta.peakSchedule
    val state = androidx.compose.runtime.remember(schedule) {
        mutableStateOf(Meta.isPeakAt(System.currentTimeMillis(), schedule))
    }
    var resumeTick by androidx.compose.runtime.remember { mutableStateOf(0) }
    LaunchedEffect(schedule, resumeTick) {
        while (true) {
            val now = System.currentTimeMillis()
            state.value = Meta.isPeakAt(now, schedule)
            val next = Meta.nextPeakBoundaryMs(now, schedule)
            kotlinx.coroutines.delay((next - now).coerceAtLeast(200L))
        }
    }
    val owner = androidx.compose.ui.platform.LocalLifecycleOwner.current
    androidx.compose.runtime.DisposableEffect(owner, schedule) {
        val obs = androidx.lifecycle.LifecycleEventObserver { _, event ->
            if (event == androidx.lifecycle.Lifecycle.Event.ON_RESUME) {
                val now = System.currentTimeMillis()
                state.value = Meta.isPeakAt(now, schedule)
                resumeTick++
            }
        }
        owner.lifecycle.addObserver(obs)
        onDispose { owner.lifecycle.removeObserver(obs) }
    }
    return state
}

@Composable
private fun Capsule(
    text: String,
    bg: Color,
    fg: Color,
    bold: Boolean = false,
    onClick: (() -> Unit)? = null,
) {
    val shape = RoundedCornerShape(999.dp)
    val content: @Composable () -> Unit = {
        Text(
            text,
            fontSize = 10.sp,
            lineHeight = 12.sp,
            maxLines = 1,
            softWrap = false,
            overflow = TextOverflow.Clip,
            fontWeight = if (bold) FontWeight.SemiBold else FontWeight.Normal,
            color = fg,
            modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp),
        )
    }
    if (onClick != null) {
        Surface(onClick = onClick, shape = shape, color = bg) { content() }
    } else {
        Surface(shape = shape, color = bg) { content() }
    }
}
