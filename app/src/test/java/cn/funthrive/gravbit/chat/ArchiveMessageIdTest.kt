package cn.funthrive.gravbit.chat

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class ArchiveMessageIdTest {
    @Test
    fun repeatedIdsKeepMessagesAndReferencesWhenReadingAnOldLocalSession() {
        val session = requireNotNull(
            Archive.fromJson(
                """
                {"id":"legacy","current_message_id":20,"server_version":7,"messages":[
                    {"id":10,"role":"USER","fragments":[{"type":"REQUEST","content":"第一问"}]},
                    {"id":20,"parent_id":10,"role":"ASSISTANT","fragments":[{"type":"RESPONSE","content":"第一答"}]},
                    {"id":20,"parent_id":20,"role":"USER","fragments":[{"type":"REQUEST","content":"第二问"}]},
                    {"id":30,"parent_id":20,"role":"ASSISTANT","status":"WIP","stop_requested":true,
                        "pending_request_id":"12345678-1234-1234-1234-123456789abc",
                        "fragments":[{"type":"RESPONSE","content":"第二答"}]}
                ]}
                """.trimIndent(),
                localState = true,
            ),
        )

        assertEquals(listOf(1L, 2L, 3L, 4L), session.messages.map { it.id })
        assertEquals(listOf(null, 1L, 2L, 3L), session.messages.map { it.parentId })
        assertEquals(3L, session.currentMessageId)
        assertEquals(7L, session.serverVersion)
        assertEquals("第一问", Archive.questionText(session.messages[0]))
        assertEquals("第一答", Archive.replyText(session.messages[1]))
        assertEquals("第二问", Archive.questionText(session.messages[2]))
        val pending = session.messages.last()
        assertEquals("第二答", Archive.replyText(pending))
        assertEquals(MsgStatus.WIP, pending.status)
        assertEquals("12345678-1234-1234-1234-123456789abc", pending.pendingRequestId)
        assertTrue(pending.stopRequested)
    }

    @Test
    fun missingIdThatCollidesWithAnExplicitIdIsRepaired() {
        val session = requireNotNull(
            Archive.fromJson(
                """
                {"id":"fallback","messages":[
                    {"id":2,"role":"USER"},
                    {"parent_id":2,"role":"ASSISTANT"}
                ]}
                """.trimIndent(),
            ),
        )

        assertEquals(listOf(1L, 2L), session.messages.map { it.id })
        assertEquals(1L, session.messages.last().parentId)
        assertEquals(2L, session.currentMessageId)
    }

    @Test
    fun validSparseIdsAndBranchedCurrentMessageArePreserved() {
        val session = requireNotNull(
            Archive.fromJson(
                """
                {"id":"branched","current_message_id":29,"messages":[
                    {"id":11,"role":"USER"},
                    {"id":29,"parent_id":11,"role":"ASSISTANT"},
                    {"id":48,"parent_id":11,"role":"ASSISTANT"},
                    {"id":11,"role":"UNKNOWN"}
                ]}
                """.trimIndent(),
            ),
        )

        assertEquals(listOf(11L, 29L, 48L), session.messages.map { it.id })
        assertEquals(listOf(null, 11L, 11L), session.messages.map { it.parentId })
        assertEquals(29L, session.currentMessageId)
    }
}
