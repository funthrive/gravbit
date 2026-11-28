package cn.funthrive.gravbit.net

/**
 * SSE（text/event-stream）解析，WHATWG 规范（chat-demo sse.ts 的 Kotlin 移植）：
 * 字节流 → UTF-8 → CRLF/LF/CR 切行 → 字段累积 → 空行派发；注释行（: keep-alive）忽略。
 */
class SseEvent(val event: String, val data: String)

class SseDecoder {
    private val sb = StringBuilder()
    private val data = StringBuilder()
    private var hasData = false
    private var eventType = ""

    /** 输入一段已解码文本，返回其中完整的事件 */
    fun push(text: String): List<SseEvent> {
        sb.append(text)
        val events = ArrayList<SseEvent>()
        var lineStart = 0
        val buf = sb
        var i = 0
        while (i < buf.length) {
            val c = buf[i]
            if (c == '\n') {
                // 结尾的 \n 直接成行
                processLine(buf.substring(lineStart, i))?.let { events.add(it) }
                lineStart = i + 1
            } else if (c == '\r') {
                // CRLF 或单独 CR；若 \r 是 CRLF 前半，跳过后面的 \n
                var end = i
                if (i + 1 < buf.length && buf[i + 1] == '\n') end = i + 1
                processLine(buf.substring(lineStart, i))?.let { events.add(it) }
                lineStart = end + 1
                i = end
            }
            i++
        }
        if (lineStart > 0) sb.delete(0, lineStart)
        return events
    }

    /** 流结束：未以空行结尾的残余事件按规范丢弃（结尾 CR 成行的例外已由 push 处理） */
    fun end(): List<SseEvent> {
        val rest = sb.toString()
        sb.setLength(0)
        val last = processLine(rest)
        return if (last != null) listOf(last) else emptyList()
    }

    private fun processLine(line: String): SseEvent? {
        if (line.isEmpty()) return dispatch()
        if (line.startsWith(":")) return null
        val colon = line.indexOf(':')
        val field = if (colon == -1) line else line.substring(0, colon)
        var value = if (colon == -1) "" else line.substring(colon + 1)
        if (value.startsWith(" ")) value = value.substring(1)
        when (field) {
            "data" -> {
                if (hasData) data.append('\n')
                data.append(value)
                hasData = true
            }
            "event" -> eventType = value
        }
        return null
    }

    private fun dispatch(): SseEvent? {
        if (!hasData) return null
        val e = SseEvent(eventType.ifBlank { "message" }, data.toString())
        data.setLength(0)
        hasData = false
        eventType = ""
        return e
    }
}
