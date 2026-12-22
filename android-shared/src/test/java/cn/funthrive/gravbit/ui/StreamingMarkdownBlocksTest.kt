package cn.funthrive.gravbit.ui

import org.junit.Assert.assertEquals
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test

class StreamingMarkdownBlocksTest {
    @Test fun growingSnapshotsMatchTheFullParserAcrossPartialSyntax() {
        val samples = listOf(
            "👩🏽‍💻 开头\r\n\r\n## 标题\r\r正文\n \t\n。\r\n\r\n结尾",
            "正文\n\n> \\[\n\\frac{1}{2}\n\n中间\n\n> \\] 同行尾注\n\n后续",
            "开始\n\n\$\$\n一行\r\n\r\n下一行\n\$\$ still open\n\n\$\$\n\n公式之后",
            "头\n\n\\[\n> \$\$\n\nxxx\n\\[ 变为正文\n\n> \\] tail\n\n> \$\$\n\n尾",
            "表格\n| A | B |\n|---|---|\n| 一 | 二 |\n\n- 列表\n- 第二项\n\n后续",
            "开头\n\n```` kotlin\r\n\tval x = 1  \n\n```` text\n~~~~\n`````\n\n~~~ text\n\n  code  \n~~",
            "开头\n\n\\[\n\n临时段\n\n```bad`\n\n\\]\n\n~~~\n\n  code  \n~~~\n\n尾",
            "头\n\n内容 <|control\n\nmarker|> 继续\n\n末尾 <|unterminated\n${"a".repeat(45)}<|end|>",
            "头\n\n<|one|\n\n后续<|two|>\n\n尾",
            "推导\n\n\\[\\begin{aligned}\na &= b \\\\ \n\nc &= d\n\\end{aligned}\\] 尾。\n\n继续",
            "开始\n\n> \$\$a^2\n\n+ b^2\$\$\n\n继续",
        )
        for ((sampleIndex, sample) in samples.withIndex()) {
            val splitter = StreamingMarkdownBlocks()
            for (end in 0..sample.length) {
                val frame = sample.substring(0, end)
                assertEquals("sample=$sampleIndex end=$end", responseMarkdownBlocks(frame, streaming = true), splitter.blocks(frame))
            }
        }
    }

    @Test fun keepsCompleteBlocksAndPreviousSnapshotsWhenAppendingOrReplaying() {
        val splitter = StreamingMarkdownBlocks()
        val first = splitter.blocks("前段\n\n目前")
        val second = splitter.blocks("前段\n\n目前内容\n\n最后")
        assertSame(first[0], second[0])
        assertEquals(listOf("前段", "目前"), first.map { it.text })
        val replay = "前段\n\n目"
        assertEquals(responseMarkdownBlocks(replay), splitter.blocks(replay))
        assertEquals(listOf("前段", "目前内容", "最后"), second.map { it.text })
    }

    @Test fun longOutputOnlyRescansTheUnfinishedSuffix() {
        val source = (1..300).joinToString("\n\n") {
            "第${it}段 通过分隔空行保留已完成的内容。".repeat(10)
        }
        val splitter = StreamingMarkdownBlocks()
        var fullInput = 0L
        var incrementalInput = 0L
        val frameEnds = (37..source.length step 37).toList() + source.length
        for (end in frameEnds) {
            fullInput += end
            incrementalInput += end - splitter.completedOffset
            splitter.blocks(source.substring(0, end))
        }
        println("Markdown scan input units: full=$fullInput incremental=$incrementalInput frames=${frameEnds.size}")
        assertTrue("full=$fullInput incremental=$incrementalInput", incrementalInput * 50 < fullInput)
    }
}
