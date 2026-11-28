package cn.funthrive.gravbit.chat

import cn.funthrive.gravbit.net.Api
import java.security.MessageDigest

/**
 * R32（属主 2026-11-22）：附件上传去重。
 * - 以切片字节 sha256 为键做进程内缓存：同一张图（含重选/重发/编辑重发）只走一次 Files API；
 * - 命中缓存直接复用 file_id，日志 `GravbitFiles reuse`；未命中才 `upload`；
 * - 平台=gate 转发；BYOK=官方直连（Api.uploadImage 内分流），不产生 gate 请求。
 */
object ImageUploader {

    private val cache = object : android.util.LruCache<String, String>(32) {}

    fun clear() { cache.evictAll() }

    private fun sha256(b: ByteArray): String {
        val md = MessageDigest.getInstance("SHA-256")
        return md.digest(b).joinToString("") { "%02x".format(it) }
    }

    /** 返回按切片顺序的 file_id 列表。失败返回 Err(消息)。 */
    suspend fun uploadBatch(batch: List<ImagePrep.Prepared>, filename: String): Api.Result<List<String>> {
        val ids = ArrayList<String>(batch.size)
        for (pr in batch) {
            val hash = sha256(pr.bytes)
            val cached = cache.get(hash)
            if (cached != null) {
                android.util.Log.d("GravbitFiles", "reuse hash=${hash.take(12)} name=$filename")
                ids.add(cached)
                continue
            }
            val r = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
                Api.uploadImage(pr.bytes, filename.substringAfterLast('.').ifBlank { "jpg" }, pr.mime)
            }
            when (r) {
                is Api.Result.Ok -> {
                    cache.put(hash, r.data)
                    android.util.Log.d("GravbitFiles", "upload hash=${hash.take(12)} name=$filename id=${r.data}")
                    ids.add(r.data)
                }
                is Api.Result.Err -> {
                    android.util.Log.d("GravbitFiles", "fail hash=${hash.take(12)} code=${r.code} msg=${r.message}")
                    return Api.Result.Err(r.status, r.code, r.message.ifBlank { "上传失败" })
                }
            }
        }
        return Api.Result.Ok(ids)
    }
}
