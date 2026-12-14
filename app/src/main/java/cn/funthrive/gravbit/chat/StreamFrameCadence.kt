package cn.funthrive.gravbit.chat

/** Coalesces small network deltas without changing their text or spacing. */
internal class StreamFrameCadence {
    private var lastPublishedAtMs = -MIN_INTERVAL_MS
    private var firstPendingAtMs: Long? = null
    private var pendingVisibleUnits = 0

    fun addText(text: String): Boolean {
        val limit = (BULK_SIZE - pendingVisibleUnits).coerceAtLeast(1)
        var units = 0
        var index = 0
        while (index < text.length && units < limit) {
            val codePoint = text.codePointAt(index)
            if (!Character.isWhitespace(codePoint) && !Character.isSpaceChar(codePoint)) units++
            index += Character.charCount(codePoint)
        }
        pendingVisibleUnits = (pendingVisibleUnits + units).coerceAtMost(BULK_SIZE)
        return units > 0
    }

    fun deadline(nowMs: Long, urgent: Boolean): Long {
        if (urgent || pendingVisibleUnits >= BULK_SIZE) return nowMs
        val firstPending = firstPendingAtMs ?: nowMs.also { firstPendingAtMs = it }
        val maxDeadline = firstPending + MAX_WAIT_MS
        val deadline = if (pendingVisibleUnits >= BATCH_SIZE) {
            minOf(maxDeadline, lastPublishedAtMs + MIN_INTERVAL_MS)
        } else {
            maxDeadline
        }
        return deadline.coerceAtLeast(nowMs)
    }

    fun published(nowMs: Long) {
        lastPublishedAtMs = nowMs
        firstPendingAtMs = null
        pendingVisibleUnits = 0
    }

    private companion object {
        const val MIN_INTERVAL_MS = 40L
        const val MAX_WAIT_MS = 80L
        const val BATCH_SIZE = 4
        const val BULK_SIZE = 24
    }
}
