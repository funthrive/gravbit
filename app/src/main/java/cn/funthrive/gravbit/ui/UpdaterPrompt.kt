package cn.funthrive.gravbit.ui

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Checkbox
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.DialogProperties
import android.os.Handler
import android.os.Looper
import cn.funthrive.gravbit.net.Updater
import java.util.Locale

/** 全局更新提示：启动/回前台/红点点击均可弹，不要求先进账户页 */
object UpdaterPrompt {
    var visible by mutableStateOf(false)
        private set

    private val main = Handler(Looper.getMainLooper())

    /**
     * 主线程预热：Compose 状态必须在组合快照建立前创建。
     * 否则启动后的后台更新检查先触碰本对象，visible 会在 IO 线程的旧快照里创建，
     * 主线程组合读取时报 “Reading a state that was created after the snapshot was taken”。
     */
    fun warmUp() {
        @Suppress("UNUSED_EXPRESSION")
        visible
    }

    fun show() {
        if (!Updater.hostedUpdatesAvailable) return
        main.post {
            if (Updater.hasUpdate || Updater.downloadState != Updater.DownloadState.Idle) visible = true
        }
    }

    fun maybeShow() {
        if (!Updater.hostedUpdatesAvailable) return
        main.post {
            // #292：失败态不自动弹（红点+账户页入口保留），只有下载中/可安装/新版本才自动弹——
            // 否则下载失败后每次回前台都重复弹失败提醒。
            if (Updater.downloadState == Updater.DownloadState.Error) return@post
            if (Updater.showRedDot || Updater.downloadState != Updater.DownloadState.Idle) visible = true
        }
    }

    fun hide() { main.post { visible = false } }
}

private fun fmtBytes(n: Long): String = when {
    n < 1024L -> "$n B"
    n < 1024L * 1024L -> String.format(Locale.US, "%.1f KB", n / 1024.0)
    else -> String.format(Locale.US, "%.1f MB", n / (1024.0 * 1024.0))
}

private fun updatePercentage(bytes: Long, total: Long): String? {
    if (bytes <= 0L || total <= 0L) return null
    val percent = (bytes.toDouble() / total * 100).toInt().coerceIn(0, 100)
    return if (percent == 0) "<1%" else "$percent%"
}

private fun updatePhaseTitle(phase: Updater.DownloadPhase): String = when (phase) {
    Updater.DownloadPhase.Connecting -> "正在连接下载源"
    Updater.DownloadPhase.Waiting -> "等待继续下载"
    Updater.DownloadPhase.Transferring -> "正在下载"
    Updater.DownloadPhase.Verifying -> "正在校验更新包"
    Updater.DownloadPhase.Merging -> "正在合并增量"
}

private val Updater.DownloadPhase.showsDownloadedBytes: Boolean
    get() = this == Updater.DownloadPhase.Transferring || this == Updater.DownloadPhase.Waiting

internal fun updaterDownloadSummary(): String {
    val phase = Updater.downloadPhase
    val label = updatePhaseTitle(phase)
    val bytes = Updater.downloadedBytes
    if (!phase.showsDownloadedBytes || bytes <= 0L) return label
    val progress = updatePercentage(bytes, Updater.totalBytes) ?: fmtBytes(bytes)
    return "$label $progress"
}

@Composable
fun UpdaterDialogHost() {
    val context = LocalContext.current
    var dontRemind by remember { mutableStateOf(true) }
    LaunchedEffect(Updater.showRedDot) {
        if (Updater.showRedDot) UpdaterPrompt.maybeShow()
    }
    if (!UpdaterPrompt.visible) return
    val state = Updater.downloadState
    if (state == Updater.DownloadState.Idle && !Updater.hasUpdate) return
    val downloading = state == Updater.DownloadState.Downloading
    val ready = state == Updater.DownloadState.Ready
    val error = state == Updater.DownloadState.Error
    val version = Updater.remoteVersionName.ifBlank { Updater.pendingVersionName() }
    val phase = Updater.downloadPhase
    val title = when {
        downloading && phase == Updater.DownloadPhase.Transferring && version.isNotBlank() -> "正在下载 $version"
        downloading -> updatePhaseTitle(phase)
        ready -> "下载完成"
        error -> "更新失败"
        else -> "发现新版本 ${version.ifBlank { Updater.remoteVersionName }}"
    }
    AlertDialog(
        onDismissRequest = { if (!downloading) UpdaterPrompt.hide() },
        properties = DialogProperties(
            dismissOnBackPress = !downloading,
            dismissOnClickOutside = !downloading,
        ),
        title = { Text(title) },
        text = {
            Column {
                if (state == Updater.DownloadState.Idle) {
                    if (Updater.remoteNotes.isNotBlank()) {
                        Text(Updater.remoteNotes, style = MaterialTheme.typography.bodyMedium)
                        Spacer(Modifier.height(8.dp))
                    }
                    // #289：增量可用时显示体积对比
                    if (Updater.deltaMode && Updater.deltaPatchSize > 0L && Updater.deltaFullSize > 0L) {
                        Text(
                            "增量下载 ${fmtBytes(Updater.deltaPatchSize)}（完整包 ${fmtBytes(Updater.deltaFullSize)}）",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.primary,
                        )
                        Spacer(Modifier.height(8.dp))
                    }
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Checkbox(checked = dontRemind, onCheckedChange = { dontRemind = it })
                        Text("不再提醒", style = MaterialTheme.typography.bodyMedium)
                    }
                }
                if (downloading) {
                    val bytes = Updater.downloadedBytes
                    val total = Updater.totalBytes
                    val showBytes = phase.showsDownloadedBytes && bytes > 0L
                    val percent = if (showBytes) updatePercentage(bytes, total) else null
                    if (percent != null) {
                        LinearProgressIndicator(
                            progress = { (bytes.toDouble() / total).toFloat().coerceIn(0f, 1f) },
                            modifier = Modifier.fillMaxWidth(),
                        )
                    } else {
                        LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
                    }
                    if (showBytes) {
                        Spacer(Modifier.height(8.dp))
                        Text(
                            if (percent != null) {
                                "$percent · ${fmtBytes(bytes)} / ${fmtBytes(total)}"
                            } else {
                                "已下载 ${fmtBytes(bytes)}"
                            },
                            style = MaterialTheme.typography.bodyMedium,
                        )
                    }
                    Text(
                        "收起后继续更新",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(top = 6.dp),
                    )
                }
                if (ready) {
                    Text(
                        if (Updater.deltaMode) "增量合并完成，已校验" else "已下载并校验通过",
                        style = MaterialTheme.typography.bodyMedium,
                    )
                    if (Updater.totalBytes > 0L) {
                        Text(
                            fmtBytes(Updater.totalBytes) + " · " + version,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.padding(top = 4.dp),
                        )
                    }
                    Text(
                        "点「安装」拉起系统安装器",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(top = 6.dp),
                    )
                }
                if (error) {
                    Text(
                        Updater.downloadError.ifBlank { "下载失败，请重试" },
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.error,
                    )
                    Text(
                        "可重试下载；已完成文件不会自动安装",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(top = 6.dp),
                    )
                }
            }
        },
        confirmButton = {
            when {
                downloading -> Unit
                ready -> TextButton(
                    onClick = { Updater.installPending(context) },
                    enabled = !Updater.installStarted,
                ) { Text(if (Updater.installStarted) "安装中…" else "安装") }
                error -> TextButton(onClick = { Updater.retryDownload(context) }) { Text("重试") }
                else -> TextButton(onClick = { Updater.enqueueDownload(context) }) { Text("下载") }
            }
        },
        dismissButton = {
            when {
                downloading -> TextButton(onClick = { UpdaterPrompt.hide() }) { Text("收起") }
                ready -> TextButton(onClick = { UpdaterPrompt.hide() }) { Text("稍后") }
                error -> TextButton(onClick = { UpdaterPrompt.hide() }) { Text("关闭") }
                else -> TextButton(onClick = {
                    UpdaterPrompt.hide()
                    if (dontRemind) Updater.suppressCurrent()
                }) { Text("取消") }
            }
        },
    )
}
