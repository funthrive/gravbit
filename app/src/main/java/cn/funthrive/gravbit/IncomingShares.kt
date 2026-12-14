package cn.funthrive.gravbit

import android.content.ContentResolver
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Process
import androidx.compose.runtime.mutableStateListOf
import androidx.core.content.IntentCompat

/** 待处理的系统分享。等登录和输入框就绪后逐条消费。 */
internal object IncomingShares {
    class Share(val text: String, val files: List<Uri>, val unreadableFiles: Boolean)

    private val pending = mutableStateListOf<Share>()
    val next: Share? get() = pending.firstOrNull()

    fun receive(context: Context, intent: Intent) {
        val multiple = intent.action == Intent.ACTION_SEND_MULTIPLE
        if (!multiple && intent.action != Intent.ACTION_SEND) return

        val extraText = runCatching {
            intent.getCharSequenceExtra(Intent.EXTRA_TEXT)?.toString()?.takeIf { it.isNotBlank() }
                ?: if (multiple) {
                    intent.getCharSequenceArrayListExtra(Intent.EXTRA_TEXT)?.joinToString("\n")
                } else null
        }.getOrNull()
        val extraFiles = runCatching {
            if (multiple) {
                IntentCompat.getParcelableArrayListExtra(intent, Intent.EXTRA_STREAM, Uri::class.java)
                    .orEmpty().filterIsInstance<Uri>()
            } else {
                listOfNotNull(IntentCompat.getParcelableExtra(intent, Intent.EXTRA_STREAM, Uri::class.java))
            }
        }.getOrDefault(emptyList())
        val clip = intent.clipData
        val items = (0 until (clip?.itemCount ?: 0)).mapNotNull { clip?.getItemAt(it) }
        val text = extraText ?: items.mapNotNull { it.text?.toString()?.takeIf(String::isNotBlank) }.joinToString("\n")
        val uris = (extraFiles + items.mapNotNull { it.uri }).distinct()
        val readable = uris.filter { uri ->
            uri.scheme == ContentResolver.SCHEME_CONTENT &&
                context.checkUriPermission(uri, Process.myPid(), Process.myUid(), Intent.FLAG_GRANT_READ_URI_PERMISSION) ==
                PackageManager.PERMISSION_GRANTED
        }
        pending.add(Share(text, readable, readable.size != uris.size))
    }

    fun take(share: Share): Boolean {
        if (next !== share) return false
        pending.removeAt(0)
        return true
    }
}
