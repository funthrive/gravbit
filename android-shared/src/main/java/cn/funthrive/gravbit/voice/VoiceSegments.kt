package cn.funthrive.gravbit.voice

import java.io.ByteArrayOutputStream
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.math.sqrt

/** One frame is 20 ms. Retain a quarter second before speech and trim the final pause. */
internal class VoiceSegments {
    companion object {
        const val RATE = 16000
        const val FRAME = 320
        private const val PREFIX = 14
        private const val HANGOVER = 36
        private const val LIMIT = 110 * 50
    }
    private val preRoll = Array(PREFIX) { ShortArray(FRAME) }
    private var cursor = 0
    private var size = 0
    private var starts = 0
    private var quiet = 0
    private var voiced = 0
    private var frames = 0
    private val raw = ByteArrayOutputStream()
    private val buffer = ByteBuffer.allocate(FRAME * 2).order(ByteOrder.LITTLE_ENDIAN)
    var speaking = false
        private set
    var level = 0f
        private set

    private fun append(samples: ShortArray) {
        buffer.clear()
        buffer.asShortBuffer().put(samples)
        raw.write(buffer.array())
        frames++
    }

    fun accept(frame: ShortArray, speech: Boolean): ByteArray? {
        require(frame.size == FRAME)
        var sum = 0.0
        for (sample in frame) sum += sample.toDouble() * sample
        val rms = sqrt(sum / FRAME) / 32768
        level = (rms * 11).coerceIn(0.0, 1.0).toFloat()
        val hit = speech && rms >= 0.003
        if (!speaking) {
            frame.copyInto(preRoll[cursor])
            cursor = (cursor + 1) % PREFIX
            size = minOf(PREFIX, size + 1)
            starts = ((starts shl 1) or (if (hit) 1 else 0)) and 255
            if (Integer.bitCount(starts) < 5) return null
            speaking = true
            voiced = Integer.bitCount(starts)
            for (i in 0 until size) append(preRoll[(cursor + PREFIX - size + i) % PREFIX])
        } else {
            append(frame)
            if (hit) {
                voiced++
                quiet = 0
            } else quiet++
        }
        return if (quiet >= HANGOVER || frames >= LIMIT) finish() else null
    }

    fun finish(): ByteArray? {
        val retained = frames - (quiet - 8).coerceAtLeast(0)
        val result = if (voiced >= 9 && retained > 0) {
            val pcm = raw.toByteArray()
            val bytes = retained * FRAME * 2
            ByteBuffer.allocate(bytes + 44).order(ByteOrder.LITTLE_ENDIAN).apply {
                put("RIFF".toByteArray())
                putInt(36 + bytes)
                put("WAVEfmt ".toByteArray())
                putInt(16)
                putShort(1)
                putShort(1)
                putInt(RATE)
                putInt(RATE * 2)
                putShort(2)
                putShort(16)
                put("data".toByteArray())
                putInt(bytes)
                put(pcm, 0, bytes)
            }.array()
        } else null
        speaking = false
        starts = 0
        cursor = 0
        size = 0
        frames = 0
        quiet = 0
        voiced = 0
        raw.reset()
        return result
    }
}

/** Speak complete sentences as soon as they arrive. Do not say the same prefix twice. */
internal class SpokenSentences {
    private var consumed = 0
    private var prefix = ""
    private var fenced = false

    fun next(body: String, done: Boolean): String? {
        if (body.length <= consumed || (consumed > 0 && !body.startsWith(prefix, consumed - prefix.length))) return null
        val limit = minOf(body.length, consumed + 380)
        var end = consumed
        val minimum = if (consumed == 0) 8 else 66
        while (end < limit) {
            val ch = body[end++]
            if (end - consumed >= minimum && (ch in "。！？!?\n；" ||
                    (ch == '.' && (body.getOrNull(end)?.isWhitespace() == true || done && end == body.length)))) break
        }
        if (end == body.length && !done && end - consumed < 380 &&
            (end - consumed < minimum || body[end - 1] !in "。！？!?\n；")) return null
        if (end > consumed && body[end - 1].isHighSurrogate()) end--
        if (end <= consumed) return null
        val raw = body.substring(consumed, end)
        consumed = end
        prefix = body.substring((consumed - 32).coerceAtLeast(0), consumed)
        val result = StringBuilder()
        val parts = raw.split("\u0060\u0060\u0060")
        parts.forEachIndexed { i, part ->
            if (i != 0) fenced = !fenced
            if (!fenced) result.append(part)
        }
        return result.toString()
            .replace(Regex("""〔资料\d+〕|\[citation:\d+\]"""), "")
            .replace(Regex("""https?://\S+"""), "")
            .trim()
    }
}
