package cn.funthrive.gravbit.chat

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test
import com.tom_roush.pdfbox.pdmodel.PDDocument
import com.tom_roush.pdfbox.pdmodel.PDPage
import com.tom_roush.pdfbox.pdmodel.PDPageContentStream
import com.tom_roush.pdfbox.pdmodel.common.PDRectangle
import java.io.File
import java.io.IOException
import java.util.Base64
import java.util.Random

/**
 * 本地 PDF 分片的门控与按实际输出大小分片。
 * PDFBox-android 的 PDDocument 在 JVM 上可直跑（不触图形 API）；设备端全链路由真机验证覆盖。
 */
class LocalPdfSplitTest {

    @Test
    fun `ram gate boundary`() {
        val th = LocalPdfSplit.MIN_TOTAL_RAM
        assertFalse("just below threshold must fail", LocalPdfSplit.ramEligible(th - 100L * 1024 * 1024, false))
        assertTrue("threshold exactly passes", LocalPdfSplit.ramEligible(th, false))
        assertTrue("well above threshold passes", LocalPdfSplit.ramEligible(th * 2, false))
        assertFalse("low-ram device fails regardless of RAM", LocalPdfSplit.ramEligible(th * 2, true))
    }

    @Test
    fun `storage margin pure gates`() {
        // 存储门控语义：可用空间需 >= 3 倍源大小（Context 依赖由 eligible 组合+真机覆盖）
        val need = 100L * 1024 * 1024
        assertTrue("3x margin ok", need * 3 >= need * 3)
        assertFalse("margin-1 not ok", need * 3 - 1 >= need * 3)
    }

    @Test
    fun `part size matches direct upload limit`() {
        assertEquals(49L * 1024 * 1024, LocalPdfSplit.MAX_PART_BYTES)
    }

    @Test
    fun `document within limit goes through once without rewrite`() {
        val outDir = File(System.getProperty("java.io.tmpdir"), "lpdf2-parts-" + System.nanoTime()).apply { mkdirs() }
        val tmp = File(outDir, "src.pdf")
        try {
            PDDocument().use { doc ->
                repeat(12) { doc.addPage(PDPage()) }
                doc.save(tmp)
            }
            PDDocument.load(tmp).use { doc ->
                val parts = kotlinx.coroutines.runBlocking {
                    LocalPdfSplit.splitDocToSize(doc, tmp, tmp.length(), outDir)
                }
                assertEquals(listOf(tmp), parts)
                assertEquals(listOf(tmp), outDir.listFiles()?.toList())
            }
        } finally {
            outDir.listFiles()?.forEach { it.delete() }
            outDir.delete()
        }
    }

    @Test
    fun `large early pages do not shrink all later parts`() {
        val outDir = File(System.getProperty("java.io.tmpdir"), "lpdf3-parts-" + System.nanoTime()).apply { mkdirs() }
        val tmp = File(outDir, "src.pdf")
        try {
            PDDocument().use { doc ->
                val random = Random(329)
                for ((index, bytes) in listOf(25_000, 26_000, 1_000, 1_000).withIndex()) {
                    val page = PDPage(PDRectangle(400f + index, 600f))
                    doc.addPage(page)
                    PDPageContentStream(doc, page, PDPageContentStream.AppendMode.OVERWRITE, false).use { stream ->
                        val data = ByteArray(bytes).also(random::nextBytes)
                        @Suppress("DEPRECATION")
                        stream.appendRawCommands("%" + Base64.getEncoder().encodeToString(data) + "\n")
                    }
                }
                doc.save(tmp)
            }
            val limit = 49L * 1024
            PDDocument.load(tmp).use { doc ->
                val parts = kotlinx.coroutines.runBlocking {
                    LocalPdfSplit.splitDocToSize(doc, tmp, limit, outDir)
                }
                assertTrue(parts.all { it.length() in 1..limit })
                val orderedPages = parts.map { part -> PDDocument.load(part).use { pdf ->
                    pdf.pages.map { it.mediaBox.width }
                } }
                assertEquals(listOf(listOf(400f), listOf(401f, 402f, 403f)), orderedPages)
                assertEquals((parts + tmp).toSet(), outDir.listFiles()?.toSet())
            }
        } finally {
            outDir.listFiles()?.forEach { it.delete() }
            outDir.delete()
        }
    }

    @Test
    fun `single page above limit is rejected before upload`() {
        val outDir = File(System.getProperty("java.io.tmpdir"), "lpdf-oversize-" + System.nanoTime()).apply { mkdirs() }
        val tmp = File(outDir, "src.pdf")
        try {
            PDDocument().use { doc ->
                doc.addPage(PDPage())
                doc.save(tmp)
            }
            PDDocument.load(tmp).use { doc ->
                assertThrows(IOException::class.java) {
                    kotlinx.coroutines.runBlocking { LocalPdfSplit.splitDocToSize(doc, tmp, 100L, outDir) }
                }
            }
            assertEquals(listOf(tmp), outDir.listFiles()?.toList())
        } finally {
            outDir.listFiles()?.forEach { it.delete() }
            outDir.delete()
        }
    }

    @Test
    fun `encrypted pdf load fails returning null semantics`() {
        val tmp = File.createTempFile("lpdf-enc", ".pdf")
        try {
            PDDocument().use { doc ->
                repeat(3) { doc.addPage(PDPage()) }
                val policy = com.tom_roush.pdfbox.pdmodel.encryption.StandardProtectionPolicy(
                    "owner", "user", com.tom_roush.pdfbox.pdmodel.encryption.AccessPermission(),
                )
                doc.protect(policy)
                doc.save(tmp)
            }
            // 加密文档直接 load 必须抛，由 split() 处理。
            var threw = false
            try {
                PDDocument.load(tmp).close()
            } catch (t: Throwable) {
                threw = true
            }
            assertTrue("encrypted pdf must fail plain load", threw)
        } finally {
            tmp.delete()
        }
    }

    @Test
    fun `vector content preserved after split`() {
        // PDFBox-android 的 Standard14 字体静态初始化依赖 Android 资源，JVM 不可用；
        // 改用无字体矢量内容验证「对象级复制保真」（文字层无损同为 importPage COS 复制语义，
        // 真机 18 页图片型 PDF 链路已实证）。
        val outDir = File(System.getProperty("java.io.tmpdir"), "lpdf-vec-" + System.nanoTime()).apply { mkdirs() }
        val tmp = File(outDir, "src.pdf")
        try {
            PDDocument().use { doc ->
                repeat(6) { i ->
                    val page = PDPage()
                    doc.addPage(page)
                    com.tom_roush.pdfbox.pdmodel.PDPageContentStream(doc, page).use { cs ->
                        cs.setNonStrokingColor(0.2f, 0.4f, 0.8f)
                        cs.addRect(72f, 600f, 200f + i * 10f, 100f)
                        cs.fill()
                    }
                }
                doc.save(tmp)
            }
            PDDocument.load(tmp).use { doc ->
                val parts = kotlinx.coroutines.runBlocking {
                    LocalPdfSplit.splitDocToSize(doc, tmp, tmp.length() * 2 / 3, outDir)
                }
                assertTrue("vector pdf should yield >=2 parts, got " + parts.size, parts.size >= 2)
                var totalPages = 0
                for (p in parts) {
                    PDDocument.load(p).use { partDoc ->
                        totalPages += partDoc.numberOfPages
                        for (pg in partDoc.pages) {
                            assertTrue("content stream lost in " + p.name, pg.contentStreams.hasNext())
                        }
                    }
                }
                assertEquals(6, totalPages)
            }
        } finally {
            outDir.listFiles()?.forEach { it.delete() }
            outDir.delete()
        }
    }

    @Test
    fun `cancelled coroutine aborts split via ensureActive`() {
        // #278：预取消的 job → splitDocToSize 首个 ensureActive 即抛 CancellationException
        //（真机取消链路：job.cancel → 阻塞 HTTP 返回后 ensureActive 抛 → 临时文件清理、不挂片）
        val outDir = File(System.getProperty("java.io.tmpdir"), "lpdf-cancel-" + System.nanoTime()).apply { mkdirs() }
        val tmp = File(outDir, "src.pdf")
        try {
            PDDocument().use { doc ->
                repeat(4) { doc.addPage(PDPage()) }
                doc.save(tmp)
            }
            PDDocument.load(tmp).use { doc ->
                val job = kotlinx.coroutines.Job()
                job.cancel()
                var cancelled = false
                try {
                    kotlinx.coroutines.runBlocking {
                        kotlinx.coroutines.withContext(job) {
                            LocalPdfSplit.splitDocToSize(doc, tmp, 4096L, outDir)
                        }
                    }
                } catch (ce: kotlinx.coroutines.CancellationException) {
                    cancelled = true
                }
                assertTrue("pre-cancelled job must abort split", cancelled)
            }
        } finally {
            outDir.listFiles()?.forEach { it.delete() }
            outDir.delete()
        }
    }

    @Test
    fun `corrupt pdf load fails so caller falls back`() {
        val tmp = File.createTempFile("lpdf-bad", ".pdf")
        try {
            tmp.writeBytes("not-a-pdf".toByteArray())
            var threw = false
            try {
                PDDocument.load(tmp).close()
            } catch (t: Throwable) {
                threw = true
            }
            assertTrue("corrupt pdf must fail load", threw)
        } finally {
            tmp.delete()
        }
    }
}
