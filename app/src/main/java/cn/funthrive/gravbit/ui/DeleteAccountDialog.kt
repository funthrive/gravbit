package cn.funthrive.gravbit.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import cn.funthrive.gravbit.net.Api
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * #304 注销账户确认弹窗（AccountScreen 与 DataControlsScreen 共用，避免两处口径分叉）。
 *
 * 契约：先拉 GET /privacy/delete-account-quote，再按四态渲染——
 * 1) 核算中：确认按钮禁用；
 * 2) 有 blocker：逐条列出，只给「知道了」，不给注销按钮；
 * 3) 可注销：展示清零项与原路退款额，确认按钮带退款金额；
 * 4) 报价失败：只给「重试」，禁止无报价提交。
 *
 * 余额无需清零（旧 BALANCE_NONZERO 主路径已废弃）；401 走统一过期处理。
 *
 * @param onDismiss 关闭弹窗
 * @param onError 注销失败且非 401 时的提示回调（调用方决定展示方式）
 * @param onDeleted 注销成功（服务端已删除并退款）后的本地清理与跳转
 */
@Composable
fun DeleteAccountConfirmDialog(
    onDismiss: () -> Unit,
    onError: (String) -> Unit,
    onDeleted: () -> Unit,
) {
    val scope = rememberCoroutineScope()
    var quote by remember { mutableStateOf<Api.DeleteQuote?>(null) }
    var loading by remember { mutableStateOf(true) }
    var loadErr by remember { mutableStateOf<String?>(null) }
    var busy by remember { mutableStateOf(false) }
    var reloadTick by remember { mutableStateOf(0) }

    val blockerText: (String) -> String = { code ->
        when (code) {
            "ALIPAY_UNAVAILABLE" -> "支付通道暂不可用，退款暂时无法发起"
            "REFUND_UNSUPPORTED" -> "正式余额包含无法原路退回的款项"
            "REQUEST_IN_PROGRESS" -> "账户有正在处理的请求"
            else -> "账户余额状态异常"
        }
    }

    LaunchedEffect(reloadTick) {
        quote = null
        loadErr = null
        loading = true
        val r = withContext(Dispatchers.IO) { Api.deleteAccountQuote() }
        loading = false
        when (r) {
            is Api.Result.Ok -> quote = r.data
            is Api.Result.Err ->
                if (r.status == 401) {
                    onDismiss()
                    Session.handleAuthExpired()
                } else {
                    loadErr = "无法获取注销报价，请稍后重试"
                }
        }
    }

    val q = quote
    val blocked = q != null && (!q.ok || q.blockers.isNotEmpty())

    AlertDialog(
        onDismissRequest = { if (!busy) onDismiss() },
        title = { Text("注销账户") },
        text = {
            Column {
                Text("将删除你的账户与全部数据。赠送余额和剩余 Flash Token 会清零，充值余额按原支付渠道退回。同一手机号重新注册不会再次获得注册赠送。")
                Spacer(Modifier.height(10.dp))
                when {
                    loading -> Text(
                        "正在核算退款…",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    loadErr != null -> Text(
                        loadErr ?: "",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.error,
                    )
                    blocked -> {
                        Text(
                            "暂不能注销：",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.error,
                        )
                        for (b in q!!.blockers) {
                            Text(
                                "· " + blockerText(b),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.error,
                            )
                        }
                        if (q?.blockers.isNullOrEmpty()) {
                            Text("账户余额状态异常，请重新查询。", color = MaterialTheme.colorScheme.error)
                        }
                        Spacer(Modifier.height(6.dp))
                        Text(
                            "如持续无法注销，请联系管理员处理。",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    q != null -> {
                        QuoteRow("赠送余额（清零）", q.giftClearDisplay)
                        if (q.tempClearFlashTokens > 0) {
                            QuoteRow("Flash Token（清零）", String.format(java.util.Locale.US, "%,d", q.tempClearFlashTokens))
                        }
                        QuoteRow("充值余额（原路退款）", q.rechargeRefundDisplay)
                        if (q.membershipRefundMicro > 0 || q.membershipTempDeductMicro > 0) {
                            QuoteRow("会员退款", q.membershipRefundDisplay)
                            if (q.membershipTempDeductMicro > 0) {
                                QuoteRow("Flash Token 发放对应的退款扣减", q.membershipTempDeductDisplay)
                            }
                        }
                        Spacer(Modifier.height(6.dp))
                        Text(
                            "合计退款 ¥" + q.totalRefundDisplay,
                            style = MaterialTheme.typography.bodyMedium,
                        )
                    }
                }
            }
        },
        confirmButton = {
            when {
                loading -> TextButton(onClick = {}, enabled = false) { Text("核算中…") }
                loadErr != null -> TextButton(onClick = { reloadTick += 1 }) { Text("重试") }
                blocked -> TextButton(onClick = onDismiss) { Text("知道了") }
                else -> TextButton(
                    enabled = q != null && q.ok && q.blockers.isEmpty() && !busy,
                    onClick = {
                        busy = true
                        scope.launch {
                            val r = withContext(Dispatchers.IO) { Api.deleteMyAccount() }
                            busy = false
                            when (r) {
                                is Api.Result.Ok -> {
                                    onDismiss()
                                    onDeleted()
                                }
                                is Api.Result.Err -> {
                                    if (r.status == 401) {
                                        onDismiss()
                                        Session.handleAuthExpired()
                                    } else {
                                        onError(
                                            when (r.code) {
                                                "DELETE_IN_PROGRESS", "ACCOUNT_DELETION_PENDING",
                                                "REQUEST_IN_PROGRESS" ->
                                                    "注销正在处理或上次未完成，请勿重复提交；可点「重新查询注销状态」"
                                                "RATE_LIMITED" -> "注销操作过于频繁，请稍后再试"
                                                "REFUND_UNSUPPORTED" ->
                                                    "正式余额包含无法原路退回的款项，请联系管理员处理"
                                                "ALIPAY_UNAVAILABLE" -> "支付通道暂不可用，请稍后重试"
                                                "CANNOT_DELETE_SELF", "LAST_ADMIN" ->
                                                    r.message.ifBlank { "该账号不能注销，请先转移管理权" }
                                                "BALANCE_NONZERO" -> "服务端仍要求先清零，请联系管理员处理"
                                                else -> "注销未完成：" + r.message.ifBlank { "请稍后重试" }
                                            },
                                        )
                                        onDismiss()
                                    }
                                }
                            }
                        }
                    },
                ) {
                    Text(
                        if (q != null && q.totalRefundMicro > 0) {
                            "确认注销并退款 ¥" + q.totalRefundDisplay
                        } else {
                            "确认注销"
                        },
                        color = MaterialTheme.colorScheme.error,
                    )
                }
            }
        },
        dismissButton = {
            TextButton(onClick = { if (!busy) onDismiss() }) { Text("取消") }
        },
    )
}

/** 报价明细行（金额由服务端 *_display 直出，客户端不二次格式化）。 */
@Composable
private fun QuoteRow(label: String, value: String) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 2.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
    ) {
        Text(
            label,
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Text("¥" + value, style = MaterialTheme.typography.bodySmall)
    }
}
