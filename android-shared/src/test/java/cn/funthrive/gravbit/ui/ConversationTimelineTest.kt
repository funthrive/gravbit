package cn.funthrive.gravbit.ui

import androidx.compose.ui.text.TextStyle
import cn.funthrive.gravbit.chat.ChatMessage
import cn.funthrive.gravbit.chat.Fragment
import cn.funthrive.gravbit.chat.MsgStatus
import cn.funthrive.gravbit.chat.Role
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class ConversationTimelineTest {
    private val lines = (1..41).map { "第 $it 行，含有中文、Emoji 🧪 和 **加粗内容**。" }
    private val denseText = lines.joinToString("\n")

    private fun historicalReply(id: Long) = ChatMessage(
        id, null, Role.ASSISTANT, MsgStatus.FINISHED, false, false, 0L, "",
        mutableListOf(Fragment.Response("历史正文 $id")),
    )

    @Test
    fun sendingAndFinishingOnlyBuildsTheNewHistoricalReply() {
        val memo = ReplyLayoutMemo()
        val history = (1L..24L).map(::historicalReply)
        var builds = 0
        fun rebuild(messages: List<ChatMessage>, live: Long? = null) {
            memo.retainMessages(messages)
            messages.filter { it.id != live }.forEach { reply ->
                memo.layoutFor(reply, null) { builds++; null }
            }
        }
        rebuild(history)
        val reply = historicalReply(25)
        rebuild(history + reply, live = reply.id)
        assertEquals(24, builds)
        rebuild(history + reply)
        assertEquals(25, builds)
    }

    @Test
    fun editedReplacedOrRemovedHistoryDoesNotReuseStaleLayouts() {
        val memo = ReplyLayoutMemo()
        val original = historicalReply(3)
        val seen = mutableListOf<String>()
        fun read(message: ChatMessage, variant: String? = null) = memo.layoutFor(message, variant) {
            seen += variant ?: (it.single() as Fragment.Response).content
            null
        }
        read(original)
        read(original, "旧版本")
        read(original)
        original.fragments[0] = Fragment.Response("恢复后的回答")
        original.rev.intValue++
        read(original)
        val replacement = original.copy(fragments = mutableListOf(Fragment.Response("同步后的回答")))
        read(replacement)
        memo.retainMessages(emptyList())
        read(replacement)
        assertEquals(listOf("历史正文 3", "旧版本", "历史正文 3", "恢复后的回答", "同步后的回答", "同步后的回答"), seen)
    }

    @Test
    fun denseTextSplitsOnlyAtExplicitBreaks() {
        val parts = splitDenseReplyLines(denseText)
        assertTrue(parts.size > 1)
        assertEquals(denseText, parts.joinToString("\n"))
        assertTrue(parts.all { it.lines().size <= 8 })
    }

    @Test
    fun thinkingViewportOffsetsSkipDividerWithoutPreparingBlockText() {
        val blockSources = listOf("先算 \\(x=1\\)", "---", "后算 \\[y=2\\]").map {
            ReplyBlockSource(it, TextStyle(), emptyList(), null)
        }
        val section = ReplySection(0, blocks = blockSources)
        assertEquals(2, section.selectableBlocks)
        assertEquals(listOf(0, 1, 1), section.selectionOffsets.toList())
    }

    @Test
    fun searchRoundsShareOneThinkingHeadingThroughTheAnswerTransition() {
        val thinking = listOf(
            Fragment.Think("", elapsedSecs = 0),
            Fragment.Think("核对方案", elapsedSecs = 5),
            Fragment.ToolSearch(listOf("价格"), emptyList()),
            Fragment.Think("比较配置", elapsedSecs = 4),
            Fragment.ToolSearch(listOf("显存"), emptyList()),
            Fragment.Think(""),
        )
        assertEquals(ThinkingOverview(1, 9L, true), thinkingOverview(thinking, generating = true))
        assertEquals(ThinkingOverview(1, 9L, false), thinkingOverview(thinking, generating = false))
        assertEquals(
            ThinkingOverview(1, 9L, false),
            thinkingOverview(thinking + Fragment.Response("预算估算"), generating = true),
        )
        assertEquals(ThinkingOverview(0, null, true), thinkingOverview(listOf(Fragment.Think("")), generating = true))
    }

    @Test
    fun multilineMarkdownStaysIntact() {
        val structures = listOf(
            "| A | B |\n| --- | --- |\n| A1 | B1 |",
            "```py\n  print('a')\n```",
            "> 引用第一行\n> 引用第二行",
            "\\[\nx^2 + y^2 = z^2\n\\]",
            "- 第一项\n  - 第二项",
        )
        structures.forEach { structure ->
            val text = lines.take(8).joinToString("\n") + "\n" + structure + "\n" +
                lines.drop(8).joinToString("\n")
            assertEquals(listOf(text), splitDenseReplyLines(text))
        }
    }
}
