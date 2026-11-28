package cn.funthrive.gravbit.ui

import android.content.ClipData
import android.content.ClipDescription
import android.content.ClipboardManager
import android.os.Build
import android.os.PersistableBundle
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import cn.funthrive.gravbit.data.ByokStore
import cn.funthrive.gravbit.net.Api
import cn.funthrive.gravbit.net.ConversationShares
import cn.funthrive.gravbit.net.Http
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.text.DateFormat
import java.util.Date

@Composable
internal fun ConversationShareControls(
    ownerId: String,
    currentLink: ConversationShares.Link?,
    enabled: Boolean,
    onLinkRevoked: (String) -> Unit,
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var showManager by remember(ownerId) { mutableStateOf(false) }
    var loading by remember(ownerId) { mutableStateOf(false) }
    var shares by remember(ownerId) { mutableStateOf<List<ConversationShares.Owned>>(emptyList()) }
    var listError by remember(ownerId) { mutableStateOf<String?>(null) }
    var confirmRevoke by remember(ownerId) { mutableStateOf<ConversationShares.Owned?>(null) }
    var revoking by remember(ownerId) { mutableStateOf(false) }
    var revokeError by remember(ownerId) { mutableStateOf<String?>(null) }

    fun copyLink(link: ConversationShares.Link) {
        val clip = ClipData.newPlainText("会话分享链接", link.url)
        if (Build.VERSION.SDK_INT >= 33) {
            clip.description.extras = PersistableBundle().apply {
                putBoolean(ClipDescription.EXTRA_IS_SENSITIVE, true)
            }
        }
        val clipboard = context.getSystemService(ClipboardManager::class.java) ?: return
        clipboard.setPrimaryClip(clip)
        GravitToast.show("已复制会话链接")
    }

    fun loadShares() {
        val cookie = currentShareCookie(ownerId) ?: run {
            listError = "登录已失效，请重新登录。"
            return
        }
        loading = true
        listError = null
        scope.launch {
            try {
                when (val result = withContext(Dispatchers.IO) { ConversationShares.list(cookie) }) {
                    is Api.Result.Ok -> shares = result.data
                    is Api.Result.Err -> listError = shareRequestError(result)
                }
            } finally {
                loading = false
            }
        }
    }

    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
        if (currentLink != null) {
            TextButton(enabled = enabled, onClick = { copyLink(currentLink) }) { Text("复制链接") }
        }
        TextButton(enabled = enabled, onClick = {
            showManager = true
            if (!loading) loadShares()
        }) { Text("管理分享") }
    }

    if (showManager) {
        AlertDialog(
            onDismissRequest = { showManager = false },
            title = { Text("管理会话分享") },
            text = {
                Column(
                    Modifier.heightIn(max = 360.dp).verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    when {
                        loading -> Text("正在读取分享…")
                        listError != null -> Text(listError.orEmpty())
                        shares.isEmpty() -> Text("暂无有效分享")
                    }
                    if (!loading && listError == null) {
                        shares.forEach { item ->
                            Text(item.question, maxLines = 2, overflow = TextOverflow.Ellipsis)
                            Text(
                                "${shareDate(item.createdAtMs)} 创建 · ${shareDate(item.link.expiresAtMs)} 到期",
                                style = MaterialTheme.typography.labelMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                            Row {
                                TextButton(onClick = { copyLink(item.link) }) { Text("复制链接") }
                                TextButton(onClick = {
                                    revokeError = null
                                    confirmRevoke = item
                                }) { Text("撤销") }
                            }
                        }
                    }
                }
            },
            confirmButton = { TextButton(onClick = { showManager = false }) { Text("完成") } },
            dismissButton = {
                TextButton(enabled = !loading, onClick = { loadShares() }) { Text("刷新") }
            },
        )
    }

    confirmRevoke?.let { item ->
        AlertDialog(
            onDismissRequest = { if (!revoking) confirmRevoke = null },
            title = { Text("撤销会话分享") },
            text = {
                Text(revokeError ?: "撤销后，已有二维码和链接立即失效。")
            },
            confirmButton = {
                TextButton(enabled = !revoking, onClick = {
                    val cookie = currentShareCookie(ownerId)
                    if (cookie == null) {
                        revokeError = "登录已失效，请重新登录。"
                        return@TextButton
                    }
                    revoking = true
                    revokeError = null
                    scope.launch {
                        try {
                            when (val result = withContext(Dispatchers.IO) {
                                ConversationShares.revoke(cookie, item.link.id)
                            }) {
                                is Api.Result.Ok -> {
                                    shares = shares.filterNot { it.link.id == item.link.id }
                                    onLinkRevoked(item.link.id)
                                    confirmRevoke = null
                                    GravitToast.show("会话分享已撤销")
                                }
                                is Api.Result.Err -> revokeError = shareRequestError(result)
                            }
                        } finally {
                            revoking = false
                        }
                    }
                }) { Text(if (revoking) "正在撤销…" else "确认撤销") }
            },
            dismissButton = {
                TextButton(enabled = !revoking, onClick = { confirmRevoke = null }) { Text("取消") }
            },
        )
    }
}

internal fun currentShareCookie(ownerId: String): String? =
    Http.authCookie?.takeIf { !ByokStore.isByok && Session.me?.id == ownerId && Session.cookies.hasSession() }

internal fun shareDate(epochMs: Long): String =
    DateFormat.getDateTimeInstance(DateFormat.SHORT, DateFormat.SHORT).format(Date(epochMs))

internal fun shareRequestError(error: Api.Result.Err): String = when (error.status) {
    400 -> "会话分享内容不符合要求。"
    401, 403 -> "请重新登录后操作。"
    404, 410 -> "分享已失效，请刷新列表。"
    413 -> "这段文字超出在线分享的长度限制。"
    429 -> "分享操作太频繁，请稍后重试。"
    else -> "暂时无法完成分享操作，请稍后重试。"
}

private val shareCodeFence = Regex("""^\s*(`{3,}|~{3,})""")

internal fun answerWithoutShareCitations(answer: String, citationCount: Int): String {
    var fence: String? = null
    return answer.lineSequence().joinToString("\n") { line ->
        val marker = shareCodeFence.find(line)?.groupValues?.get(1)
        val open = fence
        when {
            open != null -> {
                if (marker != null && marker.startsWith(open) && line.trim() == marker) fence = null
                line
            }
            marker != null -> {
                fence = marker
                line
            }
            else -> {
                val citations = shareCitationText(line, citationCount)
                val text = StringBuilder(citations.text)
                for (mark in citations.citations.asReversed()) text.delete(mark.start, mark.end)
                text.toString()
            }
        }
    }
}
