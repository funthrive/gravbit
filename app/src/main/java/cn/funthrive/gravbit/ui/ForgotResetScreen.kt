package cn.funthrive.gravbit.ui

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
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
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
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * 找回/重置密码：#285 邮箱/手机号切换（gate #284 手机端点）。
 * 发送重置码防枚举：无论账号是否存在都按已发送提示；手机码 purpose=reset_phone 独立。
 * 重置成功回登录页重新登录（服务端会使旧会话失效：sess_ver 递增）。
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ForgotResetScreen() {
    val scope = rememberCoroutineScope()

    var usePhone by rememberSaveable { mutableStateOf(false) }
    var identifier by rememberSaveable { mutableStateOf("") }
    var code by rememberSaveable { mutableStateOf("") }
    var password by rememberSaveable { mutableStateOf("") }
    var cooldown by remember { mutableIntStateOf(0) }
    var codeBusy by remember { mutableStateOf(false) }
    var codeMsg by remember { mutableStateOf<String?>(null) }
    var busy by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }

    val idValid = if (usePhone) authPhoneValid(identifier) else identifier.contains('@')
    val canSend = !codeBusy && cooldown <= 0 && idValid
    val canSubmit = !busy && idValid && code.length == 6 && password.length >= 8

    fun sendCode() {
        if (!canSend) return
        codeBusy = true
        codeMsg = null
        scope.launch {
            val r = if (usePhone) {
                withContext(Dispatchers.IO) { Api.sendPhoneResetCode(identifier) }
            } else {
                withContext(Dispatchers.IO) { Api.sendCode(identifier, "reset") }
            }
            codeBusy = false
            when (r) {
                is Api.Result.Ok -> {
                    codeMsg = "若账号存在，重置码已发送。10 分钟内有效。"
                    scope.launch {
                        for (i in r.data downTo 1) {
                            cooldown = i
                            delay(1000)
                        }
                        cooldown = 0
                    }
                }
                is Api.Result.Err ->
                    codeMsg = r.message.ifBlank { "发送失败，请稍后重试" }
            }
        }
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("找回密码") },
                navigationIcon = {
                    IconButton(onClick = { Session.navigateBack(Screen.Login) }) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "返回")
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
            // 邮箱/手机号切换（gate /reset 页同款交互）；两个选项各自整行可点
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Row(
                    modifier = Modifier
                        .selectable(selected = !usePhone, onClick = {
                            usePhone = false; error = null; codeMsg = null; cooldown = 0
                        }),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    RadioButton(selected = !usePhone, onClick = null)
                    Text("邮箱", style = MaterialTheme.typography.bodyMedium)
                }
                Row(
                    modifier = Modifier
                        .padding(start = 20.dp)
                        .selectable(selected = usePhone, onClick = {
                            usePhone = true; error = null; codeMsg = null; cooldown = 0
                        }),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    RadioButton(selected = usePhone, onClick = null)
                    Text("手机号", style = MaterialTheme.typography.bodyMedium)
                }
            }

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = 8.dp),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                OutlinedTextField(
                    value = identifier,
                    onValueChange = { identifier = it; error = null; codeMsg = null },
                    label = { Text(if (usePhone) "手机号" else "邮箱") },
                    singleLine = true,
                    enabled = !busy,
                    isError = identifier.isNotBlank() && !idValid,
                    supportingText = {
                        if (identifier.isNotBlank() && !idValid) {
                            Text(if (usePhone) "请输入 11 位大陆手机号" else "请输入有效邮箱")
                        }
                    },
                    keyboardOptions = KeyboardOptions(
                        keyboardType = if (usePhone) KeyboardType.Phone else KeyboardType.Email,
                        imeAction = ImeAction.Next,
                    ),
                    modifier = Modifier.weight(1f),
                )
                OutlinedButton(
                    onClick = { sendCode() },
                    enabled = canSend,
                    modifier = Modifier
                        .height(56.dp)
                        .align(androidx.compose.ui.Alignment.CenterVertically),
                ) {
                    if (codeBusy) {
                        BusyMark(modifier = Modifier.size(18.dp))
                    } else {
                        Text(if (cooldown > 0) "${cooldown}s" else "发送重置码")
                    }
                }
            }
            if (codeMsg != null) {
                Text(
                    codeMsg ?: "",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(top = 8.dp),
                )
            }

            OutlinedTextField(
                value = code,
                onValueChange = { code = it.filter { c -> c.isDigit() }.take(6); error = null },
                label = { Text(if (usePhone) "短信重置码 6 位数字" else "重置码 邮件中的 6 位数字") },
                singleLine = true,
                enabled = !busy,
                keyboardOptions = KeyboardOptions(
                    keyboardType = KeyboardType.Number,
                    imeAction = ImeAction.Next,
                ),
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = 12.dp),
            )
            OutlinedTextField(
                value = password,
                onValueChange = { password = it; error = null },
                label = { Text("新密码 至少 8 位") },
                singleLine = true,
                enabled = !busy,
                visualTransformation = PasswordVisualTransformation(),
                keyboardOptions = KeyboardOptions(
                    keyboardType = KeyboardType.Password,
                    imeAction = ImeAction.Done,
                ),
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = 12.dp),
            )

            if (error != null) {
                Text(
                    error ?: "",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.error,
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(top = 10.dp),
                )
            }

            Button(
                onClick = {
                    busy = true
                    error = null
                    scope.launch {
                        val r = withContext(Dispatchers.IO) {
                            Api.resetIdentifier(identifier, code, password)
                        }
                        busy = false
                        when (r) {
                            is Api.Result.Ok -> {
                                Session.loginNotice = "密码已重置，请用新密码登录"
                                Session.resetTo(Screen.Login)
                            }
                            is Api.Result.Err -> error = r.message.ifBlank { "重置失败，请检查验证码" }
                        }
                    }
                },
                enabled = canSubmit,
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = 20.dp)
                    .height(48.dp),
            ) {
                if (busy) {
                    BusyMark(modifier = Modifier.size(20.dp), tint = MaterialTheme.colorScheme.onPrimary)
                } else {
                    Text("重置密码")
                }
            }
        }
    }
}
