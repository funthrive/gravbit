package cn.funthrive.gravbit.ui

import cn.funthrive.gravbit.R
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import cn.funthrive.gravbit.net.Api
import cn.funthrive.gravbit.ui.icons.IconLine
import cn.funthrive.gravbit.ui.theme.gravbitCardBg
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.isActive
import cn.funthrive.gravbit.data.LocalHistoryExport

/**
 * 数据控制子页（R6-9 自拟版，统括批准按官方设置行惯例）：
 * 页标题+行式；删除我的数据=confirm:'DELETE'；注销账号走 #304 报价弹窗（余额无需清零，正式余额原路退款）。
 * 危险项红字+确认弹层；成功后登出回登录页（服务器已清，本地会话库 deleteMyData 语义随服务端）。
 */
@Composable
fun DataControlsScreen() {
    val strings = interfaceStrings()
        val ctx = LocalContext.current
    var confirmData by remember { mutableStateOf(false) }
    var confirmAccount by remember { mutableStateOf(false) }
    var deleteFailed by remember { mutableStateOf(false) }
    var busy by remember { mutableStateOf(false) }
    val scope = remember { CoroutineScope(Dispatchers.Main) }

    val standalone = cn.funthrive.gravbit.data.ByokStore.isByok
    val english = interfaceIsEnglish()
    val exportScope = rememberCoroutineScope()
    val localSessions = cn.funthrive.gravbit.chat.AppChat.sessions.filter { it.messages.isNotEmpty() }
    var confirmExport by remember { mutableStateOf(false) }

    fun exportHistory(confirmed: Boolean) {
        val sessionsAtTap = cn.funthrive.gravbit.chat.AppChat.sessions.filter { !standalone || it.messages.isNotEmpty() }
        if (standalone && !LocalHistoryExport.canExport(sessionsAtTap.size, confirmed, exportScope.isActive)) return
        busy = true
        exportScope.launch {
            val f = kotlinx.coroutines.withContext(Dispatchers.IO) {
                runCatching {
                    cn.funthrive.gravbit.chat.HistoryArchive.exportZip(
                        java.io.File(ctx.cacheDir, "exports"),
                        sessionsAtTap,
                    )
                }
            }.getOrNull()
            busy = false
            if (f != null && LocalHistoryExport.canOpenShare(true, isActive)) {
                try {
                    val share = android.content.Intent(android.content.Intent.ACTION_SEND).apply {
                        type = "application/zip"
                        putExtra(android.content.Intent.EXTRA_STREAM, androidx.core.content.FileProvider.getUriForFile(ctx, ctx.packageName + ".camerafile", f))
                        addFlags(android.content.Intent.FLAG_GRANT_READ_URI_PERMISSION)
                    }
                    ctx.startActivity(android.content.Intent.createChooser(share, if (english) "Export local history" else "导出本机历史"))
                } catch (_: Exception) {
                    GravitToast.show(if (english) "Could not export history" else "导出历史失败")
                }
            } else GravitToast.show(if (english) "Could not export history" else "导出历史失败")
        }
    }

    Scaffold { padding ->
        Column(
            modifier = Modifier.fillMaxSize().padding(padding).verticalScroll(rememberScrollState()).padding(horizontal = 16.dp),
        ) {
            Box(Modifier.fillMaxWidth().padding(vertical = 6.dp)) {
                Surface(
                    onClick = { Session.navigateBack(Screen.Settings) },
                    shape = CircleShape,
                    color = gravbitCardBg(),
                    modifier = Modifier.align(Alignment.CenterStart).size(40.dp),
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        IconLine.IcChevronLeft(Modifier.size(20.dp), color = MaterialTheme.colorScheme.onSurface)
                    }
                }
                Text(if (standalone && english) "Local data controls" else "数据控制", fontSize = 20.sp, fontWeight = FontWeight.SemiBold, modifier = Modifier.align(Alignment.Center))
            }
            Spacer(Modifier.height(18.dp))
            Column(
                Modifier.fillMaxWidth().background(gravbitCardBg(), RoundedCornerShape(20.dp)).padding(horizontal = 20.dp, vertical = 8.dp),
            ) {
                // R9-7 历史导入导出（官方 zip 互通，基准表 v1.1）
                if (standalone) {
                    NormalRow(if (english) "Export local history" else "导出本机历史", busy || localSessions.isEmpty()) {
                        confirmExport = true
                    }
                    if (localSessions.isEmpty()) {
                        Text(if (english) "There are no local conversations to export." else "此设备没有可导出的对话。", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                } else {
                    NormalRow("按官方格式导出历史", busy) { exportHistory(confirmed = true) }
                }
                NormalRow(if (standalone && english) "Import history (link or ZIP)" else "导入历史（链接或 ZIP）", busy) {
                    Session.navigate(Screen.ImportTutorial)
                }
                // R22：同步失败的会话（重试 3 次后挂起）手动重试入口
                val pendingSync = cn.funthrive.gravbit.net.Sync.pendingPushIds.toList()
                if (!cn.funthrive.gravbit.data.ByokStore.isByok && pendingSync.isNotEmpty()) {
                    NormalRow(strings.text(R.string.flow_sync_pending, pendingSync.size), busy) {
                        busy = true
                        scope.launch {
                            val pr = cn.funthrive.gravbit.net.Sync.pushSessions(
                                cn.funthrive.gravbit.chat.AppChat.storeForSync(), pendingSync,
                            )
                            busy = false
                            if (pr.failed.isEmpty()) GravitToast.show(strings.text(R.string.flow_sync_done, pr.pushed))
                            else GravitToast.show(strings.text(R.string.flow_sync_not_done, pr.failed.size), 2200)
                        }
                    }
                }
                // R14 双模式：BYOK 无账号，删除/注销行隐藏；导入导出两条模式均可用
                if (!cn.funthrive.gravbit.data.ByokStore.isByok) {
                    DangerRow(strings.text(R.string.flow_remove_my_data), busy) { confirmData = true }
                    DangerRow(strings.text(R.string.flow_delete_account), busy) { deleteFailed = false; confirmAccount = true }
                    if (deleteFailed) {
                        NormalRow(strings.text(R.string.flow_query_account_deletion), busy) { deleteFailed = false; confirmAccount = true }
                    }
                }
            }
            if (!cn.funthrive.gravbit.data.ByokStore.isByok) {
                Spacer(Modifier.height(18.dp))
                Text(
                    strings.text(R.string.flow_data_actions_info),
                    fontSize = 13.sp,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(horizontal = 4.dp),
                )
            }
        }
    }

    if (confirmExport && standalone) {
        AlertDialog(
            onDismissRequest = { confirmExport = false },
            title = { Text(if (english) "Export local history?" else "导出本机历史？") },
            text = { Text(LocalHistoryExport.disclosure(english)) },
            confirmButton = {
                TextButton(onClick = { confirmExport = false; exportHistory(confirmed = true) }) {
                    Text(if (english) "Create ZIP" else "创建 ZIP")
                }
            },
            dismissButton = {
                TextButton(onClick = { confirmExport = false }) { Text(if (english) "Cancel" else "取消") }
            },
        )
    }
    if (confirmData) {
        AlertDialog(
            onDismissRequest = { confirmData = false },
            title = { Text(strings.text(R.string.flow_remove_my_data)) },
            text = { Text(strings.text(R.string.flow_data_delete_warning)) },
            confirmButton = {
                TextButton(onClick = {
                    confirmData = false
                    busy = true
                    scope.launch {
                        // 先停同步并等在途请求结束；再删服务端+本地；余额/账号/登录态保留
                        kotlinx.coroutines.withContext(Dispatchers.IO) {
                            cn.funthrive.gravbit.net.Sync.pauseAndWait()
                        }
                        val r = kotlinx.coroutines.withContext(Dispatchers.IO) { Api.deleteMyData() }
                        busy = false
                        when (r) {
                            is Api.Result.Ok -> {
                                cn.funthrive.gravbit.net.Sync.reset()
                                cn.funthrive.gravbit.chat.AppChat.deleteAllLocal()
                                cn.funthrive.gravbit.net.Sync.onLogin()
                                cn.funthrive.gravbit.chat.AppChat.syncImmediately()
                                GravitToast.show(strings.text(R.string.flow_server_device_data_deleted))
                            }
                            is Api.Result.Err -> {
                                cn.funthrive.gravbit.net.Sync.onLogin()
                                if (r.status == 401) Session.handleAuthExpired() else GravitToast.show((r.message).take(40))
                            }
                        }
                    }
                }) { Text(strings.text(R.string.ui_delete), color = MaterialTheme.colorScheme.error) }
            },
            dismissButton = { TextButton(onClick = { confirmData = false }) { Text(strings.text(R.string.ui_cancel)) } },
        )
    }
    if (confirmAccount) {
        // #304：与账户页共用报价驱动弹窗（余额无需清零，正式余额原路退款）
        val deletionUid = remember { Session.me?.id }
        DeleteAccountConfirmDialog(
            onDismiss = { confirmAccount = false },
            onError = { msg -> deleteFailed = true; GravitToast.show(msg.take(60), 2600) },
            onDeleted = { Session.completeAccountDeletion(deletionUid) },
        )
    }
}

@Composable
private fun NormalRow(label: String, busy: Boolean, onClick: () -> Unit) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier.fillMaxWidth().height(56.dp).clickable(enabled = !busy) { onClick() },
    ) {
        Text(label, fontSize = 16.sp, color = MaterialTheme.colorScheme.onSurface, modifier = Modifier.weight(1f))
        Text("›", fontSize = 17.sp, color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.5f))
    }
}

@Composable
private fun DangerRow(label: String, busy: Boolean, onClick: () -> Unit) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier.fillMaxWidth().height(56.dp).clickable(enabled = !busy) { onClick() },
    ) {
        Text(label, fontSize = 16.sp, color = MaterialTheme.colorScheme.error, modifier = Modifier.weight(1f))
        Text("›", fontSize = 17.sp, color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.5f))
    }
}
