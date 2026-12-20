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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import cn.funthrive.gravbit.net.Api
import cn.funthrive.gravbit.ui.theme.gravbitCardBg
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** #286①：会员页顶部状态单行（原「当前状态/有效期至/已开通·至」三行语义重复，收为单行）。 */
internal fun memberHeaderLine(active: Boolean, expiresAt: String?): String = when {
    active && !expiresAt.isNullOrBlank() -> "已开通 · 至 " + expiresAt.take(10)
    active -> "已开通"
    else -> "未开通"
}

/**
 * #184：账户页“会员”门类。无弹窗、无红点、无刻意推荐。
 * #269（属主裁定）：去折叠，平铺一行「会员：已开通（查看会员）」/「会员：未开通（查看会员）」；
 * 状态源=MemberCaps（me/membership 缓存+失败静默回退非会员不变）；到期时间只在会员页展示。
 */
@Composable
fun MembershipGroup() {
    val strings = interfaceStrings()
    val active = MemberCaps.active
    Card(
        shape = RoundedCornerShape(20.dp),
        colors = CardDefaults.cardColors(containerColor = gravbitCardBg()),
        elevation = CardDefaults.cardElevation(defaultElevation = 0.dp),
        modifier = Modifier.fillMaxWidth().padding(top = 14.dp),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 20.dp, vertical = 14.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                if (active) strings.text(R.string.surface_member_label_active) else strings.text(R.string.surface_member_label_inactive),
                style = MaterialTheme.typography.titleMedium,
                modifier = Modifier.weight(1f),
            )
            Text(
                strings.text(R.string.surface_member_view),
                style = MaterialTheme.typography.titleMedium,
                color = MaterialTheme.colorScheme.primary,
                modifier = Modifier.clickable { Session.navigate(Screen.Membership) },
            )
        }
    }
}

/** #184：会员展示页。唯一会员，月付/年付卡片；按钮“即将开放”，不接支付。 */
@Composable
fun MembershipScreen() {
    val strings = interfaceStrings()
    var plans by remember { mutableStateOf<Api.MembershipPlans?>(null) }
    // #254：接口失败→价格区显示「会员价加载失败」+购买按钮禁用；绝不回退写死价格展示
    var plansFailed by remember { mutableStateOf(false) }
    var status by remember { mutableStateOf<Api.MembershipStatus?>(null) }

    LaunchedEffect(Unit) {
        plans = withContext(Dispatchers.IO) {
            when (val r = Api.membershipPlans()) {
                is Api.Result.Ok -> r.data
                else -> {
                    plansFailed = true
                    null
                }
            }
        }
        status = withContext(Dispatchers.IO) {
            when (val r = Api.membershipStatus()) {
                is Api.Result.Ok -> r.data
                else -> Api.MembershipStatus(active = false, plan = null, expiresAt = null)
            }
        }
    }

    val p = plans
    val monthlyPrice = p?.takeIf { it.enabled }?.monthly
    val annualPrice = p?.takeIf { it.enabled }?.annualPrice

    // #218：会员购买（gate #215）。旧 gate 无 order 端点（404）→ 回退「即将开放」不报错。
    var purchasable by rememberSaveable { mutableStateOf(true) }
    var orderBusy by remember { mutableStateOf(false) }
    var orderMsg by remember { mutableStateOf<String?>(null) }
    // #231：下单后轮询 me/membership（15s×4），支付完成自动开通生效，无需回填订单号
    var pollTarget by remember { mutableStateOf<String?>(null) }
    var polling by remember { mutableStateOf(false) }
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()

    LaunchedEffect(pollTarget) {
        val target = pollTarget ?: return@LaunchedEffect
        polling = true
        repeat(4) {
            kotlinx.coroutines.delay(15_000)
            val r = withContext(Dispatchers.IO) { Api.membershipStatus() }
            if (r is Api.Result.Ok && r.data.active) {
                status = r.data
                // #263-C：开通确认即刷新顶栏会员胶囊（否则 stays 高峰价直到下次 ON_RESUME）
                MemberCaps.refresh()
                polling = false
                return@LaunchedEffect
            }
        }
        polling = false
    }

    // #263-C：会员页 ON_RESUME（支付宝外跳返回落在本页）→ 刷新会员胶囊；
    // StatusCapsules 的 ON_RESUME 观察者只挂在聊天页组合，本页上看不到返回事件
    val lifecycleOwner = androidx.compose.ui.platform.LocalLifecycleOwner.current
    androidx.compose.runtime.DisposableEffect(lifecycleOwner) {
        val obs = androidx.lifecycle.LifecycleEventObserver { _, event ->
            if (event == androidx.lifecycle.Lifecycle.Event.ON_RESUME) MemberCaps.refresh()
        }
        lifecycleOwner.lifecycle.addObserver(obs)
        onDispose { lifecycleOwner.lifecycle.removeObserver(obs) }
    }

    fun buy(plan: String) {
        val price = if (plan == "monthly") monthlyPrice else annualPrice
        if (orderBusy || !purchasable || p?.enabled != true || price == null) return

        orderBusy = true
        orderMsg = null
        scope.launch {
            val r = withContext(Dispatchers.IO) { Api.membershipOrder(plan) }
            orderBusy = false
            when (r) {
                is Api.Result.Ok -> {
                    // #231：外跳支付后自动轮询激活状态，不再要求回填订单号
                    pollTarget = r.data.orderId
                    val ok = runCatching {
                        ctx.startActivity(
                            android.content.Intent(
                                android.content.Intent.ACTION_VIEW,
                                android.net.Uri.parse(r.data.payUrl),
                            )
                        )
                    }.isSuccess
                    if (!ok) orderMsg = strings.text(R.string.surface_member_payment_open_failed)
                }
                is Api.Result.Err -> {
                    if (r.status == 401) {
                        Session.handleAuthExpired()
                        return@launch
                    }
                    if (r.status == 404 || r.status == 501) {
                        purchasable = false
                    } else {
                        orderMsg = r.message.ifBlank { strings.text(R.string.surface_member_order_failed) }
                    }
                }
            }
        }
    }

    val active = status?.active == true

    Scaffold(containerColor = MaterialTheme.colorScheme.background) { padding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 16.dp),
        ) {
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
                    p?.name ?: strings.text(R.string.surface_member_plan),
                    fontSize = 16.sp,
                    fontWeight = FontWeight.SemiBold,
                    modifier = Modifier.align(Alignment.Center),
                )
            }

            // #286①（属主图一）：原「当前状态/有效期至/已开通·至」三行语义重复，收为单行
            Text(
                memberHeaderLine(status?.active == true, status?.expiresAt),
                style = MaterialTheme.typography.bodyMedium,
                fontWeight = FontWeight.Medium,
                color = if (status?.active == true) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(top = 12.dp, bottom = 14.dp),
            )

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                PlanCard(
                    title = strings.text(R.string.surface_member_month),
                    price = when {
                        monthlyPrice != null -> "￥" + monthlyPrice.priceDisplay
                        p?.enabled == false -> strings.text(R.string.surface_member_not_open)
                        p != null -> strings.text(R.string.surface_member_unpriced)
                        plansFailed -> strings.text(R.string.surface_member_price_failed)
                        else -> strings.text(R.string.surface_loading)
                    },
                    unit = if (monthlyPrice != null) strings.text(R.string.surface_member_per_month) else "",
                    buttonLabel = when {
                        active -> strings.text(R.string.surface_member_renew)
                        purchasable -> strings.text(R.string.surface_member_start_month)
                        else -> strings.text(R.string.surface_member_soon)
                    },
                    buttonEnabled = p?.enabled == true && monthlyPrice != null && purchasable && !orderBusy,
                    busy = orderBusy,
                    onButtonClick = { buy("monthly") },
                    modifier = Modifier.weight(1f),
                )
                PlanCard(
                    title = strings.text(R.string.surface_member_year),
                    price = when {
                        annualPrice != null -> "￥" + annualPrice.priceDisplay
                        p?.enabled == false -> strings.text(R.string.surface_member_not_open)
                        p != null -> strings.text(R.string.surface_member_unpriced)
                        plansFailed -> strings.text(R.string.surface_member_price_failed)
                        else -> strings.text(R.string.surface_loading)
                    },
                    unit = p?.annualMonthlyEquivalent.orEmpty().takeIf { annualPrice != null && it.isNotBlank() }
                        ?.let { strings.text(R.string.surface_membership_cost_each_month, it) }.orEmpty(),
                    buttonLabel = when {
                        active -> strings.text(R.string.surface_member_renew)
                        purchasable -> strings.text(R.string.surface_member_start_year)
                        else -> strings.text(R.string.surface_member_soon)
                    },
                    buttonEnabled = p?.enabled == true && annualPrice != null && purchasable && !orderBusy,
                    busy = orderBusy,
                    onButtonClick = { buy("annual") },
                    modifier = Modifier.weight(1f),
                )
            }

            if (orderMsg != null) {
                Text(
                    orderMsg!!,
                    fontSize = 12.sp,
                    color = MaterialTheme.colorScheme.error,
                    modifier = Modifier.padding(top = 8.dp),
                )
            }

            if (purchasable && !active) {
                // #231：支付完成后自动开通生效，无需回填订单号
                Text(
                    if (polling) strings.text(R.string.surface_member_payment_confirming) else strings.text(R.string.surface_member_payment_automatic),
                    fontSize = 12.sp,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.fillMaxWidth().padding(top = 10.dp),
                )
            }

            Text(
                strings.text(R.string.surface_member_benefits),
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.SemiBold,
                modifier = Modifier.padding(top = 22.dp, bottom = 8.dp),
            )
            // #198：单张表格（权益项目｜普通用户｜会员用户），结构化 perks 与 benefits 合并，会员列分色。
            // #254：加载失败（p=null）→ 兜底描述性行（gate 不可达时的展示；无价格）
            val benefitRows = buildBenefitRows(p)
            if (benefitRows.isEmpty()) {
                Text(
                    strings.text(R.string.surface_member_benefits_empty),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            } else {
                BenefitsTable(rows = benefitRows)
            }

            if (!p?.notes.isNullOrBlank()) {
                Text(
                    p?.notes ?: "",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(top = 16.dp),
                )
            }
            Text(
                if (purchasable) strings.text(R.string.surface_member_one_time) else strings.text(R.string.surface_member_preview_only),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(top = 18.dp, bottom = 28.dp),
            )
        }
    }
}

@Composable
private fun PlanCard(
    title: String,
    price: String,
    unit: String,
    buttonLabel: String,
    buttonEnabled: Boolean,
    busy: Boolean,
    onButtonClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val strings = interfaceStrings()
    Card(
        shape = RoundedCornerShape(18.dp),
        colors = CardDefaults.cardColors(containerColor = gravbitCardBg()),
        elevation = CardDefaults.cardElevation(defaultElevation = 0.dp),
        modifier = modifier,
    ) {
        Column(Modifier.padding(14.dp)) {
            Text(title, style = MaterialTheme.typography.labelLarge)
            Text(
                price,
                fontSize = 24.sp,
                fontWeight = FontWeight.SemiBold,
                color = MaterialTheme.colorScheme.onSurface,
                modifier = Modifier.padding(top = 6.dp),
            )
            Text(
                unit,
                fontSize = 11.sp,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(top = 2.dp, bottom = 12.dp),
            )
            Button(
                onClick = onButtonClick,
                enabled = buttonEnabled && !busy,
                modifier = Modifier.fillMaxWidth(),
                colors = ButtonDefaults.buttonColors(),
            ) { Text(if (busy && buttonEnabled) strings.text(R.string.surface_member_ordering) else buttonLabel) }
        }
    }
}

/** #184b：解析对比文案 `普通用户：X；会员用户：Y`；无标记时返回 null（单列兼容）。 */
internal fun parseBenefitCompare(desc: String): Pair<String, String>? {
    val compact = Regex("""普通(?:用户)?[：:]?\s*(×[^｜|；;\n]+)[｜|]\s*会员(?:用户)?[：:]?\s*(×[^；;\n]+)""")
        .find(desc)
    if (compact != null) return compact.groupValues[1].trim() to compact.groupValues[2].trim()
    val norm = desc.replace(':', '：')
    val nIdx = norm.indexOf("普通用户：")
    val mIdx = norm.indexOf("会员用户：")
    if (nIdx < 0 || mIdx <= nIdx) return null
    val normal = norm.substring(nIdx + "普通用户：".length, mIdx)
        .trimEnd('；', ';', ' ', '\n')
        .trim()
    val member = norm.substring(mIdx + "会员用户：".length).trim()
    if (normal.isEmpty() || member.isEmpty()) return null
    return normal to member
}

/** #198：表格行。compare 非空=两列；merged 非空=单条说明（无法拆两列的 benefits 兜底）。 */
internal data class BenefitRow(
    val title: String,
    val normal: String?,
    val member: String?,
    val merged: String?,
)

internal fun buildBenefitRows(p: Api.MembershipPlans?): List<BenefitRow> {
    val rows = ArrayList<BenefitRow>()
    // #254：加载失败（p=null）→ 无 perk 行，落到兜底描述性行
    for (perk in p?.perks ?: emptyList()) {
        rows.add(
            BenefitRow(
                title = perk.title,
                normal = perk.normalDisplay.ifBlank { null },
                member = perk.memberDisplay.ifBlank { null },
                merged = null,
            ),
        )
    }
    // #231：结构化 perk 行优先；文字权益标题与 perk 行重复则跳过（防同项两行、价格不一致）
    val perkTitles = rows.map { it.title.trim() }.toHashSet()
    val benefits = p?.benefits.orEmpty()
    for (b in benefits) {
        if (perkTitles.contains(b.title.trim())) continue
        val compare = parseBenefitCompare(b.desc)
        if (compare != null) {
            rows.add(BenefitRow(b.title, compare.first, compare.second, null))
        } else if (b.desc.isNotBlank()) {
            rows.add(BenefitRow(b.title, null, null, b.desc))
        }
    }
    return rows
}

/** #198：权益单表（权益项目｜普通用户｜会员用户），会员列分色强调；360/390 下三列自适应换行不溢出。 */
@Composable
private fun BenefitsTable(rows: List<BenefitRow>) {
    val strings = interfaceStrings()
    Card(
        shape = RoundedCornerShape(18.dp),
        colors = CardDefaults.cardColors(containerColor = gravbitCardBg()),
        elevation = CardDefaults.cardElevation(defaultElevation = 0.dp),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(Modifier.padding(horizontal = 14.dp, vertical = 6.dp)) {
            Row(Modifier.fillMaxWidth().padding(top = 8.dp, bottom = 6.dp)) {
                Text(
                    strings.text(R.string.surface_member_benefit_name),
                    fontSize = 11.sp,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.weight(1.25f),
                )
                Text(
                    strings.text(R.string.surface_member_standard_user),
                    fontSize = 11.sp,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.weight(1f),
                )
                Text(
                    strings.text(R.string.surface_member_member_user),
                    fontSize = 11.sp,
                    fontWeight = FontWeight.Medium,
                    color = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.weight(1f),
                )
            }
            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.45f))
            rows.forEachIndexed { idx, r ->
                val band = MaterialTheme.colorScheme.primary.copy(alpha = 0.07f)
                Row(
                    Modifier
                        .fillMaxWidth()
                        .padding(top = 9.dp, bottom = 9.dp),
                ) {
                    Text(
                        r.title,
                        fontSize = 13.sp,
                        color = MaterialTheme.colorScheme.onSurface,
                        modifier = Modifier.weight(1.25f).padding(end = 8.dp),
                    )
                    Box(Modifier.weight(1f)) {
                        Text(
                            r.normal ?: "",
                            fontSize = 12.sp,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.padding(end = 8.dp),
                        )
                    }
                    Box(
                        Modifier
                            .weight(1f)
                            .clip(RoundedCornerShape(8.dp))
                            .background(band)
                            .padding(horizontal = 8.dp, vertical = 5.dp),
                    ) {
                        if (r.merged != null) {
                            Text(
                                r.merged,
                                fontSize = 12.sp,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        } else {
                            Text(
                                r.member ?: "",
                                fontSize = 12.sp,
                                fontWeight = FontWeight.Medium,
                                color = MaterialTheme.colorScheme.primary,
                            )
                        }
                    }
                }
                if (idx < rows.lastIndex) {
                    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.25f))
                }
            }
        }
    }
}
