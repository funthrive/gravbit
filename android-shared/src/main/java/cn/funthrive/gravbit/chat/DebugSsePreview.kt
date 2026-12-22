package cn.funthrive.gravbit.chat

import android.util.Log
import java.io.ByteArrayOutputStream
import java.io.InputStream
import java.net.HttpURLConnection
import java.net.URL
import org.json.JSONObject

/** Exercises the production reader and publisher with a deterministic, local-only stream. */
internal class DebugSsePreview(private val math: Boolean) {
    private val mathThoughts = listOf(
        "先算 \\(x^2\\) 与 \\(y^2\\)，然后展开 \\(\\alpha^2",
        " + \\frac{3}{4}\\)。\n\n\\[\n\\begin{aligned}\na &= \\alpha^2",
        " + 3 \\\\\n\nb &= \\frac{5}{",
        "6}\n\\end{aligned}",
        "\n\\]\n\n" + (1..16).joinToString(" ") { "\\(z_{$it}=$it^2\\)" },
    )
    private val burstMathThoughts = buildList {
        add("\n\n继续展开。\n\n\\[\n\\begin{aligned}\ny &= 1")
        (2..12).forEach { term -> add(" + \\frac{$term}{${term + 1}}") }
        add(" \\\\\nz &= \\sqrt{13}\n\\end{aligned}")
        add("\n\\]\n\n推导结束。")
    }
    private val thoughts = if (math) mathThoughts + burstMathThoughts else List(42) { index ->
        "思考第 ${index + 1} 步，先核对已知条件，再检查推导是否完整。\n\n"
    }
    private val answer = List(100) { index ->
        "### 第 ${index + 1} 项\n\n这一段包含 Markdown、中文和 emoji 🧮。\n\n"
    }
    private val tail = "回答已完整结束。✓"
    private var frames = 0
    private var activeThinkFrames = 0
    private var answerFrames = 0
    private var firstAnswerHasCompletedThinking = false
    private var sawTailBeforeStop = false

    fun recordFrame(message: ChatMessage?) {
        if (message?.status != MsgStatus.WIP) return
        frames++
        val think = message.fragments.firstOrNull() as? Fragment.Think
        if (think != null && think.elapsedSecs == null && think.content.isNotBlank()) activeThinkFrames++
        val response = Archive.replyText(message)
        if (response.isNotBlank()) {
            if (answerFrames++ == 0) firstAnswerHasCompletedThinking = think?.elapsedSecs != null
            if (response.endsWith(tail)) sawTailBeforeStop = true
        }
    }

    fun recordCompletion(message: ChatMessage?) {
        val receivedThink = message?.fragments?.firstOrNull() as? Fragment.Think
        val fullThink = receivedThink?.content == thoughts.joinToString("")
        val fullAnswer = message?.let(Archive::replyText) == answer.joinToString("") + tail
        val elapsed = receivedThink?.elapsedSecs ?: 0
        val passed = message?.status == MsgStatus.FINISHED && fullThink && fullAnswer &&
            elapsed >= 4 && activeThinkFrames >= 5 && answerFrames in 2..20 &&
            firstAnswerHasCompletedThinking && sawTailBeforeStop
        Log.i(
            "GravbitStreamQA",
            "passed=$passed frames=$frames thinkFrames=$activeThinkFrames answerFrames=$answerFrames " +
                "elapsed=$elapsed fullThink=$fullThink fullAnswer=$fullAnswer " +
                "atomicTransition=$firstAnswerHasCompletedThinking flushedBeforeStop=$sawTailBeforeStop",
        )
    }

    fun openConnection(): HttpURLConnection = object : HttpURLConnection(URL("http://localhost/stream-preview")) {
        override fun connect() = Unit
        override fun disconnect() = Unit
        override fun usingProxy(): Boolean = false
        override fun getResponseCode(): Int = HTTP_OK
        override fun getOutputStream() = ByteArrayOutputStream()
        override fun getInputStream(): InputStream = chunks.asStream()
    }

    private data class Chunk(val pauseMs: Long, val events: String)

    private val chunks = buildList {
        add(Chunk(0, start("thinking", "thinking")))
        thoughts.forEachIndexed { index, paragraph ->
            val pause = when {
                !math -> 116L
                index < mathThoughts.size -> 1_500L
                index == thoughts.lastIndex -> 760L
                else -> 155L
            }
            add(Chunk(pause, delta("thinking", paragraph)))
        }
        add(Chunk(12, event("content_block_stop") + start("text", "text") + delta("text", "")))
        answer.chunked(4).forEach { group ->
            add(Chunk(6, group.joinToString("") { delta("text", it) }))
        }
        add(Chunk(6, delta("text", tail)))
        add(Chunk(if (math) 2_000 else 420, event("content_block_stop") + event("message_stop")))
    }

    private fun start(type: String, valueKey: String): String =
        event("content_block_start", "content_block", JSONObject().put("type", type).put(valueKey, ""))

    private fun delta(type: String, value: String): String =
        event("content_block_delta", "delta", JSONObject().put("type", "${type}_delta").put(type, value))

    private fun event(type: String, payloadKey: String? = null, payload: JSONObject? = null): String {
        val event = JSONObject().put("type", type)
        if (payloadKey != null) event.put(payloadKey, payload)
        return "event: $type\ndata: $event\n\n"
    }

    private fun List<Chunk>.asStream(): InputStream = object : InputStream() {
        private val chunks = this@asStream.iterator()
        private var bytes = ByteArray(0)
        private var offset = 0
        private val singleByte = ByteArray(1)

        override fun read() = if (read(singleByte, 0, 1) == -1) -1 else singleByte[0].toInt() and 0xFF

        override fun read(buffer: ByteArray, start: Int, length: Int): Int {
            if (length == 0) return 0
            if (offset == bytes.size) {
                if (!chunks.hasNext()) return -1
                val chunk = chunks.next()
                Thread.sleep(chunk.pauseMs)
                bytes = chunk.events.toByteArray(Charsets.UTF_8)
                offset = 0
            }
            val size = minOf(length, bytes.size - offset)
            bytes.copyInto(buffer, start, offset, offset + size)
            offset += size
            return size
        }
    }
}
