package cn.funthrive.gravbit.chat

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Matrix
import android.graphics.Rect
import android.net.Uri
import androidx.exifinterface.media.ExifInterface
import java.io.InputStream

internal object PhotoPixels {
    private fun readExif(open: () -> InputStream?): PhotoOrientation = try {
        open()?.use { input ->
            PhotoOrientation.fromExif(ExifInterface(input).getAttributeInt(ExifInterface.TAG_ORIENTATION, 1))
        } ?: PhotoOrientation.NORMAL
    } catch (_: Exception) {
        PhotoOrientation.NORMAL
    }

    fun orientation(bytes: ByteArray): PhotoOrientation = readExif { bytes.inputStream() }
    fun orientation(path: String): PhotoOrientation = readExif { java.io.File(path).inputStream() }
    fun orientation(context: Context, uri: Uri): PhotoOrientation = readExif { context.contentResolver.openInputStream(uri) }

    fun rect(orientation: PhotoOrientation, w: Int, h: Int, top: Int, bottom: Int): Rect =
        orientation.band(w, h, top, bottom).let { Rect(it.left, it.top, it.right, it.bottom) }

    /** Takes ownership of a raw BitmapFactory decode. Never pass a bitmap already auto-oriented by ImageDecoder. */
    fun upright(bitmap: Bitmap, transform: PhotoOrientation): Bitmap {
        if (transform == PhotoOrientation.NORMAL) return bitmap
        val matrix = Matrix().apply {
            setValues(floatArrayOf(
                transform.xx.toFloat(), transform.xy.toFloat(), 0f,
                transform.yx.toFloat(), transform.yy.toFloat(), 0f,
                0f, 0f, 1f,
            ))
        }
        val result = Bitmap.createBitmap(bitmap, 0, 0, bitmap.width, bitmap.height, matrix, false)
        if (bitmap !== result) bitmap.recycle()
        return result
    }
}
