package cn.funthrive.gravbit.chat

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class PhotoOrientationTest {
    @Test fun allExifTransformsPlacePixelCornersCorrectly() {
        val expected = listOf("ABCDEF", "CBAFED", "FEDCBA", "DEFABC", "ADBECF", "DAEBFC", "FCEBDA", "CFBEAD")
        for (t in PhotoOrientation.entries) {
            val w = t.width(3, 2)
            val h = t.height(3, 2)
            val result = CharArray(6)
            for (y in 0..1) for (x in 0..2) {
                val u = t.xx * x + t.xy * y + if (t.xx < 0 || t.xy < 0) w - 1 else 0
                val v = t.yx * x + t.yy * y + if (t.yx < 0 || t.yy < 0) h - 1 else 0
                result[v * w + u] = 'A' + (y * 3 + x)
                val band = t.band(3, 2, v, v + 1)
                assertTrue(x in band.left until band.right && y in band.top until band.bottom)
            }
            assertEquals(expected[t.exif - 1], String(result))
        }
        assertEquals(PhotoOrientation.NORMAL, PhotoOrientation.fromExif(0))
        assertEquals(PhotoOrientation.NORMAL, PhotoOrientation.fromExif(255))
    }

    @Test fun orientedBandsReconstructWholeImage() {
        for (t in PhotoOrientation.entries) {
            val h = t.height(7000, 6000)
            val first = t.band(7000, 6000, 0, 4096)
            val last = t.band(7000, 6000, 4036, h)
            val overlap = if (t.swapsAxes) {
                minOf(first.right, last.right) - maxOf(first.left, last.left)
            } else minOf(first.bottom, last.bottom) - maxOf(first.top, last.top)
            assertEquals(60, overlap)
        }
    }

    @Test fun deviceOrientationIsStableAroundDiagonalAndFallsBackToDisplay() {
        assertEquals(1, PhotoOrientation.shutterRotation(-1, 1))
        assertEquals(3, PhotoOrientation.shutterRotation(90, 0))
        assertEquals(2, PhotoOrientation.shutterRotation(180, 0))
        assertEquals(1, PhotoOrientation.shutterRotation(270, 0))
        assertEquals(0, PhotoOrientation.shutterRotation(359, 0))
        assertEquals(0, PhotoOrientation.shutterRotation(49, 0, 0))
        assertEquals(3, PhotoOrientation.shutterRotation(54, 0, 0))
        assertEquals(3, PhotoOrientation.shutterRotation(44, 0, 3))
    }
}
