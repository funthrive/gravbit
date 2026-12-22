package cn.funthrive.gravbit.chat

import cn.funthrive.gravbit.data.SessionStore
import java.io.BufferedReader
import java.io.InputStreamReader
import java.net.HttpURLConnection
import java.net.InetAddress
import java.net.InetSocketAddress
import java.net.ServerSocket
import java.net.URL
import java.util.concurrent.atomic.AtomicInteger
import java.util.concurrent.atomic.AtomicReference

import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class ShareImportTest {
    @get:Rule
    val temporaryFolder = TemporaryFolder()

    private fun message(
        id: Long,
        parent: Long?,
        role: Role,
        time: Double,
        fragments: JSONArray,
    ) = JSONObject()
        .put("message_id", id)
        .put("parent_id", parent ?: JSONObject.NULL)
        .put("role", role.name)
        .put("status", "FINISHED")
        .put("inserted_at", time)
        .put("fragments", fragments)

    private fun response(content: String, references: JSONArray = JSONArray()) =
        JSONObject().put("type", "RESPONSE").put("content", content).put("references", references)

    private fun payload(messages: JSONArray) = JSONObject().put("messages", messages)

    private fun sample(): JSONObject {
        val references = JSONArray()
            .put(JSONObject().put("id", 50).put("type", "TOOL_OPEN"))
            .put(JSONObject().put("id", 51).put("type", "TOOL_OPEN"))
        val assistantFragments = JSONArray()
            .put(JSONObject().put("type", "THINK").put("content", "think 1"))
            .put(JSONObject().put("type", "THINK").put("content", "think 2"))
            .put(JSONObject().put("type", "THINK").put("content", "think 3"))
            .put(
                JSONObject().put("type", "TOOL_SEARCH")
                    .put("queries", JSONArray().put(JSONObject().put("query", "query one")))
                    .put("results", JSONArray().put(
                        JSONObject().put("url", "https://example.com/search")
                            .put("title", "Search").put("snippet", "snippet"),
                    )),
            )
        for (id in 50L..53L) {
            assistantFragments.put(
                JSONObject().put("type", "TOOL_OPEN").put("id", id)
                    .put("result", JSONObject().put("url", "https://example.com/$id").put("title", "Page $id")),
            )
        }
        assistantFragments.put(response("answer [reference:0] and [reference:1]", references))
        return payload(
            JSONArray()
                .put(message(7, 6, Role.USER, 1795639197.6829998, JSONArray().put(
                    JSONObject().put("type", "REQUEST").put("content", "question"),
                )))
                .put(message(8, 7, Role.ASSISTANT, 1795639197.678, assistantFragments)),
        )
    }

    @Test
    fun acceptsOnlyExactOfficialHttpsLinks() {
        assertEquals("synthetic-share-01", ShareImport.parseLink(" https://chat.deepseek.com/share/synthetic-share-01 "))
        for (raw in listOf(
            "http://chat.deepseek.com/share/abc",
            "https://chat.deepseek.com.evil.test/share/abc",
            "https://chat.deepseek.com:443/share/abc",
            "https://user@chat.deepseek.com/share/abc",
            "https://chat.deepseek.com/share/abc?x=1",
            "https://chat.deepseek.com/share/abc#x",
            "https://chat.deepseek.com/share/abc/",
            "https://chat.deepseek.com/share/a.b",
        )) {
            try {
                ShareImport.parseLink(raw)
                fail("accepted $raw")
            } catch (error: ShareImportException) {
                assertEquals(ShareImportErrorKind.INVALID_LINK, error.kind)
            }
        }
    }

    @Test
    fun platformErrorsMapToDistinctImportStates() {
        val expected = mapOf(
            0 to ShareImportErrorKind.NETWORK,
            400 to ShareImportErrorKind.INVALID_LINK,
            401 to ShareImportErrorKind.AUTH_REQUIRED,
            404 to ShareImportErrorKind.NOT_FOUND,
            409 to ShareImportErrorKind.NETWORK,
            410 to ShareImportErrorKind.UNAVAILABLE,
            413 to ShareImportErrorKind.TOO_LARGE,
            429 to ShareImportErrorKind.RATE_LIMITED,
            502 to ShareImportErrorKind.UPSTREAM,
            503 to ShareImportErrorKind.RETRY,
            504 to ShareImportErrorKind.RETRY,
        )
        for ((status, kind) in expected) {
            try {
                ShareImport.parsePlatformResponse(status, "{}")
                fail("accepted HTTP $status")
            } catch (error: ShareImportException) {
                assertEquals(kind, error.kind)
            }
        }
    }

    @Test
    fun platformRateLimitsDistinguishSourceAndCarryRetryAfter() {
        val upstream = org.junit.Assert.assertThrows(ShareImportException::class.java) {
            ShareImport.parsePlatformResponse(429, """{"error":{"code":"UPSTREAM_BUSY"}}""", "3")
        }
        val local = org.junit.Assert.assertThrows(ShareImportException::class.java) {
            ShareImport.parsePlatformResponse(429, """{"error":{"code":"RATE_LIMITED"}}""", "0")
        }
        val unavailable = org.junit.Assert.assertThrows(ShareImportException::class.java) {
            ShareImport.parsePlatformResponse(503, "{}", "60")
        }
        val invalidDelay = org.junit.Assert.assertThrows(ShareImportException::class.java) {
            ShareImport.parsePlatformResponse(429, "{}", "999999999999999999999999999999")
        }
        assertEquals(ShareImportErrorKind.UPSTREAM_BUSY, upstream.kind)
        assertEquals(3L, upstream.retryAfterSeconds)
        assertEquals(ShareImportErrorKind.RATE_LIMITED, local.kind)
        assertEquals(0L, local.retryAfterSeconds)
        assertEquals(ShareImportErrorKind.RETRY, unavailable.kind)
        assertNull(unavailable.retryAfterSeconds)
        assertEquals(20L, invalidDelay.retryAfterSeconds)
    }

    @Test
    fun platformConflictsIdentifyDeletionAndHistoryReset() {
        for ((code, kind) in mapOf(
            "SHARE_IMPORT_DELETED" to ShareImportErrorKind.IMPORT_DELETED,
            "SHARE_IMPORT_RESET" to ShareImportErrorKind.IMPORT_RESET,
        )) {
            val error = org.junit.Assert.assertThrows(ShareImportException::class.java) {
                ShareImport.parsePlatformResponse(409, """{"error":{"code":"$code"}}""")
            }
            assertEquals(kind, error.kind)
            assertNull(error.retryAfterSeconds)
        }
    }

    @Test
    fun retryAfterUnderstandsSecondsAndHttpDates() {
        val nowMs = 784_111_775_500L
        assertEquals(4L, ShareImport.parseRetryAfter(" 0004 ", nowMs))
        assertEquals(0L, ShareImport.parseRetryAfter("0", nowMs))
        for (date in listOf(
            "Sun, 06 Nov 1994 08:49:37 GMT",
            "Sunday, 06-Nov-94 08:49:37 GMT",
            "Sun Nov  6 08:49:37 1994",
        )) {
            assertEquals(date, 2L, ShareImport.parseRetryAfter(date, nowMs))
        }
        assertEquals(0L, ShareImport.parseRetryAfter("Sun, 06 Nov 1994 08:49:37 GMT", nowMs + 3_000L))
        assertNull(ShareImport.parseRetryAfter("-1", nowMs))
        assertNull(ShareImport.parseRetryAfter("Sun, 06 Nov 1994 08:49:37 GMT invalid", nowMs))
    }

    @Test
    fun platformImportRequiresTypedSuccessAndARecognizedSessionId() {
        val id = "deepseek-sharehash-" + "a".repeat(61)
        val result = ShareImport.parsePlatformResponse(
            200, JSONObject().put("session_id", id).put("changed", true).put("added_messages", 4).toString(),
        )
        assertEquals(id, result.sessionId)
        assertEquals(ShareImportResult(true, 4), result.result)
        assertTrue(ShareImport.isImportedSessionId("deepseek-share-" + "a".repeat(65)))
        assertFalse(ShareImport.isImportedSessionId("deepseek-share-" + "a".repeat(66)))
        for (body in listOf(
            """{"session_id":"../other","changed":true,"added_messages":4}""",
            """{"session_id":"session-other","changed":true,"added_messages":4}""",
            """{"session_id":"deepseek-share-ab","changed":"true","added_messages":4}""",
            """{"session_id":"deepseek-share-ab","changed":true,"added_messages":"4"}""",
        )) {
            try {
                ShareImport.parsePlatformResponse(200, body)
                fail("accepted malformed response")
            } catch (error: ShareImportException) {
                assertEquals(ShareImportErrorKind.INVALID_DATA, error.kind)
            }
        }
    }

    @Test
    fun parsesSampleShapeAndKeepsFirstChildWithoutTimeSorting() {
        val data = sample()
        data.getJSONArray("messages").put(message(9, 7, Role.ASSISTANT, 1795639198.0, JSONArray().put(response("ignored branch"))))
        val session = ShareImport.parse("synthetic-share-01", data)

        assertEquals("deepseek-share-synthetic-share-01", session.id)
        assertEquals(2, session.messages.size)
        assertEquals("question", session.title)
        assertNull(session.messages[0].parentId)
        assertEquals(1L, session.messages[1].parentId)
        assertTrue(Archive.parseIso(session.messages[0].insertedAt) < Archive.parseIso(session.messages[1].insertedAt))
        val assistant = session.messages[1]
        assertEquals(3, assistant.fragments.count { it is Fragment.Think })
        val search = assistant.fragments.filterIsInstance<Fragment.ToolSearch>().single()
        assertEquals(listOf("query one"), search.queries)
        assertEquals("https://example.com/search", search.results.single().url)
        assertEquals(4, assistant.fragments.count { it is Fragment.ToolOpen })
        val answer = assistant.fragments.filterIsInstance<Fragment.Response>().single()
        assertEquals(2, answer.citations.size)
        assertEquals("https://example.com/50", answer.citations[0].url)
        assertTrue(answer.content.contains("[1](https://example.com/50)"))
    }

    /** 线上真实样本回归：status=FINISHED 但 result:null 的 TOOL_OPEN（工具打开无产出）不得整条判格式异常。 */
    @Test
    fun skipsToolOpenWithNullResultInsteadOfFailing() {
        val question = JSONArray().put(JSONObject().put("type", "REQUEST").put("content", "q"))
        val answerFragments = JSONArray()
            .put(
                JSONObject().put("type", "TOOL_OPEN").put("id", 11)
                    .put("status", "FINISHED").put("result", JSONObject.NULL),
            )
            .put(response("answer"))
        val data = payload(
            JSONArray()
                .put(message(1, null, Role.USER, 1795639072.395, question))
                .put(message(2, 1, Role.ASSISTANT, 1795639072.39, answerFragments)),
        )
        val session = ShareImport.parse("cgahi5y6a49h4p9w0w", data)
        assertEquals(2, session.messages.size)
        assertEquals(0, session.messages[1].fragments.count { it is Fragment.ToolOpen })
        assertEquals("answer", session.messages[1].fragments.filterIsInstance<Fragment.Response>().single().content)
    }

    @Test
    fun preservesHistoricalFileMetadataWithoutInventingFileIds() {
        val file = JSONObject().put("id", "file_1").put("file_name", "notes.pdf")
            .put("file_size", 12).put("inserted_at", 1795639197.6829998)
        val data = payload(JSONArray()
            .put(message(1, null, Role.USER, 1795639197.0, JSONArray()
                .put(JSONObject().put("type", "REQUEST").put("content", "read"))
                .put(JSONObject().put("type", "FILE").put("files", JSONArray().put(file)))))
            .put(message(2, 1, Role.ASSISTANT, 1795639198.0, JSONArray().put(response("done")))))
        val session = ShareImport.parse("file-sample", data)
        val restored = Archive.fromJson(Archive.toJson(session))!!
        val attachment = restored.messages[0].fragments.filterIsInstance<Fragment.Request>().single().images.single()

        assertEquals("notes.pdf", attachment.name)
        assertTrue(attachment.localOnly)
        assertTrue(attachment.noOriginal)
        assertNull(attachment.fileId)
        assertTrue(attachment.fileIds.isEmpty())
    }

    @Test
    fun unsafeReferencesStayAsTextWithoutCitations() {
        val data = sample()
        val references = data.getJSONArray("messages").getJSONObject(1).getJSONArray("fragments")
            .let { fragments ->
                (0 until fragments.length()).map { fragments.getJSONObject(it) }
                    .first { it.optString("type") == "RESPONSE" }.getJSONArray("references")
            }
        for (index in 0 until references.length()) {
            references.getJSONObject(index).put("type", "TOOL_SEARCH")
                .put("urls", JSONArray().put("javascript:alert(1)"))
        }
        val session = ShareImport.parse("unsafe", data)
        val answer = session.messages[1].fragments.filterIsInstance<Fragment.Response>().single()
        assertTrue(answer.citations.isEmpty())
        assertTrue(answer.content.contains("[reference:0]"))
        assertFalse(answer.content.contains("javascript:"))
    }

    @Test
    fun rejectsMalformedTreesAndDuplicateIds() {
        val data = sample()
        data.getJSONArray("messages").getJSONObject(0).remove("parent_id")
        assertInvalidData { ShareImport.parse("bad", data) }

        val duplicate = sample()
        duplicate.getJSONArray("messages").put(duplicate.getJSONArray("messages").getJSONObject(0))
        assertInvalidData { ShareImport.parse("bad", duplicate) }

        val unfinished = payload(JSONArray().put(
            message(1, null, Role.USER, 1.0, JSONArray().put(JSONObject().put("type", "REQUEST").put("content", "q"))),
        ))
        assertInvalidData { ShareImport.parse("bad", unfinished) }

        val wrongAlternation = payload(JSONArray()
            .put(message(1, null, Role.USER, 1.0, JSONArray().put(JSONObject().put("type", "REQUEST").put("content", "q"))))
            .put(message(2, 1, Role.USER, 2.0, JSONArray().put(JSONObject().put("type", "REQUEST").put("content", "q2")))))
        assertInvalidData { ShareImport.parse("bad", wrongAlternation) }
    }

    @Test
    fun stableIdAndMergePreserveLocalRichFragments() {
        val imported = ShareImport.parse("stable", sample())
        val local = Archive.fromJson(Archive.toJson(imported))!!
        val assistant = local.messages[1]
        val rich = assistant.fragments.toMutableList()
        rich.add(0, Fragment.Think("local-only thought"))
        assistant.fragments.clear()
        assistant.fragments.addAll(rich)
        val stored = Archive.toJson(local)
        val remote = ShareImport.parse("stable", sample())

        assertEquals(imported.id, remote.id)
        assertEquals(0, cn.funthrive.gravbit.net.Sync.mergeRemoteMessages(local, remote))
        assertEquals(2, local.messages.size)
        assertTrue(local.messages[1].fragments.any { it is Fragment.Think && it.content == "local-only thought" })
        assertEquals(stored, Archive.toJson(local))
    }

    @Test
    fun parsesShareSampleWithMultipleFragmentsWithoutLoss() {
        val json = javaClass.getResourceAsStream("/deepseek-share-sample.json")!!.bufferedReader().use { it.readText() }
        val payload = JSONObject(json).getJSONObject("data").get("biz_data")
        val session = ShareImport.parse("synthetic-share-01", payload)
        val assistant = session.messages[1]

        assertEquals(2, session.messages.size)
        assertEquals(3, assistant.fragments.count { it is Fragment.Think })
        assertEquals(1, assistant.fragments.count { it is Fragment.ToolSearch })
        assertEquals(4, assistant.fragments.count { it is Fragment.ToolOpen })
        assertEquals(13, assistant.fragments.filterIsInstance<Fragment.Response>().single().citations.size)
        assertEquals(Archive.toJson(session), Archive.toJson(Archive.fromJson(Archive.toJson(session))!!))
    }

    @Test
    fun persistsVerifiedSessionAndRepeatImportIsIdempotent() {
        val store = SessionStore(temporaryFolder.newFolder())
        val imported = ShareImport.parse("persist", sample())
        val first = ShareImport.persist(store, imported)
        val second = ShareImport.persist(store, ShareImport.parse("persist", sample()))

        assertTrue(first.changed)
        assertEquals(2, first.addedMessages)
        assertFalse(second.changed)
        assertEquals(0, second.addedMessages)
        assertEquals(Archive.toJson(imported), Archive.toJson(store.load(imported.id)!!))
    }

    @Test
    fun mockTransportUsesFixedOfficialUrlWithoutAccountCredentials() {
        val hits = AtomicInteger()
        val requested = AtomicReference<URL>()
        val cookie = AtomicReference<String>()
        val authorization = AtomicReference<String>()
        LocalServer { request ->
            hits.incrementAndGet()
            cookie.set(request.headers.entries.firstOrNull { it.key.equals("Cookie", true) }?.value)
            authorization.set(request.headers.entries.firstOrNull { it.key.equals("Authorization", true) }?.value)
            val envelope = JSONObject().put("code", 0).put("data", JSONObject()
                .put("biz_code", 0).put("biz_data", sample()))
            MockResponse(200, envelope.toString().toByteArray(), "application/json")
        }.use { server ->
            val local = URL("http://127.0.0.1:${server.port}/api/v0/share/content")
            val session = ShareImport.fetchWith("https://chat.deepseek.com/share/mock-sample") { url ->
                requested.set(url)
                local.openConnection() as HttpURLConnection
            }
            assertEquals("https://chat.deepseek.com/api/v0/share/content?share_id=mock-sample", requested.get().toString())
            assertEquals("deepseek-share-mock-sample", session.id)
            assertEquals(1, hits.get())
            assertNull(cookie.get())
            assertNull(authorization.get())
        }
    }

    @Test
    fun mockTransportDoesNotFollowRedirectsOrRetryRateLimits() {
        val hits = AtomicInteger()
        LocalServer {
            val count = hits.incrementAndGet()
            if (count == 1) MockResponse(302, headers = mapOf("Location" to "/redirect-target"))
            else MockResponse(429, headers = mapOf("Retry-After" to "4"))
        }.use { server ->
            val local = URL("http://127.0.0.1:${server.port}/")
            fun fetch() = ShareImport.fetchWith("https://chat.deepseek.com/share/mock-sample") {
                local.openConnection() as HttpURLConnection
            }
            try {
                fetch()
                fail("expected redirect failure")
            } catch (error: ShareImportException) {
                assertEquals(ShareImportErrorKind.UPSTREAM, error.kind)
            }
            assertEquals(1, hits.get())
            try {
                fetch()
                fail("expected rate limit failure")
            } catch (error: ShareImportException) {
                assertEquals(ShareImportErrorKind.UPSTREAM_BUSY, error.kind)
                assertEquals(4L, error.retryAfterSeconds)
            }
            assertEquals(2, hits.get())
        }
    }

    @Test
    fun mockTransportSeparatesDirectUpstreamOutagesFromRemovedShares() {
        for ((status, kind) in mapOf(
            404 to ShareImportErrorKind.NOT_FOUND,
            410 to ShareImportErrorKind.UNAVAILABLE,
            503 to ShareImportErrorKind.UPSTREAM,
            504 to ShareImportErrorKind.UPSTREAM,
        )) {
            LocalServer { MockResponse(status) }.use { server ->
                val local = URL("http://127.0.0.1:${server.port}/")
                val error = org.junit.Assert.assertThrows(ShareImportException::class.java) {
                    ShareImport.fetchWith("https://chat.deepseek.com/share/mock-sample") {
                        local.openConnection() as HttpURLConnection
                    }
                }
                assertEquals(kind, error.kind)
                assertNull(error.retryAfterSeconds)
            }
        }
    }

    @Test
    fun mockTransportEnforcesStreamingLimitWithoutContentLength() {
        LocalServer { MockResponse(200, ByteArray(5 * 1024 * 1024 + 1)) }.use { server ->
            val local = URL("http://127.0.0.1:${server.port}/")
            try {
                ShareImport.fetchWith("https://chat.deepseek.com/share/mock-sample") {
                    local.openConnection() as HttpURLConnection
                }
                fail("expected size failure")
            } catch (error: ShareImportException) {
                assertEquals(ShareImportErrorKind.TOO_LARGE, error.kind)
            }
        }
    }

    private data class MockRequest(val method: String, val target: String, val headers: Map<String, String>)
    private data class MockResponse(
        val status: Int,
        val body: ByteArray? = null,
        val contentType: String? = null,
        val headers: Map<String, String> = emptyMap(),
    )

    private class LocalServer(private val respond: (MockRequest) -> MockResponse) : AutoCloseable {
        val port: Int
        private val socket: ServerSocket
        private val thread: Thread

        init {
            socket = ServerSocket(0, 50, InetAddress.getByName("127.0.0.1"))
            port = socket.localPort
            thread = Thread({
                while (!socket.isClosed) {
                    val client = try { socket.accept() } catch (_: java.io.IOException) { break }
                    client.use {
                        val reader = BufferedReader(InputStreamReader(it.getInputStream(), Charsets.ISO_8859_1))
                        val requestLine = reader.readLine() ?: return@use
                        val parts = requestLine.split(' ')
                        if (parts.size < 2) return@use
                        val headers = linkedMapOf<String, String>()
                        while (true) {
                            val line = reader.readLine() ?: break
                            if (line.isEmpty()) break
                            val separator = line.indexOf(':')
                            if (separator > 0) headers[line.substring(0, separator)] = line.substring(separator + 1).trim()
                        }
                        val response = respond(MockRequest(parts[0], parts[1], headers))
                        val output = it.getOutputStream()
                        val header = StringBuilder("HTTP/1.1 ${response.status} Test\r\nConnection: close\r\n")
                        response.contentType?.let { header.append("Content-Type: ").append(it).append("\r\n") }
                        response.headers.forEach { (key, value) -> header.append(key).append(": ").append(value).append("\r\n") }
                        response.body?.let { header.append("Content-Length: ").append(it.size).append("\r\n") }
                        header.append("\r\n")
                        output.write(header.toString().toByteArray(Charsets.ISO_8859_1))
                        response.body?.let { bytes -> output.write(bytes) }
                        output.flush()
                    }
                }
            }, "share-import-test-server").apply { isDaemon = true; start() }
        }

        override fun close() {
            socket.close()
            thread.join(1_000)
        }
    }

    private fun assertInvalidData(block: () -> Unit) {
        try {
            block()
            fail("expected INVALID_DATA")
        } catch (error: ShareImportException) {
            assertEquals(ShareImportErrorKind.INVALID_DATA, error.kind)
        }
    }
}
