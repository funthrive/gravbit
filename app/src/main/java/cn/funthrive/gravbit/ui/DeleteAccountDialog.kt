package cn.funthrive.gravbit.ui

import cn.funthrive.gravbit.R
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
    val strings = interfaceStrings()
    val scope = rememberCoroutineScope()
    var quote by remember { mutableStateOf<Api.DeleteQuote?>(null) }
    var loading by remember { mutableStateOf(true) }
    var loadErr by remember { mutableStateOf<String?>(null) }
    var busy by remember { mutableStateOf(false) }
    var reloadTick by remember { mutableStateOf(0) }

    val blockerText: (String) -> String = { code ->
        when (code) {
            "ALIPAY_UNAVAILABLE" -> strings.text(R.string.advanced_delete_payment_unavailable)
            "REFUND_UNSUPPORTED" -> strings.text(R.string.advanced_delete_refund_unsupported)
            "REQUEST_IN_PROGRESS" -> strings.text(R.string.advanced_delete_in_progress)
            else -> strings.text(R.string.advanced_delete_balance_status)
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
                    loadErr = strings.text(R.string.advanced_delete_quote_failed)
                }
        }
    }

    val q = quote
    val blocked = q != null && (!q.ok || q.blockers.isNotEmpty())

    AlertDialog(
        onDismissRequest = { if (!busy) onDismiss() },
        title = { Text(strings.text(R.string.surface_delete_account)) },
        text = {
            Column {
                Text(strings.text(R.string.advanced_delete_entire_account))
                Spacer(Modifier.height(10.dp))
                when {
                    loading -> Text(
                        strings.text(R.string.advanced_delete_refund_calculating),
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
                            strings.text(R.string.advanced_delete_blocked),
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
                            Text(strings.text(R.string.advanced_delete_balance_refresh), color = MaterialTheme.colorScheme.error)
                        }
                        Spacer(Modifier.height(6.dp))
                        Text(
                            strings.text(R.string.advanced_delete_contact),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    q != null -> {
                        QuoteRow(strings.text(R.string.advanced_delete_promotional), q.giftClearDisplay)
                        if (q.tempClearFlashTokens > 0) {
                            QuoteRow(strings.text(R.string.advanced_delete_flash), String.format(java.util.Locale.US, "%,d", q.tempClearFlashTokens))
                        }
                        QuoteRow(strings.text(R.string.advanced_delete_paid_refund), q.rechargeRefundDisplay)
                        if (q.membershipRefundMicro > 0 || q.membershipTempDeductMicro > 0) {
                            QuoteRow(strings.text(R.string.advanced_delete_membership_refund), q.membershipRefundDisplay)
                            if (q.membershipTempDeductMicro > 0) {
                                QuoteRow(strings.text(R.string.advanced_delete_flash_deduct), q.membershipTempDeductDisplay)
                            }
                        }
                        Spacer(Modifier.height(6.dp))
                        Text(
                            strings.text(R.string.advanced_delete_total_refund, q.totalRefundDisplay),
                            style = MaterialTheme.typography.bodyMedium,
                        )
                    }
                }
            }
        },
        confirmButton = {
            when {
                loading -> TextButton(onClick = {}, enabled = false) { Text("核算中…") }
                loadErr != null -> TextButton(onClick = { reloadTick += 1 }) { Text(strings.text(R.string.flow_update_retry)) }
                blocked -> TextButton(onClick = onDismiss) { Text(strings.text(R.string.chat_got_it)) }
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
                                                    strings.text(R.string.advanced_delete_already_processing)
                                                "RATE_LIMITED" -> strings.text(R.string.advanced_delete_rate)
                                                "REFUND_UNSUPPORTED" ->
                                                    strings.text(R.string.advanced_delete_unsupported_contact)
                                                "ALIPAY_UNAVAILABLE" -> "支付通道暂不可用，请稍后重试"
                                                "CANNOT_DELETE_SELF", "LAST_ADMIN" ->
                                                    r.message.ifBlank { strings.text(R.string.advanced_delete_transfer_admin) }
                                                "BALANCE_NONZERO" -> strings.text(R.string.advanced_delete_account_support)
                                                else -> strings.text(R.string.advanced_delete_failed, r.message.ifBlank { strings.text(R.string.advanced_delete_try_later) })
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
                            strings.text(R.string.advanced_delete_confirm_refund, q.totalRefundDisplay)
                        } else {
                            strings.text(R.string.advanced_delete_confirm)
                        },
                        color = MaterialTheme.colorScheme.error,
                    )
                }
            }
        },
        dismissButton = {
            TextButton(onClick = { if (!busy) onDismiss() }) { Text(strings.text(R.string.ui_cancel)) }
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
