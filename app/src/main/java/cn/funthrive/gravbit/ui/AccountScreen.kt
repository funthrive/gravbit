package cn.funthrive.gravbit.ui

import androidx.compose.foundation.background
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.expandVertically
import androidx.compose.animation.shrinkVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.core.tween
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.platform.LocalLifecycleOwner
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.compose.runtime.DisposableEffect
import kotlinx.coroutines.delay

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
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
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import cn.funthrive.gravbit.R
import cn.funthrive.gravbit.chat.ChatEngine
import cn.funthrive.gravbit.data.SettingsStore
import cn.funthrive.gravbit.net.Api
import cn.funthrive.gravbit.net.AvatarCache
import cn.funthrive.gravbit.net.Meta
import cn.funthrive.gravbit.net.Updater
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

private fun rechargeAmountMicro(text: String): Long? {
    if (!Regex("""[0-9]+(?:\.[0-9]{1,2})?""").matches(text)) return null
    return runCatching { text.toBigDecimal().movePointRight(6).longValueExact() }.getOrNull()
}

private fun rechargeYuan(micro: Long): String =
    java.math.BigDecimal.valueOf(micro, 6).stripTrailingZeros().toPlainString()

/** 手机号日常展示：前三后四，中间 ****（+86 前缀不计入） */
private fun maskPhone(value: String): String {
    val s = value.trim().removePrefix("+86").removePrefix("86")
    if (s.isEmpty()) return ""
    if (s.length <= 7) return s.take(1) + "****" + s.takeLast(2)
    return s.take(3) + "****" + s.takeLast(4)
}

/**
 * 账户页（一套原生设置·账户组）：余额 / 充值码兑换 / 余额入账记录 / 隐私 / 退出。
 * 金额展示一律用服务端 *_display；错误码兜底文案仅服务端 message 为空时使用。
 */
@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun AccountScreen() {
    val strings = interfaceStrings()
    var confirmRemoveByokKey by remember { mutableStateOf(false) }
    if (confirmRemoveByokKey) ByokExitDialog { confirmRemoveByokKey = false }
        val scope = rememberCoroutineScope()
    val context = LocalContext.current
    val clipboard = LocalClipboardManager.current

    val previewMode = AccountPreview.enabled
    var balance by remember {
        mutableStateOf(
            if (previewMode) Api.Balance(50_000_000L, "¥50.00", "¥0.00", "¥0.00", null, null, 0L, 0L) else null
        )
    }
    var loading by remember { mutableStateOf(!previewMode) }

    // 邀请好友（平台模式；BYOK 隐藏且零请求）
    var invite by remember { mutableStateOf<Api.Invite?>(null) }
    var inviteLoading by remember { mutableStateOf(false) }
    var inviteCreating by remember { mutableStateOf(false) }
    var inviteError by remember { mutableStateOf<String?>(null) }
    var inviteCreateFailed by remember { mutableStateOf(false) }

    var code by rememberSaveable { mutableStateOf("") }
    var redeemBusy by remember { mutableStateOf(false) }
    var redeemMsg by remember { mutableStateOf<String?>(null) }
    var redeemOk by remember { mutableStateOf(false) }
    var records by remember { mutableStateOf<List<Api.RedeemRecord>?>(null) }
    var recordsOpen by remember { mutableStateOf(false) }
    var recordsLoading by remember { mutableStateOf(false) }

    var backupOpen by rememberSaveable { mutableStateOf(false) }
    var confirmDeleteAccount by remember { mutableStateOf(false) }
    var actionMsg by remember { mutableStateOf<String?>(null) }
    // #304：注销失败（deletion_status=failed 等）后给「重新查询注销状态」入口
    var deleteFailed by remember { mutableStateOf(false) }

    // —— 充值（#078/#081/#082）：在线支付可用性 + 独立扫码通道 ——
    var cfg by remember {
        mutableStateOf(
            if (previewMode) Api.AppConfig(true, listOf(6L, 30L, 50L).map { it * 1_000_000L }, 1_000_000L, 50_000_000L, alipayWap = true) else null
        )
    }
    var cfgLoading by remember { mutableStateOf(!previewMode) }
    var amountText by rememberSaveable { mutableStateOf("") }
    var payBusy by remember { mutableStateOf(false) }
    var payMsg by remember { mutableStateOf<String?>(null) }
    var payOk by remember { mutableStateOf(false) }
    var payOrder by remember { mutableStateOf<Api.PayOrder?>(null) }
    var waiting by remember { mutableStateOf(false) }
    var lastAmountMicro by remember { mutableStateOf(0L) }
    // #145：备用支付手填支付宝订单号（不自动测试真实订单）
    var tradeNo by rememberSaveable { mutableStateOf("") }
    var claimBusy by remember { mutableStateOf(false) }
    var claimMsg by remember { mutableStateOf<String?>(null) }
    var claimOk by remember { mutableStateOf(false) }

    fun openAlipayNow() {
        val url = cfg?.backupPayUrl ?: return
        runCatching {
            context.startActivity(
                android.content.Intent(
                    android.content.Intent.ACTION_VIEW,
                    android.net.Uri.parse(url),
                )
            )
        }.onFailure { GravitToast.show(strings.text(R.string.surface_alipay_unavailable)) }
    }

    fun refreshBalance() {
        scope.launch {
            // 账户页刷新=强制拉一次会话/设置（不等 30s tick；失败不影响余额展示）
            withContext(Dispatchers.IO) {
                runCatching { cn.funthrive.gravbit.net.Sync.syncOnce(cn.funthrive.gravbit.chat.AppChat.storeForSync(), force = true) }
            }
            val r = withContext(Dispatchers.IO) { Api.balance() }
            if (r is Api.Result.Ok) {
                balance = r.data
                android.util.Log.d("GravbitPay", "balance=" + r.data.balanceDisplay + " (refresh)")
            }
        }
    }

    fun refreshInvite() {
        if (previewMode) {
            invite = Api.Invite("https://chatbot.gravbit.invalid/i/demo", 1, 1_000_000L, "¥1.00", true)
            inviteError = null
            return
        }
        if (cn.funthrive.gravbit.data.ByokStore.isByok) return
        scope.launch {
            inviteLoading = true
            inviteError = null
            val r = withContext(Dispatchers.IO) { Api.invite() }
            inviteLoading = false
            when (r) {
                is Api.Result.Ok -> {
                    invite = r.data
                    inviteCreateFailed = false
                }
                is Api.Result.Err -> {
                    inviteCreateFailed = false
                    inviteError = r.message.ifBlank { strings.text(R.string.surface_invite_load_failed) }
                }
            }
        }
    }

    fun createInviteLink() {
        if (inviteCreating || cn.funthrive.gravbit.data.ByokStore.isByok) return
        inviteCreating = true
        inviteError = null
        inviteCreateFailed = false
        scope.launch {
            val r = withContext(Dispatchers.IO) { Api.createInvite() }
            inviteCreating = false
            when (r) {
                is Api.Result.Ok -> {
                    if (r.data.url.isBlank()) {
                        inviteCreateFailed = true
                        inviteError = strings.text(R.string.surface_invite_empty)
                    } else {
                        invite = r.data
                        inviteError = null
                        // 生成成功后重新 GET，拿最新统计；失败保留 POST 返回内容
                        refreshInvite()
                    }
                }
                is Api.Result.Err -> {
                    inviteCreateFailed = true
                    inviteError = r.message.ifBlank { strings.text(R.string.surface_invite_create_failed) }
                }
            }
        }
    }

    fun copyInviteLink(url: String) {
        if (url.isBlank()) return
        // #291：复制与分享同源消费——复制完整文案（正文+链接）
        clipboard.setText(AnnotatedString(inviteShareText(strings, url, invite?.signupBonusDisplay)))
        GravitToast.show(strings.text(R.string.surface_invite_copied))
    }

    fun shareInviteLink(url: String) {
        if (url.isBlank()) return
        val text = inviteShareText(strings, url, invite?.signupBonusDisplay)
        try {
            val send = android.content.Intent(android.content.Intent.ACTION_SEND).apply {
                type = "text/plain"
                putExtra(android.content.Intent.EXTRA_SUBJECT, strings.text(R.string.surface_invite_title))
                putExtra(android.content.Intent.EXTRA_TEXT, text)
            }
            context.startActivity(android.content.Intent.createChooser(send, strings.text(R.string.surface_invite_share)))
        } catch (_: Exception) {
            copyInviteLink(url)
            GravitToast.show(strings.text(R.string.surface_invite_share_copy))
        }
    }

    LaunchedEffect(Unit) {
        if (!previewMode) refreshBalance()
        // preview 态也刷新邀请卡（refreshInvite 内部用本地 demo，不发请求）
        refreshInvite()
    }

    fun onPaid() {
        android.util.Log.d("GravbitPay", "paid id=" + (payOrder?.id ?: "?") + " refresh_balance=1 refresh_caps=1")
        payOk = true
        payMsg = strings.text(R.string.surface_topup_success)
        waiting = false
        payOrder = null
        refreshBalance()
        BalanceCaps.refresh()
    }

    fun checkOrderNow() {
        val oid = payOrder?.id ?: return
        scope.launch {
            payBusy = true
            val r = withContext(Dispatchers.IO) {
                if (cn.funthrive.gravbit.net.RechargePreview.enabled) cn.funthrive.gravbit.net.RechargePreview.orders()
                else Api.rechargeOrders()
            }
            payBusy = false
            if (r is Api.Result.Ok) {
                val ord = r.data.firstOrNull { it.id == oid }
                android.util.Log.d("GravbitPay", "poll id=$oid status=" + (ord?.status ?: "not_found"))
                when {
                    ord == null -> {
                        payOk = false
                        payMsg = strings.text(R.string.surface_order_not_found)
                    }
                    ord.status == "paid" -> onPaid()
                    ord.status == "cancelled" || ord.status == "expired" || ord.status == "closed" -> {
                        payOk = false
                        waiting = false
                        payMsg = strings.text(R.string.surface_order_closed)
                    }
                    else -> {
                        // pending=正常等待，不报错；完成后轮询/刷新会自动入账
                        payOk = false
                        payMsg = null
                    }
                }
            } else if (r is Api.Result.Err && r.status == 401) {
                Session.handleAuthExpired()
            } else {
                payOk = false
                payMsg = strings.text(R.string.surface_order_lookup_failed)
            }
        }
    }

    fun startPay() {
        val c = cfg?.takeIf { it.alipayWap } ?: return
        val amount = rechargeAmountMicro(amountText)
        if (amount == null || amount !in c.minMicro..c.maxMicro) {
            payOk = false
            payMsg = "请输入 ¥${rechargeYuan(c.minMicro)}–¥${rechargeYuan(c.maxMicro)} 的金额，最多两位小数"
            return
        }
        lastAmountMicro = amount
        payBusy = true
        payMsg = null
        payOk = false
        scope.launch {
            val r = withContext(Dispatchers.IO) {
                if (cn.funthrive.gravbit.net.RechargePreview.enabled) cn.funthrive.gravbit.net.RechargePreview.create(amount)
                else Api.createAlipayWap(amount)
            }
            payBusy = false
            when (r) {
                is Api.Result.Ok -> {
                    payOrder = r.data
                    waiting = true
                    payMsg = strings.text(R.string.surface_payment_handoff)
                    android.util.Log.d(
                        "GravbitPay",
                        "create ok id=" + r.data.id + " host=" + runCatching {
                            android.net.Uri.parse(r.data.payUrl).host ?: "?"
                        }.getOrDefault("?"),
                    )
                    val ok = runCatching {
                        context.startActivity(
                            android.content.Intent(android.content.Intent.ACTION_VIEW, android.net.Uri.parse(r.data.payUrl))
                        )
                    }.isSuccess
                    android.util.Log.d("GravbitPay", "browser launch ok=$ok")
                    if (!ok) {
                        waiting = false
                        payOk = false
                        payMsg = strings.text(R.string.surface_alipay_unavailable)
                    }
                }
                is Api.Result.Err -> {
                    waiting = false
                    payOk = false
                    if (r.status == 401) {
                        Session.handleAuthExpired()
                        return@launch
                    }
                    android.util.Log.d("GravbitPay", "create err status=" + r.status + " code=" + r.code)
                    payMsg = when (r.code) {
                        "RATE_LIMITED" -> strings.text(R.string.surface_order_rate)
                        "BAD_AMOUNT" -> strings.text(R.string.surface_order_amount_integer)
                        "CHANNEL_UNAVAILABLE", "NOT_FOUND" -> strings.text(R.string.surface_payment_unavailable_try)
                        else -> r.message.ifBlank { strings.text(R.string.surface_order_create_failed) }
                    }
                }
            }
        }
    }

    // 模型价格：meta 扁平单值（micro/1K），每 K 四位去尾零 + peakMultiplier 峰谷文案（契约 §3 定稿）
    LaunchedEffect(Unit) { Meta.load() } // Meta.load 内部已按 byok 门控，安全


    // —— 项10：身份编辑（昵称 2-20；头像选图→≤256px→raw octet-stream；BYOK 隐藏零外发）——
    var nicknameInput by remember { mutableStateOf<String?>(null) }
    var identityMsg by remember { mutableStateOf<String?>(null) }
    // #122 绑定/更换邮箱：发码 → 验证码 → 绑定；与密码/余额/历史无关。
    var bindOpen by remember { mutableStateOf(false) }
    var bindEmail by remember { mutableStateOf("") }
    var bindCode by remember { mutableStateOf("") }
    var bindBusy by remember { mutableStateOf(false) }
    var bindCodeBusy by remember { mutableStateOf(false) }
    var bindMsg by remember { mutableStateOf<String?>(null) }
    var bindCooldown by remember { mutableStateOf(0) }
    androidx.compose.runtime.LaunchedEffect(bindCooldown) {
        if (bindCooldown > 0) {
            kotlinx.coroutines.delay(1000)
            bindCooldown -= 1
        }
    }
    fun bindErr(code: String, msg: String): String = when (code) {
        "EMAIL_TAKEN" -> strings.text(R.string.surface_email_taken)
        "EMAIL_CODE_INVALID" -> strings.text(R.string.surface_code_wrong)
        "EMAIL_CODE_EXPIRED" -> strings.text(R.string.surface_code_expired)
        "RATE_LIMITED" -> strings.text(R.string.chat_retry_rate)
        else -> msg.ifBlank { code }
    }
    fun sendBindCode() {
        val e = bindEmail.trim()
        if (!android.util.Patterns.EMAIL_ADDRESS.matcher(e).matches()) {
            bindMsg = strings.text(R.string.ui_email_required)
            return
        }
        bindCodeBusy = true
        bindMsg = null
        scope.launch {
            val r = withContext(Dispatchers.IO) { Api.sendBindEmailCode(e) }
            bindCodeBusy = false
            when (r) {
                is Api.Result.Ok -> {
                    bindCooldown = r.data.coerceAtLeast(1)
                    bindMsg = strings.text(R.string.surface_code_sent)
                }
                is Api.Result.Err -> bindMsg = bindErr(r.code, r.message)
            }
        }
    }
    fun doBindEmail() {
        val e = bindEmail.trim()
        if (!android.util.Patterns.EMAIL_ADDRESS.matcher(e).matches()) {
            bindMsg = strings.text(R.string.ui_email_required)
            return
        }
        if (bindCode.length != 6) {
            bindMsg = strings.text(R.string.surface_code_six_digits)
            return
        }
        bindBusy = true
        bindMsg = null
        scope.launch {
            val r = withContext(Dispatchers.IO) { Api.bindEmail(e, bindCode) }
            bindBusy = false
            when (r) {
                is Api.Result.Ok -> {
                    Session.me = Session.me?.copy(email = r.data, emailVerified = true)
                    bindOpen = false
                    bindEmail = ""
                    bindCode = ""
                    identityMsg = strings.text(R.string.surface_email_linked)
                }
                is Api.Result.Err -> bindMsg = bindErr(r.code, r.message)
            }
        }
    }
    val avatarPicker = androidx.activity.compose.rememberLauncherForActivityResult(
        androidx.activity.result.contract.ActivityResultContracts.GetContent()
    ) { uri ->
        if (uri != null) {
            scope.launch {
                val r = withContext(Dispatchers.IO) {
                    runCatching {
                        val raw = decodeSampledUri(context, uri, maxPx = 512) ?: error(strings.text(R.string.surface_avatar_read_failed))
                        val maxSide = 256
                        val w0: Int = raw.width
                        val h0: Int = raw.height
                        val scale = maxSide.toFloat() / maxOf(w0, h0)
                        val bmp = if (scale < 1f) {
                            android.graphics.Bitmap.createScaledBitmap(
                                raw,
                                (w0 * scale).toInt().coerceAtLeast(1),
                                (h0 * scale).toInt().coerceAtLeast(1),
                                true,
                            )
                        } else raw
                        val out = java.io.ByteArrayOutputStream()
                        val format = if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.R) {
                            android.graphics.Bitmap.CompressFormat.WEBP_LOSSY
                        } else {
                            android.graphics.Bitmap.CompressFormat.JPEG
                        }
                        check(bmp.compress(format, 90, out)) { strings.text(R.string.surface_avatar_encode_failed) }
                        val bytes = out.toByteArray()
                        if (bytes.size > 5_242_880) error(strings.text(R.string.surface_avatar_size_limit))
                        Api.uploadAvatar(bytes)
                    }
                }
                identityMsg = when {
                    r.isFailure -> strings.text(R.string.surface_avatar_failed, r.exceptionOrNull()?.message.orEmpty())
                    (r.getOrNull() as? Api.Result<Unit>) is Api.Result.Ok -> {
                        AvatarCache.refresh(force = true)
                        strings.text(R.string.surface_avatar_updated)
                    }
                    else -> strings.text(R.string.surface_avatar_failed, (r.getOrNull() as? Api.Result.Err)?.message.orEmpty())
                }
            }
        }
    }

    // 进入刷新 me + 余额；401 由统一入口回登录页
    LaunchedEffect(Unit) {
        if (previewMode) return@LaunchedEffect
        // 工单二修复：BYOK 模式零 gate 请求（原 401→handleAuthExpired 弹登录即此路径）
        if (cn.funthrive.gravbit.data.ByokStore.isByok) return@LaunchedEffect
        loading = true
        val r = withContext(Dispatchers.IO) { Api.balance() }
        loading = false
        when (r) {
            is Api.Result.Ok -> balance = r.data
            is Api.Result.Err -> if (r.status == 401 && !cn.funthrive.gravbit.data.ByokStore.isByok) Session.handleAuthExpired()
        }
    }

    // 充值配置 + 最新 me（pay_ref）：失败按未配置处理，页面仍可兑换/转账
    LaunchedEffect(Unit) {
        if (previewMode) return@LaunchedEffect
        if (cn.funthrive.gravbit.data.ByokStore.isByok) {
            cfgLoading = false
            return@LaunchedEffect
        }
        if (cn.funthrive.gravbit.net.RechargePreview.forceOffline) {
            cfgLoading = false
            return@LaunchedEffect
        }
        val c = withContext(Dispatchers.IO) { Api.config() }
        cfg = (c as? Api.Result.Ok)?.data
        if (cn.funthrive.gravbit.net.RechargePreview.enabled) {
            cfg = cfg?.copy(alipayPage = false, alipayWap = cfg?.let { it.minMicro > 0 && it.maxMicro >= it.minMicro } == true)
        }
        android.util.Log.d(
            "GravbitPay",
            "cfg load ok=" + (c is Api.Result.Ok) +
                " wap=" + (cfg?.alipayWap == true) +
                " err=" + ((c as? Api.Result.Err)?.code ?: "-"),
        )
        cfgLoading = false
        val m = withContext(Dispatchers.IO) { Api.me() }
        if (m is Api.Result.Ok) Session.me = m.data
    }

    // 金额档位按服务端上下限收敛：超界时落回第一个可用档
    LaunchedEffect(cfg) {
        val c = cfg ?: return@LaunchedEffect
        if (!c.alipayWap) return@LaunchedEffect
        val current = rechargeAmountMicro(amountText)
        if (current == null || current !in c.minMicro..c.maxMicro) {
            amountText = rechargeYuan(c.presetsMicro.firstOrNull() ?: c.minMicro)
        }
    }

    // 下单后轮询（3s/次，最长 5 分钟）；paid 即刷新余额与顶栏胶囊
    LaunchedEffect(waiting, payOrder?.id) {
        val oid = payOrder?.id ?: return@LaunchedEffect
        if (!waiting) return@LaunchedEffect
        var tries = 0
        while (waiting && tries < 100) {
            delay(3_000)
            tries++
            val r = withContext(Dispatchers.IO) {
                if (cn.funthrive.gravbit.net.RechargePreview.enabled) cn.funthrive.gravbit.net.RechargePreview.orders()
                else Api.rechargeOrders()
            }
            if (r is Api.Result.Ok) {
                val ord = r.data.firstOrNull { it.id == oid }
                android.util.Log.d("GravbitPay", "poll id=$oid status=" + (ord?.status ?: "not_found"))
                if (ord?.status == "paid") {
                    onPaid()
                    break
                }
                if (ord != null && ord.status in listOf("cancelled", "expired", "closed")) {
                    waiting = false
                    payOk = false
                    payMsg = strings.text(R.string.surface_order_closed)
                    break
                }
            }
        }
        if (waiting) {
            waiting = false
            payOk = false
            payMsg = strings.text(R.string.surface_payment_pending)
        }
    }

    // 从支付宝/浏览器返回本页立即查一次，不等 3s 轮询
    val lifecycleOwner = LocalLifecycleOwner.current
    DisposableEffect(lifecycleOwner, waiting, payOrder?.id) {
        val obs = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME && waiting && payOrder != null) {
                checkOrderNow()
            }
        }
        lifecycleOwner.lifecycle.addObserver(obs)
        onDispose { lifecycleOwner.lifecycle.removeObserver(obs) }
    }

    Scaffold(containerColor = MaterialTheme.colorScheme.background) { padding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
                .imePadding()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 16.dp),
        ) {
            // 与设置页同款页头：40dp 圆形返回 + 居中 20sp 标题
            Box(Modifier.fillMaxWidth().padding(vertical = 6.dp)) {
                Surface(
                    onClick = { Session.navigateBack(Screen.Home) },
                    shape = CircleShape,
                    color = cn.funthrive.gravbit.ui.theme.gravbitCardBg(),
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
                    strings.text(R.string.surface_account_name),
                    fontSize = 20.sp,
                    fontWeight = FontWeight.SemiBold,
                    modifier = Modifier.align(Alignment.Center),
                )
            }
            AccountGroupLabel(strings.text(R.string.surface_account_name))
            if (cn.funthrive.gravbit.data.ByokStore.isByok) {
                ByokAccountCard()
                Button(
                    onClick = {
                        // Remove only the BYOK key; local conversations and drafts are kept.
                        confirmRemoveByokKey = true
                    },
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(top = 18.dp, bottom = 28.dp)
                        .height(46.dp),
                ) { Text(if (interfaceIsEnglish()) "Remove API key" else "移除 API Key") }
            } else {
            // —— 余额卡 ——
            Card(shape = RoundedCornerShape(20.dp), colors = androidx.compose.material3.CardDefaults.cardColors(containerColor = cn.funthrive.gravbit.ui.theme.gravbitCardBg()), elevation = androidx.compose.material3.CardDefaults.cardElevation(defaultElevation = 0.dp), modifier = Modifier.fillMaxWidth()) {
                Column(modifier = Modifier.padding(20.dp)) {
                    Text(
                        Session.me?.email ?: "",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    Row(
                        verticalAlignment = Alignment.Bottom,
                        modifier = Modifier.padding(top = 10.dp),
                    ) {
                        Text(
                            balance?.balanceDisplay?.let { "￥" + it } ?: "—",
                            style = MaterialTheme.typography.headlineMedium,
                            color = MaterialTheme.colorScheme.primary,
                        )
                        if (loading) {
                            BusyMark(modifier = Modifier
                                    .padding(start = 12.dp)
                                    .size(18.dp))
                        }
                    }
                    val flashTokens = balance?.tempFlashTokens ?: 0L
                    val tbExpMs = balance?.tempExpiresMs ?: 0L
                    if (flashTokens > 0L && tbExpMs > System.currentTimeMillis()) {
                        Text(
                            strings.text(R.string.surface_flash_remaining, String.format(java.util.Locale.US, "%,d", flashTokens)),
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.padding(top = 6.dp),
                        )
                    }
                    Text(
                        strings.text(R.string.surface_cost_summary, balance?.todayCostDisplay ?: "—", balance?.totalCostDisplay ?: "—"),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(top = 6.dp),
                    )
                    // tokens 聚合（唯一数据源=me/balance 扩展字段；缺字段自动隐藏，与网页同款）
                    val bt = balance?.tokensTodayDisplay
                    val ball = balance?.tokensTotalDisplay
                    if (bt != null || ball != null) {
                        Text(
                            strings.text(R.string.surface_tokens_summary, bt ?: "—", ball ?: "—"),
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.padding(top = 3.dp),
                        )
                    }
                }
            }

            // —— 会员门类（#184：默认折叠，无红点/弹窗/推荐） ——
            MembershipGroup()

            // —— 用量统计（#204：默认折叠，点击进独立统计页） ——
            UsageStatsGroup()

            // —— 邀请好友（平台模式；BYOK 隐藏） ——
            AccountGroupLabel(strings.text(R.string.surface_invite_group))
            InviteFriendCard(
                invite = invite,
                loading = inviteLoading,
                creating = inviteCreating,
                error = inviteError,
                createFailed = inviteCreateFailed,
                onRefresh = { refreshInvite() },
                onCreate = { createInviteLink() },
                onCopy = { copyInviteLink(it) },
                onShare = { shareInviteLink(it) },
            )

            // —— 手机支付卡：未开通只显示状态；扫码转账在下方独立卡 ——
            AccountGroupLabel(strings.text(R.string.surface_topup))
            Card(shape = RoundedCornerShape(20.dp), colors = androidx.compose.material3.CardDefaults.cardColors(containerColor = cn.funthrive.gravbit.ui.theme.gravbitCardBg()), elevation = androidx.compose.material3.CardDefaults.cardElevation(defaultElevation = 0.dp), modifier = Modifier.fillMaxWidth().padding(top = 14.dp)) {
                Column(modifier = Modifier.padding(20.dp)) {
                    if (cfgLoading) {
                        BusyMark(modifier = Modifier.padding(top = 12.dp).size(18.dp))
                    } else if (cfg?.alipayWap == true) {
                        // —— 可用态：支付宝手机支付 ——
                        Text(
                            strings.text(R.string.surface_alipay_mobile),
                            style = MaterialTheme.typography.bodyMedium,
                            modifier = Modifier.padding(top = 10.dp),
                        )
                        Text(
                            strings.text(R.string.surface_payment_credit_after),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.padding(top = 2.dp),
                        )
                        val policy = requireNotNull(cfg)
                        FlowRow(
                            modifier = Modifier.fillMaxWidth().padding(top = 8.dp),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            for (micro in policy.presetsMicro) {
                                val yuan = rechargeYuan(micro)
                                FilterChip(
                                    selected = rechargeAmountMicro(amountText) == micro,
                                    onClick = { amountText = yuan; payMsg = null },
                                    label = { Text("¥$yuan", style = MaterialTheme.typography.labelMedium) },
                                    colors = androidx.compose.material3.FilterChipDefaults.filterChipColors(
                                        selectedContainerColor = cn.funthrive.gravbit.ui.theme.gravbitPillIdleBg(),
                                        selectedLabelColor = cn.funthrive.gravbit.ui.theme.gravbitPillIdleFg(),
                                    ),
                                )
                            }
                        }
                        OutlinedTextField(
                            value = amountText,
                            onValueChange = { v ->
                                if (v.length <= 16 && v.all { it in '0'..'9' || it == '.' }) amountText = v
                                payMsg = null
                            },
                            label = { Text(strings.text(R.string.surface_amount_custom)) },
                            prefix = { Text("¥") },
                            singleLine = true,
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                            supportingText = {
                                Text("¥${rechargeYuan(policy.minMicro)}–¥${rechargeYuan(policy.maxMicro)}，最多两位小数")
                            },
                            modifier = Modifier.fillMaxWidth().padding(top = 6.dp),
                        )
                        val amount = rechargeAmountMicro(amountText)?.takeIf { it in policy.minMicro..policy.maxMicro }
                        Button(
                            onClick = { startPay() },
                            enabled = !payBusy && !waiting && amount != null,
                            modifier = Modifier.fillMaxWidth().padding(top = 8.dp).height(46.dp),
                        ) {
                            if (payBusy) {
                                BusyMark(modifier = Modifier.size(18.dp), tint = MaterialTheme.colorScheme.onPrimary)
                            } else {
                                Text(if (amount != null) "去支付 ¥${rechargeYuan(amount)}" else strings.text(R.string.surface_pay))
                            }
                        }
                        payMsg?.let { msg ->
                            Text(
                                msg,
                                style = MaterialTheme.typography.bodySmall,
                                color = if (payOk) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.error,
                                modifier = Modifier.fillMaxWidth().padding(top = 8.dp),
                            )
                        }
                        if (waiting) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                modifier = Modifier.padding(top = 6.dp),
                            ) {
                                BusyMark(modifier = Modifier.size(16.dp))
                                Text(
                                    strings.text(R.string.surface_payment_waiting),
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    modifier = Modifier.padding(start = 8.dp),
                                )
                            }
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                TextButton(onClick = { checkOrderNow() }, enabled = !payBusy) { Text(strings.text(R.string.surface_refresh)) }
                                TextButton(
                                    onClick = {
                                        val url = payOrder?.payUrl
                                        if (!url.isNullOrBlank()) {
                                            runCatching {
                                                context.startActivity(
                                                    android.content.Intent(android.content.Intent.ACTION_VIEW, android.net.Uri.parse(url))
                                                )
                                            }
                                        }
                                    },
                                ) { Text(strings.text(R.string.surface_reopen)) }
                                TextButton(onClick = {
                                    waiting = false
                                    payOk = false
                                    payMsg = strings.text(R.string.surface_payment_wait_cancelled)
                                }) { Text(strings.text(R.string.ui_cancel)) }
                            }
                        } else if (!payOk && lastAmountMicro > 0 && payMsg != null) {
                            TextButton(onClick = { startPay() }) { Text(strings.text(R.string.flow_update_retry)) }
                        }
                    } else {
                        // #078：在线不可用时仅状态；扫码通道独立展示
                        Text(
                            strings.text(R.string.surface_payment_unavailable),
                            style = MaterialTheme.typography.bodyMedium,
                            modifier = Modifier.padding(top = 10.dp),
                        )
                    }
                }
            }

            // —— 备用支付（#091）：默认收起；展开面板=编号/警示/跳转，不再二次弹窗 ——
            Row(
                modifier = Modifier.fillMaxWidth().padding(top = 16.dp, start = 4.dp, end = 4.dp),
                verticalAlignment = Alignment.Top,
            ) {
                Column(Modifier.weight(1f)) {
                    Text(
                        if (cfg?.backupPayUrl != null) strings.text(R.string.surface_payment_backup) else strings.text(R.string.surface_transfer_check),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    Text(
                        if (cfg?.backupPayUrl != null) strings.text(R.string.surface_backup_slow)
                        else strings.text(R.string.surface_transfer_help),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(top = 2.dp),
                    )
                }
                TextButton(onClick = { backupOpen = !backupOpen }) {
                    Text(
                        if (backupOpen) strings.text(R.string.flow_update_minimize) else if (cfg?.backupPayUrl != null) strings.text(R.string.surface_payment_backup) else strings.text(R.string.surface_lookup),
                        color = MaterialTheme.colorScheme.primary,
                    )
                }
            }
            AnimatedVisibility(
                visible = backupOpen,
                enter = expandVertically(tween(200)) + fadeIn(tween(160)),
                exit = shrinkVertically(tween(180)) + fadeOut(tween(120)),
            ) {
                Card(
                    shape = RoundedCornerShape(20.dp),
                    colors = androidx.compose.material3.CardDefaults.cardColors(containerColor = cn.funthrive.gravbit.ui.theme.gravbitCardBg()),
                    elevation = androidx.compose.material3.CardDefaults.cardElevation(defaultElevation = 0.dp),
                    modifier = Modifier.fillMaxWidth().padding(top = 8.dp),
                ) {
                    Column(Modifier.padding(20.dp)) {
                        if (cfg?.backupPayUrl != null) {
                            Text(
                                strings.text(R.string.surface_payment_reference_help),
                                style = MaterialTheme.typography.bodyMedium,
                            )
                            Button(
                                onClick = { openAlipayNow() },
                                modifier = Modifier.fillMaxWidth().padding(top = 10.dp).height(46.dp),
                            ) { Text(strings.text(R.string.surface_alipay_open)) }

                            val ref = Session.me?.payRef.orEmpty()
                            Text(
                                strings.text(R.string.surface_payment_reference),
                                style = MaterialTheme.typography.bodyMedium,
                                modifier = Modifier.padding(top = 14.dp),
                            )
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                if (ref.isBlank()) {
                                    Text(
                                        strings.text(R.string.surface_reference_load_failed),
                                        style = MaterialTheme.typography.bodyMedium,
                                        color = MaterialTheme.colorScheme.error,
                                        modifier = Modifier.weight(1f),
                                    )
                                } else {
                                    SelectionContainer {
                                        Text(
                                            ref,
                                            fontFamily = androidx.compose.ui.text.font.FontFamily.Monospace,
                                            fontSize = 22.sp,
                                            fontWeight = androidx.compose.ui.text.font.FontWeight.Medium,
                                            color = MaterialTheme.colorScheme.primary,
                                            modifier = Modifier.weight(1f),
                                        )
                                    }
                                }
                                TextButton(
                                    enabled = ref.isNotBlank(),
                                    onClick = {
                                        clipboard.setText(AnnotatedString(ref))
                                        GravitToast.show(strings.text(R.string.surface_reference_copied))
                                    },
                                ) { Text(strings.text(R.string.surface_copy_reference)) }
                            }

                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(top = 10.dp)
                                    .height(IntrinsicSize.Min)
                                    .clip(RoundedCornerShape(12.dp))
                                    .background(androidx.compose.ui.graphics.Color(0xFFF5F6F7)),
                            ) {
                                Box(Modifier.width(3.dp).fillMaxHeight().background(MaterialTheme.colorScheme.error))
                                Text(
                                    strings.text(R.string.surface_reference_required),
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = androidx.compose.ui.graphics.Color(0xFF1F2329),
                                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                                )
                            }
                            Text(
                                strings.text(R.string.surface_contact_topup),
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurface,
                                modifier = Modifier.padding(top = 12.dp),
                            )
                            Text(
                                strings.text(R.string.surface_payment_never_share),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.padding(top = 6.dp),
                            )
                        }

                        // #145：手填支付宝订单号查询入账（服务端按实到金额核验）
                        Box(
                            Modifier
                                .fillMaxWidth()
                                .padding(top = 16.dp, bottom = 2.dp)
                                .height(0.5.dp)
                                .background(MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.6f)),
                        )
                        Text(
                            strings.text(R.string.surface_transfer_order_help),
                            style = MaterialTheme.typography.bodyMedium,
                            fontWeight = androidx.compose.ui.text.font.FontWeight.Medium,
                            modifier = Modifier.padding(top = 14.dp),
                        )
                        val tradeValid = tradeNo.length in 16..40 && tradeNo.all { it.isDigit() }
                        OutlinedTextField(
                            value = tradeNo,
                            onValueChange = { raw ->
                                tradeNo = raw.filter { it.isDigit() }.take(40)
                                claimMsg = null
                            },
                            label = { Text(strings.text(R.string.surface_alipay_transaction)) },
                            placeholder = { Text(strings.text(R.string.surface_transaction_digits)) },
                            singleLine = true,
                            isError = tradeNo.isNotBlank() && !tradeValid,
                            supportingText = {
                                Text(
                                    if (tradeNo.isNotBlank() && !tradeValid) strings.text(R.string.surface_transaction_invalid)
                                    else strings.text(R.string.surface_transaction_receipt),
                                )
                            },
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                            modifier = Modifier.fillMaxWidth().padding(top = 10.dp),
                        )
                        Button(
                            enabled = tradeValid && !claimBusy,
                            onClick = {
                                claimOk = false
                                claimMsg = null
                                claimBusy = true
                                scope.launch {
                                    val r = withContext(Dispatchers.IO) { Api.claimAlipayTrade(tradeNo) }
                                    claimBusy = false
                                    when (r) {
                                        is Api.Result.Ok -> {
                                            claimOk = true
                                            claimMsg = strings.text(R.string.surface_credited, r.data.ifBlank { strings.text(R.string.surface_balance_updated) })
                                            tradeNo = ""
                                            refreshBalance()
                                            BalanceCaps.refresh()
                                        }
                                        is Api.Result.Err -> {
                                            if (r.status == 401) {
                                                Session.handleAuthExpired()
                                            } else {
                                                claimOk = false
                                                claimMsg = r.message.ifBlank { strings.text(R.string.surface_transfer_lookup_failed) }
                                            }
                                        }
                                    }
                                }
                            },
                            modifier = Modifier.fillMaxWidth().padding(top = 8.dp).height(44.dp),
                        ) {
                            if (claimBusy) BusyMark(modifier = Modifier.size(18.dp), tint = MaterialTheme.colorScheme.onPrimary)
                            else Text(strings.text(R.string.surface_transfer_claim))
                        }
                        claimMsg?.let {
                            Text(
                                it,
                                style = MaterialTheme.typography.bodySmall,
                                color = if (claimOk) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.error,
                                modifier = Modifier.padding(top = 8.dp),
                            )
                        }
                    }
                }
            }

            // —— 充值码兑换卡 ——
            Card(shape = RoundedCornerShape(20.dp), colors = androidx.compose.material3.CardDefaults.cardColors(containerColor = cn.funthrive.gravbit.ui.theme.gravbitCardBg()), elevation = androidx.compose.material3.CardDefaults.cardElevation(defaultElevation = 0.dp), modifier = Modifier.fillMaxWidth().padding(top = 14.dp)) {
                Column(modifier = Modifier.padding(20.dp)) {
                    Text(strings.text(R.string.surface_redeem_heading), style = MaterialTheme.typography.titleMedium)
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(top = 12.dp),
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        OutlinedTextField(
                            value = code,
                            onValueChange = { code = it.uppercase().trim(); redeemMsg = null },
                            label = { Text(strings.text(R.string.surface_redeem_code)) },
                            singleLine = true,
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Text),
                            modifier = Modifier.weight(1f),
                        )
                        Button(
                            onClick = {
                                redeemBusy = true
                                redeemMsg = null
                                scope.launch {
                                    val r = withContext(Dispatchers.IO) { Api.redeem(code) }
                                    redeemBusy = false
                                    when (r) {
                                        is Api.Result.Ok -> {
                                            redeemOk = true
                                            redeemMsg = strings.text(R.string.surface_redeem_done, r.data.ifBlank { strings.text(R.string.surface_balance_updated) })
                                            code = ""
                                            refreshBalance()
                                            records = null
                                            recordsOpen = false
                                        }
                                        is Api.Result.Err -> {
                                            redeemOk = false
                                            redeemMsg = when (r.code) {
                                                "CODE_NOT_FOUND" -> strings.text(R.string.surface_redeem_not_found)
                                                "CODE_USED" -> strings.text(R.string.surface_redeem_used)
                                                "CODE_DISABLED" -> strings.text(R.string.surface_redeem_disabled)
                                                "CODE_EXPIRED" -> strings.text(R.string.surface_redeem_expired)
                                                "RATE_LIMITED" -> strings.text(R.string.surface_redeem_rate)
                                                else -> r.message.ifBlank { strings.text(R.string.surface_redeem_failure) }
                                            }
                                        }
                                    }
                                }
                            },
                            enabled = !redeemBusy && code.length >= 4,
                            modifier = Modifier
                                .height(56.dp)
                                .align(Alignment.CenterVertically),
                        ) {
                            if (redeemBusy) {
                                BusyMark(modifier = Modifier.size(18.dp), tint = MaterialTheme.colorScheme.onPrimary)
                            } else {
                                Text(strings.text(R.string.surface_redeem))
                            }
                        }
                    }
                    if (redeemMsg != null) {
                        Text(
                            redeemMsg ?: "",
                            style = MaterialTheme.typography.bodySmall,
                            color = if (redeemOk) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.error,
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(top = 8.dp),
                        )
                    }
                    TextButton(
                        onClick = {
                            recordsOpen = !recordsOpen
                            if (recordsOpen && records == null) {
                                recordsLoading = true
                                scope.launch {
                                    val r = withContext(Dispatchers.IO) { Api.redeemHistory() }
                                    recordsLoading = false
                                    if (r is Api.Result.Ok) records = r.data
                                }
                            }
                        },
                        modifier = Modifier.padding(top = 4.dp),
                    ) {
                        Text(if (recordsOpen) strings.text(R.string.surface_credit_records_hide) else strings.text(R.string.surface_credit_records))
                    }
                    if (recordsOpen) {
                        if (recordsLoading) {
                            BusyMark(modifier = Modifier.size(18.dp))
                        } else {
                            val items = records ?: emptyList()
                            if (items.isEmpty()) {
                                Text(
                                    strings.text(R.string.surface_credit_empty),
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            } else {
                                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                    for (item in items) {
                                        Row(
                                            modifier = Modifier.fillMaxWidth(),
                                            horizontalArrangement = Arrangement.SpaceBetween,
                                        ) {
                                            Text(
                                                when {
                                                    item.kind != "daily_grant" -> item.amountDisplay
                                                    item.grantTokens > 0 -> "+${String.format(java.util.Locale.US, "%,d", item.grantTokens)} Flash Token"
                                                    else -> strings.text(R.string.surface_credits_daily)
                                                },
                                                style = MaterialTheme.typography.bodyMedium,
                                                color = MaterialTheme.colorScheme.primary,
                                            )
                                            Text(
                                                item.createdAt.replace("T", " ").take(16),
                                                style = MaterialTheme.typography.bodySmall,
                                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }

            // —— 外观组 ——
            Card(shape = RoundedCornerShape(20.dp), colors = androidx.compose.material3.CardDefaults.cardColors(containerColor = cn.funthrive.gravbit.ui.theme.gravbitCardBg()), elevation = androidx.compose.material3.CardDefaults.cardElevation(defaultElevation = 0.dp), modifier = Modifier.fillMaxWidth().padding(top = 14.dp)) {
                Column(modifier = Modifier.padding(horizontal = 20.dp, vertical = 14.dp)) {
                    Text(strings.text(R.string.ui_appearance), style = MaterialTheme.typography.titleMedium)
                    Row(
                        modifier = Modifier.fillMaxWidth().padding(top = 12.dp),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        for (p in listOf("system" to strings.text(R.string.ui_language_system), "light" to strings.text(R.string.ui_light), "dark" to strings.text(R.string.ui_dark))) {
                            FilterChip(
                                selected = SettingsStore.themePreference == p.first,
                                onClick = { SettingsStore.updateThemePreference(p.first) },
                                label = { Text(p.second, style = MaterialTheme.typography.labelMedium) },
                            )
                        }
                    }
                }
            }

            // —— 身份卡（属主定案：核对账户身份；BYOK 模式仅存本地不在此编辑，隐藏零外发） ——
            if (!cn.funthrive.gravbit.data.ByokStore.isByok) {
                Card(shape = RoundedCornerShape(20.dp), colors = androidx.compose.material3.CardDefaults.cardColors(containerColor = cn.funthrive.gravbit.ui.theme.gravbitCardBg()), elevation = androidx.compose.material3.CardDefaults.cardElevation(defaultElevation = 0.dp), modifier = Modifier.fillMaxWidth().padding(top = 14.dp)) {
                    Column(modifier = Modifier.padding(horizontal = 20.dp, vertical = 14.dp)) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            val av = AvatarCache.avatar
                            if (av != null) {
                                androidx.compose.foundation.Image(
                                    bitmap = av.asImageBitmap(),
                                    contentDescription = null,
                                    contentScale = androidx.compose.ui.layout.ContentScale.Crop,
                                    modifier = Modifier
                                        .size(44.dp)
                                        .clip(androidx.compose.foundation.shape.CircleShape),
                                )
                            } else {
                                androidx.compose.foundation.Image(
                                    painter = painterResource(R.drawable.brand_mark),
                                    contentDescription = null,
                                    colorFilter = brandDarkTint(),
                                    contentScale = androidx.compose.ui.layout.ContentScale.Fit,
                                    modifier = Modifier.size(44.dp),
                                )
                            }
                            Column(modifier = Modifier.padding(start = 12.dp)) {
                                Text(
                                    Session.displayName,
                                    style = MaterialTheme.typography.titleMedium,
                                )
                                val me = Session.me
                                Text(
                                    "昵称：" + (me?.nickname?.takeIf { it.isNotBlank() }
                                        ?: Session.displayName.ifBlank { "—" }),
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                                Text(
                                    "手机号：" + (me?.phone?.takeIf { it.isNotBlank() }?.let { maskPhone(it) } ?: strings.text(R.string.surface_identity_unlinked)),
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                                Text(
                                    "UID：" + (me?.uidNo?.ifBlank { "—" } ?: "—"),
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    Text(
                                        "邮箱：" + (me?.email?.takeIf { it.isNotBlank() } ?: strings.text(R.string.surface_identity_unlinked)),
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    )
                                    TextButton(
                                        onClick = {
                                            bindEmail = me?.email.orEmpty()
                                            bindCode = ""
                                            bindMsg = null
                                            bindOpen = true
                                        },
                                    ) {
                                        Text(
                                            if (me?.email.isNullOrBlank()) strings.text(R.string.surface_email_bind) else strings.text(R.string.surface_email_change),
                                            fontSize = 12.sp,
                                        )
                                    }
                                }
                            }
                        }
                        Row(modifier = Modifier.padding(top = 8.dp)) {
                            TextButton(onClick = {
                                nicknameInput = Session.me?.nickname.orEmpty()
                            }) { Text(strings.text(R.string.surface_nickname_edit)) }
                            TextButton(onClick = { avatarPicker.launch("image/*") }) { Text(strings.text(R.string.surface_avatar_change)) }
                        }
                        if (identityMsg != null) {
                            Text(
                                identityMsg ?: "",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }
                }
            }

            // —— 关于组：版本/检查更新/隐私/删除/注销（UPDATE-UX：抑制只影响弹窗与红点，入口保留） ——
            AccountGroupLabel(strings.text(R.string.ui_about))
            Card(shape = RoundedCornerShape(20.dp), colors = androidx.compose.material3.CardDefaults.cardColors(containerColor = cn.funthrive.gravbit.ui.theme.gravbitCardBg()), elevation = androidx.compose.material3.CardDefaults.cardElevation(defaultElevation = 0.dp), modifier = Modifier.fillMaxWidth().padding(top = 14.dp)) {
                Column(modifier = Modifier.padding(horizontal = 20.dp, vertical = 14.dp)) {
                    Text(
                        strings.text(R.string.surface_version_build, Updater.localVersionName(context), Updater.localVersionCode(context)),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(top = 8.dp),
                    )
                    if (Updater.downloadState != Updater.DownloadState.Downloading && Updater.statusText.isNotBlank()) {
                        Text(
                            Updater.statusText,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.padding(top = 4.dp),
                        )
                    }
                    TextButton(onClick = {
                        // R30（令 #033）：手动检查=toast 三态（与自动朗读同款）
                        if (Updater.checking) {
                            GravitToast.show(strings.text(R.string.ui_checking))
                            return@TextButton
                        }
                        GravitToast.show(strings.text(R.string.ui_update_checking))
                        Updater.check(context, silent = false) { outcome ->
                            android.os.Handler(android.os.Looper.getMainLooper()).post {
                                when (outcome) {
                                    Updater.CheckOutcome.UPDATE -> {
                                        GravitToast.show("发现新版本 ${Updater.remoteVersionName}")
                                        android.os.Handler(android.os.Looper.getMainLooper())
                                            .postDelayed({ cn.funthrive.gravbit.ui.UpdaterPrompt.show() }, 650)
                                    }
                                    Updater.CheckOutcome.LATEST -> GravitToast.show("已是最新版本")
                                    Updater.CheckOutcome.FAILED -> GravitToast.show("检查失败，请稍后再试")
                                    Updater.CheckOutcome.BUSY -> GravitToast.show("正在检查…")
                                    Updater.CheckOutcome.SKIPPED -> GravitToast.show("自带 Key 模式不检查更新")
                                }
                            }
                        }
                    }) {
                        Text(strings.text(R.string.ui_update))
                    }
                    if (Updater.hasUpdate || Updater.downloadState != Updater.DownloadState.Idle) {
                        val updateLabel = when (Updater.downloadState) {
                            Updater.DownloadState.Downloading ->
                                strings.text(R.string.surface_update_view, updaterDownloadSummary())
                            Updater.DownloadState.Ready -> strings.text(R.string.surface_download_ready)
                            Updater.DownloadState.Error -> strings.text(R.string.surface_download_view_error)
                            else -> strings.text(R.string.surface_version_install_new, Updater.remoteVersionName.orEmpty())
                        }
                        TextButton(onClick = { cn.funthrive.gravbit.ui.UpdaterPrompt.show() }) {
                            Text(updateLabel, color = MaterialTheme.colorScheme.primary)
                        }
                    }
                    TextButton(onClick = { Session.navigate(Screen.Privacy) }) {
                        Text(strings.text(R.string.ui_privacy))
                    }
                    TextButton(onClick = { Session.navigate(Screen.DataControls) }) {
                        Text(strings.text(R.string.ui_data_controls))
                    }
                    TextButton(onClick = {
                        confirmDeleteAccount = true
                        actionMsg = null
                        deleteFailed = false
                    }) {
                        Text(strings.text(R.string.surface_delete_account), color = MaterialTheme.colorScheme.error)
                    }
                }
            }

            if (actionMsg != null) {
                Text(
                    actionMsg ?: "",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(top = 8.dp),
                )
            }

            // #304：注销失败（deletion_status=failed 等）后仍可重新拉报价核对状态
            if (deleteFailed) {
                TextButton(onClick = {
                    confirmDeleteAccount = true
                    actionMsg = null
                    deleteFailed = false
                }) {
                    Text(strings.text(R.string.flow_query_account_deletion), color = MaterialTheme.colorScheme.primary)
                }
            }

            Button(
                onClick = { Session.logout() },
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = 18.dp, bottom = 28.dp)
                    .height(46.dp),
            ) {
                Text(strings.text(R.string.ui_sign_out))
            }
            }
        }

        // —— 注销账户（#304）：共用报价驱动弹窗，见 ui/DeleteAccountDialog.kt ——
        if (confirmDeleteAccount) {
            val deletionUid = remember { Session.me?.id }
            DeleteAccountConfirmDialog(
                onDismiss = { confirmDeleteAccount = false },
                onError = { msg -> actionMsg = msg; deleteFailed = true },
                onDeleted = {
                    Session.completeAccountDeletion(deletionUid)
                },
            )
        }

        // —— #122 绑定/更换邮箱：发码 → 验证码 → 绑定 ——
        if (bindOpen) {
            AlertDialog(
                onDismissRequest = { if (!bindBusy) bindOpen = false },
                title = {
                    Text(if (Session.me?.email.isNullOrBlank()) strings.text(R.string.surface_email_bind) else strings.text(R.string.surface_email_change))
                },
                text = {
                    Column {
                        OutlinedTextField(
                            value = bindEmail,
                            onValueChange = { bindEmail = it; bindMsg = null },
                            singleLine = true,
                            label = { Text(strings.text(R.string.flow_email)) },
                            modifier = Modifier.fillMaxWidth(),
                        )
                        Row(
                            modifier = Modifier.fillMaxWidth().padding(top = 8.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            OutlinedTextField(
                                value = bindCode,
                                onValueChange = { bindCode = it.filter { c -> c.isDigit() }.take(6); bindMsg = null },
                                singleLine = true,
                                label = { Text(strings.text(R.string.surface_code)) },
                                modifier = Modifier.weight(1f),
                            )
                            TextButton(
                                onClick = { sendBindCode() },
                                enabled = !bindCodeBusy && bindCooldown <= 0,
                                modifier = Modifier.padding(start = 6.dp),
                            ) {
                                Text(
                                    if (bindCodeBusy) strings.text(R.string.surface_code_sending)
                                    else if (bindCooldown > 0) "${bindCooldown}s"
                                    else strings.text(R.string.flow_request_code),
                                    fontSize = 12.sp,
                                )
                            }
                        }
                        if (bindMsg != null) {
                            Text(
                                bindMsg ?: "",
                                style = MaterialTheme.typography.bodySmall,
                                color = if (bindMsg == strings.text(R.string.surface_code_sent)) MaterialTheme.colorScheme.primary
                                else MaterialTheme.colorScheme.error,
                                modifier = Modifier.padding(top = 6.dp),
                            )
                        }
                        Text(
                            strings.text(R.string.surface_binding_effect),
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.padding(top = 8.dp),
                        )
                    }
                },
                confirmButton = {
                    TextButton(
                        onClick = { doBindEmail() },
                        enabled = !bindBusy && bindCode.length == 6 &&
                            android.util.Patterns.EMAIL_ADDRESS.matcher(bindEmail.trim()).matches(),
                    ) { Text(if (bindBusy) strings.text(R.string.surface_binding_progress) else strings.text(R.string.surface_binding_confirm)) }
                },
                dismissButton = {
                    TextButton(onClick = { if (!bindBusy) bindOpen = false }) { Text(strings.text(R.string.ui_cancel)) }
                },
            )
        }

        // —— 昵称编辑对话框（2-20 字符） ——
        nicknameInput?.let { cur ->
            AlertDialog(
                onDismissRequest = { nicknameInput = null },
                title = { Text(strings.text(R.string.surface_nickname_edit)) },
                text = {
                    Column {
                        OutlinedTextField(
                            value = cur,
                            onValueChange = { nicknameInput = it },
                            singleLine = true,
                            label = { Text(strings.text(R.string.surface_nickname_length)) },
                        )
                    }
                },
                confirmButton = {
                    TextButton(
                        onClick = {
                            val t = cur.trim()
                            if (t.length in 2..20) {
                                nicknameInput = null
                                scope.launch {
                                    val r = withContext(Dispatchers.IO) { Api.setNickname(t) }
                                    identityMsg = when (r) {
                                        is Api.Result.Ok -> {
                                            val meR = withContext(Dispatchers.IO) { Api.me() }
                                            if (meR is Api.Result.Ok) Session.me = meR.data
                                            strings.text(R.string.surface_nickname_changed)
                                        }
                                        is Api.Result.Err -> strings.text(R.string.surface_nickname_failed, r.message)
                                    }
                                }
                            }
                        },
                        enabled = cur.trim().length in 2..20,
                    ) { Text(strings.text(R.string.chat_save)) }
                },
                dismissButton = {
                    TextButton(onClick = { nicknameInput = null }) { Text(strings.text(R.string.ui_cancel)) }
                },
            )
        }

    }
}

/** 分组标签：与 SettingsScreen 同款 13sp 灰、左侧 20dp */
@Composable
private fun AccountGroupLabel(text: String) {
    Text(
        text,
        style = MaterialTheme.typography.labelLarge,
        fontSize = 13.sp,
        color = Color(0xFF9E9EA3),
        modifier = Modifier.padding(start = 20.dp, top = 22.dp, bottom = 8.dp),
    )
}

/** 设置行：左文案右开关 */
@Composable
private fun SettingSwitchRow(label: String, checked: Boolean, onChange: (Boolean) -> Unit) {
    Row(
        modifier = Modifier.fillMaxWidth().padding(top = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(label, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.weight(1f))
        Switch(checked = checked, onCheckedChange = onChange)
    }
}

/** 平台模式邀请好友卡：链接只读、复制/分享；统计值全部用服务端 display。 */
@Composable
private fun InviteFriendCard(
    invite: Api.Invite?,
    loading: Boolean,
    creating: Boolean,
    error: String?,
    createFailed: Boolean,
    onRefresh: () -> Unit,
    onCreate: () -> Unit,
    onCopy: (String) -> Unit,
    onShare: (String) -> Unit,
) {
    val strings = interfaceStrings()
    var rulesOpen by remember { mutableStateOf(false) }
    val signupAmount = inviteCreditText(invite?.signupBonusDisplay)
    val inviterAmount = inviteCreditText(invite?.inviterRewardDisplay)
    val maxInv = invite?.maxInvites?.takeIf { it >= 0 }
    val rewardRule = buildString {
        if (signupAmount != null) append(strings.text(R.string.export_ui_invite_signup_amount, signupAmount))
        if (inviterAmount != null) {
            append(strings.text(R.string.export_ui_invite_referrer_amount, inviterAmount))
        } else {
            append(strings.text(R.string.surface_invite_experience))
        }
    }
    Card(
        shape = RoundedCornerShape(20.dp),
        colors = androidx.compose.material3.CardDefaults.cardColors(
            containerColor = cn.funthrive.gravbit.ui.theme.gravbitCardBg(),
        ),
        elevation = androidx.compose.material3.CardDefaults.cardElevation(defaultElevation = 0.dp),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(modifier = Modifier.padding(20.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                cn.funthrive.gravbit.ui.icons.IconLine.IcShareCurved(
                    Modifier.size(20.dp),
                    color = MaterialTheme.colorScheme.primary,
                )
                Text(
                    strings.text(R.string.surface_invite_friend),
                    style = MaterialTheme.typography.titleMedium,
                    modifier = Modifier.padding(start = 8.dp),
                )
                Spacer(Modifier.weight(1f))
                if (loading) BusyMark(Modifier.size(16.dp))
            }
            Text(
                rewardRule,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(top = 4.dp),
            )
            Text(
                strings.text(R.string.surface_invite_rules_small),
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.75f),
                modifier = Modifier.padding(top = 2.dp),
            )
            val url = invite?.url.orEmpty()
            if (url.isBlank()) {
                when {
                    loading && invite == null -> Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier.padding(top = 14.dp),
                    ) {
                        BusyMark(Modifier.size(16.dp))
                        Text(
                            strings.text(R.string.surface_invite_fetching),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.padding(start = 8.dp),
                        )
                    }
                    error != null -> {
                        Text(
                            error,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.error,
                            modifier = Modifier.padding(top = 12.dp),
                        )
                        TextButton(
                            onClick = if (createFailed) onCreate else onRefresh,
                            enabled = !creating,
                        ) { Text(strings.text(R.string.flow_update_retry)) }
                    }
                    else -> Button(
                        onClick = onCreate,
                        enabled = !creating,
                        modifier = Modifier.fillMaxWidth().padding(top = 12.dp).height(44.dp),
                    ) {
                        if (creating) {
                            BusyMark(Modifier.size(16.dp), tint = MaterialTheme.colorScheme.onPrimary)
                            Text(strings.text(R.string.surface_invite_generating), modifier = Modifier.padding(start = 8.dp))
                        } else {
                            Text(strings.text(R.string.surface_invite_generate))
                        }
                    }
                }
            } else {
                OutlinedTextField(
                    value = url,
                    onValueChange = {},
                    readOnly = true,
                    singleLine = true,
                    label = { Text(strings.text(R.string.surface_invite_link)) },
                    textStyle = MaterialTheme.typography.bodySmall,
                    modifier = Modifier.fillMaxWidth().padding(top = 10.dp),
                )
                Row(
                    modifier = Modifier.fillMaxWidth().padding(top = 8.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    OutlinedButton(
                        onClick = { onCopy(url) },
                        modifier = Modifier.weight(1f).height(44.dp),
                    ) { Text(strings.text(R.string.surface_invite_copy_link)) }
                    Button(
                        onClick = { onShare(url) },
                        modifier = Modifier.weight(1f).height(44.dp),
                    ) { Text(strings.text(R.string.chat_share)) }
                }
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(top = 12.dp)
                        .clip(RoundedCornerShape(12.dp))
                        .background(cn.funthrive.gravbit.ui.theme.gravbitRowBg())
                        .padding(horizontal = 12.dp, vertical = 10.dp),
                ) {
                    val inv = invite
                    val validText = inv?.validCount?.takeIf { it >= 0 }?.toString() ?: "—"
                    val pendingText = inv?.pendingCount?.takeIf { it >= 0 }?.toString() ?: "—"
                    InviteStat(strings.text(R.string.surface_invite_valid), validText, Modifier.weight(1f))
                    InviteStat(strings.text(R.string.surface_invite_pending), pendingText, Modifier.weight(1f))
                    InviteStat(strings.text(R.string.surface_invite_limit), maxInv?.toString() ?: "—", Modifier.weight(1f))
                    InviteStat(
                        strings.text(R.string.surface_invite_credited),
                        inv?.rewardDisplay?.ifBlank { "—" }?.let { if (it == "—") it else "￥" + it } ?: "—",
                        Modifier.weight(1f),
                    )
                }
                if (error != null) {
                    Text(
                        error,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.error,
                        modifier = Modifier.padding(top = 8.dp),
                    )
                    TextButton(onClick = onRefresh) { Text(strings.text(R.string.flow_update_retry)) }
                }
            }
            TextButton(onClick = { rulesOpen = !rulesOpen }, modifier = Modifier.padding(top = 2.dp)) {
                Text(if (rulesOpen) strings.text(R.string.surface_invite_rules_hide) else strings.text(R.string.surface_invite_rules_show), fontSize = 12.sp)
            }
            if (rulesOpen) {
                Column(Modifier.padding(top = 2.dp)) {
                    val limitText = maxInv?.let { strings.text(R.string.surface_invite_max_people, it) }.orEmpty()
                    Text(strings.text(R.string.surface_invite_reward_rules), style = MaterialTheme.typography.labelLarge)
                    Text(
                        "1. $rewardRule\n" +
                        strings.text(R.string.export_ui_invite_rules_2) +
                        strings.text(R.string.export_ui_invite_rules_3, limitText) +
                        strings.text(R.string.export_ui_invite_rules_4) +
                        strings.text(R.string.export_ui_invite_rules_5) +
                        "6. 禁止虚假/批量注册、冒用他人信息；规则调整前站内公告；如需反馈，请通过项目问题页联系维护者。\n",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(top = 4.dp),
                    )
                }
            }
        }
    }
}

@Composable
private fun InviteStat(label: String, value: String, modifier: Modifier = Modifier) {
    Column(modifier) {
        Text(
            label,
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Text(
            value,
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurface,
            modifier = Modifier.padding(top = 2.dp),
        )
    }
}

/** BYOK 模式账户页：本地 Key 摘要+官方余额（直连查询，本地展示）+今日 tokens+免责（契约 §5.3，零 gate 调用） */
@Composable
private fun ByokAccountCard() {
    val strings = interfaceStrings()
    // R27（令 #030）：与顶栏胶囊同源（BalanceCaps 5 分钟缓存），不再各自发请求
    LaunchedEffect(Unit) { BalanceCaps.refresh() }
    val balance = BalanceCaps.byokBalanceDisplay
    val loading = BalanceCaps.byokLoading
    val todayTokens = BalanceCaps.byokTodayTokens
    Card(shape = RoundedCornerShape(20.dp), colors = androidx.compose.material3.CardDefaults.cardColors(containerColor = cn.funthrive.gravbit.ui.theme.gravbitCardBg()), elevation = androidx.compose.material3.CardDefaults.cardElevation(defaultElevation = 0.dp), modifier = Modifier.fillMaxWidth().padding(top = 4.dp)) {
        Column(modifier = Modifier.padding(20.dp)) {
            Text(
                androidx.compose.ui.res.stringResource(cn.funthrive.gravbit.R.string.app_name),
                style = MaterialTheme.typography.titleMedium,
            )
            Text(if (interfaceIsEnglish()) "Standalone Key mode" else "独立自带 Key 模式",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant)
            Text(
                strings.text(R.string.export_ui_byok_key_description, cn.funthrive.gravbit.data.ByokStore.keyMasked()),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(top = 8.dp),
            )
            Row(
                verticalAlignment = Alignment.Bottom,
                modifier = Modifier.padding(top = 10.dp),
            ) {
                Text(
                    balance.ifBlank { "—" },
                    style = MaterialTheme.typography.headlineMedium,
                    color = if (balance == "余额不可用") MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.primary,
                )
                if (loading) {
                    BusyMark(modifier = Modifier.padding(start = 12.dp).size(18.dp))
                }
            }
            Text(
                strings.text(R.string.surface_byok_device_usage, fmtTokens(todayTokens)),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(top = 8.dp),
            )
            Text(
                strings.text(R.string.export_ui_byok_account_backup),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(top = 6.dp),
            )
        }
    }
    Spacer(Modifier.height(14.dp))
    Card(shape = RoundedCornerShape(20.dp), colors = androidx.compose.material3.CardDefaults.cardColors(containerColor = cn.funthrive.gravbit.ui.theme.gravbitCardBg()), elevation = androidx.compose.material3.CardDefaults.cardElevation(defaultElevation = 0.dp), modifier = Modifier.fillMaxWidth()) {
        Column(modifier = Modifier.padding(top = 8.dp, bottom = 8.dp)) {
            TextButton(onClick = { Session.navigate(Screen.Privacy) }) { Text(strings.text(R.string.ui_privacy)) }
        }
    }
}


private fun inviteCreditText(value: String?): String? {
    val amount = value?.trim()?.removePrefix("￥")?.removePrefix("¥")?.trim() ?: return null
    if (amount.toBigDecimalOrNull()?.signum() != 1) return null
    return "￥${amount.removeSuffix(".00")}"
}

internal fun inviteShareText(strings: InterfaceStrings, url: String, signupBonusDisplay: String?): String = buildString {
    append(strings.text(R.string.export_ui_invite_existing_text))
    inviteCreditText(signupBonusDisplay)?.let { append(strings.text(R.string.export_ui_invite_share_credit, it)) }
    append('\n').append(url)
}
