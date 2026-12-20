package cn.funthrive.gravbit.ui

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Spacer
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
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.ui.unit.sp
import androidx.compose.foundation.clickable
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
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
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import cn.funthrive.gravbit.R
import cn.funthrive.gravbit.net.Api
import cn.funthrive.gravbit.net.Config
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * 统一认证登录页：#286② 一页一项渐进式——先账号，下一步后密码（Google 登录式）。
 * 邮箱/手机号 identifier 按 config.auth.login 渲染；QQ 按 config 显示。
 */
@Composable
fun LoginScreen() {
    val strings = interfaceStrings()
    val focus = LocalFocusManager.current
    val scope = rememberCoroutineScope()
    val auth = Config.auth
    val emailOn = auth.loginEmail.available
    val phoneOn = auth.loginPhoneAvailable
    val qqOn = auth.loginQq.available
    val identifierOn = emailOn || phoneOn

    var step by rememberSaveable { mutableIntStateOf(1) }
    var identifier by rememberSaveable { mutableStateOf("") }
    var password by rememberSaveable { mutableStateOf("") }
    var busy by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    var showQq by remember { mutableStateOf(false) }
    var qqMsg by remember { mutableStateOf<String?>(null) }
    val legalContext = androidx.compose.ui.platform.LocalContext.current
    var legalAccepted by rememberSaveable { mutableStateOf(LegalConsent.accepted(legalContext)) }

    val identifierOk = when {
        !identifierOn -> false
        emailOn && phoneOn -> if (authIdentifierIsPhone(identifier)) authPhoneValid(identifier) else authEmailValid(identifier)
        phoneOn -> authPhoneValid(identifier)
        else -> authEmailValid(identifier)
    }
    val canSubmit = !busy && identifierOn && identifierOk && password.length >= 8

    fun submit() {
        if (!canSubmit) return
        if (!legalAccepted) { error = strings.text(R.string.ui_subscribe_legal); return }
        focus.clearFocus()
        busy = true
        error = null
        scope.launch {
            val r = withContext(Dispatchers.IO) { Api.login(identifier.trim(), password) }
            busy = false
            when (r) {
                is Api.Result.Ok -> {
                    // #226（互斥模式）：登录成功即物理删除本地保存的 Key（设备上从此没有 key）
                    if (cn.funthrive.gravbit.data.ByokStore.hasKey) {
                        cn.funthrive.gravbit.data.ByokStore.exit()
                        GravitToast.show(strings.text(R.string.ui_byok_key_cleared))
                    }
                    LegalConsent.accept(legalContext)
                    Session.onLoginSuccess()
                }
                is Api.Result.Err -> error = authErrorText(strings, r.code, r.message)
            }
        }
    }

    LaunchedEffect(Unit) {
        Config.load()
    }

    BackHandler(enabled = step == 2) { step = 1; error = null }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .systemBarsPadding()
            .imePadding()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 28.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
    ) {
        Image(
            painter = painterResource(R.drawable.brand_lockup_stacked),
            contentDescription = null,
            colorFilter = brandDarkTint(),
            contentScale = ContentScale.Fit,
            modifier = Modifier.width(190.dp),
        )
        InterfaceLanguageMenu(Modifier.align(Alignment.End))
        Spacer(Modifier.height(14.dp))

        if (Session.loginNotice != null) {
            Text(
                Session.loginNotice ?: "",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.primary,
                modifier = Modifier.fillMaxWidth().padding(bottom = 12.dp),
            )
        }

        if (identifierOn) {
            if (step == 2) {
                // 已确认账号摘要（可回改）
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        identifier.trim(),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.weight(1f),
                    )
                    TextButton(onClick = { step = 1; error = null }) { Text(strings.text(R.string.ui_edit)) }
                }
                OutlinedTextField(
                    value = password,
                    onValueChange = { password = it; error = null },
                    label = { Text(strings.text(R.string.ui_password)) },
                    singleLine = true,
                    enabled = !busy,
                    visualTransformation = PasswordVisualTransformation(),
                    keyboardOptions = KeyboardOptions(
                        keyboardType = KeyboardType.Password,
                        imeAction = ImeAction.Done,
                    ),
                    keyboardActions = KeyboardActions(onDone = { submit() }),
                    modifier = Modifier.fillMaxWidth().padding(top = 12.dp),
                )
            } else {
                OutlinedTextField(
                    value = identifier,
                    onValueChange = { identifier = it; error = null; qqMsg = null },
                    label = {
                        Text(
                            when {
                                emailOn && phoneOn -> strings.text(R.string.ui_account)
                                phoneOn -> strings.text(R.string.ui_phone)
                                else -> strings.text(R.string.ui_account)
                            },
                        )
                    },
                    placeholder = {
                        Text(
                            when {
                                emailOn && phoneOn -> strings.text(R.string.ui_phone_or_email)
                                phoneOn -> strings.text(R.string.ui_china_mobile)
                                else -> strings.text(R.string.ui_phone_or_email)
                            },
                        )
                    },
                    singleLine = true,
                    enabled = !busy,
                    isError = identifier.isNotBlank() && !identifierOk,
                    supportingText = {
                        if (identifier.isNotBlank() && !identifierOk) {
                            Text(
                                when {
                                    phoneOn && emailOn -> strings.text(R.string.ui_identifier_required)
                                    phoneOn -> strings.text(R.string.ui_china_mobile_required)
                                    else -> strings.text(R.string.ui_email_required)
                                },
                            )
                        }
                    },
                    keyboardOptions = KeyboardOptions(
                        keyboardType = if (phoneOn && !emailOn) KeyboardType.Phone else KeyboardType.Email,
                        imeAction = ImeAction.Done,
                    ),
                    keyboardActions = KeyboardActions(onDone = { if (identifierOk) { step = 2; error = null } }),
                    modifier = Modifier.fillMaxWidth(),
                )
            }
        } else {
            Text(
                if (qqOn) strings.text(R.string.ui_qq_use) else strings.text(R.string.ui_signin_unavailable),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.fillMaxWidth().padding(bottom = 12.dp),
            )
        }

        if (error != null) {
            Text(
                error ?: "",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.error,
                modifier = Modifier.fillMaxWidth().padding(top = 10.dp),
            )
        }

        if (step == 2 && identifierOn) {
            LegalConsentRow(legalAccepted, { legalAccepted = it })
            // #226：登录前知情提示——本地存有 Key 时，登录账号会物理删除它（互斥模式）
            if (cn.funthrive.gravbit.data.ByokStore.hasKey) {
                Text(
                    strings.text(R.string.ui_byok_signin_clears),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.error,
                    modifier = Modifier.fillMaxWidth().padding(top = 10.dp),
                )
            }
        }

        if (identifierOn) {
            if (step == 2) {
                Button(
                    onClick = { submit() },
                    enabled = canSubmit,
                    modifier = Modifier.fillMaxWidth().padding(top = 20.dp).height(48.dp),
                ) {
                    if (busy) {
                        BusyMark(modifier = Modifier.size(20.dp), tint = MaterialTheme.colorScheme.onPrimary)
                    } else {
                        Text(strings.text(R.string.ui_sign_in))
                    }
                }
            } else {
                Button(
                    onClick = { if (identifierOk) { focus.clearFocus(); step = 2; error = null } },
                    enabled = identifierOk,
                    modifier = Modifier.fillMaxWidth().padding(top = 20.dp).height(48.dp),
                ) {
                    Text(strings.text(R.string.ui_next))
                }
            }
        }

        if (qqOn) {
            OutlinedButton(
                onClick = { if (legalAccepted) { showQq = true; error = null } else error = strings.text(R.string.ui_subscribe_legal) },
                enabled = !busy,
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = if (step == 2) 10.dp else 8.dp)
                    .height(48.dp),
            ) { Text(strings.text(R.string.ui_qq_sign_in)) }
        }

        if (qqMsg != null) {
            Text(
                qqMsg ?: "",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.error,
                modifier = Modifier.fillMaxWidth().padding(top = 8.dp),
            )
        }

        // 链接行：账号步=注册/自带 Key；密码步=忘记密码/申诉（输入密码场景才是找回场景）
        if (step == 2) {
            Row(
                modifier = Modifier.fillMaxWidth().padding(top = 10.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    if (emailOn) {
                        AuthLink(strings.text(R.string.ui_forgot_password)) { Session.navigate(Screen.ForgotReset) }
                        Text("·", fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    AuthLink(strings.text(R.string.ui_password_appeal)) {
                        runCatching {
                            legalContext.startActivity(
                                android.content.Intent(
                                    android.content.Intent.ACTION_VIEW,
                                    android.net.Uri.parse(cn.funthrive.gravbit.net.Http.BASE + "/appeal"),
                                )
                            )
                        }.onFailure { GravitToast.show(strings.text(R.string.ui_browser_unavailable)) }
                    }
                }
                TextButton(onClick = { step = 1; error = null }) { Text(strings.text(R.string.ui_back)) }
            }
        } else {
            Row(
                modifier = Modifier.fillMaxWidth().padding(top = 10.dp),
                horizontalArrangement = Arrangement.Center,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                AuthLink(strings.text(R.string.ui_register)) { Session.navigate(Screen.Register) }
                if (Config.byokEnabled) {
                    Text("·", fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    AuthLink(strings.text(R.string.ui_byok)) { Session.navigate(Screen.ByokSetup) }
                }
            }
        }
    }

    if (showQq) {
        QqAuthDialog(
            mode = "login",
            onTicket = { ticket ->
                // 后端同时下发 qq_ticket 的登录回调：当前契约没有 ticket 换会话端点，保留提示。
                qqMsg = strings.text(R.string.ui_qq_authorized)
                showQq = false
                android.util.Log.d("GravbitAuth", "qq login ticket len=${ticket.length}")
            },
            onWebCookie = { cookie ->
                if (cookie.contains("cb_sess=")) {
                    cn.funthrive.gravbit.net.Http.onSetCookie?.invoke(cookie)
                    LegalConsent.accept(legalContext)
                    showQq = false
                    Session.onLoginSuccess()
                } else {
                    qqMsg = strings.text(R.string.ui_qq_incomplete)
                }
            },
            onDismiss = { showQq = false },
        )
    }
}

@Composable
private fun AuthLink(label: String, onClick: () -> Unit) {
    Text(
        label,
        fontSize = 13.sp,
        color = MaterialTheme.colorScheme.primary,
        maxLines = 1,
        softWrap = false,
        modifier = Modifier
            .clickable { onClick() }
            .padding(horizontal = 6.dp, vertical = 6.dp),
    )
}
