package cn.funthrive.gravbit.ui

import org.junit.After
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ParagraphSelectTest {
    @After fun clearSelection() {
        BlockSelectState.close()
    }

    @Test fun endpointsExcludeDelimitingNewlines() {
        val text = "第一段\n\n第二段\n第三段"
        val r = BlockSelectState.paragraphRange(text, 5)
        assertEquals(5, r.start)
        assertEquals(8, r.end)
        assertEquals("第二段", text.substring(r.start, r.end))
        assertFalse(r.fallbackParagraph)
    }

    @Test fun firstAndLastParagraphUseTextEndpoints() {
        assertEquals(0, BlockSelectState.paragraphRange("首段\n尾段", 0).start)
        val last = BlockSelectState.paragraphRange("首段\n尾段", 4)
        assertEquals(3, last.start)
        assertEquals(5, last.end)
    }

    @Test fun emptyLineFallsBackToNearestNonemptyParagraph() {
        val text = "甲\n\n\n乙"
        val r = BlockSelectState.paragraphRange(text, 2)
        assertTrue(r.fallbackParagraph)
        assertEquals("甲", text.substring(r.start, r.end))
        val right = BlockSelectState.paragraphRange(text, 3)
        assertEquals("乙", text.substring(right.start, right.end))
    }

    @Test fun spanForUsesHalfOpenEndpoints() {
        val span = requireNotNull(BlockSelectState.halfOpenSpan("abc", 1, 2))
        assertEquals(1, span.first)
        assertEquals(1, span.last)
        assertEquals("b", "abc".substring(span.first, span.last + 1))
    }

    @Test fun paragraphSpanExcludesTheNextParagraph() {
        val text = "甲\n乙"
        val range = BlockSelectState.paragraphRange(text, 0)
        val span = requireNotNull(BlockSelectState.halfOpenSpan(text, range.start, range.end))
        assertEquals("甲", text.substring(span.first, span.last + 1))
    }

    @Test fun crlfIsOneParagraphSeparator() {
        val text = "甲乙\r\n丙丁"
        val range = BlockSelectState.paragraphRange(text, 1)
        assertEquals("甲乙", text.substring(range.start, range.end))
    }

    @Test fun displayNormalizesNewlinesWhileCitationOffsetsKeepSourceLength() {
        val beforeCitation = "第1行\r\n第2行\r\n第3行"
        val text = beforeCitation + "\r\n\r\n下一段\r同块另一行"
        val blocks = splitBodyBlocks(text)

        assertEquals(listOf("第1行\n第2行\n第3行", "下一段\n同块另一行"), blocks.map { it.text })
        assertEquals(17, blocks[1].start)
        assertEquals(0, blocks.indexOfLast { it.start <= beforeCitation.length })
    }

    @Test fun caretBoundariesFollowChineseCharactersAndWholeEmojiAndCombiningMarks() {
        val units = listOf("中", "文", "👍🏽", "👨‍👩‍👧‍👦", "e\u0301", "🇨🇳")
        val expected = units.runningFold(0) { total, unit -> total + unit.length }.toIntArray()
        val boundaries = BlockSelectState.graphemeBoundaries(units.joinToString(separator = ""))
        assertArrayEquals(expected, boundaries)
        for (index in 0 until boundaries.lastIndex) {
            val start = boundaries[index]
            val end = boundaries[index + 1]
            assertEquals(start, BlockSelectState.snapGrapheme(boundaries, start, towardsEnd = true))
            for (offset in start + 1 until end) {
                assertEquals(start, BlockSelectState.snapGrapheme(boundaries, offset, towardsEnd = false))
                assertEquals(end, BlockSelectState.snapGrapheme(boundaries, offset, towardsEnd = true))
            }
        }
    }

    @Test fun displayFragmentsIntersectTheSameRangeUsedForCopy() {
        val rows = "甲\t乙\n丙\t丁"
        BlockSelectState.openParagraph(10L, listOf("标题", rows, "下段"), 1, 6)
        assertEquals("丙\t丁", BlockSelectState.selectedText())
        assertNull(BlockSelectState.fragmentSpan(10L, blockIndex = 1, startOffset = 0, length = 3))
        assertEquals(0 until 1, BlockSelectState.fragmentSpan(10L, blockIndex = 1, startOffset = 4, length = 1))
        assertEquals(0 until 1, BlockSelectState.fragmentSpan(10L, blockIndex = 1, startOffset = 6, length = 1))

        BlockSelectState.selectAll()
        assertTrue(BlockSelectState.isAllSelected)
        assertEquals("标题\n\n$rows\n\n下段", BlockSelectState.selectedText())
        assertNull(BlockSelectState.fragmentSpan(11L, blockIndex = 1, startOffset = 4, length = 1))
    }

    @Test fun appendedStreamingTextPreservesSelectionWhileReplacementClearsIt() {
        BlockSelectState.openParagraph(10L, listOf("甲\n乙"), 0, 0)
        BlockSelectState.updateDocument(10L, listOf("甲\n乙丙"))
        assertEquals("甲", BlockSelectState.selectedText())
        BlockSelectState.updateDocument(10L, listOf("丁\n乙丙"))
        assertNull(BlockSelectState.msgId)
    }

    @Test fun allBlankTextHasEmptyHalfOpenRange() {
        val r = BlockSelectState.paragraphRange(" \n\t", 1)
        assertEquals(0, r.start)
        assertEquals(0, r.end)
        assertTrue(r.fallbackParagraph)
    }
}
