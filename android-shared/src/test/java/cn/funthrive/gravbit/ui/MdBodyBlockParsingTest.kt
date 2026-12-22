package cn.funthrive.gravbit.ui

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class MdBodyBlockParsingTest {
    @Test fun closingFenceRequiresTheSameMarkerEnoughCharactersAndNoInfo() {
        val code = "\n\tval first = 1  \n```\n\n~~~~\n```` kotlin\nlast"
        val fenced = "```` kotlin\n$code\n`````\t  "
        val source = "$fenced\n\n下一段"
        val blocks = splitBodyBlocks(source)

        assertEquals(2, blocks.size)
        assertEquals(source.indexOf("下一段"), blocks[1].start)
        assertEquals(listOf(MdChunk.C(code, "kotlin")), parseMdChunks(blocks[0].text))
    }

    @Test fun tildeFencesKeepCodeAndRawCrlfOffsets() {
        val source = "~~~ text\r\n\r\n  A\t \r\n```\r\n~~~~\r\n\r\n下一段"
        val blocks = splitBodyBlocks(source)

        assertEquals(2, blocks.size)
        assertEquals(source.indexOf("下一段"), blocks[1].start)
        assertTrue(blocks[0].raw.contains("\r\n  A\t \r\n"))
        assertEquals(listOf(MdChunk.C("\n  A\t \n```", "text")), parseMdChunks(blocks[0].text))
    }

    @Test fun unclosedFencesRetainLeadingAndTrailingCodeWhitespace() {
        val source = "~~~\n\n  first  \n\t  \n"
        val block = splitBodyBlocks(source).single()

        assertEquals(listOf(MdChunk.C("\n  first  \n\t  \n", null)), parseMdChunks(block.text))
    }

    @Test fun singleLineBacktickRunsWithABacktickInTheInfoAreOrdinaryText() {
        val source = "```literal```\n\n下一段"
        val blocks = splitBodyBlocks(source)

        assertEquals(2, blocks.size)
        assertNull(parseMdChunks(blocks.first().text))
    }

    @Test fun displayMathPreservesBlankLinesAndBypassesListAndTableParsing() {
        for ((open, close) in listOf("$$" to "$$", "\\[" to "\\]")) {
            val formula = "$open\n- x\n\n|a|b|\n|---|---|\n|c|d|\n$close"
            val source = "- 前一项\n$formula\n\n后一段"
            val blocks = splitBodyBlocks(source)

            assertEquals(2, blocks.size)
            assertEquals(source.indexOf("后一段"), blocks[1].start)
            val chunks = requireNotNull(parseMdChunks(blocks.first().text))
            assertTrue(chunks[0] is MdChunk.L)
            assertEquals(MdChunk.P(formula), chunks[1])
            assertTrue(MathText.parse(formula).single() is MathText.Seg.B)
        }
    }

    @Test fun currencyAndUnclosedDisplayMathDoNotHideFollowingBlocks() {
        val price = "价格 $8"
        val fenced = "~~~\n$$\n\n$$\n~~~"
        val source = "$price\n\n\\[\n\n$fenced\n\n下一段"
        val blocks = splitBodyBlocks(source)

        assertEquals(listOf(price, "\\[", fenced, "下一段"), blocks.map { it.text })
        assertEquals(listOf(MdChunk.C("$$\n\n$$", null)), parseMdChunks(blocks[2].text))
    }
}
