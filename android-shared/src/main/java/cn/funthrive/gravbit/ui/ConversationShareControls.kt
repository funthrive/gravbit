package cn.funthrive.gravbit.ui

import cn.funthrive.gravbit.R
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
    val strings = interfaceStrings()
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
        val clip = ClipData.newPlainText(strings.text(R.string.advanced_share_session_link), link.url)
        if (Build.VERSION.SDK_INT >= 33) {
            clip.description.extras = PersistableBundle().apply {
                putBoolean(ClipDescription.EXTRA_IS_SENSITIVE, true)
            }
        }
        val clipboard = context.getSystemService(ClipboardManager::class.java) ?: return
        clipboard.setPrimaryClip(clip)
        GravitToast.show(strings.text(R.string.advanced_share_session_link_copied))
    }

    fun loadShares() {
        val cookie = currentShareCookie(ownerId) ?: run {
            listError = strings.text(R.string.advanced_share_auth_expired)
            return
        }
        loading = true
        listError = null
        scope.launch {
            try {
                when (val result = withContext(Dispatchers.IO) { ConversationShares.list(cookie) }) {
                    is Api.Result.Ok -> shares = result.data
                    is Api.Result.Err -> listError = shareRequestError(strings, result)
                }
            } finally {
                loading = false
            }
        }
    }

    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
        if (currentLink != null) {
            TextButton(enabled = enabled, onClick = { copyLink(currentLink) }) { Text(strings.text(R.string.surface_invite_copy_link)) }
        }
        TextButton(enabled = enabled, onClick = {
            showManager = true
            if (!loading) loadShares()
        }) { Text(strings.text(R.string.advanced_share_manage)) }
    }

    if (showManager) {
        AlertDialog(
            onDismissRequest = { showManager = false },
            title = { Text(strings.text(R.string.advanced_share_manage_sessions)) },
            text = {
                Column(
                    Modifier.heightIn(max = 360.dp).verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    when {
                        loading -> Text(strings.text(R.string.chat_share_in_progress))
                        listError != null -> Text(listError.orEmpty())
                        shares.isEmpty() -> Text(strings.text(R.string.advanced_share_empty))
                    }
                    if (!loading && listError == null) {
                        shares.forEach { item ->
                            Text(item.question, maxLines = 2, overflow = TextOverflow.Ellipsis)
                            Text(
                                strings.text(R.string.advanced_share_dates, shareDate(item.createdAtMs), shareDate(item.link.expiresAtMs)),
                                style = MaterialTheme.typography.labelMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                            Row {
                                TextButton(onClick = { copyLink(item.link) }) { Text(strings.text(R.string.surface_invite_copy_link)) }
                                TextButton(onClick = {
                                    revokeError = null
                                    confirmRevoke = item
                                }) { Text(strings.text(R.string.advanced_share_revoke)) }
                            }
                        }
                    }
                }
            },
            confirmButton = { TextButton(onClick = { showManager = false }) { Text(strings.text(R.string.advanced_share_done)) } },
            dismissButton = {
                TextButton(enabled = !loading, onClick = { loadShares() }) { Text(strings.text(R.string.surface_refresh)) }
            },
        )
    }

    confirmRevoke?.let { item ->
        AlertDialog(
            onDismissRequest = { if (!revoking) confirmRevoke = null },
            title = { Text(strings.text(R.string.advanced_share_revoke_session)) },
            text = {
                Text(revokeError ?: strings.text(R.string.advanced_share_revoke_warning))
            },
            confirmButton = {
                TextButton(enabled = !revoking, onClick = {
                    val cookie = currentShareCookie(ownerId)
                    if (cookie == null) {
                        revokeError = strings.text(R.string.advanced_share_auth_expired)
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
                                    GravitToast.show(strings.text(R.string.advanced_share_revoked))
                                }
                                is Api.Result.Err -> revokeError = shareRequestError(strings, result)
                            }
                        } finally {
                            revoking = false
                        }
                    }
                }) { Text(if (revoking) strings.text(R.string.advanced_share_revoking) else strings.text(R.string.advanced_share_confirm_revoke)) }
            },
            dismissButton = {
                TextButton(enabled = !revoking, onClick = { confirmRevoke = null }) { Text(strings.text(R.string.ui_cancel)) }
            },
        )
    }
}

internal fun currentShareCookie(ownerId: String): String? =
    Http.authCookie?.takeIf { !ByokStore.isByok && Session.me?.id == ownerId && Session.cookies.hasSession() }

internal fun shareDate(epochMs: Long): String =
    DateFormat.getDateTimeInstance(DateFormat.SHORT, DateFormat.SHORT).format(Date(epochMs))

internal fun shareRequestError(strings: InterfaceStrings, error: Api.Result.Err): String = when (error.status) {
    400 -> strings.text(R.string.advanced_share_invalid_data)
    401, 403 -> strings.text(R.string.advanced_share_sign_in)
    404, 410 -> strings.text(R.string.advanced_share_expired_refresh)
    413 -> strings.text(R.string.advanced_share_too_long)
    429 -> strings.text(R.string.advanced_share_rate)
    else -> strings.text(R.string.advanced_share_failed)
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
