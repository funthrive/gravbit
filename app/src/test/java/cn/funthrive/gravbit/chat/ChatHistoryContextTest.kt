package cn.funthrive.gravbit.chat

import org.json.JSONArray
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ChatHistoryContextTest {
    @Test
    fun followUpKeepsQuestionsWhoseAnswersNeverProducedText() {
        val turns = arrayOf(
            question(1, "First subject"),
            answer(2, MsgStatus.FINISHED, Fragment.Think("Private reasoning"), Fragment.ToolSearch(listOf("query"), emptyList())),
            question(3, "Question after search"),
            answer(4, MsgStatus.INCOMPLETE, Fragment.Response("\n ")),
            question(5, "Question before failure"),
            answer(6, MsgStatus.FAILED, Fragment.Response("Interrupted text"), Fragment.TemplateResponse("Failed")),
            question(7, "Another unpaired question"),
            question(8, "What did I ask?"),
            answer(9, MsgStatus.WIP),
        )

        val messages = build(*turns, current = 8, text = "What did I ask?")

        assertEquals(List(5) { "user" }, roles(messages))
        assertEquals(
            listOf("First subject", "Question after search", "Question before failure", "Another unpaired question", "What did I ask?"),
            (0 until messages.length()).map { messages.getJSONObject(it).getString("content") },
        )
    }

    @Test
    fun skipsTheEntireRefusedTurnAndKeepsOrdinaryFailedQuestions() {
        val messages = build(
            question(1, "Refused question"),
            answer(2, MsgStatus.CONTENT_FILTER, Fragment.Response("Refused response")),
            question(3, "Question interrupted by a failure"),
            answer(4, MsgStatus.FAILED),
            question(5, "A new question"),
            current = 5, text = "A new question",
        )

        assertEquals(listOf("user", "user"), roles(messages))
        assertEquals("Question interrupted by a failure", messages.getJSONObject(0).getString("content"))
        assertEquals("A new question", messages.getJSONObject(1).getString("content"))
    }

    @Test
    fun keepsPlainRepliesAndRemovesLeakedProtocolFromHistoryAndPrefill() {
        val fullWidth = "<｜DSML｜calls>\n<｜DSML｜invoke name=\"search\">lookup</｜DSML｜invoke>\n</｜DSML｜calls>"
        val spaced = "< | DSML | calls>secret protocol</ | DSML | calls>"
        val messages = build(
            question(1, "Leaked protocol only"),
            answer(2, MsgStatus.FINISHED, Fragment.Response(fullWidth.take(6)), Fragment.Response(fullWidth.drop(6))),
            question(3, "Prose and leaked protocol"),
            answer(4, MsgStatus.INCOMPLETE, Fragment.Response("Before. $spaced After.")),
            question(5, "Continue"),
            answer(6, MsgStatus.WIP),
            current = 5, text = "Continue",
            prefix = "A valid beginning. <|DSML|invoke name=\"search\">unfinished",
        )

        assertEquals(listOf("user", "user", "assistant", "user", "assistant"), roles(messages))
        assertEquals("Leaked protocol only", messages.getJSONObject(0).getString("content"))
        assertEquals("Before.  After.", firstBlockText(messages, 2))
        assertEquals("A valid beginning.", firstBlockText(messages, 4))
        assertFalse(messages.toString().contains("DSML"))
        assertFalse(messages.toString().contains("unfinished"))
    }

    @Test
    fun currentQuestionIsIdentifiedByIdEvenWithRepeatedTextAndNoUsablePrefill() {
        val messages = build(
            question(1, "Same question"),
            answer(2, MsgStatus.FINISHED, Fragment.Response("Older answer")),
            question(3, "Same question"),
            answer(4, MsgStatus.WIP),
            current = 3, text = "Same question", prefix = "<|DSML|tool_calls>no answer</|DSML|tool_calls>",
        )

        assertEquals(listOf("user", "assistant", "user"), roles(messages))
        assertEquals("Same question", messages.getJSONObject(0).getString("content"))
        assertEquals("Older answer", firstBlockText(messages, 1))
        assertEquals("Same question", messages.getJSONObject(2).getString("content"))
    }

    @Test
    fun preservesAttachmentOnlyQuestionsAndCurrentUploadOptions() {
        val localOnly = AttImage("archive", "files.zip", 40, "application/zip", isImage = false,
            localOnly = true, fileId = "stored-file", state = "ready")
        val image = AttImage("photo", "image.png", 80, "image/png", fileId = "ready-image", state = "ready")
        val pending = AttImage("pending", "pending.png", 80, "image/png")
        val messages = build(
            question(1, "", pending),
            question(2, "", localOnly),
            answer(3, MsgStatus.FAILED),
            question(4, "", image),
            question(5, "", localOnly),
            current = 5, text = "", images = listOf(localOnly),
        )

        assertEquals(List(3) { "user" }, roles(messages))
        assertTrue(firstBlockText(messages, 0).contains("files.zip"))
        val oldImage = messages.getJSONObject(1).getJSONArray("content").getJSONObject(0)
        assertEquals("image", oldImage.getString("type"))
        assertEquals("ready-image", oldImage.getJSONObject("source").getString("file_id"))
        val currentFile = messages.getJSONObject(2).getJSONArray("content").getJSONObject(0)
        assertTrue(currentFile.getBoolean("local_only"))
        assertEquals("stored-file", currentFile.getJSONObject("source").getString("file_id"))
    }

    @Test
    fun keepsSignedReadLinkBlocksWhenTheHistoricalAnswerHasText() {
        val readLink = Fragment.ReadLink(listOf(ReadLinkResult(
            "https://example.invalid/", "An example", "test-signature",
            """{"type":"server_tool_use","id":"tool-1"}""",
            """{"type":"web_fetch_tool_result","tool_use_id":"tool-1"}""",
        )))
        val messages = build(
            question(1, "Read the first link"),
            answer(2, MsgStatus.FINISHED, readLink),
            question(3, "Read the second link"),
            answer(4, MsgStatus.FINISHED, readLink, Fragment.Response("An answer")),
            question(5, "Follow up"),
            current = 5, text = "Follow up",
        )

        assertEquals(listOf("user", "user", "assistant", "user"), roles(messages))
        val content = messages.getJSONObject(2).getJSONArray("content")
        assertEquals(listOf("server_tool_use", "web_fetch_tool_result", "text"),
            (0 until content.length()).map { content.getJSONObject(it).getString("type") })
    }

    private fun question(id: Long, question: String, vararg images: AttImage) =
        message(id, Role.USER, MsgStatus.FINISHED, listOf(Fragment.Request(question, images.toMutableList())))

    private fun answer(id: Long, status: MsgStatus, vararg fragments: Fragment) =
        message(id, Role.ASSISTANT, status, fragments.toList())

    private fun message(id: Long, role: Role, status: MsgStatus, fragments: List<Fragment>) =
        ChatMessage(id, (id - 1).takeIf { it > 0 }, role, status, true, true, 0L, "", fragments.toMutableList())

    private fun build(
        vararg history: ChatMessage,
        current: Long,
        text: String,
        images: List<AttImage> = emptyList(),
        prefix: String? = null,
    ): JSONArray {
        val session = ChatSession("history", null, false, history.last().id, "", "", history.toList())
        return ChatEngine.buildMessages(session, current, text, images, prefix, ChatEngine.MODEL_FLAGSHIP)
    }

    private fun roles(messages: JSONArray): List<String> =
        (0 until messages.length()).map { messages.getJSONObject(it).getString("role") }

    private fun firstBlockText(messages: JSONArray, index: Int): String =
        messages.getJSONObject(index).getJSONArray("content").getJSONObject(0).getString("text")
}
