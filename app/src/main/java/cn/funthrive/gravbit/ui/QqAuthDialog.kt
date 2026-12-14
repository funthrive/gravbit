package cn.funthrive.gravbit.ui

import android.annotation.SuppressLint
import android.net.Uri
import android.webkit.CookieManager
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import cn.funthrive.gravbit.net.Http

/**
 * QQ OAuth 容器：打开 /oauth/qq/start?mode=register|login。
 * register 回调 /register?qq_ticket=... 时提取 ticket；login 回调从 WebView Cookie 提取 cb_sess。
 */
@SuppressLint("SetJavaScriptEnabled")
@Composable
fun QqAuthDialog(
    mode: String,
    onTicket: (String) -> Unit,
    onWebCookie: (String) -> Unit,
    onDismiss: () -> Unit,
) {
    var webView by remember { mutableStateOf<WebView?>(null) }
    var delivered by remember { mutableStateOf(false) }

    fun handleUrl(url: String): Boolean {
        val uri = runCatching { Uri.parse(url) }.getOrNull() ?: return false
        val ticket = uri.getQueryParameter("qq_ticket")
        if (!ticket.isNullOrBlank() && !delivered) {
            delivered = true
            onTicket(ticket)
            return true
        }
        return false
    }

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false),
    ) {
        Surface(
            shape = RoundedCornerShape(20.dp),
            color = MaterialTheme.colorScheme.surface,
            modifier = Modifier.fillMaxWidth().fillMaxHeight(0.86f).padding(12.dp),
        ) {
            Column(Modifier.fillMaxSize()) {
                Row(
                    modifier = Modifier.fillMaxWidth().padding(start = 16.dp, end = 6.dp, top = 6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text("QQ 授权", style = MaterialTheme.typography.titleMedium)
                    androidx.compose.foundation.layout.Spacer(Modifier.weight(1f))
                    TextButton(onClick = onDismiss) { Text("关闭") }
                }
                AndroidView(
                    modifier = Modifier.fillMaxSize(),
                    factory = { ctx ->
                        WebView(ctx).apply {
                            webView = this
                            settings.javaScriptEnabled = true
                            settings.domStorageEnabled = true
                            settings.userAgentString = settings.userAgentString + " GravbitAndroid/1.3.3"
                            CookieManager.getInstance().setAcceptCookie(true)
                            webViewClient = object : WebViewClient() {
                                override fun shouldOverrideUrlLoading(view: WebView?, url: String?): Boolean {
                                    val u = url ?: return false
                                    if (handleUrl(u)) {
                                        view?.stopLoading()
                                        return true
                                    }
                                    return false
                                }

                                override fun onPageStarted(view: WebView?, url: String?, favicon: android.graphics.Bitmap?) {
                                    super.onPageStarted(view, url, favicon)
                                    val u = url ?: return
                                    if (handleUrl(u)) {
                                        view?.stopLoading()
                                    }
                                }

                                override fun onPageFinished(view: WebView?, url: String?) {
                                    super.onPageFinished(view, url)
                                    if (mode == "login" && !delivered) {
                                        val cookie = CookieManager.getInstance().getCookie(Http.BASE)
                                        if (!cookie.isNullOrBlank() && cookie.contains("cb_sess=")) {
                                            delivered = true
                                            onWebCookie(cookie)
                                        }
                                    }
                                }
                            }
                            loadUrl(Http.BASE + "/oauth/qq/start?mode=" + mode)
                        }
                    },
                )
            }
        }
    }

    DisposableEffect(Unit) {
        onDispose {
            runCatching { webView?.stopLoading() }
            runCatching { webView?.destroy() }
            webView = null
        }
    }
}
