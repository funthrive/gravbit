package cn.funthrive.gravbit.data

import androidx.core.util.AtomicFile
import cn.funthrive.gravbit.chat.Archive
import cn.funthrive.gravbit.chat.ChatSession
import java.io.File

/**
 * 会话库：每会话一个官方归档 v3 会话 JSON 文件（filesDir/sessions/{id}.json），
 * 归档外数据（citations 等）放 sidecar {id}.meta.json。与 Web 同步（P0.1）时直接 zip 该 JSON。
 */
class SessionStore(baseDir: File) {

    private val dir = File(baseDir, "sessions")

    @Volatile internal var revision: Long = 0
        private set

    fun newId(): String = java.util.UUID.randomUUID().toString().replace("-", "")

    /** 全量列表（updatedAt 降序）；文件损坏的忽略 */
    fun list(): List<ChatSession> {
        val out = ArrayList<ChatSession>()
        val files = dir.listFiles { f -> f.name.endsWith(".json") && !f.name.endsWith(".meta.json") } ?: return out
        for (f in files) {
            try {
                load(f.name.removeSuffix(".json"))?.let { out.add(it) }
            } catch (_: Exception) {
            }
        }
        return out.map { it to Archive.parseIso(it.updatedAt) }.sortedByDescending { it.second }.map { it.first }
    }

    @Synchronized fun load(id: String): ChatSession? {
        val f = File(dir, "$id.json")
        return try {
            Archive.fromJson(AtomicFile(f).readFully().toString(Charsets.UTF_8), localState = true)
        } catch (_: Exception) {
            null
        }
    }

    /** 同一会话库串行写入，进程中止后仍能读取最近一次提交。 */
    @Synchronized fun save(session: ChatSession): Boolean {
        val file = AtomicFile(File(dir, "${session.id}.json"))
        return try {
            dir.mkdirs()
            val bytes = Archive.toJson(session, localState = true).toByteArray(Charsets.UTF_8)
            val stream = file.startWrite()
            try {
                stream.write(bytes)
                file.finishWrite(stream)
                revision++
                true
            } catch (error: Exception) {
                file.failWrite(stream)
                throw error
            }
        } catch (error: Exception) {
            java.util.logging.Logger.getLogger("GravbitStore").warning("Session save failed: ${error.javaClass.simpleName}")
            false
        }
    }

    @Synchronized fun savePulled(session: ChatSession, previousUpdatedAt: String?, previousVersion: Long?): Boolean {
        val current = load(session.id)
        if (current?.updatedAt != previousUpdatedAt || current?.serverVersion != previousVersion ||
            current?.messages?.any { it.pendingRequestId != null } == true
        ) return false
        return save(session)
    }

    fun saveMeta(id: String, json: String) {
        try {
            dir.mkdirs()
            val f = File(dir, "$id.meta.json")
            val tmp = File(dir, "$id.meta.json.tmp")
            tmp.writeText(json)
            if (!tmp.renameTo(f)) {
                f.writeText(tmp.readText())
                tmp.delete()
            }
        } catch (_: Exception) {
        }
    }

    @Synchronized fun delete(id: String) {
        AtomicFile(File(dir, "$id.json")).delete()
        File(dir, "$id.meta.json").delete()
        revision++
    }

    @Synchronized fun deleteAll() {
        dir.listFiles()?.forEach { it.delete() }
        revision++
    }
}
