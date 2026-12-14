package cn.funthrive.gravbit.ui

import android.util.LruCache
import androidx.compose.ui.text.TextStyle
import cn.funthrive.gravbit.chat.ChatMessage
import cn.funthrive.gravbit.chat.Fragment
import cn.funthrive.gravbit.chat.MsgStatus
import cn.funthrive.gravbit.chat.Role
import cn.funthrive.gravbit.chat.SearchResult
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext

internal data class ConversationCitationResolver(val resultCount: Int) : (Int) -> String? {
    override fun invoke(number: Int): String? = if (number in 1..resultCount) number.toString() else null
}

internal data class ConversationRow(
    val message: ChatMessage,
    val layout: LongReplyLayout? = null,
    val section: ReplySection? = null,
    val first: Boolean = true,
) {
    val key: Any
        get() = if (first) message.id else "${message.id}:reply:${section?.fragmentIndex}:${section?.blockStart}"
}

internal data class ReplyBlockSource(
    val text: String,
    val style: TextStyle,
    val labels: List<String>,
    val citeResolver: ((Int) -> String?)?,
    val continuesParagraph: Boolean = false,
) {
    val selectable: Boolean = !isDividerBlock(text)

    fun prepare(cache: LruCache<ReplyBlockSource, ResponseBlock>): ResponseBlock =
        cache.get(this) ?: prepareBlock(text, style, labels, citeResolver = citeResolver).also { cache.put(this, it) }
}

internal data class ReplySection(
    val fragmentIndex: Int,
    val blockStart: Int = 0,
    val blocks: List<ReplyBlockSource> = emptyList(),
    val selectionStart: Int = 0,
    val lastBlock: Boolean = true,
) {
    val selectableBlocks = blocks.count { it.selectable }
    val selectionOffsets by lazy(LazyThreadSafetyMode.NONE) {
        var offset = 0
        IntArray(blocks.size) { index -> offset.also { if (blocks[index].selectable) offset++ } }
    }
    val paragraphContinuations = blocks.indices.filterTo(mutableSetOf()) { blocks[it].continuesParagraph }
}

internal data class ThinkingOverview(val firstIndex: Int, val elapsedSeconds: Long?, val active: Boolean)

internal fun thinkingOverview(fragments: List<Fragment>, generating: Boolean): ThinkingOverview? {
    var firstIndex = -1
    var elapsedSeconds: Long? = null
    var hasAnswer = false
    for ((index, fragment) in fragments.withIndex()) {
        when (fragment) {
            is Fragment.Think -> {
                val activeTail = generating && index == fragments.lastIndex && fragment.elapsedSecs == null
                if (fragment.content.isBlank() && !activeTail) continue
                if (firstIndex < 0) firstIndex = index
                fragment.elapsedSecs?.let { elapsedSeconds = (elapsedSeconds ?: 0L) + it }
            }
            is Fragment.Response -> hasAnswer = hasAnswer || fragment.content.isNotBlank()
            else -> Unit
        }
    }
    val tailThought = fragments.lastOrNull() as? Fragment.Think
    val stillThinking = generating && (!hasAnswer || (tailThought != null && tailThought.elapsedSecs == null))
    return if (firstIndex < 0) null else ThinkingOverview(firstIndex, elapsedSeconds, stillThinking)
}

internal class ReplyBlockCache : LruCache<ReplyBlockSource, ResponseBlock>(384 * 1024) {
    override fun sizeOf(key: ReplyBlockSource, value: ResponseBlock): Int =
        // Keep the same entry limit for small blocks and account for larger prepared text.
        maxOf(4096, key.text.length * 8 + value.parts.size * 512)
}

internal class LongReplyLayout(
    val fragments: List<Fragment>,
    val sections: List<ReplySection>,
    val results: List<SearchResult>,
    val citeResolver: (Int) -> String?,
    sources: List<ReplyBlockSource>,
    private val cache: LruCache<ReplyBlockSource, ResponseBlock>,
) {
    // The selection document stays addressable when its lazy list rows leave the viewport.
    val selectionText: List<String> = ReplySelectionText(sources, cache)
    val thinking by lazy(LazyThreadSafetyMode.NONE) { thinkingOverview(fragments, generating = false) }
    val citations by lazy(LazyThreadSafetyMode.NONE) {
        fragments.filterIsInstance<Fragment.Response>().flatMap { it.citations }.distinctBy { it.url }
    }

    fun prepare(section: ReplySection): List<ResponseBlock> = section.blocks.map { it.prepare(cache) }

    // The thinking viewport is a lazy list. Prepare only the blocks it actually requests.
    fun prepareForViewport(section: ReplySection): List<ResponseBlock> = object : AbstractList<ResponseBlock>() {
        override val size: Int get() = section.blocks.size
        override fun get(index: Int): ResponseBlock = section.blocks[index].prepare(cache)
    }
}

private class ReplySelectionText(
    private val sources: List<ReplyBlockSource>,
    private val cache: LruCache<ReplyBlockSource, ResponseBlock>,
) : AbstractList<String>(), LazySelectionText {
    override val size: Int = sources.size
    override fun get(index: Int): String = sources[index].prepare(cache).selectionText.orEmpty()
    override fun hasSameSources(other: LazySelectionText): Boolean =
        other is ReplySelectionText && sources == other.sources

    override fun separatorBefore(index: Int): String =
        if (sources[index].continuesParagraph) "\n" else "\n\n"
}

/** Holds one layout per historical message in the currently open conversation. */
internal class ReplyLayoutMemo {
    private data class Pending(
        val message: ChatMessage,
        val fragments: List<Fragment>,
        val revision: Int,
        val variant: String?,
        val snapshot: List<Fragment>,
    )

    private data class Entry(
        val message: ChatMessage,
        val fragments: List<Fragment>,
        val revision: Int,
        val variant: String?,
        val layout: LongReplyLayout?,
    )

    private val entries = HashMap<Long, Entry>()

    fun retainMessages(messages: List<ChatMessage>) {
        val ids = messages.mapTo(HashSet()) { it.id }
        entries.keys.retainAll(ids)
    }

    fun layoutFor(
        message: ChatMessage,
        variant: String?,
        build: (List<Fragment>) -> LongReplyLayout?,
    ): LongReplyLayout? {
        val revision = message.rev.intValue
        val fragments = message.fragments
        val entry = entries[message.id]
        if (entry != null && entry.message === message && entry.fragments === fragments &&
            entry.revision == revision && entry.variant == variant
        ) return entry.layout
        return build(fragments.toList()).also {
            entries[message.id] = Entry(message, fragments, revision, variant, it)
        }
    }

    fun merge(prepared: ReplyLayoutMemo) {
        entries.putAll(prepared.entries)
    }

    companion object {
        suspend fun prepareHistory(
            messages: List<ChatMessage>,
            parentUsers: Map<Long, ChatMessage>,
            streamingMessageId: Long?,
            keepWholeReply: Long?,
            variants: Map<Long, Int>,
            thoughtStyle: TextStyle,
            responseStyle: TextStyle,
            citeNumbers: Map<String, Int>,
            cache: LruCache<ReplyBlockSource, ResponseBlock>,
        ): ReplyLayoutMemo {
            // Read message state on the UI dispatcher. The worker only splits the frozen text.
            val pending = messages.mapNotNull { message ->
                if (!message.canSplitReply(streamingMessageId, keepWholeReply)) return@mapNotNull null
                val fragments = message.fragments
                Pending(message, fragments, message.rev.intValue, message.replyVariant(parentUsers, variants), fragments.toList())
            }
            return withContext(Dispatchers.Default) {
                val memo = ReplyLayoutMemo()
                for (reply in pending) {
                    ensureActive()
                    val layout = longReplyLayout(reply.snapshot, reply.variant, thoughtStyle, responseStyle, citeNumbers, cache)
                    memo.entries[reply.message.id] = Entry(reply.message, reply.fragments, reply.revision, reply.variant, layout)
                }
                memo
            }
        }
    }
}

private fun ChatMessage.canSplitReply(streamingMessageId: Long?, keepWholeReply: Long?): Boolean =
    role == Role.ASSISTANT && id != streamingMessageId && id != keepWholeReply && status != MsgStatus.WIP

private fun ChatMessage.replyVariant(parentUsers: Map<Long, ChatMessage>, variants: Map<Long, Int>): String? {
    val parent = parentUsers[parentId] ?: return null
    return parent.variants.getOrNull(variants[parent.id] ?: parent.variants.size)?.a
}

internal fun conversationRows(
    messages: List<ChatMessage>,
    parentUsers: Map<Long, ChatMessage>,
    streamingMessageId: Long?,
    keepWholeReply: Long?,
    variants: Map<Long, Int>,
    thoughtStyle: TextStyle,
    responseStyle: TextStyle,
    citeNumbers: Map<String, Int>,
    cache: LruCache<ReplyBlockSource, ResponseBlock>,
    layoutMemo: ReplyLayoutMemo,
): List<ConversationRow> {
    layoutMemo.retainMessages(messages)
    return buildList {
        for (message in messages) {
            val layout = if (message.canSplitReply(streamingMessageId, keepWholeReply)) {
                val variant = message.replyVariant(parentUsers, variants)
                layoutMemo.layoutFor(message, variant) { fragments ->
                    longReplyLayout(fragments, variant, thoughtStyle, responseStyle, citeNumbers, cache)
                }
            } else null
            if (layout == null) {
                add(ConversationRow(message))
            } else {
                layout.sections.forEachIndexed { index, section ->
                    add(ConversationRow(message, layout, section, first = index == 0))
                }
                add(ConversationRow(message, layout, first = false))
            }
        }
    }
}

private fun longReplyLayout(
    fragments: List<Fragment>,
    variant: String?,
    thoughtStyle: TextStyle,
    responseStyle: TextStyle,
    citeNumbers: Map<String, Int>,
    cache: LruCache<ReplyBlockSource, ResponseBlock>,
): LongReplyLayout? {
    val textSize = fragments.sumOf {
        when (it) {
            is Fragment.Think -> it.content.length
            is Fragment.Response -> (variant ?: it.content).length
            else -> 0
        }
    }
    if (textSize < 1_200) return null

    val results = fragments.filterIsInstance<Fragment.ToolSearch>().flatMap { it.results }.distinctBy { it.url }
    val citeResolver = ConversationCitationResolver(results.size)
    val sections = ArrayList<ReplySection>()
    val selection = ArrayList<ReplyBlockSource>()
    for ((index, fragment) in fragments.withIndex()) {
        when (fragment) {
            is Fragment.Think -> {
                if (fragment.content.isBlank()) continue
                val blocks = responseMarkdownBlocks(fragment.content).map {
                    ReplyBlockSource(it.text, thoughtStyle, emptyList(), null)
                }
                sections += ReplySection(index, blocks = blocks, selectionStart = selection.size)
                selection += blocks.filter { it.selectable }
            }
            is Fragment.Response -> {
                if (fragment.content.isBlank()) continue
                val source = responseMarkdownBlocks(variant ?: fragment.content)
                val labels = fragment.citations.mapIndexed { citeIndex, citation ->
                    val position = fragment.citePositions.getOrNull(citeIndex) ?: Int.MAX_VALUE
                    val block = source.responseBlockIndexAt(position)
                    block to (citeNumbers[citation.url] ?: (citeIndex + 1)).toString()
                }.groupBy({ it.first }, { it.second })
                val blocks = source.flatMapIndexed { blockIndex, block ->
                    val parts = splitDenseReplyLines(block.text)
                    parts.mapIndexed { partIndex, part ->
                        ReplyBlockSource(
                            part, responseStyle, labels[blockIndex].orEmpty().takeIf { partIndex == parts.lastIndex }.orEmpty(),
                            citeResolver, continuesParagraph = partIndex > 0,
                        )
                    }
                }
                var start = 0
                while (start < blocks.size) {
                    var end = start + 1
                    var characters = blocks[start].text.length
                    while (end < blocks.size && end - start < 3 && characters + blocks[end].text.length <= 900) {
                        characters += blocks[end].text.length
                        end++
                    }
                    val group = blocks.subList(start, end)
                    sections += ReplySection(index, start, group, selection.size, lastBlock = end == blocks.size)
                    selection += group.filter { it.selectable }
                    start = end
                }
            }
            is Fragment.ToolSearch -> if (fragment.results.isNotEmpty() || fragment.queries.isNotEmpty()) {
                sections += ReplySection(index)
            }
            is Fragment.TemplateResponse -> sections += ReplySection(index)
            is Fragment.ContentRisk -> if (fragment.content.isNotBlank()) sections += ReplySection(index)
            is Fragment.Tip -> if (fragment.content.isNotBlank()) sections += ReplySection(index)
            is Fragment.ToolOpen -> if (!fragment.title.isNullOrBlank() || !fragment.url.isNullOrBlank()) {
                sections += ReplySection(index)
            }
            else -> Unit
        }
    }
    val singleThought = sections.singleOrNull()?.let { fragments[it.fragmentIndex] is Fragment.Think } == true
    return if (sections.size > 1 || singleThought) {
        LongReplyLayout(fragments, sections, results, citeResolver, selection, cache)
    } else null
}

internal fun splitDenseReplyLines(text: String): List<String> {
    if (text.length <= 900 || '\n' !in text || '`' in text || MathText.hasMath(text)) return listOf(text)
    val lines = text.split('\n')
    // Keep any structure that Markdown interprets across a newline in the same layout.
    if (lines.size <= 8 || lines.any(::isDividerBlock) || parseMdChunks(text) != null) return listOf(text)
    return lines.chunked(8).map { it.joinToString("\n") }
}
