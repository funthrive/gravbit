package cn.funthrive.gravbit.net

import cn.funthrive.gravbit.chat.ChatMessage
import cn.funthrive.gravbit.chat.ChatSession
import cn.funthrive.gravbit.chat.Citation
import cn.funthrive.gravbit.chat.Fragment
import cn.funthrive.gravbit.chat.MsgStatus
import cn.funthrive.gravbit.chat.QaVariant
import cn.funthrive.gravbit.chat.Role
import cn.funthrive.gravbit.chat.SearchResult
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class SyncMergeTest {
    private fun msg(
        id: Long,
        role: Role,
        text: String,
        rich: Boolean = false,
    ): ChatMessage {
        val frags = mutableListOf<Fragment>()
        if (role == Role.USER) {
            frags.add(Fragment.Request(text))
        } else {
            if (rich) {
                frags.add(Fragment.Think("think-$id", 2))
                frags.add(
                    Fragment.ToolSearch(
                        queries = listOf("q-$id"),
                        results = listOf(SearchResult("https://example.com/$id", "t", "s", null, "example.com")),
                    ),
                )
            }
            frags.add(
                Fragment.Response(
                    content = text,
                    citations = if (rich) listOf(Citation("https://example.com/c$id", "c", "cited")) else emptyList(),
                ),
            )
        }
        val m = ChatMessage(
            id = id,
            parentId = if (id == 1L) null else id - 1,
            role = role,
            status = MsgStatus.FINISHED,
            thinkingEnabled = rich,
            searchEnabled = rich,
            accumulatedTokenUsage = 0L,
            insertedAt = "2026-11-24T00:00:0$id.000Z",
            fragments = frags,
        )
        if (rich) m.variants.add(QaVariant("old-q", "old-a"))
        return m
    }

    private fun session(id: String, msgs: List<ChatMessage>): ChatSession = ChatSession(
        id = id,
        title = "fixture",
        pinned = false,
        currentMessageId = msgs.lastOrNull()?.id ?: 0L,
        insertedAt = msgs.firstOrNull()?.insertedAt ?: "2026-11-24T00:00:00.000Z",
        updatedAt = "2026-11-24T00:00:00.000Z",
        messages = msgs.toMutableList(),
    )

    @Test
    fun mergeKeepsTwoRichLocalAndAppendsThirdRemoteTurn() {
        val local = session(
            "local",
            listOf(
                msg(1, Role.USER, "q1"),
                msg(2, Role.ASSISTANT, "a1", rich = true),
            ),
        )
        val remote = session(
            "remote",
            listOf(
                msg(1, Role.USER, "q1"),
                msg(2, Role.ASSISTANT, "a1"),
                msg(3, Role.USER, "q2"),
            ),
        )

        val appended = Sync.mergeRemoteMessages(local, remote)

        assertEquals(1, appended)
        assertEquals(3, local.messages.size)
        val rich = local.messages[1]
        assertTrue(rich.fragments.any { it is Fragment.Think })
        assertTrue(rich.fragments.any { it is Fragment.ToolSearch })
        assertTrue(rich.fragments.filterIsInstance<Fragment.Response>().single().citations.isNotEmpty())
        assertEquals(1, rich.variants.size)
        assertEquals(Role.USER, local.messages[2].role)
        assertEquals("q2", local.messages[2].fragments.filterIsInstance<Fragment.Request>().single().content)
        assertEquals(3L, local.currentMessageId)
        assertEquals(2L, local.messages[2].parentId)
    }

    @Test
    fun mergeNeverDeletesWhenRemoteHasFewerOrOlderTurns() {
        val local = session(
            "local",
            listOf(
                msg(1, Role.USER, "q1"),
                msg(2, Role.ASSISTANT, "a1", rich = true),
                msg(3, Role.USER, "q2"),
                msg(4, Role.ASSISTANT, "a2", rich = true),
            ),
        )
        val remote = session(
            "remote",
            listOf(
                msg(1, Role.USER, "q1"),
                msg(2, Role.ASSISTANT, "a1"),
            ),
        )

        val appended = Sync.mergeRemoteMessages(local, remote)

        assertEquals(0, appended)
        assertEquals(4, local.messages.size)
        assertTrue(local.messages[1].fragments.any { it is Fragment.Think })
        assertTrue(local.messages[3].fragments.any { it is Fragment.Think })
    }

    @Test
    fun mergeCompletesPartialAssistantAndKeepsRichFragments() {
        val local = session(
            "local",
            listOf(
                msg(1, Role.USER, "q1"),
                msg(2, Role.ASSISTANT, "a1", rich = true),
            ),
        )
        val remote = session(
            "remote",
            listOf(
                msg(1, Role.USER, "q1"),
                msg(2, Role.ASSISTANT, "a1 full answer"),
            ),
        )

        val changed = Sync.mergeRemoteMessages(local, remote)

        assertEquals(1, changed)
        assertEquals(2, local.messages.size)
        val rich = local.messages[1]
        assertEquals(
            "a1 full answer",
            rich.fragments.filterIsInstance<Fragment.Response>().single().content,
        )
        assertTrue(rich.fragments.any { it is Fragment.Think })
        assertTrue(rich.fragments.any { it is Fragment.ToolSearch })
        assertEquals(1, rich.variants.size)
    }

    @Test
    fun mergeCompletesThinkingOnlyPlaceholderAfterProcessDeath() {
        val pending = msg(2, Role.ASSISTANT, "", rich = true).apply {
            fragments.removeAll { it is Fragment.Response }
            status = MsgStatus.WIP
        }
        val local = session("local", listOf(msg(1, Role.USER, "question"), pending))
        val remote = session("remote", listOf(msg(1, Role.USER, "question"), msg(2, Role.ASSISTANT, "final answer")))

        assertEquals(1, Sync.mergeRemoteMessages(local, remote))
        assertEquals(2, local.messages.size)
        assertEquals(2L, local.currentMessageId)
        assertEquals("final answer", pending.fragments.filterIsInstance<Fragment.Response>().single().content)
        assertTrue(pending.fragments.any { it is Fragment.Think })
        assertEquals(MsgStatus.FINISHED, pending.status)
        assertEquals(0, Sync.mergeRemoteMessages(local, remote))
    }

    @Test
    fun mergeDoesNotFillPlaceholderForDifferentQuestion() {
        val pending = msg(2, Role.ASSISTANT, "").apply { fragments.clear() }
        val local = session("local", listOf(msg(1, Role.USER, "local question"), pending))
        val remote = session("remote", listOf(msg(1, Role.USER, "different question"), msg(2, Role.ASSISTANT, "another answer")))

        assertEquals(2, Sync.mergeRemoteMessages(local, remote))
        assertTrue(pending.fragments.isEmpty())
        assertEquals(4, local.messages.size)
    }

    @Test
    fun mergeAppendsSuffixToLastResponseAndPersistsStatusOnlyCorrection() {
        val pending = msg(2, Role.ASSISTANT, "first ", rich = true).apply {
            fragments.add(Fragment.Response("part "))
            status = MsgStatus.INCOMPLETE
        }
        val local = session("local", listOf(msg(1, Role.USER, "question"), pending))
        val remote = session("remote", listOf(msg(1, Role.USER, "question"), msg(2, Role.ASSISTANT, "first part completed")))

        assertEquals(1, Sync.mergeRemoteMessages(local, remote))
        val responses = pending.fragments.filterIsInstance<Fragment.Response>()
        assertEquals(listOf("first ", "part completed"), responses.map { it.content })
        assertTrue(responses.first().citations.isNotEmpty())
        pending.status = MsgStatus.INCOMPLETE
        assertEquals(1, Sync.mergeRemoteMessages(local, remote))
        assertEquals(MsgStatus.FINISHED, pending.status)
        assertEquals(0, Sync.mergeRemoteMessages(local, remote))
    }
}
