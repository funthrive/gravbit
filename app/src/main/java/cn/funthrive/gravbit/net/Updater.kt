package cn.funthrive.gravbit.net

import android.app.DownloadManager
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Environment
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshots.Snapshot
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import org.json.JSONObject
import java.io.File
import java.security.MessageDigest

/**
 * 应用内更新（UPDATE-UX 1.3.3）：
 * - 下载在 DownloadManager 后台进行，但弹窗保持并轮询进度；
 * - 完成仅 sha256 校验后置 Ready，绝不自动拉起安装器；
 * - 唯一安装入口 = 用户点「安装」→ installPending()；
 * - 下载中/完成/失败状态持久化，重开账户页/红点/启动可恢复。
 */
object Updater {

    /** 令#022/#023：多源分发（校园主/公网回退），探测超时 300ms（统括 final） */
    const val CAMPUS_DEFAULT = "https://dist.gravbit.invalid/dl/gravbit/gravbit.apk?v=4"
    const val PUBLIC_DEFAULT = "https://dl.gravbit.invalid/gravbit.apk?v=4"
    const val PROBE_TIMEOUT_MS = 300
    private const val PROGRESS_POLL_MS = 200L

    enum class DownloadState { Idle, Downloading, Ready, Error }
    enum class DownloadPhase { Connecting, Waiting, Transferring, Verifying, Merging }

    private val io = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val downloadFinished = Channel<Unit>(Channel.CONFLATED)
    private var pollJob: Job? = null
    private var recoveryJob: Job? = null

    var checking by mutableStateOf(false)
    var statusText by mutableStateOf("")
    var hasUpdate by mutableStateOf(false)
    var remoteVersionName by mutableStateOf("")
    var remoteVersionCode by mutableStateOf(0L)
    var remoteNotes by mutableStateOf("")
    var remoteSha256 by mutableStateOf("")
    var remoteFullSize by mutableStateOf(0L)
    var suppressedVersionCode by mutableStateOf(0L)
        private set

    var downloadState by mutableStateOf(DownloadState.Idle)
    var downloadPhase by mutableStateOf(DownloadPhase.Connecting)
        private set
    var downloadedBytes by mutableStateOf(0L)
    var totalBytes by mutableStateOf(-1L)
    var downloadError by mutableStateOf("")
    var downloadVersionName by mutableStateOf("")
    var installStarted by mutableStateOf(false)

    // #289：增量更新（stable.json 可选 delta 字段；老客户端忽略该字段照常全量）
    var deltaMode by mutableStateOf(false)
        private set
    var deltaPatchSize by mutableStateOf(0L)
        private set
    var deltaFullSize by mutableStateOf(0L)
        private set

    /** #289：清单 delta 字段（from_versionCode==本地才走增量；安全校验不过=全量）。 */
    internal data class DeltaInfo(
        val patchUrl: String,
        val patchSha: String,
        val patchSize: Long,
        val targetSha: String,
        val targetSize: Long,
    )

    @Volatile private var deltaInfo: DeltaInfo? = null

    internal fun parseDelta(o: JSONObject, localCode: Long): DeltaInfo? {
        val d = o.optJSONObject("delta") ?: return null
        val from = d.optLong("from_versionCode", 0L)
        val url = d.optString("patch_url", "")
        val psha = d.optString("patch_sha256", "")
        val psize = d.optLong("patch_size", 0L)
        val tsha = d.optString("target_sha256", "")
        val tsize = d.optLong("target_size", 0L)
        if (from <= 0L || from != localCode) return null // 跨版本/不匹配：全量
        if (psize <= 0L || tsize <= 0L) return null
        if (!psha.matches(Regex("[a-fA-F0-9]{64}"))) return null
        if (!tsha.matches(Regex("[a-fA-F0-9]{64}"))) return null
        val host = runCatching { java.net.URI(url).host }.getOrNull() ?: return null
        val allowedHost = host in setOf("chatbot.gravbit.invalid", "dist.gravbit.invalid", "dl.gravbit.invalid")
        val localMock = debugStableJson != null && url.startsWith("http://") &&
            host in setOf("127.0.0.1", "localhost")
        if (!((url.startsWith("https://") && allowedHost) || localMock)) return null
        return DeltaInfo(url, psha.lowercase(), psize, tsha.lowercase(), tsize)
    }

    /** This build, not the presence of a key, determines whether hosted updating exists. */
    internal val hostedUpdatesAvailable: Boolean
        get() = cn.funthrive.gravbit.BuildConfig.APPLICATION_ID != "cn.funthrive.gravbit.byok"

    val canInstall: Boolean
        get() = hostedUpdatesAvailable && downloadState == DownloadState.Ready

    private var remoteUrl = ""
    private lateinit var prefs: android.content.SharedPreferences

    /** 红点：有新版本未抑制，或已有进行中/可安装的下载。 */
    val showRedDot: Boolean
        get() = hostedUpdatesAvailable && ((hasUpdate && remoteVersionCode > suppressedVersionCode) || downloadState != DownloadState.Idle)

    fun init(context: Context) {
        if (!hostedUpdatesAvailable) return
        if (this::prefs.isInitialized) return
        prefs = context.getSharedPreferences("gravbit_update", Context.MODE_PRIVATE)
        suppressedVersionCode = prefs.getLong("suppressed_version_code", 0L)
        restorePending(context)
    }

    fun localVersionCode(context: Context): Long = try {
        val info = context.packageManager.getPackageInfo(context.packageName, 0)
        if (android.os.Build.VERSION.SDK_INT >= 28) info.longVersionCode else @Suppress("DEPRECATION") info.versionCode.toLong()
    } catch (_: Exception) {
        0L
    }

    fun localVersionName(context: Context): String = try {
        context.packageManager.getPackageInfo(context.packageName, 0).versionName ?: "?"
    } catch (_: Exception) {
        "?"
    }

    /** 校园源可达→campus；否则 public；探测失败静默（≤300ms）。 */
    fun resolveSource(campus: String, publicUrl: String): String {
        val t0 = System.currentTimeMillis()
        var ok = false
        try {
            val c = java.net.URL(campus).openConnection() as java.net.HttpURLConnection
            c.requestMethod = "HEAD"
            c.connectTimeout = PROBE_TIMEOUT_MS
            c.readTimeout = PROBE_TIMEOUT_MS
            c.instanceFollowRedirects = false
            val code = c.responseCode
            ok = code in 200..399
            c.disconnect()
        } catch (_: Exception) {
            ok = false
        }
        val ms = System.currentTimeMillis() - t0
        android.util.Log.d("GravbitUpd", "probe campus=" + campus + " ok=" + ok + " ms=" + ms + " -> " + if (ok) "campus" else "public")
        return if (ok) campus else publicUrl
    }

    fun probeForTest(campus: String, publicUrl: String): Pair<String, Long> {
        if (!hostedUpdatesAvailable) return "" to 0L
        val t0 = System.currentTimeMillis()
        val chosen = resolveSource(campus, publicUrl)
        return chosen to (System.currentTimeMillis() - t0)
    }

    enum class CheckOutcome { UPDATE, LATEST, FAILED, BUSY, SKIPPED }

    /** 本地测试钩子：用给定 stable.json 文本替代网络（仅显式 extra 注入）。 */
    @Volatile var debugStableJson: String? = null

    /** 静默检查（启动/手动检查更新共用）；silent=true 不改状态行（除发现更新） */
    fun check(
        context: Context,
        silent: Boolean,
        onResult: (CheckOutcome) -> Unit = {},
    ) {
        if (!hostedUpdatesAvailable || cn.funthrive.gravbit.data.ByokStore.isByok) {
            android.util.Log.d("GravbitUpd", "skip byok (zero request)")
            if (!silent) onResult(CheckOutcome.SKIPPED)
            return
        }
        if (checking) {
            if (!silent) onResult(CheckOutcome.BUSY)
            return
        }
        checking = true
        if (!silent) statusText = "检查更新中…"
        io.launch {
            recoveryJob?.join()
            val t0 = System.currentTimeMillis()
            var outcome = CheckOutcome.FAILED
            var httpStatus = -1
            try {
                val raw: String? = if (debugStableJson != null) {
                    httpStatus = 200
                    debugStableJson
                } else {
                    val resp = Http.requestJson("/releases/android/stable.json")
                    httpStatus = resp.status
                    if (resp.status == 200) resp.text() else null
                }
                android.util.Log.d("GravbitUpd", "check status=$httpStatus")
                if (raw != null) {
                    val o = JSONObject(raw)
                    val code = o.optLong("versionCode", 0L)
                    val urls = o.optJSONObject("urls")
                    val campus = urls?.optString("campus")?.takeIf { it.isNotBlank() } ?: CAMPUS_DEFAULT
                    val publicUrl = urls?.optString("public")?.takeIf { it.isNotBlank() } ?: PUBLIC_DEFAULT
                    val legacy = o.optString("url")
                    val remoteName = o.optString("versionName", "v$code")
                    // #118：1.0 是全新发布线，旧 1.3.x 的 stable 不再提示“新版本”。
                    val legacyLine = localVersionName(context).startsWith("1.0") &&
                        remoteName.startsWith("1.3.")
                    if (code > localVersionCode(context) && !legacyLine) {
                        val url = if (urls == null && legacy.isNotBlank()) legacy else resolveSource(campus, publicUrl)
                        val sha = o.optString("sha256", "")
                        val host = runCatching { java.net.URI(url).host }.getOrNull()
                        val allowedHost = host in setOf("chatbot.gravbit.invalid", "dist.gravbit.invalid", "dl.gravbit.invalid")
                        // 仅显式注入本地 stable 时允许 127.0.0.1 的 http mock
                        val localMock = debugStableJson != null && url.startsWith("http://") &&
                            host in setOf("127.0.0.1", "localhost")
                        val safe = ((url.startsWith("https://") && allowedHost) || localMock) &&
                            sha.matches(Regex("[a-fA-F0-9]{64}"))
                        if (safe) {
                            remoteVersionCode = code
                            remoteVersionName = o.optString("versionName", "v$code")
                            remoteNotes = o.optString("notes", "")
                            remoteSha256 = sha
                            remoteUrl = url
                            // #292：全量进度条兜底——清单 size 作为 DM total=-1 时的总大小
                            remoteFullSize = o.optLong("size", 0L)
                            hasUpdate = true
                            // #289：delta 可用则本机走增量（from==本地版本；校验不过自动全量）
                            val d = parseDelta(o, localVersionCode(context))
                            deltaInfo = d
                            deltaMode = d != null
                            deltaPatchSize = d?.patchSize ?: 0L
                            deltaFullSize = o.optLong("size", 0L)
                            outcome = CheckOutcome.UPDATE
                        } else {
                            android.util.Log.d("GravbitUpd", "reject update url=$url host=$host shaBlank=${sha.isBlank()}")
                            outcome = CheckOutcome.FAILED
                        }
                    } else {
                        outcome = CheckOutcome.LATEST
                        // #292：清单已是最新时清掉历史残留 pending 字段（无在途下载才清）
                        if (downloadState == DownloadState.Idle) {
                            val staleId = prefs.getLong("pending_update_id", -1L)
                            if (staleId > 0L) runCatching {
                                val dm = context.getSystemService(Context.DOWNLOAD_SERVICE) as? DownloadManager
                                dm?.remove(staleId)
                            }
                            prefs.edit()
                                .remove("pending_update_id")
                                .remove("pending_is_delta")
                                .remove("pending_delta_target_sha")
                                .remove("pending_delta_target_size")
                                .apply()
                            persistState("idle")
                        }
                    }
                }
            } catch (e: Exception) {
                android.util.Log.d("GravbitUpd", "check parse/network fail: ${e.javaClass.simpleName}")
                outcome = CheckOutcome.FAILED
            }
            if (outcome != CheckOutcome.UPDATE && downloadState == DownloadState.Idle) {
                deltaInfo = null
                deltaMode = false
            }
            if (outcome == CheckOutcome.UPDATE && downloadState == DownloadState.Idle) {
                statusText = "发现新版本 $remoteVersionName"
            } else if (!silent && downloadState == DownloadState.Idle) {
                statusText = when (outcome) {
                    CheckOutcome.LATEST -> "已是最新版本"
                    CheckOutcome.FAILED -> "检查失败，请稍后再试"
                    else -> ""
                }
            }
            if (!silent) {
                val left = 350L - (System.currentTimeMillis() - t0)
                if (left > 0) delay(left)
            }
            checking = false
            android.util.Log.d("GravbitUpd", "check outcome=$outcome status=$httpStatus")
            onResult(outcome)
        }
    }

    private data class DmInfo(val status: Int, val downloaded: Long, val total: Long)

    private fun queryDm(context: Context, id: Long): DmInfo? {
        return try {
            val dm = context.getSystemService(Context.DOWNLOAD_SERVICE) as DownloadManager
            val c = dm.query(DownloadManager.Query().setFilterById(id)) ?: return null
            c.use {
                if (!it.moveToFirst()) return null
                val status = it.getInt(it.getColumnIndexOrThrow(DownloadManager.COLUMN_STATUS))
                val down = it.getLong(it.getColumnIndexOrThrow(DownloadManager.COLUMN_BYTES_DOWNLOADED_SO_FAR))
                    .coerceAtLeast(0L)
                val total = it.getLong(it.getColumnIndexOrThrow(DownloadManager.COLUMN_TOTAL_SIZE_BYTES))
                DmInfo(status, down, total)
            }
        } catch (_: Exception) {
            null
        }
    }

    private fun persistState(state: String, error: String = "") {
        prefs.edit()
            .putString("pending_state", state)
            .putString("pending_error", error)
            .apply()
    }

    private fun markError(message: String) {
        pollJob?.cancel()
        downloadState = DownloadState.Error
        downloadError = message
        statusText = message
        val pid = prefs.getLong("pending_update_id", -1L)
        if (pid > 0) {
            runCatching {
                val dm = lastContext?.getSystemService(Context.DOWNLOAD_SERVICE) as? DownloadManager
                dm?.remove(pid)
            }
        }
        prefs.edit().remove("pending_update_id").apply()
        persistState("error", message)
        android.util.Log.d("GravbitUpd", "download error=$message")
    }

    /** markError 的下载管理器清理需要 Context；在调用点保留最近 Context。 */
    @Volatile private var lastContext: Context? = null

    private fun restorePending(context: Context) {
        lastContext = context.applicationContext
        val pid = prefs.getLong("pending_update_id", -1L)
        val pendingState = prefs.getString("pending_state", "idle")
        val recoveringError = pendingState == "error"
        val isDelta = prefs.getInt("pending_is_delta", 0) == 1
        val recoveringMerged = pid <= 0L && pendingState == "ready" && isDelta
        if (pid <= 0L && !recoveringError && !recoveringMerged) return
        // #292：本地版本已>=pending 目标（升级成功/版本已新）→残留任务直接清掉。
        // 否则升级后每次启动都把旧下载恢复成 Ready/弹窗，还会诱导重复安装同版本。
        val pendingCode = prefs.getLong("pending_update_version_code", 0L)
        if (pendingCode in 1L..localVersionCode(context)) {
            if (pid > 0L) runCatching {
                val dm = context.getSystemService(Context.DOWNLOAD_SERVICE) as? DownloadManager
                dm?.remove(pid)
            }
            if (recoveringMerged) mergedFile(context).delete()
            prefs.edit()
                .remove("pending_update_id")
                .remove("pending_update_version_code")
                .remove("pending_update_version_name")
                .remove("pending_update_sha256")
                .remove("pending_update_url")
                .remove("pending_is_delta")
                .remove("pending_full_url")
                .remove("pending_full_sha256")
                .remove("pending_delta_target_sha")
                .remove("pending_delta_target_size")
                .remove("pending_expected_size")
                .remove("pending_full_size")
                .apply()
            persistState("idle")
            downloadState = DownloadState.Idle
            hasUpdate = false
            statusText = ""
            android.util.Log.d("GravbitUpd", "stale pending cleared (local>=pending $pendingCode)")
            return
        }
        downloadVersionName = prefs.getString("pending_update_version_name", "") ?: ""
        // #118：清掉旧 1.3.2 线遗留的待安装/下载状态，避免 1.0 启动弹旧“新版本”。
        if (localVersionName(context).startsWith("1.0") && downloadVersionName.startsWith("1.3.")) {
            prefs.edit()
                .remove("pending_update_id")
                .remove("pending_update_version_code")
                .remove("pending_update_version_name")
                .remove("pending_update_sha256")
                .remove("pending_update_url")
                .apply()
            downloadState = DownloadState.Idle
            hasUpdate = false
            return
        }
        remoteVersionName = downloadVersionName
        remoteVersionCode = prefs.getLong("pending_update_version_code", 0L)
        remoteSha256 = prefs.getString("pending_update_sha256", "") ?: ""
        remoteUrl = prefs.getString("pending_update_url", "") ?: ""
        val expectedBytes = prefs.getLong("pending_expected_size", -1L)
        remoteFullSize = prefs.getLong("pending_full_size", 0L)
        totalBytes = expectedBytes
        val updateIsNewer = remoteVersionCode > localVersionCode(context)
        // #289：delta pending 恢复（patchSha 在 remoteSha256 槽位，target 在 delta 字段）
        if (isDelta) {
            deltaMode = true
            deltaPatchSize = expectedBytes.coerceAtLeast(0L)
            deltaFullSize = remoteFullSize
            deltaInfo = DeltaInfo(
                patchUrl = remoteUrl,
                patchSha = remoteSha256,
                patchSize = deltaPatchSize,
                targetSha = prefs.getString("pending_delta_target_sha", "") ?: "",
                targetSize = prefs.getLong("pending_delta_target_size", 0L),
            )
        }
        if (recoveringError) {
            downloadError = prefs.getString("pending_error", "") ?: ""
            statusText = downloadError
            downloadState = DownloadState.Error
            hasUpdate = updateIsNewer
            return
        }
        if (recoveringMerged) {
            hasUpdate = updateIsNewer
            downloadPhase = DownloadPhase.Verifying
            downloadState = DownloadState.Downloading
            recoveryJob = io.launch {
                val merged = mergedFile(context)
                val targetSha = deltaInfo?.targetSha.orEmpty()
                val mergedSha = runCatching { fileSha256(merged) }.getOrNull()
                if (mergedSha == null || !mergedSha.equals(targetSha, ignoreCase = true)) {
                    merged.delete()
                    markError("增量包校验失败，请重试")
                } else {
                    totalBytes = merged.length()
                    downloadedBytes = totalBytes
                    downloadState = DownloadState.Ready
                    statusText = "增量合并完成，点安装"
                    android.util.Log.d("GravbitUpd", "delta ready restored")
                }
                hasUpdate = updateIsNewer
            }
            return
        }
        hasUpdate = updateIsNewer
        downloadState = DownloadState.Downloading
        startPolling(context, pid)
    }

    private fun startPolling(context: Context, id: Long) {
        lastContext = context.applicationContext
        pollJob?.cancel()
        pollJob = io.launch {
            while (isActive && prefs.getLong("pending_update_id", -1L) == id) {
                val snap = queryDm(context, id)
                if (!isActive || prefs.getLong("pending_update_id", -1L) != id) break
                if (snap == null) {
                    markError("下载任务不存在，请重试")
                    break
                }
                when (snap.status) {
                    DownloadManager.STATUS_SUCCESSFUL -> {
                        publishDownloadProgress(snap, DownloadPhase.Verifying)
                        verifyAndSetReady(context, id)
                        break
                    }
                    DownloadManager.STATUS_FAILED -> {
                        markError("下载失败，请重试")
                        break
                    }
                    else -> {
                        val phase = when {
                            snap.status == DownloadManager.STATUS_PAUSED -> DownloadPhase.Waiting
                            snap.downloaded > 0L -> DownloadPhase.Transferring
                            else -> DownloadPhase.Connecting
                        }
                        publishDownloadProgress(snap, phase)
                        withTimeoutOrNull(PROGRESS_POLL_MS) { downloadFinished.receive() }
                    }
                }
            }
        }
    }

    private fun publishDownloadProgress(snap: DmInfo, phase: DownloadPhase) {
        // 下载服务可能已预分配目标文件，长度不能代表传输量。只使用服务上报的字节数。
        Snapshot.withMutableSnapshot {
            downloadedBytes = snap.downloaded
            // #292：DM 未取得总大小时继续使用清单里的大小。
            if (snap.total > 0L) totalBytes = snap.total
            downloadPhase = phase
        }
    }

    private suspend fun verifyAndSetReady(context: Context, id: Long) {
        statusText = "正在校验更新包…"
        val dm = context.getSystemService(Context.DOWNLOAD_SERVICE) as DownloadManager
        val uri = dm.getUriForDownloadedFile(id) ?: run {
            markError("下载文件不存在，请重试")
            return
        }
        val isDelta = prefs.getInt("pending_is_delta", 0) == 1
        val expected = (prefs.getString("pending_update_sha256", "") ?: "").lowercase()
        val actual = withContext(Dispatchers.IO) { runCatching { sha256Of(context, uri) }.getOrNull() }
        if (actual == null) {
            markError("更新包读取失败，请重试")
            return
        }
        if (expected.isNotBlank() && actual != expected) {
            if (isDelta) {
                deltaFallback(context, id, "增量包校验失败，已转完整包下载")
                return
            }
            markError("更新包校验失败，请重试")
            return
        }
        if (isDelta) {
            // #289：patch 下载校验通过 → bspatch 合并 → 产物 sha==target 才 Ready
            val targetSha = (prefs.getString("pending_delta_target_sha", "") ?: "").lowercase()
            val targetSize = prefs.getLong("pending_delta_target_size", 0L)
            downloadPhase = DownloadPhase.Merging
            statusText = "正在合并增量…"
            val ok = withContext(Dispatchers.IO) { runCatching { mergeDelta(context, id) }.getOrDefault(false) }
            if (!ok) {
                deltaFallback(context, id, "增量合并失败，已转完整包下载")
                return
            }
            downloadPhase = DownloadPhase.Verifying
            statusText = "正在校验更新包…"
            val merged = mergedFile(context)
            val mergedSha = withContext(Dispatchers.IO) { runCatching { fileSha256(merged) }.getOrNull() }
            if (mergedSha == null || mergedSha != targetSha) {
                merged.delete()
                deltaFallback(context, id, "增量包校验失败，已转完整包下载")
                return
            }
            runCatching { dm.remove(id) }
            prefs.edit().remove("pending_update_id").apply()
            totalBytes = targetSize
            downloadedBytes = targetSize
            downloadState = DownloadState.Ready
            downloadError = ""
            installStarted = false
            statusText = "增量合并完成，点安装"
            persistState("ready")
            android.util.Log.d("GravbitUpd", "delta ready merged=$mergedSha target=$targetSize")
            return
        }
        val snap = queryDm(context, id)
        if (snap != null && snap.total > 0L) {
            totalBytes = snap.total
            downloadedBytes = snap.total
        }
        downloadState = DownloadState.Ready
        downloadError = ""
        installStarted = false
        statusText = "下载完成，点安装"
        persistState("ready")
        android.util.Log.d("GravbitUpd", "download ready id=$id sha=$actual")
    }

    private fun deltaFile(context: Context): File {
        val dir = context.getExternalFilesDir(Environment.DIRECTORY_DOWNLOADS) ?: context.filesDir
        // 注意：必须与 DownloadManager 落盘文件名（update.patch）不同——同名会让
        // mergeDelta 的「从 DM uri 拷到自己」把 patch 截断成空文件（首验踩坑）。
        return File(dir, "update-in.patch")
    }

    private fun mergedFile(context: Context): File {
        val dir = context.getExternalFilesDir(Environment.DIRECTORY_DOWNLOADS) ?: context.filesDir
        return File(dir, "update-merged.apk")
    }

    /**
     * 把 DM 下完的 patch 拷到私有工作文件 → bspatch(已装 base.apk, patch) → update-merged.apk。
     * 失败由调用方统一回退全量；临时 patch 在成功/失败路径都清理。
     */
    private fun mergeDelta(context: Context, id: Long): Boolean {
        val dm = context.getSystemService(Context.DOWNLOAD_SERVICE) as DownloadManager
        val uri = dm.getUriForDownloadedFile(id) ?: return false
        val patchFile = deltaFile(context)
        patchFile.parentFile?.mkdirs()
        context.contentResolver.openInputStream(uri)?.use { input ->
            patchFile.outputStream().use { output -> input.copyTo(output) }
        } ?: return false
        val merged = mergedFile(context)
        try {
            val source = File(context.applicationInfo.sourceDir)
            Bspatch.apply(source, patchFile, merged)
            return true
        } catch (e: Exception) {
            android.util.Log.d("GravbitUpd", "delta merge fail ${e.javaClass.simpleName}: ${e.message}")
            merged.delete()
            return false
        } finally {
            patchFile.delete()
        }
    }

    /** 增量失败自动回退全量（清 delta pending、复用清单全量 URL 立即重新入队）。 */
    private fun deltaFallback(context: Context, id: Long, message: String) {
        val dm = context.getSystemService(Context.DOWNLOAD_SERVICE) as DownloadManager
        runCatching { dm.remove(id) }
        mergedFile(context).delete()
        val fullUrl = (prefs.getString("pending_full_url", "") ?: "").ifBlank {
            if (remoteUrl.startsWith("http")) remoteUrl else Http.BASE + remoteUrl
        }
        val fullSha = (prefs.getString("pending_full_sha256", "") ?: "").ifBlank { remoteSha256 }
        remoteUrl = fullUrl
        remoteSha256 = fullSha
        prefs.edit()
            .remove("pending_update_id")
            .putInt("pending_is_delta", 0)
            .putString("pending_update_sha256", fullSha)
            .putString("pending_update_url", fullUrl)
            .putString("pending_delta_target_sha", "")
            .putLong("pending_delta_target_size", 0L)
            .apply()
        deltaInfo = null
        deltaMode = false
        deltaPatchSize = 0L
        downloadPhase = DownloadPhase.Connecting
        downloadState = DownloadState.Idle
        statusText = message
        android.util.Log.d("GravbitUpd", "delta fallback full: $message")
        enqueueDownload(context)
    }

    private fun fileSha256(f: File): String {
        val md = MessageDigest.getInstance("SHA-256")
        f.inputStream().use { input ->
            val buf = ByteArray(8192)
            while (true) {
                val n = input.read(buf)
                if (n < 0) break
                md.update(buf, 0, n)
            }
        }
        return md.digest().joinToString("") { "%02x".format(it) }
    }

    /** DownloadManager 请求统一构造：targetSdk 35 拒绝 HIDDEN(2)，必须用合法可见性 0/1 */
    private fun buildDownloadRequest(context: Context, url: String, fileName: String): DownloadManager.Request =
        DownloadManager.Request(Uri.parse(url))
            .setTitle("Gravbit 更新包")
            .setNotificationVisibility(DownloadManager.Request.VISIBILITY_VISIBLE_NOTIFY_COMPLETED)
            .setDestinationInExternalFilesDir(context, Environment.DIRECTORY_DOWNLOADS, fileName)

    /**
     * 开始下载：弹窗保持，状态置 Downloading，并轮询系统下载服务。
     * 下载完成只置 Ready，不自动安装。
     * #289：delta 可用时下载 patch（存储门控：patch+产物+64MB 裕量，不足拒绝并提示）。
     */
    fun enqueueDownload(context: Context): Boolean {
        if (!hostedUpdatesAvailable) return false
        if (!hasUpdate) return false
        if (downloadState == DownloadState.Downloading || downloadState == DownloadState.Ready) return true
        return try {
            lastContext = context.applicationContext
            val dm = context.getSystemService(Context.DOWNLOAD_SERVICE) as DownloadManager
            val old = prefs.getLong("pending_update_id", -1L)
            if (old > 0L) runCatching { dm.remove(old) }
            val d = if (deltaMode) deltaInfo else null
            if (d != null) {
                val dir = context.getExternalFilesDir(Environment.DIRECTORY_DOWNLOADS)
                val avail = runCatching { android.os.StatFs(dir?.absolutePath ?: context.filesDir.absolutePath).availableBytes }.getOrDefault(0L)
                if (!Bspatch.storageOkForDelta(avail, d.patchSize, d.targetSize)) {
                    downloadState = DownloadState.Error
                    downloadError = "存储空间不足，需要约 ${fmtMB(d.patchSize + d.targetSize)}"
                    statusText = downloadError
                    android.util.Log.d("GravbitUpd", "delta blocked: storage avail=$avail patch=${d.patchSize} target=${d.targetSize}")
                    return false
                }
            }
            val url = if (d != null) d.patchUrl else if (remoteUrl.startsWith("http")) remoteUrl else Http.BASE + remoteUrl
            val fileName = if (d != null) "update.patch" else "update.apk"
            val req = buildDownloadRequest(context, url, fileName)
            Http.authCookie?.takeIf { it.isNotBlank() }?.let { req.addRequestHeader("Cookie", it) }
            val id = dm.enqueue(req)
            Snapshot.withMutableSnapshot {
                downloadVersionName = remoteVersionName
                downloadedBytes = 0L
                // #292：系统尚无总大小时，以清单中的补丁或完整包大小为准。
                totalBytes = d?.patchSize ?: remoteFullSize.takeIf { it > 0L } ?: -1L
                downloadError = ""
                installStarted = false
                downloadPhase = DownloadPhase.Connecting
                statusText = "正在准备下载…"
                downloadState = DownloadState.Downloading
            }
            prefs.edit()
                .putLong("pending_update_id", id)
                .putLong("pending_update_version_code", remoteVersionCode)
                .putString("pending_update_version_name", remoteVersionName)
                .putString("pending_update_sha256", if (d != null) d.patchSha else remoteSha256)
                .putString("pending_update_url", url)
                .putInt("pending_is_delta", if (d != null) 1 else 0)
                .putString("pending_full_url", if (d != null) (if (remoteUrl.startsWith("http")) remoteUrl else Http.BASE + remoteUrl) else "")
                .putString("pending_full_sha256", if (d != null) remoteSha256 else "")
                .putString("pending_delta_target_sha", d?.targetSha ?: "")
                .putLong("pending_delta_target_size", d?.targetSize ?: 0L)
                .putLong("pending_expected_size", totalBytes)
                .putLong("pending_full_size", remoteFullSize)
                .apply()
            persistState("downloading")
            startPolling(context, id)
            android.util.Log.d("GravbitUpd", "enqueue ok id=$id visibility=0 delta=${d != null} version=$remoteVersionName")
            true
        } catch (e: Exception) {
            markError("下载启动失败：${e.message ?: ""}")
            android.util.Log.d("GravbitUpd", "enqueue fail ${e.javaClass.simpleName}: ${e.message}")
            false
        }
    }

    private fun fmtMB(n: Long): String = String.format(java.util.Locale.US, "%.1f MB", n / (1024.0 * 1024.0))

    fun retryDownload(context: Context): Boolean = enqueueDownload(context)

    /** 隐藏自测：用同一 Request 构造器 enqueue 一个小请求并立即移除，验证 visibility 合法性 */
    fun debugEnqueueVisibility(context: Context): String {
        if (!hostedUpdatesAvailable) return "Unavailable in standalone BYOK"
        return try {
            val dm = context.getSystemService(Context.DOWNLOAD_SERVICE) as DownloadManager
            val req = buildDownloadRequest(context, Http.BASE + "/healthz", "visibility-selftest.bin")
            val id = dm.enqueue(req)
            dm.remove(id)
            android.util.Log.d("GravbitUpd", "visibility selftest OK id=$id visibility=0")
            "OK id=$id visibility=0"
        } catch (e: Exception) {
            android.util.Log.d("GravbitUpd", "visibility selftest FAIL ${e.javaClass.simpleName}: ${e.message}")
            "FAIL ${e.javaClass.simpleName}: ${e.message}"
        }
    }

    /** 广播只唤醒已有的轮询任务，同一任务只校验和合并一次。 */
    fun onDownloadComplete(downloadId: Long) {
        if (!hostedUpdatesAvailable) return
        if (downloadId > 0L && prefs.getLong("pending_update_id", -1L) == downloadId) {
            downloadFinished.trySend(Unit)
        }
    }

    /** 拉起系统安装器（唯一入口，由用户显式点击）。 */
    private fun install(context: Context, uri: Uri): Boolean {
        return try {
            context.startActivity(
                Intent(Intent.ACTION_VIEW)
                    .setDataAndType(uri, "application/vnd.android.package-archive")
                    .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            )
            true
        } catch (e: Exception) {
            android.util.Log.d("GravbitUpd", "install launch fail ${e.javaClass.simpleName}: ${e.message}")
            false
        }
    }

    /** 用户点「安装」：仅在 Ready 时可用；防重复点击。#289：delta 模式安装合并产物。 */
    fun installPending(context: Context): Boolean {
        if (!hostedUpdatesAvailable) return false
        if (downloadState != DownloadState.Ready || installStarted) return false
        installStarted = true
        val uri: Uri? = if (prefs.getInt("pending_is_delta", 0) == 1) {
            val merged = mergedFile(context)
            if (!merged.exists() || merged.length() == 0L) {
                installStarted = false
                statusText = "合并产物不存在，请重新下载"
                return false
            }
            // targetSdk 35 禁 file:// 跨 app（FileUriExposedException）——走 FileProvider
            androidx.core.content.FileProvider.getUriForFile(
                context,
                context.packageName + ".camerafile",
                merged,
            )
        } else {
            val pid = prefs.getLong("pending_update_id", -1L)
            if (pid == -1L) {
                installStarted = false
                return false
            }
            val dm = context.getSystemService(Context.DOWNLOAD_SERVICE) as DownloadManager
            dm.getUriForDownloadedFile(pid) ?: run {
                statusText = "下载文件不存在，请重试"
                installStarted = false
                return false
            }
        }
        val ok = install(context, uri!!)
        if (!ok) {
            installStarted = false
            statusText = "无法拉起系统安装器"
        } else {
            io.launch {
                delay(1_500L)
                installStarted = false
            }
        }
        return ok
    }

    fun hasPendingInstall(): Boolean = downloadState == DownloadState.Ready

    fun pendingVersionName(): String = downloadVersionName.ifBlank {
        prefs.getString("pending_update_version_name", "") ?: ""
    }

    fun suppressCurrent() {
        suppressedVersionCode = remoteVersionCode
        prefs.edit().putLong("suppressed_version_code", remoteVersionCode).apply()
    }

    private fun sha256Of(context: Context, uri: Uri): String {
        val md = MessageDigest.getInstance("SHA-256")
        context.contentResolver.openInputStream(uri)?.use { input ->
            val buf = ByteArray(8192)
            while (true) {
                val n = input.read(buf)
                if (n < 0) break
                md.update(buf, 0, n)
            }
        }
        return md.digest().joinToString("") { "%02x".format(it) }
    }
}
