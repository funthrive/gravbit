package cn.funthrive.gravbit.ui

import cn.funthrive.gravbit.R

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
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.job
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import androidx.compose.runtime.DisposableEffect
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** R14：导入历史教程页（三步；链接导入 + zip 上传两路；文案三端统一） */
@Composable
fun ImportTutorialScreen() {
    val strings = interfaceStrings()
        val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    val importEnglish = interfaceIsEnglish()
    val standalone = cn.funthrive.gravbit.data.ByokStore.isByok
    var busy by remember { mutableStateOf(false) }
    var importCount by remember { androidx.compose.runtime.mutableIntStateOf(0) }
    val importGeneration = remember { ImportGeneration() }
    var importJob by remember { mutableStateOf<Job?>(null) }
    DisposableEffect(importGeneration) {
        onDispose { importGeneration.invalidate(); importJob?.cancel() }
    }
    var linkDialog by remember { mutableStateOf(false) }
    var linkText by remember { mutableStateOf("") }

    fun finishImport(res: HistoryArchive.ImportResult) {
        if (res.writeFailures > 0) {
            if (res.changedIds.isNotEmpty()) scope.launch { AppChat.reloadSessions() }
            busy = false
            GravitToast.show(zipImportSummary(res, importEnglish))
            return
        }
        scope.launch { AppChat.reloadSessions() }
        FirstRun.markImportTutorialDone(ctx)
        GravitToast.show(zipImportSummary(res, importEnglish))
        busy = false
        Session.navigateBack(Screen.DataControls)
        // R22：platform 模式导入完成→对变更会话一次性 push-chunk（BYOK 纯本地）
        if (!cn.funthrive.gravbit.data.ByokStore.isByok && res.changedIds.isNotEmpty()) {
            scope.launch {
                val pr = cn.funthrive.gravbit.net.Sync.pushSessions(AppChat.storeForSync(), res.changedIds)
                if (pr.failed.isEmpty()) GravitToast.show(strings.text(R.string.advanced_import_sync_done, pr.pushed))
                else GravitToast.show(strings.text(R.string.advanced_import_sync_failed, pr.failed.size), 2200)
            }
        }
    }

    fun failImport(msg: String) {
        busy = false
        GravitToast.show(msg)
    }

    fun launchImport(
        open: suspend () -> java.io.InputStream?,
        readFailure: String,
    ) {
        val token = importGeneration.begin() ?: return
        busy = true
        importCount = 0
        val importTarget = AppChat.storeForSync()
        importJob = scope.launch {
            val parentJob = coroutineContext.job
            val outcome = try {
                withContext(Dispatchers.IO) {
                    parentJob.ensureActive()
                    open()?.use { ins ->
                        fun stillCurrent() {
                            parentJob.ensureActive()
                            if (standalone && (AppChat.storeForSync() !== importTarget ||
                                    !cn.funthrive.gravbit.data.ByokStore.isByok)) {
                                throw CancellationException("Local history scope changed")
                            }
                        }
                        fun progress(n: Int) {
                            scope.launch {
                                if (importGeneration.isCurrent(token)) importCount = n
                            }
                        }
                        val result = if (standalone) localZipImportLock.withLock {
                            stillCurrent()
                            HistoryArchive.importValidatedLocalZip(ins, importTarget, ::stillCurrent, ::progress)
                        } else HistoryArchive.importZip(ins, importTarget, ::progress)
                        ZipTutorialOutcome.Complete(result)
                    } ?: ZipTutorialOutcome.Error(readFailure)
                }
            } catch (cancel: CancellationException) {
                if (importGeneration.finish(token)) {
                    busy = false
                    importJob = null
                }
                throw cancel
            } catch (_: HistoryArchive.LocalZipLimitException) {
                ZipTutorialOutcome.Error(if (importEnglish) "This archive is too large. Choose a smaller export." else "归档过大，请选择较小的导出文件。")
            } catch (read: ZipReadFailure) {
                ZipTutorialOutcome.Error(read.safeMessage)
            } catch (_: Exception) {
                ZipTutorialOutcome.Error(if (importEnglish) "Could not import this ZIP." else "无法导入该 ZIP。")
            }
            if (!importGeneration.finish(token)) return@launch
            importJob = null
            when (outcome) {
                is ZipTutorialOutcome.Complete -> finishImport(outcome.result)
                is ZipTutorialOutcome.Error -> failImport(outcome.message)
            }
        }
    }

    val zipLauncher = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) launchImport(
            open = { ctx.contentResolver.openInputStream(uri) },
            readFailure = if (importEnglish) "Could not open the local ZIP." else "无法打开本地 ZIP。",
        )
    }

    Scaffold { padding ->
        Column(
            Modifier.fillMaxSize().padding(padding).verticalScroll(rememberScrollState()).padding(horizontal = 16.dp),
        ) {
            Box(Modifier.fillMaxWidth().padding(vertical = 6.dp)) {
                Surface(
                    onClick = {
                        importGeneration.invalidate()
                        importJob?.cancel()
                        Session.navigateBack(Screen.DataControls)
                    },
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
                strings.text(R.string.advanced_import_from_deepseek),
                fontSize = 22.sp,
                fontWeight = FontWeight.SemiBold,
                modifier = Modifier.padding(top = 10.dp, bottom = 6.dp),
            )
            Text(
                if (standalone && importEnglish) "Existing conversations stay. Leaving stops remaining work; entries already saved stay on this device."
                else if (standalone) "已有对话会保留。离开会停止后续导入，已经保存的条目仍留在此设备。"
                else "本地已有对话会保留，导入内容按时间自动与本地整合。",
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
                strings.text(R.string.advanced_import_link_expires),
                fontSize = 12.sp,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(vertical = 8.dp),
            )
            Button(
                onClick = { linkDialog = true },
                enabled = !busy,
                modifier = Modifier.fillMaxWidth(),
            ) { Text(strings.text(R.string.advanced_import_link_button)) }
            Spacer(Modifier.height(10.dp))
            OutlinedButton(
                onClick = { zipLauncher.launch(arrayOf("application/zip", "application/octet-stream", "*/*")) },
                enabled = !busy,
                modifier = Modifier.fillMaxWidth(),
            ) { Text(strings.text(R.string.advanced_import_zip_file)) }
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
                            if (importCount > 0) strings.text(R.string.advanced_import_progress, importCount) else strings.text(R.string.advanced_import_in_progress),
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
            title = { Text(strings.text(R.string.advanced_import_paste)) },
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
                        GravitToast.show(strings.text(R.string.advanced_import_paste_first))
                        return@TextButton
                    }
                    launchImport(
                        open = {
                            when (val dl = ImportLink.download(url)) {
                                is ImportLink.Result.Ok -> java.io.ByteArrayInputStream(dl.bytes)
                                is ImportLink.Result.Err -> throw ZipReadFailure(
                                    if (importEnglish) "Could not download this archive. Check the link or import a local ZIP."
                                    else "无法下载归档，请检查链接或改用本地 ZIP。",
                                )
                            }
                        },
                        readFailure = if (importEnglish) "Could not download this archive." else "无法下载归档。",
                    )
                }) { Text("导入") }
            },
            dismissButton = { TextButton(onClick = { linkDialog = false }) { Text(strings.text(R.string.ui_cancel)) } },
        )
    }
}

private val localZipImportLock = Mutex()
private class ZipReadFailure(val safeMessage: String) : Exception()

private sealed interface ZipTutorialOutcome {
    data class Complete(val result: HistoryArchive.ImportResult) : ZipTutorialOutcome
    data class Error(val message: String) : ZipTutorialOutcome
}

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
    val strings = interfaceStrings()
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
                    strings.text(R.string.advanced_import_from_deepseek),
                    fontSize = 20.sp,
                    fontWeight = FontWeight.SemiBold,
                    modifier = Modifier.padding(top = 12.dp, bottom = 8.dp),
                )
                Text(
                    strings.text(R.string.advanced_prompt_export),
                    fontSize = 14.sp,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(bottom = 6.dp),
                )
                Text(
                    strings.text(R.string.advanced_prompt_import),
                    fontSize = 14.sp,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(bottom = 6.dp),
                )
                Text(
                    strings.text(R.string.advanced_prompt_finish),
                    fontSize = 14.sp,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Text(
                    strings.text(R.string.advanced_import_link_expires),
                    fontSize = 12.sp,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(top = 6.dp, bottom = 10.dp),
                )
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
                    TextButton(onClick = onLater) { Text(strings.text(R.string.flow_update_later)) }
                    Spacer(Modifier.size(8.dp))
                    Button(onClick = onImport) { Text(strings.text(R.string.advanced_import_now)) }
                }
            }
        }
    }
}
