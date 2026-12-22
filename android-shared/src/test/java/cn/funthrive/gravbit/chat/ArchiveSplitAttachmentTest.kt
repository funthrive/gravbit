package cn.funthrive.gravbit.chat

import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Test

class ArchiveSplitAttachmentTest {
    @Test
    fun splitPartsRetainTheirOwnFilesAndSharedSourceAfterArchiveRoundTrip() {
        val source = SplitSource("report-upload", "report.docx", 53 * 1024 * 1024, canOpenParts = false)
        val parts = listOf(6_081_741, 2_500_000).mapIndexed { index, bytes ->
            AttImage(
                id = "split-part-$index",
                name = "report-part-$index.pdf",
                sizeBytes = bytes,
                mime = "application/pdf",
                isImage = false,
                fileId = "file-report-part-$index",
                state = "ready",
                splitSource = source,
            )
        }
        val images = requireNotNull(Archive.imagesToJson(parts))
        assertEquals(parts.first().sizeBytes, images.getJSONObject(0).getInt("size"))
        assertEquals(source.sizeBytes, images.getJSONObject(0).getJSONObject("split_source").getInt("size"))

        val serialized = JSONObject().put("images", images).toString()
        val restored = Archive.imagesFromJson(JSONObject(serialized))
        assertEquals(parts.map { it.sizeBytes }, restored.map { it.sizeBytes })
        assertEquals(parts.map { it.name }, restored.map { it.name })
        assertEquals(parts.map { it.fileId }, restored.flatMap { it.fileIds })
        assertEquals(listOf(source, source), restored.map { it.splitSource })
    }

    @Test
    fun legacyArchiveRetainsItsKnownSizeWithoutInventingAnOriginalSize() {
        val archived = JSONObject(
            """{"images":[{"name":"legacy.pdf","size":6081741,"mime":"application/pdf","file_id":"file-legacy"}]}""",
        )
        val restored = Archive.imagesFromJson(archived).single()
        assertEquals(6_081_741, restored.sizeBytes)
        assertNull(restored.splitSource)
        assertEquals("file-legacy", restored.fileId)
        val encoded = requireNotNull(Archive.imagesToJson(listOf(restored))).getJSONObject(0)
        assertFalse(encoded.has("split_source"))
    }
}
