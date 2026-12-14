package cn.funthrive.gravbit.net

import org.apache.commons.compress.compressors.bzip2.BZip2CompressorInputStream
import java.io.ByteArrayInputStream
import java.io.DataInputStream
import java.io.File
import java.io.FileOutputStream
import java.io.IOException
import java.io.RandomAccessFile

/**
 * #289：bspatch（BSDIFF40）纯 Kotlin 应用端。
 *
 * 选型：patch 生成端=PC python bsdiff4；应用端不引 JNI（需 NDK 工具链），本实现逐语义对齐
 * **python bsdiff4 的 C 实现**（core.c mod_patch）——它与官方 bspatch.c 有三处差异，均按生成端对齐：
 * ①[format] 偏移编码=小端 64 位、最高位为符号位、数值取其余 63 位（非补码）；
 * ②[src-bounds] old 读越界的字节跳过加法（官方是报 corrupt；bsdiff4 的 diff 算法会产出
 *   src_pos 出界的 control 段，属合法形态）；
 * ③[no-final-check] 不要求循环后 src_pos==old_size。
 * bzip2 三段流解压走 Apache Commons Compress（Apache-2.0，许可字面达标，零 NDK 依赖）。
 * 失败抛 [BspatchException] 由调用方回退全量。
 */
object Bspatch {

    class BspatchException(message: String) : IOException(message)

    /** bsdiff4 decode_int64：小端、bit63=符号位、数值=其余 63 位。 */
    internal fun of64(b: ByteArray, off: Int = 0): Long {
        var v = 0L
        for (i in 7 downTo 0) {
            v = (v shl 8) or (b[off + i].toLong() and 0xFF)
        }
        val magnitude = v and Long.MAX_VALUE
        return if (v < 0) -magnitude else magnitude
    }

    private fun readFully(input: java.io.InputStream, buf: ByteArray, len: Int) {
        var n = 0
        while (n < len) {
            val r = input.read(buf, n, len - n)
            if (r < 0) throw BspatchException("patch stream truncated")
            n += r
        }
    }

    /**
     * bspatch(old, patch) -> new；返回 newsize。产物完整写出后调用方须再校验 sha256。
     */
    fun apply(oldFile: File, patchFile: File, newFile: File): Long {
        val patch = patchFile.readBytes()
        if (patch.size < 32 || String(patch, 0, 8) != "BSDIFF40") {
            throw BspatchException("patch header invalid")
        }
        val ctrlLen = of64(patch, 8)
        val diffLen = of64(patch, 16)
        val newSize = of64(patch, 24)
        // bsdiff4 format.py：header=三段压缩长（ctrl/diff）+目标大小（dst_len）；%24 属解压后的 control
        if (ctrlLen < 0 || diffLen < 0 || newSize < 0) throw BspatchException("patch header sizes invalid")
        val ctrlEnd = 32 + ctrlLen
        val diffEnd = ctrlEnd + diffLen
        if (ctrlEnd > patch.size || diffEnd > patch.size) throw BspatchException("patch sections out of range")

        val ctrl = DataInputStream(BZip2CompressorInputStream(ByteArrayInputStream(patch, 32, ctrlLen.toInt())))
        val diff = BZip2CompressorInputStream(ByteArrayInputStream(patch, ctrlEnd.toInt(), diffLen.toInt()))
        val extra = BZip2CompressorInputStream(ByteArrayInputStream(patch, diffEnd.toInt(), patch.size - diffEnd.toInt()))

        newFile.delete()
        newFile.parentFile?.mkdirs()
        val out = newFile.outputStream().buffered()
        val old = RandomAccessFile(oldFile, "r")
        val oldLen = oldFile.length()
        val buf = ByteArray(64 * 1024)
        val oldBuf = ByteArray(64 * 1024)
        try {
            var srcPos = 0L
            var newPos = 0L
            while (newPos < newSize) {
                val c = ByteArray(24)
                readFully(ctrl, c, 24)
                val add = of64(c, 0)
                val insert = of64(c, 8)
                val seek = of64(c, 16)
                if (add < 0 || add > newSize - newPos) throw BspatchException("control x out of range")

                // diff 段（add 字节）：dst[j] = diff[j] + old[srcPos+j]；old 越界的字节跳过加法
                val validFrom = maxOf(0L, srcPos)
                val validTo = minOf(oldLen, srcPos + add) // exclusive
                var lead = validFrom - srcPos
                while (lead > 0) {
                    val r = minOf(lead, buf.size.toLong()).toInt()
                    readFully(diff, buf, r)
                    out.write(buf, 0, r)
                    lead -= r
                }
                val validLen = validTo - validFrom
                if (validLen > 0) {
                    old.seek(validFrom)
                    var done = 0L
                    while (done < validLen) {
                        val r = minOf(validLen - done, buf.size.toLong()).toInt()
                        readFully(diff, buf, r)
                        val got = old.read(oldBuf, 0, r)
                        if (got < 0) throw BspatchException("old file truncated")
                        for (i in 0 until got) {
                            buf[i] = (buf[i] + oldBuf[i]).toByte()
                        }
                        out.write(buf, 0, r)
                        done += got
                    }
                }
                var tail = add - (validFrom - srcPos) - validLen
                while (tail > 0) {
                    val r = minOf(tail, buf.size.toLong()).toInt()
                    readFully(diff, buf, r)
                    out.write(buf, 0, r)
                    tail -= r
                }
                srcPos += add
                newPos += add

                // extra 段（insert 字节）：原样拷贝
                var n = insert
                while (n > 0) {
                    val r = minOf(n, buf.size.toLong()).toInt()
                    readFully(extra, buf, r)
                    out.write(buf, 0, r)
                    n -= r
                }
                newPos += insert
                srcPos += seek
            }
            if (newPos != newSize) throw BspatchException("output size mismatch")
        } finally {
            runCatching { old.close() }
            runCatching { out.flush(); out.close() }
            runCatching { ctrl.close() }
            runCatching { diff.close() }
            runCatching { extra.close() }
        }
        return newSize
    }

    /** #289：增量下载前的存储门控（patch+目标产物+64MB 运行裕量）。 */
    fun storageOkForDelta(availableBytes: Long, patchSize: Long, targetSize: Long): Boolean =
        availableBytes >= patchSize + targetSize + 64L * 1024 * 1024
}
