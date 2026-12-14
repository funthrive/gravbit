package cn.funthrive.gravbit.data

import android.content.Context
import android.net.Uri
import android.util.AtomicFile
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import cn.funthrive.gravbit.chat.Archive
import cn.funthrive.gravbit.chat.AttImage
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Semaphore
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.security.MessageDigest
import java.util.concurrent.ConcurrentHashMap

/**
 * 未发送正文、附件与上传任务归属当前账号内的一条会话。
 * 账号下的欢迎页有独立草稿。旧版本全局草稿没有归属信息，保留旧文件并跳过读取。
 */
object ComposerStore {
    private lateinit var app: Context
    private const val MAX_BYTES = 200L * 1024 * 1024
    private var owner = "guest"
    private val drafts = mutableMapOf<String?, Draft>()
    val uploadSlots = Semaphore(3)

    class Draft internal constructor(
        internal val sessionId: String?,
        internal val directory: File,
        text: String,
        attachments: List<AttImage>,
    ) {
        val text = mutableStateOf(text)
        val attachments = mutableStateListOf<AttImage>().apply { addAll(attachments) }
        val scope = CoroutineScope(Dispatchers.IO + SupervisorJob())
        val uploadJobs = ConcurrentHashMap<String, Job>()
        val inFlight = ConcurrentHashMap<String, Job>()
    }

    fun init(context: Context) {
        app = context.applicationContext
    }

    private fun file(draftDir: File) = AtomicFile(File(draftDir, "composer.json"))

    private fun bucket(value: String): String = MessageDigest.getInstance("SHA-256")
        .digest(value.toByteArray(Charsets.UTF_8)).joinToString("") { "%02x".format(it) }

    private fun ownerDir(scope: String) = File(app.filesDir, "composer-drafts/" + bucket(scope))

    @Synchronized
    fun switchOwner(scope: String) {
        if (scope == owner) return
        drafts.values.forEach {
            save(it)
            it.scope.cancel()
        }
        drafts.clear()
        owner = scope
    }

    @Synchronized
    fun open(scope: String, sessionId: String?): Draft {
        check(scope == owner)
        return drafts.getOrPut(sessionId) {
            val directory = File(ownerDir(scope), sessionId?.let(::bucket) ?: "new")
            val snapshot = load(directory)
            Draft(sessionId, directory, snapshot.draft, snapshot.attachments)
        }
    }

    @Synchronized
    fun pendingDir(draft: Draft): File {
        check(drafts[draft.sessionId] === draft)
        return File(draft.directory, "pending").apply { mkdirs() }
    }

    private data class Snapshot(val draft: String, val attachments: List<AttImage>)

    private fun load(directory: File): Snapshot {
        return try {
            val o = JSONObject(file(directory).readFully().toString(Charsets.UTF_8))
            val arr = o.optJSONArray("attachments") ?: JSONArray()
            val list = ArrayList<AttImage>()
            for (i in 0 until arr.length()) {
                val a = arr.optJSONObject(i) ?: continue
                val ids = ArrayList<String>()
                a.optJSONArray("file_ids")?.let { ia ->
                    for (k in 0 until ia.length()) ia.optString(k).takeIf { it.isNotBlank() }?.let { ids.add(it) }
                }
                val fid = a.optString("file_id").takeIf { it.isNotBlank() }
                if (ids.isEmpty() && fid != null) ids.add(fid)
                list.add(
                    AttImage(
                        id = a.optString("id"),
                        name = a.optString("name", "附件"),
                        sizeBytes = a.optInt("size", 0),
                        mime = a.optString("mime", "application/octet-stream"),
                        isImage = a.optBoolean("is_image", false),
                        localOnly = a.optBoolean("local_only", false),
                        noOriginal = a.optBoolean("no_original", false),
                        localUri = a.optString("local_path").takeIf { it.isNotBlank() }?.let { Uri.fromFile(File(it)).toString() },
                        localPath = a.optString("local_path").takeIf { it.isNotBlank() },
                        fromLongText = a.optBoolean("from_long_text", false),
                        fileId = fid ?: ids.firstOrNull(),
                        fileIds = ids,
                        slices = a.optInt("slices", ids.size.coerceAtLeast(1)),
                        state = a.optString("state", "failed"),
                        error = a.optString("error", ""),
                        splitSource = Archive.splitSourceFromJson(a),
                    ),
                )
            }
            Snapshot(o.optString("draft", ""), list)
        } catch (_: Exception) {
            Snapshot("", emptyList())
        }
    }

    @Synchronized
    fun save(draft: Draft) {
        if (drafts[draft.sessionId] !== draft) return
        val text = draft.text.value
        if (text.isEmpty() && draft.attachments.isEmpty()) {
            file(draft.directory).delete()
            return
        }
        try {
            val arr = JSONArray()
            for (a in draft.attachments.toList()) {
                val ids = JSONArray()
                a.fileIds.forEach { ids.put(it) }
                arr.put(
                    JSONObject()
                        .put("id", a.id)
                        .put("name", a.name)
                        .put("size", a.sizeBytes)
                        .put("split_source", Archive.splitSourceToJson(a.splitSource))
                        .put("mime", a.mime)
                        .put("is_image", a.isImage)
                        .put("local_only", a.localOnly)
                        .put("no_original", a.noOriginal)
                        .put("local_path", a.localPath ?: "")
                        .put("from_long_text", a.fromLongText)
                        .put("file_id", a.fileId ?: "")
                        .put("file_ids", ids)
                        .put("slices", a.slices)
                        .put("state", a.state)
                        .put("error", a.error),
                )
            }
            val o = JSONObject().put("draft", text).put("attachments", arr)
            val f = file(draft.directory)
            val stream = f.startWrite()
            try {
                stream.write(o.toString().toByteArray(Charsets.UTF_8))
                f.finishWrite(stream)
            } catch (e: Exception) {
                f.failWrite(stream)
                throw e
            }
        } catch (_: Exception) {
        }
    }

    /** 导入选择器 Uri 到私有 pending 目录；流式复制，避免 200MB 文件整份读入内存。 */
    fun import(draft: Draft, context: Context, uri: Uri, id: String, name: String): File {
        val ext = name.substringAfterLast('.', "").lowercase().takeIf { it.matches(Regex("[a-z0-9]{1,8}")) } ?: "bin"
        val f = File(pendingDir(draft), id + "." + ext)
        try {
            context.contentResolver.openInputStream(uri)?.use { input ->
                f.outputStream().use { output ->
                    val buf = ByteArray(64 * 1024)
                    var total = 0L
                    while (true) {
                        val n = input.read(buf)
                        if (n < 0) break
                        total += n
                        if (total > MAX_BYTES) throw IllegalStateException("附件超过 200MB")
                        output.write(buf, 0, n)
                    }
                }
            } ?: throw IllegalStateException("无法读取附件")
        } catch (e: Exception) {
            f.delete()
            throw e
        }
        return f
    }

    fun deleteLocal(path: String?) {
        if (path.isNullOrBlank()) return
        runCatching { File(path).delete() }
    }

    fun finishSend(draft: Draft, discardedAttachments: List<AttImage>) {
        draft.scope.launch {
            save(draft)
            // New attachments may already be in the same draft directory.
            discardedAttachments.forEach { deleteLocal(it.localPath) }
        }
    }

    @Synchronized
    fun clearOwner(scope: String) {
        if (scope == owner) {
            drafts.values.forEach { it.scope.cancel() }
            drafts.clear()
        }
        ownerDir(scope).deleteRecursively()
    }
}
