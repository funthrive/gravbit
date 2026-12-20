package cn.funthrive.gravbit.ui

import cn.funthrive.gravbit.R
import android.content.Context
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Checkbox
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.DialogProperties
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.viewinterop.AndroidView
import androidx.compose.runtime.setValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.getValue
import androidx.compose.material3.Surface
import androidx.compose.material3.IconButton
import androidx.compose.material3.Icon
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.Icons
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.systemBarsPadding
import android.webkit.WebViewClient
import android.webkit.WebView

/** 登录/注册法律文件勾选（隐私政策第 5 节要求的注册页勾选项）。 */
object LegalConsent {
    private const val PREFS = "gravbit_legal"
    private const val KEY = "accepted_v1"

    fun accepted(context: Context): Boolean =
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getBoolean(KEY, false)

    fun accept(context: Context) {
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().putBoolean(KEY, true).apply()
    }
}


@Composable
fun LegalConsentRow(
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
    modifier: Modifier = Modifier,
    age14: Boolean = false,
) {
    val strings = interfaceStrings()
    val context = LocalContext.current
    var doc by remember { mutableStateOf<Pair<String, String>?>(null) }
    if (doc != null) {
        val d = doc!!
        LegalDocDialog(title = d.first, path = d.second) { doc = null }
    }
    Row(
        modifier = modifier.fillMaxWidth().padding(top = 8.dp),
        verticalAlignment = Alignment.Top,
    ) {
        Checkbox(
            checked = checked,
            onCheckedChange = onCheckedChange,
            modifier = Modifier.size(22.dp).padding(top = 2.dp),
        )
        Spacer(Modifier.size(4.dp))
        Column {
            Text(
                if (age14) strings.text(R.string.flow_consent_with_age)
                else strings.text(R.string.flow_consent_without_age),
                fontSize = 12.sp,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Row {
                LegalLink(strings.text(R.string.flow_user_agreement_link)) { doc = strings.text(R.string.flow_user_agreement_title) to "/terms" }
                Text("·", fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                LegalLink(strings.text(R.string.flow_privacy_policy_link)) { doc = strings.text(R.string.ui_privacy) to "/privacy" }
                Text("·", fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                LegalLink(strings.text(R.string.flow_recharge_terms_link)) { doc = strings.text(R.string.flow_recharge_terms_title) to "/recharge-terms" }
            }
        }
    }
}

@Composable
private fun LegalLink(label: String, onClick: () -> Unit) {
    Text(
        label,
        fontSize = 12.sp,
        color = MaterialTheme.colorScheme.primary,
        modifier = Modifier
            .clickable { onClick() }
            .padding(horizontal = 1.dp, vertical = 1.dp),
    )
}

@Composable
private fun LegalDocDialog(title: String, path: String, onDismiss: () -> Unit) {
    val strings = interfaceStrings()
    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false),
    ) {
        Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
            Column(Modifier.fillMaxSize().systemBarsPadding()) {
                Row(
                    Modifier.fillMaxWidth().padding(start = 16.dp, end = 6.dp, top = 6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(title, style = MaterialTheme.typography.titleMedium)
                    Spacer(Modifier.weight(1f))
                    IconButton(onClick = onDismiss) {
                        Icon(Icons.Filled.Close, contentDescription = strings.text(R.string.chat_close), tint = MaterialTheme.colorScheme.onSurface)
                    }
                }
                AndroidView(
                    factory = { ctx ->
                        WebView(ctx).apply {
                            settings.javaScriptEnabled = false
                            settings.domStorageEnabled = false
                            settings.allowFileAccess = false
                            settings.allowContentAccess = false
                            webViewClient = WebViewClient()
                            loadDataWithBaseURL(null, "<meta charset=utf-8><p>Gravbit BYOK 使用本机保存的 API Key，直接连接 DeepSeek。</p>", "text/html", "UTF-8", null)
                        }
                    },
                    modifier = Modifier.fillMaxWidth().weight(1f),
                )
            }
        }
    }
}
