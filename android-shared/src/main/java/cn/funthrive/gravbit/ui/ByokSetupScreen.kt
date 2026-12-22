package cn.funthrive.gravbit.ui

import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import cn.funthrive.gravbit.R
import cn.funthrive.gravbit.data.ByokStore
import cn.funthrive.gravbit.data.ByokSetupAction
import cn.funthrive.gravbit.data.byokSetupAction

/**
 * BYOK 配置页（契约 §5.3）：Key 仅存本设备明示 + 免责句；进入后聊天直连官方。
 */
@Composable
fun ByokSetupScreen() {
    val english = interfaceIsEnglish()
    val strings = interfaceStrings()
    val focus = LocalFocusManager.current
    var key by remember { mutableStateOf("") }
    var error by remember { mutableStateOf(false) }
    val action = byokSetupAction(Session.byokOpening, key.isNotBlank(), ByokStore.hasKey)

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
            modifier = Modifier.width(170.dp),
        )
        InterfaceLanguageMenu()
        Text(
            strings.text(R.string.ui_byok_title),
            style = MaterialTheme.typography.titleLarge,
            color = MaterialTheme.colorScheme.primary,
            modifier = Modifier.padding(top = 8.dp, bottom = 4.dp),
        )
        OutlinedTextField(
            value = key,
            onValueChange = { key = it.trim(); error = false },
            label = { Text(strings.text(R.string.ui_byok_key)) },
            singleLine = true,
            visualTransformation = PasswordVisualTransformation(),
            keyboardOptions = KeyboardOptions(
                keyboardType = KeyboardType.Ascii,
                imeAction = ImeAction.Done,
            ),
            keyboardActions = KeyboardActions(onDone = { focus.clearFocus() }),
            modifier = Modifier.fillMaxWidth(),
        )
        if (Session.byokOpenFailed && !error) {
            Text(if (english) "Could not open local history. Try again." else "未能打开本地历史，请重试。", color = MaterialTheme.colorScheme.error)
        }
        if (error) {
            Text(
                if (english) "Could not save the key on this device. Check available storage and try again." else "无法在此设备保存 Key。请检查剩余空间后重试。",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.error,
                modifier = Modifier.fillMaxWidth().padding(top = 10.dp),
            )
        }
        Button(
            onClick = {
                when (action) {
                    ByokSetupAction.WAIT, ByokSetupAction.ENTER_KEY -> return@Button
                    ByokSetupAction.OPEN_SAVED -> Session.enterByokMode()
                    ByokSetupAction.SAVE_AND_OPEN -> {
                        try {
                            ByokStore.enter(key)
                        } catch (_: java.io.IOException) {
                            error = true
                            return@Button
                        }
                        key = ""
                        BalanceCaps.invalidateByokBalance()
                        Session.enterByokMode()
                    }
                }
            },
            enabled = action == ByokSetupAction.OPEN_SAVED || action == ByokSetupAction.SAVE_AND_OPEN,
            modifier = Modifier
                .fillMaxWidth()
                .padding(top = 20.dp)
                .height(48.dp),
        ) {
            Text(when (action) {
                ByokSetupAction.WAIT -> if (english) "Opening local chat…" else "正在打开本地聊天…"
                ByokSetupAction.OPEN_SAVED -> if (english) "Open with saved key" else "使用已保存的 Key 打开"
                else -> if (english) "Save and open chat" else "保存并进入聊天"
            })
        }
        if (!ByokStore.hasKey && key.isBlank()) {
            androidx.compose.material3.OutlinedButton(
                onClick = {
                    ByokStore.openHistory()
                    Session.enterByokMode()
                },
                modifier = Modifier.fillMaxWidth().padding(top = 10.dp),
                enabled = !Session.byokOpening,
            ) {
                Text(if (english) "View or import chats without a key" else "免密钥查看或导入历史")
            }
        }
        if (!cn.funthrive.gravbit.BuildConfig.STANDALONE && !ByokStore.isByok) {
            androidx.compose.material3.TextButton(onClick = { Session.navigateBack(Screen.Login) }) {
                Text(strings.text(R.string.ui_byok_back))
            }
        }
        Text(
            if (english) "Your key stays on this device and goes to DeepSeek for requests. Provider charges apply."
            else "密钥保存在本机，对话直连 DeepSeek，费用由其结算。",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(top = 14.dp, bottom = 16.dp),
        )
    }
}
