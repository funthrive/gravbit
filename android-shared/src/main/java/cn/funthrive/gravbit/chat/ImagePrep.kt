package cn.funthrive.gravbit.chat

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.BitmapRegionDecoder
import android.os.Build
import java.io.ByteArrayOutputStream

/**
 * 附件图片预处理（CONTRACT §5.1 R20 终版，与网页端同口径）：
 * - **非长图**（长宽比 ≤2.5 且 高 ≤4096）：单边 >2048 → 缩到 2048（等比）+ WebP q90，全部适用；
 *   ≤2048 原字节直传（零损失）。
 * - **长图**（长宽比 >2.5 或 高 >4096）：**纵向切分**——片高 ≤4096（建议=min(4096, 宽×3)），
 *   片间重叠 60px 防切字，宽度不缩；每片独立 WebP q90，作为独立图片走 Files API（detail high）。
 *   切片数 >20 由 UI 提示 token 预算；附件卡仍只显示 1 张原图。
 * - GIF 直传（不拆帧）；单文件上限 64MB（超限压缩后仍超→拒）。
 * detail 恒 high（官方每图 token 上限 1024，超出不增细节）。
 */
object ImagePrep {

    const val MAX_SIDE = 8192
    const val MAX_SIDE_MANY = 4096
    const val MAX_FILE_BYTES = 64L * 1024 * 1024

    // R20 终版参数
    const val TARGET_SIDE = 2048
    const val LONG_RATIO = 2.5f
    const val LONG_HEIGHT = 4096
    const val SLICE_MAX_H = 4096
    const val SLICE_OVERLAP = 60

    class Prepared(val bytes: ByteArray, val mime: String, val note: String)

    class TooLarge(message: String) : Exception(message)

    /** 兼容旧调用：返回第一片（普通图/单切片场景） */
    fun prepare(context: Context, uri: android.net.Uri, imageCount: Int): Prepared =
        prepareBatch(context, uri, imageCount).first()

    /**
     * R20：按终版规则返回 1..N 片（长图切分；每片独立上传）。
     * 同时打 logcat GravbitImgPrep 记录源尺寸/片高/片数/矩形（取证）。
     */
    fun prepareBatch(context: Context, uri: android.net.Uri, imageCount: Int): List<Prepared> {
        val raw = context.contentResolver.openInputStream(uri)?.use { it.readBytes() }
            ?: throw TooLarge("无法读取图片")
        return prepareBatchBytes(raw, imageCount)
    }

    /** #109：从已持久化原件字节预处理（退后台/进程重建后重试同一路径）。 */
    fun prepareBatchBytes(raw: ByteArray, imageCount: Int): List<Prepared> {
        if (raw.isEmpty()) throw TooLarge("空文件")

        // GIF 透传（不拆帧=无损优先）
        if (raw.size >= 4 && raw[0] == 'G'.code.toByte() && raw[1] == 'I'.code.toByte() && raw[2] == 'F'.code.toByte()) {
            if (raw.size.toLong() > MAX_FILE_BYTES) throw TooLarge("GIF 超过 64MB")
            return listOf(Prepared(raw, "image/gif", "原样"))
        }

        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeByteArray(raw, 0, raw.size, bounds)
        val orientation = PhotoPixels.orientation(raw)
        val w = orientation.width(bounds.outWidth, bounds.outHeight)
        val h = orientation.height(bounds.outWidth, bounds.outHeight)
        if (w <= 0 || h <= 0) throw TooLarge("无法识别图片格式")

        // A-21：#017 审计修复——与 Web 同口径 ratio=h/w（纵向）；宽幅横图不再误判长图
        val verticalRatio = h.toFloat() / w
        val isLong = verticalRatio > LONG_RATIO || h > LONG_HEIGHT
        // R31（#038-⑧）：长图先缩宽到 8192 再切分（超宽不再整体压 2048）
        if (isLong) {
            if (w <= MAX_SIDE) return sliceLong(raw, w, h, orientation)
            // 超宽长图：逐片解码后缩到 8192 宽再切（不整图缩放，避免 OOM）
            return sliceLongWide(raw, w, h, MAX_SIDE, orientation)
        }

        // 非长图：≤2048 原样直传
        val maxSide = maxOf(w, h)
        if (maxSide <= TARGET_SIDE && orientation == PhotoOrientation.NORMAL) {
            return listOf(Prepared(raw, bounds.outMimeType ?: guessMime(raw), "原样"))
        }
        var sample = 1
        while (maxSide / (sample * 2) >= TARGET_SIDE) sample *= 2
        val opts = BitmapFactory.Options().apply { inSampleSize = sample }
        var bmp = BitmapFactory.decodeByteArray(raw, 0, raw.size, opts)
            ?: throw TooLarge("解码失败")
        if (maxOf(bmp.width, bmp.height) > TARGET_SIDE) {
            val scale = TARGET_SIDE.toFloat() / maxOf(bmp.width, bmp.height)
            val scaled = Bitmap.createScaledBitmap(
                bmp,
                (bmp.width * scale).toInt().coerceAtLeast(1),
                (bmp.height * scale).toInt().coerceAtLeast(1),
                true,
            )
            if (scaled !== bmp) bmp.recycle()
            bmp = scaled
        }
        bmp = PhotoPixels.upright(bmp, orientation)
        val bytes = compress(bmp)
        android.util.Log.d("GravbitImgPrep", "photo src=${w}x$h -> ${bmp.width}x${bmp.height} bytes=${bytes.size}")
        bmp.recycle()
        return listOf(Prepared(bytes, webpMime(), "已缩至≤2048"))
    }

    /**
     * R31（#038-⑧）：超宽长图（w>8192）——逐片解码原图区域，缩到 8192 宽后压缩；
     * 片高目标 2048（<4096 契约上限）以控制内存，片间重叠按比例换算 60px。
     */
    private fun sliceLongWide(raw: ByteArray, w: Int, h: Int, targetW: Int, orientation: PhotoOrientation): List<Prepared> {
        val scale = targetW.toFloat() / w
        val tSliceH = minOf(2048, targetW * 3)
        val srcSliceH = kotlin.math.ceil(tSliceH / scale).toInt().coerceAtLeast(256)
        val srcOverlap = kotlin.math.ceil(SLICE_OVERLAP / scale).toInt()
        val step = (srcSliceH - srcOverlap).coerceAtLeast(128)
        val dec = BitmapRegionDecoder.newInstance(raw, 0, raw.size, false)
            ?: throw TooLarge("解码失败")
        val out = ArrayList<Prepared>()
        var top = 0
        while (top < h) {
            val bottom = minOf(h, top + srcSliceH)
            val bmp = decodeBand(dec, orientation, top, bottom)
                ?: throw TooLarge("切片解码失败")
            val th = ((bottom - top) * scale).toInt().coerceAtLeast(1)
            val scaled = Bitmap.createScaledBitmap(bmp, targetW, th, true)
            if (scaled !== bmp) bmp.recycle()
            val bytes = compress(scaled)
            out.add(Prepared(bytes, webpMime(), "超宽长图切片 ${top}..$bottom"))
            scaled.recycle()
            if (bottom >= h) break
            top += step
        }
        dec.recycle()
        android.util.Log.d(
            "GravbitImgPrep",
            "long-split-wide src=${w}x$h targetW=$targetW tSliceH=$tSliceH srcSliceH=$srcSliceH overlapSrc=$srcOverlap count=${out.size}",
        )
        return out
    }

    /** 长图纵向切分：片高=min(4096, 宽×3)，重叠 60px，宽度不变 */
    private fun sliceLong(raw: ByteArray, w: Int, h: Int, orientation: PhotoOrientation): List<Prepared> {
        val sliceH = minOf(SLICE_MAX_H, maxOf(256, w * 3))
        if (h <= sliceH) {
            val dec = BitmapRegionDecoder.newInstance(raw, 0, raw.size, false)
                ?: throw TooLarge("解码失败")
            val bmp = decodeBand(dec, orientation, 0, h)
                ?: throw TooLarge("解码失败")
            dec.recycle()
            val bytes = compress(bmp)
            android.util.Log.d("GravbitImgPrep", "long-single src=${w}x$h sliceH=$sliceH rects=[0,0,$w,$h] bytes=${bytes.size}")
            bmp.recycle()
            return listOf(Prepared(bytes, webpMime(), "长图 1 片"))
        }
        val dec = BitmapRegionDecoder.newInstance(raw, 0, raw.size, false)
            ?: throw TooLarge("解码失败")
        val step = (sliceH - SLICE_OVERLAP).coerceAtLeast(128)
        val rects = ArrayList<Pair<Int, Int>>()
        var y = 0
        while (y < h) {
            val top = y
            val bottom = minOf(h, y + sliceH)
            rects.add(top to bottom)
            if (bottom >= h) break
            y += step
        }
        val out = ArrayList<Prepared>(rects.size)
        for ((top, bottom) in rects) {
            val bmp = decodeBand(dec, orientation, top, bottom)
                ?: throw TooLarge("切片解码失败")
            val bytes = compress(bmp)
            out.add(Prepared(bytes, webpMime(), "长图切片 ${top}..$bottom"))
            bmp.recycle()
        }
        dec.recycle()
        android.util.Log.d(
            "GravbitImgPrep",
            "long-split src=${w}x$h sliceH=$sliceH overlap=$SLICE_OVERLAP count=${out.size} rects=" +
                rects.joinToString(";") { (a, b) -> "[0,${a},$w,$b]" },
        )
        return out
    }

    private fun decodeBand(
        decoder: BitmapRegionDecoder,
        orientation: PhotoOrientation,
        top: Int,
        bottom: Int,
    ): Bitmap? {
        val crop = PhotoPixels.rect(orientation, decoder.width, decoder.height, top, bottom)
        val opts = BitmapFactory.Options().apply { inSampleSize = 1 }
        // Avoid doubling peak memory while rotating high-resolution bands.
        if (orientation != PhotoOrientation.NORMAL) {
            while (crop.width().toLong() * crop.height() / opts.inSampleSize /
                opts.inSampleSize > 12_000_000L
            ) opts.inSampleSize = opts.inSampleSize * 2
        }
        return decoder.decodeRegion(crop, opts)?.let { PhotoPixels.upright(it, orientation) }
    }

    private fun webpMime(): String =
        if (Build.VERSION.SDK_INT >= 30) "image/webp" else "image/jpeg"

    private fun compress(bmp: Bitmap): ByteArray {
        val out = ByteArrayOutputStream()
        val format = if (Build.VERSION.SDK_INT >= 30) Bitmap.CompressFormat.WEBP_LOSSY else Bitmap.CompressFormat.JPEG
        bmp.compress(format, 90, out)
        var bytes = out.toByteArray()
        if (bytes.size.toLong() > MAX_FILE_BYTES) {
            val bmp2 = BitmapFactory.decodeByteArray(bytes, 0, bytes.size)
            if (bmp2 != null) {
                val o2 = ByteArrayOutputStream()
                bmp2.compress(Bitmap.CompressFormat.JPEG, 80, o2)
                bmp2.recycle()
                bytes = o2.toByteArray()
            }
        }
        if (bytes.size.toLong() > MAX_FILE_BYTES) throw TooLarge("图片超过 64MB")
        return bytes
    }

    private fun guessMime(b: ByteArray): String = when {
        b.size >= 8 && b[0] == 0x89.toByte() && b[1] == 'P'.code.toByte() -> "image/png"
        b.size >= 3 && b[0] == 0xFF.toByte() && b[1] == 0xD8.toByte() -> "image/jpeg"
        b.size >= 4 && String(b, 0, 4, Charsets.ISO_8859_1) == "RIFF" -> "image/webp"
        else -> "application/octet-stream"
    }
}
