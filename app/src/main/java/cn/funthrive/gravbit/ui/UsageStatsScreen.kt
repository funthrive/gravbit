package cn.funthrive.gravbit.ui

import cn.funthrive.gravbit.R
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import cn.funthrive.gravbit.net.Api
import cn.funthrive.gravbit.ui.theme.gravbitCardBg
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.DateTimeFormatter

/**
 * #204：账户页「用量统计」折叠门类，默认折叠，无弹窗/红点；点击进入独立统计页。
 */
@Composable
fun UsageStatsGroup() {
    val strings = interfaceStrings()
    var expanded by rememberSaveable { mutableStateOf(false) }
    Card(
        shape = RoundedCornerShape(20.dp),
        colors = CardDefaults.cardColors(containerColor = gravbitCardBg()),
        elevation = CardDefaults.cardElevation(defaultElevation = 0.dp),
        modifier = Modifier.fillMaxWidth().padding(top = 14.dp),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .clickable {
                    expanded = !expanded
                    if (expanded) Session.navigate(Screen.UsageStats)
                }
                .padding(horizontal = 20.dp, vertical = 14.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                strings.text(R.string.surface_usage),
                style = MaterialTheme.typography.titleMedium,
                modifier = Modifier.weight(1f),
            )
            Text(
                strings.text(R.string.ui_continue),
                style = MaterialTheme.typography.labelLarge,
                color = MaterialTheme.colorScheme.primary,
            )
        }
    }
}

/**
 * #204：用量统计独立页（账户页「用量统计」折叠组进入）。
 * 数据：me/balance（概览）+ me/usage（近 500 行，本地聚合模型份额/7 天趋势/峰闲占比）
 * + redeem/history（入账行）；账单合并倒序，滚动按 30 条一批逐步显示。
 */
@Composable
fun UsageStatsScreen() {
    val strings = interfaceStrings()
    var balance by remember { mutableStateOf<Api.Balance?>(null) }
    var rows by remember { mutableStateOf<List<Api.UsageRow>>(emptyList()) }
    var credits by remember { mutableStateOf<List<Api.RedeemRecord>>(emptyList()) }
    var loading by remember { mutableStateOf(true) }
    var loadErr by remember { mutableStateOf(false) }
    var visibleBills by remember { mutableIntStateOf(30) }

    LaunchedEffect(Unit) {
        val b = withContext(Dispatchers.IO) {
            when (val r = Api.balance()) {
                is Api.Result.Ok -> r.data
                else -> null
            }
        }
        val u = withContext(Dispatchers.IO) {
            when (val r = Api.usageRows()) {
                is Api.Result.Ok -> r.data
                else -> null
            }
        }
        val c = withContext(Dispatchers.IO) {
            when (val r = Api.redeemHistory()) {
                is Api.Result.Ok -> r.data
                else -> null
            }
        }
        balance = b
        u?.let { rows = it }
        c?.let { credits = it }
        loadErr = (b == null && u == null && c == null)
        loading = false
    }

    val bills = remember(rows, credits) { mergeBills(rows, credits) }
    val stats = remember(rows) { aggregate(rows) }

    val listState = rememberLazyListState()
    val nearEnd by remember {
        derivedStateOf {
            val info = listState.layoutInfo
            val last = info.visibleItemsInfo.lastOrNull()?.index ?: 0
            last >= info.totalItemsCount - 3
        }
    }
    LaunchedEffect(nearEnd, bills.size) {
        if (nearEnd && visibleBills < bills.size) visibleBills = (visibleBills + 30).coerceAtMost(bills.size)
    }

    Scaffold(containerColor = MaterialTheme.colorScheme.background) { padding ->
        LazyColumn(
            state = listState,
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
                .padding(horizontal = 16.dp),
        ) {
            item(key = "top") {
                Box(Modifier.fillMaxWidth().padding(vertical = 6.dp)) {
                    Surface(
                        onClick = { Session.navigateBack(Screen.Account) },
                        shape = CircleShape,
                        color = gravbitCardBg(),
                        modifier = Modifier.align(Alignment.CenterStart).size(40.dp),
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            cn.funthrive.gravbit.ui.icons.IconLine.IcChevronLeft(
                                Modifier.size(20.dp),
                                color = MaterialTheme.colorScheme.onSurface,
                            )
                        }
                    }
                    Text(
                        strings.text(R.string.surface_usage),
                        fontSize = 20.sp,
                        fontWeight = FontWeight.SemiBold,
                        modifier = Modifier.align(Alignment.Center),
                    )
                }
            }
            item(key = "overview") {
                if (loading) {
                    SectionCard(title = strings.text(R.string.surface_usage_overview)) { LoadingLines() }
                } else {
                    SectionCard(title = strings.text(R.string.surface_usage_overview)) {
                        val b = balance
                        if (b == null) {
                            EmptyText(if (loadErr) strings.text(R.string.surface_usage_load_failed) else strings.text(R.string.surface_usage_empty))
                        } else {
                            Row(Modifier.fillMaxWidth()) {
                                StatCell(strings.text(R.string.surface_usage_balance), "￥" + b.balanceDisplay, Modifier.weight(1f))
                                StatCell(strings.text(R.string.surface_usage_today), "￥" + b.todayCostDisplay, Modifier.weight(1f))
                                StatCell(strings.text(R.string.surface_usage_total), "￥" + b.totalCostDisplay, Modifier.weight(1f))
                            }
                            Spacer(Modifier.height(10.dp))
                            Row(Modifier.fillMaxWidth()) {
                                StatCell(strings.text(R.string.surface_usage_tokens_today), b.tokensTodayDisplay ?: "—", Modifier.weight(1f))
                                StatCell(strings.text(R.string.surface_usage_tokens_total), b.tokensTotalDisplay ?: "—", Modifier.weight(1f))
                                Spacer(Modifier.weight(1f))
                            }
                        }
                    }
                }
            }
            item(key = "dist") {
                if (loading) {
                    SectionCard(title = strings.text(R.string.surface_usage_mix)) { LoadingLines() }
                } else {
                    SectionCard(title = strings.text(R.string.surface_usage_mix)) {
                        if (stats.totalCostMicro <= 0L) {
                            EmptyText(strings.text(R.string.surface_usage_no_activity))
                        } else {
                            DailyTrend(stats.dailyCost)
                            Spacer(Modifier.height(12.dp))
                            ModelShare(stats.modelTokens, stats.totalTokens)
                            Spacer(Modifier.height(12.dp))
                            PeakSplit(stats.peakCostMicro, stats.offCostMicro)
                        }
                    }
                }
            }
            item(key = "bills-head") {
                SectionCard(title = strings.text(R.string.surface_usage_bill), padBody = false) {
                    if (loading) {
                        LoadingLines()
                    } else if (bills.isEmpty()) {
                        EmptyText(strings.text(R.string.surface_usage_bill_empty))
                    }
                }
            }
            if (!loading) {
                val shown = bills.take(visibleBills)
                items(shown.size, key = { "bill$it" }) { i ->
                    val bill = shown[i]
                    Row(
                        Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 14.dp, vertical = 7.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Column(Modifier.weight(1f)) {
                            Text(bill.title, fontSize = 13.sp, color = MaterialTheme.colorScheme.onSurface)
                            Text(
                                bill.sub,
                                fontSize = 11.sp,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.padding(top = 1.dp),
                            )
                        }
                        Text(
                            bill.amount,
                            fontSize = 13.sp,
                            fontWeight = FontWeight.Medium,
                            color = if (bill.credit) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface,
                        )
                    }
                    if (i < shown.lastIndex) {
                        HorizontalDivider(
                            color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.22f),
                            modifier = Modifier.padding(horizontal = 14.dp),
                        )
                    }
                }
                item(key = "bills-tail") {
                    Text(
                        if (visibleBills < bills.size) strings.text(R.string.surface_bill_more, bills.size - visibleBills) else strings.text(R.string.surface_bill_total, bills.size),
                        fontSize = 11.sp,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
                    )
                }
            }
            item(key = "footer") {
                Spacer(Modifier.height(20.dp))
            }
        }
    }
}

@Composable
private fun SectionCard(title: String, padBody: Boolean = true, body: @Composable () -> Unit) {
    Card(
        shape = RoundedCornerShape(18.dp),
        colors = CardDefaults.cardColors(containerColor = gravbitCardBg()),
        elevation = CardDefaults.cardElevation(defaultElevation = 0.dp),
        modifier = Modifier.fillMaxWidth().padding(top = 12.dp),
    ) {
        Column(Modifier.padding(start = 14.dp, end = 14.dp, top = 12.dp, bottom = if (padBody) 12.dp else 4.dp)) {
            Text(title, fontSize = 14.sp, fontWeight = FontWeight.SemiBold)
            Spacer(Modifier.height(8.dp))
            body()
        }
    }
}

@Composable
private fun StatCell(label: String, value: String, modifier: Modifier = Modifier) {
    Column(modifier) {
        Text(label, fontSize = 11.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Text(
            value,
            fontSize = 18.sp,
            fontWeight = FontWeight.SemiBold,
            color = MaterialTheme.colorScheme.onSurface,
            modifier = Modifier.padding(top = 2.dp),
        )
    }
}

@Composable
private fun EmptyText(text: String) {
    Text(
        text,
        fontSize = 12.sp,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = Modifier.padding(vertical = 8.dp),
    )
}

@Composable
private fun LoadingLines() {
    Column(Modifier.padding(vertical = 6.dp)) {
        Box(
            Modifier
                .fillMaxWidth(0.6f)
                .height(12.dp)
                .clip(RoundedCornerShape(6.dp))
                .background(MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f)),
        )
        Spacer(Modifier.height(8.dp))
        Box(
            Modifier
                .fillMaxWidth(0.4f)
                .height(12.dp)
                .clip(RoundedCornerShape(6.dp))
                .background(MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.35f)),
        )
    }
}

/** 近 7 天日费用条形（今天在最右）。 */
@Composable
private fun DailyTrend(daily: List<Pair<LocalDate, Long>>) {
    val maxCost = daily.maxOfOrNull { it.second } ?: 0L
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        for ((date, cost) in daily) {
            Column(Modifier.weight(1f), horizontalAlignment = Alignment.CenterHorizontally) {
                Box(Modifier.height(64.dp), contentAlignment = Alignment.BottomCenter) {
                    val frac = if (maxCost > 0) cost.toDouble() / maxCost else 0.0
                    Box(
                        Modifier
                            .fillMaxWidth()
                            .height((18 + 46 * frac).dp)
                            .clip(RoundedCornerShape(topStart = 4.dp, topEnd = 4.dp))
                            .background(
                                if (cost > 0) MaterialTheme.colorScheme.primary.copy(alpha = 0.55f)
                                else MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.4f),
                            ),
                    )
                }
                Text(
                    date.format(DateTimeFormatter.ofPattern("M/d")),
                    fontSize = 10.sp,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(top = 4.dp),
                )
            }
        }
    }
}

/** 模型份额：按 token 占比的条 + 名称/tokens/费用。 */
@Composable
private fun ModelShare(modelTokens: List<Triple<String, Long, String>>, totalTokens: Long) {
    val strings = interfaceStrings()
    Text(strings.text(R.string.surface_usage_models), fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
    Spacer(Modifier.height(6.dp))
    for ((name, tokens, costDisplay) in modelTokens) {
        val frac = if (totalTokens > 0) tokens.toFloat() / totalTokens else 0f
        Column(Modifier.fillMaxWidth().padding(top = 4.dp)) {
            Row(Modifier.fillMaxWidth()) {
                Text(
                    name,
                    fontSize = 12.sp,
                    color = MaterialTheme.colorScheme.onSurface,
                    modifier = Modifier.weight(1f),
                )
                Text(
                    fmtK(tokens) + " · " + costDisplay,
                    fontSize = 11.sp,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            Box(
                Modifier
                    .fillMaxWidth()
                    .padding(top = 3.dp)
                    .height(5.dp)
                    .clip(RoundedCornerShape(3.dp))
                    .background(MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.4f)),
            ) {
                Box(
                    Modifier
                        .fillMaxWidth(frac.coerceIn(0.02f, 1f))
                        .height(5.dp)
                        .clip(RoundedCornerShape(3.dp))
                        .background(MaterialTheme.colorScheme.primary.copy(alpha = 0.6f)),
                )
            }
        }
    }
}

/** 峰/闲费用占比：一条分段条 + 百分比。 */
@Composable
private fun PeakSplit(peakMicro: Long, offMicro: Long) {
    val strings = interfaceStrings()
    val total = (peakMicro + offMicro).coerceAtLeast(1L)
    val peakFrac = peakMicro.toFloat() / total
    Text(strings.text(R.string.surface_usage_peak_split), fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
    Spacer(Modifier.height(6.dp))
    Row(
        Modifier
            .fillMaxWidth()
            .height(8.dp)
            .clip(RoundedCornerShape(4.dp)),
    ) {
        Box(
            Modifier
                .weight(peakFrac.coerceIn(0.02f, 0.98f))
                .fillMaxWidth()
                .height(8.dp)
                .background(MaterialTheme.colorScheme.primary.copy(alpha = 0.6f)),
        )
        Box(
            Modifier
                .weight(1f - peakFrac.coerceIn(0.02f, 0.98f))
                .fillMaxWidth()
                .height(8.dp)
                .background(MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f)),
        )
    }
    Spacer(Modifier.height(5.dp))
    Row(Modifier.fillMaxWidth()) {
        Text(
            "高峰 " + percent(peakMicro, total),
            fontSize = 11.sp,
            color = MaterialTheme.colorScheme.primary,
            modifier = Modifier.weight(1f),
        )
        Text(
            "闲时 " + percent(offMicro, total),
            fontSize = 11.sp,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.weight(1f),
            textAlign = androidx.compose.ui.text.style.TextAlign.End,
        )
    }
}

private fun percent(part: Long, total: Long): String {
    if (total <= 0) return "0%"
    val p = (part * 100 + total / 2) / total
    return "$p%"
}

/** token 数 K 化（与 gate fmtKTokens 口径一致，本地仅用于模型份额展示）。 */
private fun fmtK(tokens: Long): String = when {
    tokens >= 1_000_000 -> "%.1fM".format(tokens / 1_000_000.0)
    tokens >= 1000 -> "%.1fK".format(tokens / 1000.0)
    else -> tokens.toString()
}

/** 账单合并：用量消费（−）+ 入账（+），倒序。 */
private data class BillEntry(
    val time: String,
    val title: String,
    val sub: String,
    val amount: String,
    val credit: Boolean,
    val sortKey: String,
)

private fun mergeBills(rows: List<Api.UsageRow>, credits: List<Api.RedeemRecord>): List<BillEntry> {
    val out = ArrayList<BillEntry>(rows.size + credits.size)
    val grantTimes = credits.filter { it.kind == "daily_grant" }.mapTo(HashSet()) { it.createdAt }
    for (r in rows) {
        if (r.model == "daily_grant") {
            if (r.at !in grantTimes) out.add(
                BillEntry(
                    time = r.at.replace("T", " ").take(16),
                    title = "Flash Token 发放",
                    sub = "入账",
                    amount = if (r.grantTokens > 0) "+${String.format(java.util.Locale.US, "%,d", r.grantTokens)} Flash Token" else "",
                    credit = true,
                    sortKey = r.at,
                ),
            )
            continue
        }
        out.add(
            BillEntry(
                time = r.at.replace("T", " ").take(16),
                title = r.model,
                sub = buildString {
                    append(r.tokensDisplay + " tokens")
                    if (r.peak) append(" · 高峰")
                    if (r.client.isNotBlank()) append(" · " + clientLabel(r.client))
                },
                amount = "−￥" + r.costDisplay,
                credit = false,
                sortKey = r.at,
            ),
        )
    }
    for (c in credits) {
        val isGrant = c.kind == "daily_grant"
        if (!isGrant && (c.amountDisplay.isBlank() || c.amountDisplay == "—")) continue
        val creditTitle = if (isGrant) "Flash Token 发放" else c.note.ifBlank { "余额入账" }
        val amount = if (isGrant) {
            if (c.grantTokens > 0) "+${String.format(java.util.Locale.US, "%,d", c.grantTokens)} Flash Token" else ""
        } else {
            "+￥" + c.amountDisplay.trimStart('￥', '¥')
        }
        out.add(
            BillEntry(
                time = c.createdAt.replace("T", " ").take(16),
                title = creditTitle,
                sub = "入账",
                amount = amount,
                credit = true,
                sortKey = c.createdAt,
            ),
        )
    }
    return out.sortedByDescending { it.sortKey }
}

private fun clientLabel(client: String) = when (client) {
    "android" -> "App"
    "web" -> "网页"
    else -> client
}

private data class UsageStats(
    val totalCostMicro: Long,
    val totalTokens: Long,
    val peakCostMicro: Long,
    val offCostMicro: Long,
    val dailyCost: List<Pair<LocalDate, Long>>,
    val modelTokens: List<Triple<String, Long, String>>,
)

private fun aggregate(rows: List<Api.UsageRow>): UsageStats {
    val zone = ZoneId.systemDefault()
    val today = LocalDate.now(zone)
    val days = (6 downTo 0).map { today.minusDays(it.toLong()) }
    val daily = LinkedHashMap<LocalDate, Long>()
    for (d in days) daily[d] = 0L
    val byModel = LinkedHashMap<String, Long>()
    var peak = 0L
    var off = 0L
    var totalCost = 0L
    var totalTokens = 0L
    val modelCost = LinkedHashMap<String, Long>()
    for (r in rows) {
        totalCost += r.costMicro
        totalTokens += r.tokensTotal
        if (r.peak) peak += r.costMicro else off += r.costMicro
        val d = runCatching { Instant.parse(r.at).atZone(zone).toLocalDate() }.getOrNull()
        if (d != null && daily.containsKey(d)) daily[d] = (daily[d] ?: 0L) + r.costMicro
        byModel[r.model] = (byModel[r.model] ?: 0L) + r.tokensTotal
        modelCost[r.model] = (modelCost[r.model] ?: 0L) + r.costMicro
    }
    val models = byModel.entries.sortedByDescending { it.value }
    val top = models.take(4)
    val rest = models.drop(4)
    val list = ArrayList<Triple<String, Long, String>>(top.size + 1)
    for ((name, tokens) in top) {
        list.add(Triple(name, tokens, yuan(modelCost[name] ?: 0L)))
    }
    if (rest.isNotEmpty()) {
        val t = rest.sumOf { it.value }
        val c = rest.sumOf { modelCost[it.key] ?: 0L }
        list.add(Triple("其他", t, yuan(c)))
    }
    return UsageStats(totalCost, totalTokens, peak, off, days.map { it to (daily[it] ?: 0L) }, list)
}

/** 微元→元展示（两位小数）；仅统计页内部聚合用，服务端 display 串仍优先。 */
private fun yuan(micro: Long): String {
    val neg = micro < 0
    val v = kotlin.math.abs(micro)
    val s = "%d.%02d".format(v / 1_000_000, (v % 1_000_000) / 10_000)
    return (if (neg) "-" else "") + s
}
