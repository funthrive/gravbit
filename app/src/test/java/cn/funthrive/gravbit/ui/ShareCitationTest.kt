package cn.funthrive.gravbit.ui

import cn.funthrive.gravbit.chat.ChatMessage
import cn.funthrive.gravbit.chat.ChatSession
import cn.funthrive.gravbit.chat.Fragment
import cn.funthrive.gravbit.chat.MsgStatus
import cn.funthrive.gravbit.chat.Role
import cn.funthrive.gravbit.chat.SearchResult
import org.junit.Assert.assertEquals
import org.junit.Test

class ShareCitationTest {
    @Test
    fun exportResolvesOnlyInRangeCitationsAndPreservesLiteralContexts() {
        val result = shareCitationText(
            "A[citation:1] B[2] C[citation:3] D[3] `code [citation:1]` [link](https://a/[citation:1]) \$x[citation:1]\$",
            2,
        )
        assertEquals("A1 B2 C D[3] `code [citation:1]` [link](https://a/[citation:1]) \$x[citation:1]\$", result.text)
        assertEquals(listOf("1", "2"), result.citations.map { it.label })
        result.citations.forEach { assertEquals(it.label, result.text.substring(it.start, it.end)) }
        assertEquals("x [1] ", shareCitationText("x [1] [citation:1]", 0).text)
    }

    @Test
    fun messageOwnsOneNumberingDomainAcrossResponseFragments() {
        fun result(url: String) = SearchResult(url, "title", "snippet", null, null)
        fun message(id: Long, fragments: MutableList<Fragment>) = ChatMessage(
            id = id, parentId = null, role = Role.ASSISTANT, status = MsgStatus.FINISHED,
            thinkingEnabled = false, searchEnabled = true, accumulatedTokenUsage = 0L,
            insertedAt = "2026-11-26T00:00:00.000Z", fragments = fragments,
        )
        val first = message(1, mutableListOf(
            Fragment.ToolSearch(listOf("q"), listOf(result("a"), result("a"))),
            Fragment.Response("first[citation:1]"),
            Fragment.ToolSearch(listOf("q2"), listOf(result("b"))),
            Fragment.Response("second[citation:2]"),
        ))
        val second = message(2, mutableListOf(Fragment.Response("other[citation:1]")))
        val session = ChatSession(
            id = "s", title = "fixture", pinned = false, currentMessageId = 2,
            insertedAt = first.insertedAt, updatedAt = first.insertedAt,
            messages = mutableListOf(first, second),
        )
        val qas = shareSessions(listOf(session)).single().qas
        assertEquals(listOf(2, 0), qas.map { it.sourceCount })
        assertEquals("first[citation:1]second[citation:2]", qas.first().answer)
    }
}
