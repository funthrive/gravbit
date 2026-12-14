package cn.funthrive.gravbit.ui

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

/**
 * 数据控制子页（R6-9 自拟版，统括批准按官方设置行惯例）：
 * 页标题+行式；删除我的数据=confirm:'DELETE'；注销账号走 #304 报价弹窗（余额无需清零，正式余额原路退款）。
 * 危险项红字+确认弹层；成功后登出回登录页（服务器已清，本地会话库 deleteMyData 语义随服务端）。
 */
@Composable
fun DataControlsScreen() {
        val ctx = LocalContext.current
    var confirmData by remember { mutableStateOf(false) }
    var confirmAccount by remember { mutableStateOf(false) }
    var deleteFailed by remember { mutableStateOf(false) }
    var busy by remember { mutableStateOf(false) }
    val scope = remember { CoroutineScope(Dispatchers.Main) }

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
                Text("数据控制", fontSize = 20.sp, fontWeight = FontWeight.SemiBold, modifier = Modifier.align(Alignment.Center))
            }
            Spacer(Modifier.height(18.dp))
            Column(
                Modifier.fillMaxWidth().background(gravbitCardBg(), RoundedCornerShape(20.dp)).padding(horizontal = 20.dp, vertical = 8.dp),
            ) {
                // R9-7 历史导入导出（官方 zip 互通，基准表 v1.1）
                val importLauncher = androidx.activity.compose.rememberLauncherForActivityResult(
                    androidx.activity.result.contract.ActivityResultContracts.OpenDocument()
                ) { uri ->
                    if (uri != null) {
                        busy = true
                        scope.launch {
                            val r = kotlinx.coroutines.withContext(Dispatchers.IO) {
                                runCatching {
                                    ctx.contentResolver.openInputStream(uri)?.use { ins ->
                                        cn.funthrive.gravbit.chat.HistoryArchive.importZip(ins, cn.funthrive.gravbit.chat.AppChat.storeForSync())
                                    }
                                }
                            }
                            busy = false
                            r.getOrNull()?.let { res ->
                                cn.funthrive.gravbit.chat.AppChat.reloadSessions()
                                GravitToast.show(
                                    "新增 " + res.addedSessions + " 个会话，合并 " + res.mergedMessages + " 条消息" +
                                        if (res.skipped > 0) "，跳过 " + res.skipped + " 个" else ""
                                )
                            } ?: GravitToast.show("导入失败：格式不符")
                        }
                    }
                }
                NormalRow("按官方格式导出历史", busy) {
                    busy = true
                    scope.launch {
                        val f = kotlinx.coroutines.withContext(Dispatchers.IO) {
                            runCatching {
                                cn.funthrive.gravbit.chat.HistoryArchive.exportZip(
                                    java.io.File(ctx.cacheDir, "exports"),
                                    cn.funthrive.gravbit.chat.AppChat.sessions,
                                )
                            }
                        }.getOrNull()
                        busy = false
                        if (f != null) {
                            try {
                                val share = android.content.Intent(android.content.Intent.ACTION_SEND).apply {
                                    type = "application/zip"
                                    putExtra(android.content.Intent.EXTRA_STREAM, androidx.core.content.FileProvider.getUriForFile(ctx, ctx.packageName + ".camerafile", f))
                                    addFlags(android.content.Intent.FLAG_GRANT_READ_URI_PERMISSION)
                                }
                                ctx.startActivity(android.content.Intent.createChooser(share, "导出历史"))
                            } catch (_: Exception) {
                                GravitToast.show("导出失败")
                            }
                        } else GravitToast.show("导出失败")
                    }
                }
                NormalRow("导入历史 链接或 zip", busy) {
                    Session.navigate(Screen.ImportTutorial)
                }
                // R22：同步失败的会话（重试 3 次后挂起）手动重试入口
                val pendingSync = cn.funthrive.gravbit.net.Sync.pendingPushIds.toList()
                if (!cn.funthrive.gravbit.data.ByokStore.isByok && pendingSync.isNotEmpty()) {
                    NormalRow("同步未上传会话 " + pendingSync.size, busy) {
                        busy = true
                        scope.launch {
                            val pr = cn.funthrive.gravbit.net.Sync.pushSessions(
                                cn.funthrive.gravbit.chat.AppChat.storeForSync(), pendingSync,
                            )
                            busy = false
                            if (pr.failed.isEmpty()) GravitToast.show("已同步 " + pr.pushed + " 个会话")
                            else GravitToast.show("仍有 " + pr.failed.size + " 个未同步", 2200)
                        }
                    }
                }
                // R14 双模式：BYOK 无账号，删除/注销行隐藏；导入导出两条模式均可用
                if (!cn.funthrive.gravbit.data.ByokStore.isByok) {
                    DangerRow("删除我的数据", busy) { confirmData = true }
                    DangerRow("注销账号", busy) { deleteFailed = false; confirmAccount = true }
                    if (deleteFailed) {
                        NormalRow("重新查询注销状态", busy) { deleteFailed = false; confirmAccount = true }
                    }
                }
            }
            if (!cn.funthrive.gravbit.data.ByokStore.isByok) {
                Spacer(Modifier.height(18.dp))
                Text(
                    "删除我的数据会清除对话、附件和同步数据，已发布的分享链接会失效。注销账号时赠送余额和剩余 Flash Token 清零，充值余额按原支付渠道退回。",
                    fontSize = 13.sp,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(horizontal = 4.dp),
                )
            }
        }
    }

    if (confirmData) {
        AlertDialog(
            onDismissRequest = { confirmData = false },
            title = { Text("删除我的数据") },
            text = { Text("会话、附件和同步数据将永久删除，已发布的分享链接会失效。账户、余额和账单记录会保留。") },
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
                                GravitToast.show("已删除服务器与本地数据")
                            }
                            is Api.Result.Err -> {
                                cn.funthrive.gravbit.net.Sync.onLogin()
                                if (r.status == 401) Session.handleAuthExpired() else GravitToast.show((r.message).take(40))
                            }
                        }
                    }
                }) { Text("删除", color = MaterialTheme.colorScheme.error) }
            },
            dismissButton = { TextButton(onClick = { confirmData = false }) { Text("取消") } },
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
