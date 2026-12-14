package cn.funthrive.gravbit.chat

import android.app.ActivityManager
import android.content.Context
import com.tom_roush.pdfbox.android.PDFBoxResourceLoader
import com.tom_roush.pdfbox.pdmodel.PDDocument
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import java.io.Closeable
import java.io.File
import java.io.IOException
import java.util.UUID

/**
 * #277（#238/#259 研究结论落地）：本地 PDF 分片（Apache-2.0 PDFBox-android 2.0.27.0）。
 * - 平台模式门控：非低内存设备 + 总 RAM ≥6GB + 输入为 .pdf（office 无本地方案，仍走云拆）；
 * - BYOK 模式（无云可用）：PDF 强制本地拆，仅要求 .pdf（不设 RAM 门控；失败明确提示、不回退云）；
 * - 解析必须在 app 私有目录副本上进行（#238：/sdcard FUSE 随机读是旧「>8min 不可行」假象的根因；
 *   私有目录同 fixture 实测 LOAD 3.0s / SPLIT 0.4s / 峰值 64.8MiB，旗舰预估总 10~20s）；
 * - 整份符合上限则直接上传，否则按实际输出大小尽量装满每片的连续页面。
 * - 静默拆分（#180 契约不弹确认）；加密/损坏/失败返回 null → 平台回退云拆、BYOK 明确提示；
 * - 计费：本地拆分不产生 gate split job → 服务端零成本不计费；分片仍走 Files API 正常上传。
 */
object LocalPdfSplit {

    const val MIN_TOTAL_RAM = 6L * 1024 * 1024 * 1024

    /** 文件体积上限与客户端直传相同，为 multipart 留余量。 */
    const val MAX_PART_BYTES = 49L * 1024 * 1024
    private const val MAX_PART_PAGES = 1_000

    class SplitFiles internal constructor(val files: List<File>, private val directory: File) : Closeable {
        override fun close() {
            directory.deleteRecursively()
        }
    }

    /** 纯函数门控（JVM 可测）：非低内存设备 + 总 RAM ≥6GB。 */
    fun ramEligible(totalMemBytes: Long, isLowRamDevice: Boolean): Boolean =
        !isLowRamDevice && totalMemBytes >= MIN_TOTAL_RAM

    /** 可用存储充足（副本+分片+余量，约 3 倍源大小）；查询失败不阻断（由后续 IO 错误兜底）。 */
    fun storageOk(context: Context, srcBytes: Long): Boolean = try {
        val st = android.os.StatFs(context.filesDir.absolutePath)
        st.availableBytes >= srcBytes * 3L
    } catch (_: Exception) {
        true
    }

    /** 平台模式门控：PDF 扩展名 + RAM 门控 + 可用存储充足。 */
    fun eligible(context: Context, file: File): Boolean {
        if (!file.name.lowercase().endsWith(".pdf")) return false
        val am = context.getSystemService(Context.ACTIVITY_SERVICE) as? ActivityManager ?: return false
        val info = ActivityManager.MemoryInfo()
        am.getMemoryInfo(info)
        return ramEligible(info.totalMem, am.isLowRamDevice) && storageOk(context, file.length())
    }

    /** BYOK 门控：无云可用，PDF 直接本地拆（不设 RAM 门控；仍要求可用存储充足）。 */
    fun eligibleByok(context: Context, file: File): Boolean =
        file.name.lowercase().endsWith(".pdf") && storageOk(context, file.length())

    /**
     * 每次处理使用独立的私有目录，由上传方关闭 SplitFiles。失败时在这里清理目录并返回 null。
     */
    suspend fun split(
        context: Context,
        src: File,
    ): SplitFiles? {
        var jobDir: File? = null
        return try {
            withContext(Dispatchers.IO) {
                PDFBoxResourceLoader.init(context.applicationContext)
                val root = File(context.cacheDir, "split-tmp").apply { mkdirs() }
                val dir = File(root, UUID.randomUUID().toString())
                if (!dir.mkdir()) throw IOException("无法创建本地拆分目录")
                jobDir = dir
                // #238：使用 app 私有目录，避免 /sdcard 的 FUSE 随机读开销。
                val local = File(dir, "source.pdf")
                src.copyTo(local)
                val out = PDDocument.load(local).use { doc ->
                    val parts = splitDocToSize(doc, local, MAX_PART_BYTES, dir)
                    android.util.Log.d(
                        "GravbitSplit",
                        "local split done pages=" + doc.numberOfPages + " parts=" + parts.size +
                            " bytes=" + local.length(),
                    )
                    parts
                }
                if (local !in out) local.delete()
                SplitFiles(out, dir)
            }
        } catch (error: Throwable) {
            jobDir?.deleteRecursively()
            if (error is CancellationException) throw error
            android.util.Log.d("GravbitSplit", "local split fail: " + error.javaClass.simpleName + " " + (error.message ?: ""))
            null
        }
    }

    /** 从已测合格的最大连续范围继续，所有待上传的文件均须符合大小和页数上限。 */
    internal suspend fun splitDocToSize(
        doc: PDDocument,
        source: File,
        maxPartBytes: Long,
        dir: File,
    ): List<File> {
        val coroutineContext = currentCoroutineContext()
        coroutineContext.ensureActive()
        val pages = doc.numberOfPages
        val sourceBytes = source.length()
        require(pages > 0 && sourceBytes > 0 && maxPartBytes > 0)
        if (sourceBytes <= maxPartBytes && pages <= MAX_PART_PAGES) return listOf(source)

        val out = ArrayList<File>()
        var remainingBytes = sourceBytes
        var start = 0
        while (start < pages) {
            val last = minOf(pages, start + MAX_PART_PAGES)
            val estimate = ((pages - start) * maxPartBytes / maxOf(remainingBytes, maxPartBytes))
                .coerceAtLeast(1).toInt()
            var fit = start
            var over = last + 1
            var end = minOf(last, start + estimate)
            var step = 1
            var best: File? = null
            var bestSize = 0L
            // 先按估计页数试写，向上扩展遇到超限后再二分。
            while (fit + 1 < over) {
                coroutineContext.ensureActive()
                val file = File(dir, "part-$start-$end.pdf")
                PDDocument().use { part ->
                    for (page in start until end) {
                        coroutineContext.ensureActive()
                        val sourcePage = doc.getPage(page)
                        // importPage 不会复制页树中继承的字体、图片等资源。
                        part.importPage(sourcePage).resources = sourcePage.resources
                    }
                    part.save(file)
                }
                coroutineContext.ensureActive()
                val size = file.length()
                if (size <= maxPartBytes) {
                    best?.delete()
                    best = file
                    bestSize = size
                    fit = end
                } else {
                    file.delete()
                    over = end
                }
                if (over == last + 1) {
                    end = minOf(last, fit + step)
                    step *= 2
                } else {
                    end = fit + (over - fit) / 2
                }
            }
            out.add(best ?: throw IOException("单页内容超过上传大小上限"))
            remainingBytes -= bestSize
            start = fit
        }
        return out
    }
}
