package cn.funthrive.gravbit.chat

/** EXIF orientation maps encoded pixels to display pixels, including the two diagonal mirrors. */
internal enum class PhotoOrientation(
    val exif: Int, val xx: Int, val xy: Int, val yx: Int, val yy: Int,
) {
    NORMAL(1, 1, 0, 0, 1),
    FLIP_X(2, -1, 0, 0, 1),
    ROTATE_180(3, -1, 0, 0, -1),
    FLIP_Y(4, 1, 0, 0, -1),
    TRANSPOSE(5, 0, 1, 1, 0),
    ROTATE_90(6, 0, -1, 1, 0),
    TRANSVERSE(7, 0, -1, -1, 0),
    ROTATE_270(8, 0, 1, -1, 0);

    val swapsAxes: Boolean get() = xx == 0

    fun width(w: Int, h: Int): Int = if (swapsAxes) h else w
    fun height(w: Int, h: Int): Int = if (swapsAxes) w else h

    data class Crop(val left: Int, val top: Int, val right: Int, val bottom: Int)

    /** Map a horizontal band in display order back to its rectangular file region. */
    fun band(w: Int, h: Int, top: Int, bottom: Int): Crop {
        require(w > 0 && h > 0 && top >= 0 && top < bottom && bottom <= height(w, h))
        return when {
            yy == 1 -> Crop(0, top, w, bottom)
            yy == -1 -> Crop(0, h - bottom, w, h - top)
            yx == 1 -> Crop(top, 0, bottom, h)
            else -> Crop(w - bottom, 0, w - top, h)
        }
    }

    companion object {
        fun fromExif(code: Int): PhotoOrientation = entries.getOrNull(code - 1) ?: NORMAL

        /** Surface rotation constants are quarter turns counter to the device angle. */
        fun shutterRotation(sensorDegrees: Int, displayRotation: Int, previous: Int? = null): Int {
            val fallback = displayRotation.takeIf { it in 0..3 } ?: 0
            if (sensorDegrees !in 0..359) return previous ?: fallback
            if (previous != null) {
                val distance = (sensorDegrees + previous * 90) % 360
                if (minOf(distance, 360 - distance) < 53) return previous
            }
            return (4 - ((sensorDegrees + 45) / 90)) % 4
        }
    }
}
