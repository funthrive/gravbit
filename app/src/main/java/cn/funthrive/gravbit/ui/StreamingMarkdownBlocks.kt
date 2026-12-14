package cn.funthrive.gravbit.ui

internal fun responseMarkdownBlocks(text: String, streaming: Boolean = false): List<BodyBlock> =
    scanBodyBlocks(ChatSanitize.sanitize(text), streaming).blocks

internal fun List<BodyBlock>.responseBlockIndexAt(position: Int): Int {
    val index = binarySearchBy(position) { it.start }
    return (if (index >= 0) index else -index - 2).coerceAtLeast(0)
}

/** Reuses blocks across snapshots of one append-only protocol fragment. */
internal class StreamingMarkdownBlocks {
    private val completed = ArrayList<BodyBlock>()
    private var previousLength = 0
    private var hasControlMarker = false
    var completedOffset = 0
        private set

    fun blocks(text: String): List<BodyBlock> {
        if (text.length <= previousLength) {
            completed.clear()
            completedOffset = 0
            hasControlMarker = false
            previousLength = 0
        }
        if (!hasControlMarker && text.indexOf("<|", (previousLength - 1).coerceAtLeast(0)) >= 0) {
            // A control marker can span blank lines and change the sanitized offsets.
            hasControlMarker = true
            completed.clear()
            completedOffset = 0
        }
        previousLength = text.length
        if (hasControlMarker) return responseMarkdownBlocks(text, streaming = true)

        val scan = scanBodyBlocks(text.substring(completedOffset), streaming = true)
        val suffix = if (completedOffset == 0) scan.blocks else scan.blocks.map { block ->
            block.copy(start = completedOffset + block.start)
        }
        val result = if (completed.isEmpty()) suffix else buildList(completed.size + suffix.size) {
            addAll(completed)
            addAll(suffix)
        }
        completed.addAll(suffix.subList(0, scan.completeCount))
        completedOffset += scan.completeOffset
        return result
    }
}
