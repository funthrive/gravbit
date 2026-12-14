package cn.funthrive.gravbit.ui

import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import cn.funthrive.gravbit.chat.AppChat
import cn.funthrive.gravbit.chat.HistoryArchive
import cn.funthrive.gravbit.chat.ImportLink
import cn.funthrive.gravbit.data.FirstRun
import cn.funthrive.gravbit.ui.icons.IconLine
import cn.funthrive.gravbit.ui.theme.gravbitCardBg
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** R14：导入历史教程页（三步；链接导入 + zip 上传两路；文案三端统一） */
@Composable
fun ImportTutorialScreen() {
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    var busy by remember { mutableStateOf(false) }
    var importCount by remember { androidx.compose.runtime.mutableIntStateOf(0) }
    var linkDialog by remember { mutableStateOf(false) }
    var linkText by remember { mutableStateOf("") }

    fun finishImport(res: HistoryArchive.ImportResult) {
        scope.launch { AppChat.reloadSessions() }
        FirstRun.markImportTutorialDone(ctx)
        GravitToast.show(summarize(res))
        busy = false
        Session.navigateBack(Screen.DataControls)
        // R22：platform 模式导入完成→对变更会话一次性 push-chunk（BYOK 纯本地）
        if (!cn.funthrive.gravbit.data.ByokStore.isByok && res.changedIds.isNotEmpty()) {
            scope.launch {
                val pr = cn.funthrive.gravbit.net.Sync.pushSessions(AppChat.storeForSync(), res.changedIds)
                if (pr.failed.isEmpty()) GravitToast.show("已同步 " + pr.pushed + " 个会话")
                else GravitToast.show("同步失败 " + pr.failed.size + " 个，可在数据控制重试", 2200)
            }
        }
    }

    fun failImport(msg: String) {
        busy = false
        GravitToast.show(msg)
    }

    val zipLauncher = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) {
            busy = true
            importCount = 0
            scope.launch {
                val r = withContext(Dispatchers.IO) {
                    runCatching {
                        ctx.contentResolver.openInputStream(uri)?.use { ins ->
                            HistoryArchive.importZip(ins, AppChat.storeForSync()) { n -> scope.launch { importCount = n } }
                        }
                    }
                }
                val res = r.getOrNull()
                if (res != null) finishImport(res) else failImport("导入失败：格式不符")
            }
        }
    }

    Scaffold { padding ->
        Column(
            Modifier.fillMaxSize().padding(padding).verticalScroll(rememberScrollState()).padding(horizontal = 16.dp),
        ) {
            Box(Modifier.fillMaxWidth().padding(vertical = 6.dp)) {
                Surface(
                    onClick = { Session.navigateBack(Screen.DataControls) },
                    shape = CircleShape,
                    color = gravbitCardBg(),
                    modifier = Modifier.align(Alignment.CenterStart).size(40.dp),
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        IconLine.IcChevronLeft(Modifier.size(20.dp), color = MaterialTheme.colorScheme.onSurface)
                    }
                }
                Text("导入历史", fontSize = 20.sp, fontWeight = FontWeight.SemiBold, modifier = Modifier.align(Alignment.Center))
            }
            Text(
                "从 DeepSeek 导入历史",
                fontSize = 22.sp,
                fontWeight = FontWeight.SemiBold,
                modifier = Modifier.padding(top = 10.dp, bottom = 6.dp),
            )
            Text(
                "本地已有对话会保留，导入内容按时间自动与本地整合。",
                fontSize = 13.sp,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(bottom = 12.dp),
            )
            StepCard(
                title = "① 导出历史",
                body = "打开 DeepSeek → 设置 → 数据管理 → 导出所有历史对话 → 复制下载链接",
            )
            StepCard(
                title = "② 回到 Gravbit 导入",
                body = "回到 Gravbit → 数据管理 → 导入历史 → 粘贴链接或上传 zip",
            )
            StepCard(
                title = "③ 自动整合",
                body = "等待完成，历史按时间自动与本地整合。",
            )
            Text(
                "注：链接约 7 天过期，过期请重新导出。",
                fontSize = 12.sp,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(vertical = 8.dp),
            )
            Button(
                onClick = { linkDialog = true },
                enabled = !busy,
                modifier = Modifier.fillMaxWidth(),
            ) { Text("粘贴链接导入") }
            Spacer(Modifier.height(10.dp))
            OutlinedButton(
                onClick = { zipLauncher.launch(arrayOf("application/zip", "application/octet-stream", "*/*")) },
                enabled = !busy,
                modifier = Modifier.fillMaxWidth(),
            ) { Text("上传 zip 文件") }
            if (busy) {
                Column(Modifier.fillMaxWidth().padding(top = 16.dp)) {
                    androidx.compose.material3.LinearProgressIndicator(Modifier.fillMaxWidth())
                    Row(
                        modifier = Modifier.fillMaxWidth().padding(top = 8.dp),
                        horizontalArrangement = Arrangement.Center,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        BusyMark(Modifier.size(14.dp))
                        Spacer(Modifier.size(8.dp))
                        Text(
                            if (importCount > 0) "导入中…已处理 $importCount 项" else "导入中…",
                            fontSize = 13.sp,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
            }
            Spacer(Modifier.height(24.dp))
        }
    }

    if (linkDialog) {
        AlertDialog(
            onDismissRequest = { linkDialog = false },
            title = { Text("粘贴下载链接") },
            text = {
                Column {
                    OutlinedTextField(
                        value = linkText,
                        onValueChange = { linkText = it },
                        minLines = 2,
                        placeholder = { Text("https://…myhuaweicloud.com/…") },
                        modifier = Modifier.fillMaxWidth(),
                    )
                    Text(
                        "仅支持 DeepSeek 官方 HTTPS 导出链接。文件上限 200MB。",
                        fontSize = 12.sp,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(top = 6.dp),
                    )
                }
            },
            confirmButton = {
                TextButton(onClick = {
                    val url = linkText.trim()
                    linkDialog = false
                    if (url.isBlank()) {
                        GravitToast.show("请先粘贴链接")
                        return@TextButton
                    }
                    busy = true
                    importCount = 0
                    scope.launch {
                        val r = withContext(Dispatchers.IO) {
                            when (val dl = ImportLink.download(url)) {
                                is ImportLink.Result.Err -> dl.userMsg
                                is ImportLink.Result.Ok -> {
                                    runCatching {
                                        HistoryArchive.importZip(java.io.ByteArrayInputStream(dl.bytes), AppChat.storeForSync()) { n -> scope.launch { importCount = n } }
                                    }.fold(
                                        onSuccess = { res -> finishImport(res); null },
                                        onFailure = { "导入失败：格式不符" },
                                    )
                                }
                            }
                        }
                        if (r != null) failImport(r)
                    }
                }) { Text("导入") }
            },
            dismissButton = { TextButton(onClick = { linkDialog = false }) { Text("取消") } },
        )
    }
}

private fun summarize(res: HistoryArchive.ImportResult): String =
    "新增 " + res.addedSessions + " 个会话，合并 " + res.mergedMessages + " 条消息" +
        if (res.skipped > 0) "，跳过 " + res.skipped + " 个" else ""

@Composable
private fun StepCard(title: String, body: String) {
    Column(
        Modifier
            .fillMaxWidth()
            .padding(bottom = 12.dp)
            .background(gravbitCardBg(), RoundedCornerShape(18.dp))
            .padding(12.dp),
    ) {
        Text(title, fontSize = 15.sp, fontWeight = FontWeight.Medium)
        Spacer(Modifier.height(8.dp))
        Text(body, fontSize = 13.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

/** R14：首次使用且无历史 → 引导浮层（三步文案） */
@Composable
fun ImportTutorialPrompt(onLater: () -> Unit, onImport: () -> Unit) {
    Dialog(onDismissRequest = onLater, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        Surface(
            shape = RoundedCornerShape(24.dp),
            color = gravbitCardBg(),
        ) {
            Column(
                Modifier
                    .fillMaxWidth(0.92f)
                    .heightIn(max = 560.dp)
                    .verticalScroll(rememberScrollState())
                    .padding(20.dp),
            ) {
                Text(
                    "从 DeepSeek 导入历史",
                    fontSize = 20.sp,
                    fontWeight = FontWeight.SemiBold,
                    modifier = Modifier.padding(top = 12.dp, bottom = 8.dp),
                )
                Text(
                    "① 打开 DeepSeek → 设置 → 数据管理 → 导出所有历史对话 → 复制下载链接",
                    fontSize = 14.sp,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(bottom = 6.dp),
                )
                Text(
                    "② 回到 Gravbit → 数据管理 → 导入历史 → 粘贴链接或上传 zip",
                    fontSize = 14.sp,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(bottom = 6.dp),
                )
                Text(
                    "③ 等待完成，历史按时间自动与本地整合。",
                    fontSize = 14.sp,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Text(
                    "注：链接约 7 天过期，过期请重新导出。",
                    fontSize = 12.sp,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(top = 6.dp, bottom = 10.dp),
                )
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
                    TextButton(onClick = onLater) { Text("稍后") }
                    Spacer(Modifier.size(8.dp))
                    Button(onClick = onImport) { Text("去导入") }
                }
            }
        }
    }
}
