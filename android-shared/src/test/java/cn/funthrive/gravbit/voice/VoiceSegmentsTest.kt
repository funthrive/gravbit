package cn.funthrive.gravbit.voice

import org.junit.Assert.*
import org.junit.Test
import java.nio.ByteBuffer
import java.nio.ByteOrder

class VoiceSegmentsTest {
    private val voice = ShortArray(320) { 1600 }
    private val quiet = ShortArray(320)
    @Test fun silenceAndClicksNeverReachAsr() {
        val gate = VoiceSegments()
        repeat(3000) { i -> assertNull(gate.accept(if (i % 30 == 0) voice else quiet, true)) }
        assertNull(gate.finish())
        repeat(8) { assertNull(gate.accept(voice, true)) }
        assertNull(gate.finish())
        assertFalse(gate.speaking)
    }

    @Test fun deliversTwoWavesWithPreRollAndNoTrailingSilenceLoop() {
        val gate = VoiceSegments()
        repeat(2) {
            repeat(20) { gate.accept(quiet, false) }
            repeat(11) { assertNull(gate.accept(voice, true)) }
            assertTrue(gate.speaking)
            repeat(25) { assertNull(gate.accept(quiet, false)) }
            gate.accept(voice, true)
            repeat(35) { assertNull(gate.accept(quiet, false)) }
            val wav = requireNotNull(gate.accept(quiet, false))
            val buffer = ByteBuffer.wrap(wav).order(ByteOrder.LITTLE_ENDIAN)
            assertEquals("RIFF", String(wav, 0, 4))
            assertEquals(16000, buffer.getInt(24))
            assertEquals(1, buffer.getShort(22).toInt())
            assertEquals(16, buffer.getShort(34).toInt())
            assertEquals((9 + 11 + 25 + 1 + 8) * 640, buffer.getInt(40))
            assertEquals(wav.size - 44, buffer.getInt(40))
            assertEquals(1600, buffer.getShort(44 + 9 * 640).toInt())
            assertNull(gate.finish())
            assertFalse(gate.speaking)
        }
    }

    @Test fun manualCommitAndHardLimitOnlySendOnce() {
        val gate = VoiceSegments()
        repeat(15) { gate.accept(voice, true) }
        assertNotNull(gate.finish())
        assertNull(gate.finish())
        repeat(5499) { assertNull(gate.accept(voice, true)) }
        val final = requireNotNull(gate.accept(voice, true))
        assertTrue(final.size < 120 * 32000)
        assertFalse(gate.speaking)
    }

    @Test fun speechIsIncrementalAndDoesNotRepeatOrReadCode() {
        val reader = SpokenSentences()
        val first = "先说第一句，这里结束。"
        assertNull(reader.next("先说第一", false))
        assertEquals(first, reader.next(first, false))
        assertNull(reader.next(first, false))
        val answer = first + "\u0060\u0060\u0060ts\nprivateExample()\n\u0060\u0060\u0060最后一句〔资料2〕。"
        assertEquals("最后一句。", reader.next(answer, true))
        assertNull(reader.next(answer, true))
        assertEquals("OK", SpokenSentences().next("OK",true))
    }
}
