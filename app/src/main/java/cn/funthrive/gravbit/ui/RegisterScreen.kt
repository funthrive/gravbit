package cn.funthrive.gravbit.ui

import cn.funthrive.gravbit.R
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import cn.funthrive.gravbit.net.Api
import cn.funthrive.gravbit.net.Config
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** R53：注册验证码发送后记录实际邮箱与发送时间；改邮箱需同时满足四条件才重置倒计时 */
internal fun shouldResetRegisterCooldown(
    cooldown: Int,
    sentAt: Long,
    sentEmail: String,
    newEmail: String,
    now: Long,
): Boolean {
    if (cooldown <= 0 || sentAt <= 0L) return false
    val next = newEmail.trim()
    val sent = sentEmail.trim()
    if (next.isEmpty() || !authEmailValid(next)) return false
    if (next.equals(sent, ignoreCase = true)) return false
    return now - sentAt > 20_000L
}

internal fun registerEmailValid(s: String): Boolean = authEmailValid(s)

/** #286②：注册步骤项（一页一项渐进式，Google 登录式；渲染层按列表逐页呈现）。 */
internal enum class RegStep { Invite, Phone, PhoneCode, Email, EmailCode, Password }

/**
 * #286②：步骤序列按 config.auth.register 动态生成——
 * 准入邀请码仅 required 模式出现（#286④，机制闲置时用户接触不到）；
 * required 方法各占两页（标识+验证码）；全部可选时手机号优先作为主路径；
 * 可选方法不再塞进注册流（话少；注册后可在账户页绑定）。
 */
internal fun registerSteps(
    inviteRequired: Boolean,
    phoneOn: Boolean,
    phoneRequired: Boolean,
    emailOn: Boolean,
    emailRequired: Boolean,
): List<RegStep> {
    val steps = mutableListOf<RegStep>()
    if (inviteRequired) steps += RegStep.Invite
    val phoneMain = phoneOn && (phoneRequired || !emailRequired)
    val emailMain = emailOn && (emailRequired || !phoneMain)
    if (phoneMain) {
        steps += RegStep.Phone
        steps += RegStep.PhoneCode
    }
    if (emailMain) {
        steps += RegStep.Email
        steps += RegStep.EmailCode
    }
    steps += RegStep.Password
    return steps
}

/** 统一认证注册页：一页一项渐进式（按 config.auth.register 动态渲染邮箱/手机号/QQ）。 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun RegisterScreen() {
    val strings = interfaceStrings()
        val scope = rememberCoroutineScope()
    val auth = Config.auth
    val emailMethod = auth.registerEmail
    val emailOn = emailMethod.available
    val phoneOn = auth.regPhoneAvailable
    val qqOn = auth.registerQq.available
    val qqRequired = auth.registerQq.required

    val steps = registerSteps(
        inviteRequired = Config.requireInvite,
        phoneOn = phoneOn,
        phoneRequired = auth.registerPhone.required,
        emailOn = emailOn,
        emailRequired = emailMethod.required,
    )

    var step by rememberSaveable { mutableIntStateOf(0) }
    var invite by rememberSaveable { mutableStateOf("") }
    var email by rememberSaveable { mutableStateOf(if (RegisterPreview.enabled) RegisterPreview.email else "") }
    var emailCode by rememberSaveable { mutableStateOf(if (RegisterPreview.enabled) RegisterPreview.emailCode else "") }
    var phone by rememberSaveable { mutableStateOf("") }
    var phoneCode by rememberSaveable { mutableStateOf("") }
    var qqTicket by rememberSaveable { mutableStateOf("") }
    var password by rememberSaveable { mutableStateOf("") }

    var emailCooldown by remember { mutableIntStateOf(if (RegisterPreview.enabled) RegisterPreview.cooldown else 0) }
    var phoneCooldown by remember { mutableIntStateOf(0) }
    var sentEmail by rememberSaveable { mutableStateOf(if (RegisterPreview.enabled) RegisterPreview.sentEmail else "") }
    var sentPhone by rememberSaveable { mutableStateOf("") }
    var sentAt by rememberSaveable { mutableStateOf(if (RegisterPreview.enabled) RegisterPreview.sentAt else 0L) }
    var sentPhoneAt by rememberSaveable { mutableStateOf(0L) }
    var cooldownGeneration by remember { mutableIntStateOf(0) }
    var phoneCooldownGeneration by remember { mutableIntStateOf(0) }
    var emailTouched by remember { mutableStateOf(false) }
    var phoneTouched by remember { mutableStateOf(false) }

    var codeBusyEmail by remember { mutableStateOf(false) }
    var codeBusyPhone by remember { mutableStateOf(false) }
    var codeMsgEmail by remember { mutableStateOf<String?>(null) }
    var codeMsgPhone by remember { mutableStateOf<String?>(null) }
    var codeErrEmail by remember { mutableStateOf(false) }
    var codeErrPhone by remember { mutableStateOf(false) }
    var busy by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    var showQq by remember { mutableStateOf(false) }
    val legalContext = androidx.compose.ui.platform.LocalContext.current
    var legalAccepted by rememberSaveable { mutableStateOf(false) }

    LaunchedEffect(Unit) { Config.load() }

    val curStep = steps.getOrElse(step) { RegStep.Password }

    // 返回键：步骤内回退（首页返回回登录）
    BackHandler(enabled = step > 0) { if (step > 0) step -= 1 }

    fun goto(index: Int) {
        step = index.coerceIn(0, steps.size - 1)
        error = null
    }

    // 改邮箱 600ms 去抖后重置邮箱码与冷却（改回原邮箱不重置）
    LaunchedEffect(email, emailTouched) {
        if (!emailTouched) return@LaunchedEffect
        delay(600)
        val reset = shouldResetRegisterCooldown(
            cooldown = emailCooldown,
            sentAt = sentAt,
            sentEmail = sentEmail,
            newEmail = email,
            now = System.currentTimeMillis(),
        )
        emailTouched = false
        if (reset) {
            cooldownGeneration += 1
            emailCooldown = 0
            emailCode = ""
            sentEmail = ""
            sentAt = 0L
            codeMsgEmail = strings.text(R.string.flow_register_email_changed)
            codeErrEmail = false
        }
    }

    // 改手机号 600ms 去抖后重置手机码与冷却
    LaunchedEffect(phone, phoneTouched) {
        if (!phoneTouched) return@LaunchedEffect
        delay(600)
        val next = phone.trim()
        val changed = next.isNotEmpty() && !next.equals(sentPhone, ignoreCase = false)
        phoneTouched = false
        if (phoneCooldown > 0 && changed) {
            phoneCooldownGeneration += 1
            phoneCooldown = 0
            phoneCode = ""
            sentPhone = ""
            sentPhoneAt = 0L
            codeMsgPhone = strings.text(R.string.flow_register_phone_changed)
            codeErrPhone = false
        }
    }

    fun startCooldown(channel: String, seconds: Int) {
        if (channel == "email") {
            val gen = ++cooldownGeneration
            scope.launch {
                for (i in seconds downTo 1) {
                    if (gen != cooldownGeneration) return@launch
                    emailCooldown = i
                    delay(1000)
                }
                if (gen == cooldownGeneration) emailCooldown = 0
            }
        } else {
            val gen = ++phoneCooldownGeneration
            scope.launch {
                for (i in seconds downTo 1) {
                    if (gen != phoneCooldownGeneration) return@launch
                    phoneCooldown = i
                    delay(1000)
                }
                if (gen == phoneCooldownGeneration) phoneCooldown = 0
            }
        }
    }

    fun sendEmailCode() {
        if (codeBusyEmail || emailCooldown > 0 || !authEmailValid(email)) return
        codeBusyEmail = true
        codeMsgEmail = null
        codeErrEmail = false
        scope.launch {
            val r = withContext(Dispatchers.IO) {
                Api.sendCode("email", email, null, "register", invite.ifBlank { null })
            }
            codeBusyEmail = false
            when (r) {
                is Api.Result.Ok -> {
                    codeMsgEmail = strings.text(R.string.flow_register_email_sent)
                    codeErrEmail = false
                    sentEmail = email.trim()
                    sentAt = System.currentTimeMillis()
                    emailTouched = false
                    startCooldown("email", r.data)
                }
                is Api.Result.Err -> {
                    codeMsgEmail = authErrorText(strings, r.code, r.message)
                    codeErrEmail = true
                }
            }
        }
    }

    fun sendPhoneCode() {
        if (codeBusyPhone || phoneCooldown > 0 || !authPhoneValid(phone)) return
        codeBusyPhone = true
        codeMsgPhone = null
        codeErrPhone = false
        scope.launch {
            val r = withContext(Dispatchers.IO) {
                Api.sendCode("phone", null, phone, "register", invite.ifBlank { null })
            }
            codeBusyPhone = false
            when (r) {
                is Api.Result.Ok -> {
                    codeMsgPhone = strings.text(R.string.flow_register_sms_sent)
                    codeErrPhone = false
                    sentPhone = phone.trim()
                    sentPhoneAt = System.currentTimeMillis()
                    phoneTouched = false
                    startCooldown("phone", r.data)
                }
                is Api.Result.Err -> {
                    codeMsgPhone = authErrorText(strings, r.code, r.message)
                    codeErrPhone = true
                }
            }
        }
    }

    // 进入验证码页自动发一次（Google 式；目标变更后回到本页也会重发）
    LaunchedEffect(curStep, sentPhone, sentEmail) {
        when (curStep) {
            RegStep.PhoneCode -> if (authPhoneValid(phone) && sentPhone != phone.trim()) sendPhoneCode()
            RegStep.EmailCode -> if (authEmailValid(email) && !sentEmail.equals(email.trim(), ignoreCase = true)) sendEmailCode()
            else -> {}
        }
    }

    val emailNeeded = emailOn && (emailMethod.required || email.isNotBlank())
    val phoneNeeded = phoneOn && (auth.registerPhone.required || phone.isNotBlank())
    val qqNeeded = qqOn && (qqRequired || qqTicket.isNotBlank())
    val emailOk = !emailNeeded || (authEmailValid(email) && emailCode.length == 6)
    val phoneOk = !phoneNeeded || (authPhoneValid(phone) && phoneCode.length == 6)
    val qqOk = !qqRequired || qqTicket.isNotBlank()
    val inviteOk = !Config.requireInvite || invite.isNotBlank()
    val anyMethod = emailNeeded || phoneNeeded || qqNeeded
    val canSubmit = !busy && anyMethod && emailOk && phoneOk && qqOk && inviteOk && legalAccepted && password.length >= 8

    fun submit() {
        if (!canSubmit) return
        if (!legalAccepted) { error = strings.text(R.string.ui_subscribe_legal); return }
        busy = true
        error = null
        scope.launch {
            val r = withContext(Dispatchers.IO) {
                Api.registerJson(
                    email = if (emailNeeded) email else null,
                    emailCode = if (emailNeeded) emailCode else null,
                    phone = if (phoneNeeded) phone else null,
                    phoneCode = if (phoneNeeded) phoneCode else null,
                    qqTicket = if (qqNeeded) qqTicket else null,
                    password = password,
                    inviteCode = invite.ifBlank { null },
                    age14 = true,
                )
            }
            busy = false
            when (r) {
                is Api.Result.Ok -> {
                    LegalConsent.accept(legalContext)
                    Session.onLoginSuccess()
                }
                is Api.Result.Err -> error = authErrorText(strings, r.code, r.message)
            }
        }
    }

    // 每步的「下一步」可用性
    val stepNext: Boolean = when (curStep) {
        RegStep.Invite -> invite.isNotBlank()
        RegStep.Phone -> authPhoneValid(phone)
        RegStep.PhoneCode -> phoneCode.length == 6 && authPhoneValid(phone)
        RegStep.Email -> authEmailValid(email)
        RegStep.EmailCode -> emailCode.length == 6 && authEmailValid(email)
        RegStep.Password -> canSubmit
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(strings.text(R.string.ui_register)) },
                navigationIcon = {
                    IconButton(onClick = {
                        if (step > 0) step -= 1 else Session.navigateBack(Screen.Login)
                    }) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = strings.text(R.string.flow_back))
                    }
                },
            )
        },
    ) { padding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
                .systemBarsPadding()
                .imePadding()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 24.dp),
        ) {
            if (!emailOn && !phoneOn && !qqOn) {
                Text(
                    strings.text(R.string.flow_register_unavailable),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(vertical = 16.dp),
                )
                return@Column
            }

            // QQ required：先授权再进入步骤流
            if (qqRequired && qqTicket.isBlank()) {
                Surface(
                    shape = RoundedCornerShape(16.dp),
                    color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f),
                    modifier = Modifier.fillMaxWidth().padding(top = 12.dp),
                ) {
                    Column(Modifier.padding(20.dp)) {
                        Text(strings.text(R.string.flow_qq_authorization), style = MaterialTheme.typography.titleMedium)
                        Text(
                            strings.text(R.string.flow_qq_authorization_required),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.padding(top = 6.dp),
                        )
                        Button(
                            onClick = { showQq = true },
                            modifier = Modifier.fillMaxWidth().padding(top = 14.dp).height(44.dp),
                        ) { Text(strings.text(R.string.flow_qq_authorize_now)) }
                    }
                }
            } else {
                // 已完成标识摘要（仅在后续步骤顶部出现一行；点击可回改）
                val summary = when {
                    phoneOn && phone.isNotBlank() && step >= steps.indexOf(RegStep.PhoneCode) && steps.contains(RegStep.PhoneCode) -> phone.trim()
                    emailOn && email.isNotBlank() && step >= steps.indexOf(RegStep.EmailCode) && steps.contains(RegStep.EmailCode) -> email.trim()
                    else -> null
                }
                if (summary != null) {
                    Row(
                        modifier = Modifier.fillMaxWidth().padding(top = 14.dp, bottom = 2.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(
                            summary,
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.weight(1f),
                        )
                        TextButton(onClick = {
                            steps.indexOf(RegStep.Phone).takeIf { it >= 0 && phone.isNotBlank() }?.let { goto(it) }
                                ?: steps.indexOf(RegStep.Email).takeIf { it >= 0 }?.let { goto(it) }
                        }) { Text(strings.text(R.string.ui_edit)) }
                    }
                }

                when (curStep) {
                    RegStep.Invite -> {
                        OutlinedTextField(
                            value = invite,
                            onValueChange = { invite = it; error = null },
                            label = { Text(strings.text(R.string.flow_invite_code)) },
                            supportingText = { Text(strings.text(R.string.flow_required)) },
                            singleLine = true,
                            enabled = !busy,
                            modifier = Modifier.fillMaxWidth().padding(top = 8.dp),
                        )
                    }
                    RegStep.Phone -> {
                        OutlinedTextField(
                            value = phone,
                            onValueChange = { v ->
                                phone = v.filter { it.isDigit() }.take(11)
                                phoneTouched = true
                                error = null
                                codeMsgPhone = null
                            },
                            label = { Text(strings.text(R.string.ui_phone)) },
                            placeholder = { Text(strings.text(R.string.ui_china_mobile)) },
                            singleLine = true,
                            enabled = !busy,
                            isError = phone.isNotBlank() && !authPhoneValid(phone),
                            supportingText = {
                                if (phone.isNotBlank() && !authPhoneValid(phone)) Text(strings.text(R.string.ui_china_mobile_required))
                            },
                            keyboardOptions = KeyboardOptions(
                                keyboardType = KeyboardType.Phone,
                                imeAction = ImeAction.Done,
                            ),
                            modifier = Modifier.fillMaxWidth().padding(top = 8.dp),
                        )
                    }
                    RegStep.PhoneCode -> {
                        Row(
                            modifier = Modifier.fillMaxWidth().padding(top = 8.dp),
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                        ) {
                            OutlinedTextField(
                                value = phoneCode,
                                onValueChange = { phoneCode = it.filter { c -> c.isDigit() }.take(6); error = null },
                                label = { Text(strings.text(R.string.flow_sms_code)) },
                                singleLine = true,
                                enabled = !busy,
                                keyboardOptions = KeyboardOptions(
                                    keyboardType = KeyboardType.Number,
                                    imeAction = ImeAction.Done,
                                ),
                                modifier = Modifier.weight(1f),
                            )
                            OutlinedButton(
                                onClick = { sendPhoneCode() },
                                enabled = !codeBusyPhone && phoneCooldown <= 0 && authPhoneValid(phone),
                                modifier = Modifier.height(56.dp).align(Alignment.CenterVertically),
                            ) {
                                if (codeBusyPhone) {
                                    BusyMark(modifier = Modifier.size(18.dp))
                                } else {
                                    Text(if (phoneCooldown > 0) "${phoneCooldown}s" else strings.text(R.string.flow_request_code))
                                }
                            }
                        }
                        if (codeMsgPhone != null) {
                            Text(
                                codeMsgPhone ?: "",
                                style = MaterialTheme.typography.bodySmall,
                                color = if (codeErrPhone) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.fillMaxWidth().padding(top = 6.dp),
                            )
                        }
                    }
                    RegStep.Email -> {
                        OutlinedTextField(
                            value = email,
                            onValueChange = { v ->
                                email = v
                                emailTouched = true
                                error = null
                                codeMsgEmail = null
                            },
                            label = { Text(strings.text(R.string.flow_email)) },
                            singleLine = true,
                            enabled = !busy,
                            isError = email.isNotBlank() && !authEmailValid(email),
                            supportingText = {
                                if (email.isNotBlank() && !authEmailValid(email)) Text(strings.text(R.string.ui_email_required))
                            },
                            keyboardOptions = KeyboardOptions(
                                keyboardType = KeyboardType.Email,
                                imeAction = ImeAction.Done,
                            ),
                            modifier = Modifier.fillMaxWidth().padding(top = 8.dp),
                        )
                    }
                    RegStep.EmailCode -> {
                        Row(
                            modifier = Modifier.fillMaxWidth().padding(top = 8.dp),
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                        ) {
                            OutlinedTextField(
                                value = emailCode,
                                onValueChange = { emailCode = it.filter { c -> c.isDigit() }.take(6); error = null },
                                label = { Text(strings.text(R.string.flow_email_code)) },
                                singleLine = true,
                                enabled = !busy,
                                keyboardOptions = KeyboardOptions(
                                    keyboardType = KeyboardType.Number,
                                    imeAction = ImeAction.Done,
                                ),
                                modifier = Modifier.weight(1f),
                            )
                            OutlinedButton(
                                onClick = { sendEmailCode() },
                                enabled = !codeBusyEmail && emailCooldown <= 0 && authEmailValid(email),
                                modifier = Modifier.height(56.dp).align(Alignment.CenterVertically),
                            ) {
                                if (codeBusyEmail) {
                                    BusyMark(modifier = Modifier.size(18.dp))
                                } else {
                                    Text(if (emailCooldown > 0) "${emailCooldown}s" else strings.text(R.string.flow_request_code))
                                }
                            }
                        }
                        if (codeMsgEmail != null) {
                            Text(
                                codeMsgEmail ?: "",
                                style = MaterialTheme.typography.bodySmall,
                                color = if (codeErrEmail) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.fillMaxWidth().padding(top = 6.dp),
                            )
                        }
                    }
                    RegStep.Password -> {
                        OutlinedTextField(
                            value = password,
                            onValueChange = { password = it; error = null },
                            label = { Text(strings.text(R.string.flow_new_password_minimum)) },
                            singleLine = true,
                            enabled = !busy,
                            visualTransformation = PasswordVisualTransformation(),
                            keyboardOptions = KeyboardOptions(
                                keyboardType = KeyboardType.Password,
                                imeAction = ImeAction.Done,
                            ),
                            modifier = Modifier.fillMaxWidth().padding(top = 8.dp),
                        )
                        LegalConsentRow(legalAccepted, { legalAccepted = it }, age14 = true)
                    }
                }

                if (error != null) {
                    Text(
                        error ?: "",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.error,
                        modifier = Modifier.fillMaxWidth().padding(top = 10.dp),
                    )
                }

                Button(
                    onClick = {
                        if (curStep == RegStep.Password) submit() else goto(step + 1)
                    },
                    enabled = stepNext,
                    modifier = Modifier.fillMaxWidth().padding(top = 20.dp, bottom = 24.dp).height(48.dp),
                ) {
                    when {
                        busy -> BusyMark(modifier = Modifier.size(20.dp), tint = MaterialTheme.colorScheme.onPrimary)
                        curStep == RegStep.Password -> Text(strings.text(R.string.flow_register_then_signin))
                        else -> Text(strings.text(R.string.ui_next))
                    }
                }

                if (qqOn) {
                    Row(
                        modifier = Modifier.fillMaxWidth().padding(bottom = 16.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Column(Modifier.weight(1f)) {
                            Text(
                                if (qqRequired) strings.text(R.string.flow_qq_required) else strings.text(R.string.flow_qq_optional),
                                style = MaterialTheme.typography.bodyMedium,
                            )
                            Text(
                                if (qqTicket.isNotBlank()) strings.text(R.string.flow_qq_authorized) else strings.text(R.string.flow_qq_signup),
                                style = MaterialTheme.typography.bodySmall,
                                color = if (qqTicket.isNotBlank()) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                        if (qqTicket.isBlank()) {
                            OutlinedButton(onClick = { showQq = true }) { Text("去授权") }
                        } else {
                            TextButton(onClick = { showQq = true }) { Text(strings.text(R.string.flow_qq_reauthorize)) }
                        }
                    }
                }
            }
        }
    }

    if (showQq) {
        QqAuthDialog(
            mode = "register",
            onTicket = { ticket ->
                qqTicket = ticket
                showQq = false
                error = null
            },
            onWebCookie = {},
            onDismiss = { showQq = false },
        )
    }
}
