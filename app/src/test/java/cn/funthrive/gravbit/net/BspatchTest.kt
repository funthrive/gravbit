package cn.funthrive.gravbit.net

import org.apache.commons.compress.compressors.bzip2.BZip2CompressorOutputStream
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.ByteArrayOutputStream
import java.io.DataOutputStream
import java.io.File

/**
 * #289：bspatch 应用端——手工构造 BSDIFF40 patch 的 roundtrip、边界与存储门控。
 * （BSDIFF40 格式自造：header 32B + control/diff/extra 三段 bzip2 流，语义对齐官方 bspatch.c）
 */
class BspatchTest {

    private fun of64Bytes(v: Long): ByteArray {
        // python bsdiff4 编码：小端、bit63=符号位、数值=其余 63 位（decode_int64 语义）
        val magnitude = if (v < 0) -v else v
        var x = magnitude and Long.MAX_VALUE
        val out = ByteArray(8)
        for (i in 0..7) {
            out[i] = (x and 0xFF).toByte()
            x = x shr 8
        }
        if (v < 0) out[7] = (out[7].toInt() or 0x80).toByte()
        return out
    }

    private fun bzip(data: ByteArray): ByteArray {
        val bos = ByteArrayOutputStream()
        BZip2CompressorOutputStream(bos).use { it.write(data) }
        return bos.toByteArray()
    }

    /** 组装 BSDIFF40：ctrl=三元组列表(add,insert,seek)，diff/extra 原始字节。 */
    private fun makePatch(ctrl: List<Triple<Long, Long, Long>>, diff: ByteArray, extra: ByteArray): ByteArray {
        val ctrlBuf = ByteArrayOutputStream()
        val dout = DataOutputStream(ctrlBuf)
        for ((a, i, s) in ctrl) {
            dout.write(of64Bytes(a)); dout.write(of64Bytes(i)); dout.write(of64Bytes(s))
        }
        val ctrlBz = bzip(ctrlBuf.toByteArray())
        val diffBz = bzip(diff)
        val extraBz = bzip(extra)
        val header = ByteArrayOutputStream()
        header.write("BSDIFF40".toByteArray())
        header.write(of64Bytes(ctrlBz.size.toLong()))
        header.write(of64Bytes(diffBz.size.toLong()))
        header.write(of64Bytes(ctrl.map { it.first + it.second }.sum().coerceAtLeast(0L)))
        return header.toByteArray() + ctrlBz + diffBz + extraBz
    }

    @Test
    fun `of64 decodes positive negative and big values`() {
        assertEquals(0L, Bspatch.of64(of64Bytes(0)))
        assertEquals(1L, Bspatch.of64(of64Bytes(1)))
        assertEquals(-1L, Bspatch.of64(of64Bytes(-1)))
        assertEquals(123456789L, Bspatch.of64(of64Bytes(123456789)))
        assertEquals(-123456789L, Bspatch.of64(of64Bytes(-123456789)))
        assertEquals(Long.MAX_VALUE / 2, Bspatch.of64(of64Bytes(Long.MAX_VALUE / 2)))
    }

    @Test
    fun `apply pure diff patch produces new bytes`() {
        val dir = File(System.getProperty("java.io.tmpdir"), "bspt-" + System.nanoTime()).apply { mkdirs() }
        try {
            val old = "0123456789".toByteArray()
            val new = "ABCDEFGHIJ".toByteArray()
            val diff = ByteArray(10) { i -> ((new[i] - old[i]).toByte()) }
            val f = File(dir, "old.bin").apply { writeBytes(old) }
            val p = File(dir, "p.patch").apply { writeBytes(makePatch(listOf(Triple(10L, 0L, 0L)), diff, ByteArray(0))) }
            val n = File(dir, "new.bin")
            val size = Bspatch.apply(f, p, n)
            assertEquals(10L, size)
            assertEquals("ABCDEFGHIJ", n.readText())
        } finally {
            dir.listFiles()?.forEach { it.delete() }; dir.delete()
        }
    }

    @Test
    fun `apply with insert and seek segments`() {
        val dir = File(System.getProperty("java.io.tmpdir"), "bspt2-" + System.nanoTime()).apply { mkdirs() }
        try {
            // old="abcDEFghij"；ctrl=[(3,2,+0),(5,0,+0)]；diff 前3=0（copy abc）、extra="XY"；后5 diff=0（copy DEFgh）
            // new = "abc" + "XY" + "DEFgh"
            val old = "abcDEFghij".toByteArray()
            val diff = ByteArray(8) // 全 0：前 3 拷 old 原样，后 5 拷 old 原样
            val extra = "XY".toByteArray()
            val f = File(dir, "old.bin").apply { writeBytes(old) }
            val p = File(dir, "p.patch").apply {
                writeBytes(makePatch(listOf(Triple(3L, 2L, 0L), Triple(5L, 0L, 0L)), diff, extra))
            }
            val n = File(dir, "new.bin")
            Bspatch.apply(f, p, n)
            assertEquals("abcXYDEFgh", n.readText())
        } finally {
            dir.listFiles()?.forEach { it.delete() }; dir.delete()
        }
    }

    @Test
    fun `bad magic rejected`() {
        val dir = File(System.getProperty("java.io.tmpdir"), "bspt3-" + System.nanoTime()).apply { mkdirs() }
        try {
            val f = File(dir, "old.bin").apply { writeText("abc") }
            val p = File(dir, "bad.patch").apply { writeText("NOTAPATCH........") }
            var threw = false
            try {
                Bspatch.apply(f, p, File(dir, "n.bin"))
            } catch (e: Bspatch.BspatchException) {
                threw = true
            }
            assertTrue("bad magic must fail", threw)
        } finally {
            dir.listFiles()?.forEach { it.delete() }; dir.delete()
        }
    }

    @Test
    fun `corrupt patch body rejected`() {
        val dir = File(System.getProperty("java.io.tmpdir"), "bspt4-" + System.nanoTime()).apply { mkdirs() }
        try {
            val f = File(dir, "old.bin").apply { writeText("abc") }
            val good = makePatch(listOf(Triple(1L, 0L, 0L)), ByteArray(1), ByteArray(0))
            val bad = good.copyOf().also { it[40] = (it[40].toInt() xor 0xFF).toByte() } // ctrl 段内翻转
            val p = File(dir, "bad.patch").apply { writeBytes(bad) }
            var threw = false
            try {
                Bspatch.apply(f, p, File(dir, "n.bin"))
            } catch (t: Throwable) {
                threw = true
            }
            assertTrue("corrupt patch must fail", threw)
        } finally {
            dir.listFiles()?.forEach { it.delete() }; dir.delete()
        }
    }

    @Test
    fun `storage gate requires patch plus target plus margin`() {
        val mb = 1024L * 1024L
        assertTrue(Bspatch.storageOkForDelta(100L * mb, 10L * mb, 19L * mb))
        assertFalse("margin not satisfied", Bspatch.storageOkForDelta(10L * mb + 19L * mb, 10L * mb, 19L * mb))
        assertFalse(Bspatch.storageOkForDelta(1L * mb, 10L * mb, 19L * mb))
    }
}
