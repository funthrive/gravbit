package cn.funthrive.gravbit.ui

import androidx.compose.ui.unit.dp
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class PipeTableParseTest {
    @Test
    fun `only an odd backslash run escapes a pipe`() {
        assertEquals(
            listOf("A|B", "C\\\\", "D", "E|"),
            splitPipeRow("""| A\|B | C\\| D | E\|"""),
        )
        assertEquals(listOf("C\\\\"), splitPipeRow("""C\\|"""))
        assertNull(splitPipeRow("""text \| another"""))
    }

    @Test
    fun `matched code spans keep pipes and unmatched backticks keep splitting`() {
        assertEquals(
            listOf("``a ` b | c``", "`x|y`", "中文𠮷👩🏽‍💻"),
            splitPipeRow("| ``a ` b | c`` | `x|y` | 中文𠮷👩🏽‍💻 |"),
        )
        assertEquals(listOf("`unfinished", "second"), splitPipeRow("| `unfinished | second |"))
        assertEquals(listOf("``short |`", "second"), splitPipeRow("""| ``short \|` | second |"""))
        assertEquals(listOf("`x|y`"), splitPipeRow("""| `x\|y` |"""))
        assertNull(splitPipeRow("``a|b``"))
    }

    @Test
    fun `explicit short rows are filled and a mismatched paragraph starts after the table`() {
        val lines = listOf(
            "项目 | 数值 | 说明",
            ":--- | ---: | :---:",
            "| 甲 | 10 | 正常 |",
            "| 乙 | 20 |",
            "这句普通话有一个 | 管道符。",
            "后续内容 | 也属于正文 | 应完整保留",
        )

        val (table, next) = requireNotNull(parsePipeTable(lines, 0))
        assertEquals(listOf("项目", "数值", "说明"), table.header)
        assertEquals(listOf(MdAlign.Start, MdAlign.End, MdAlign.Center), table.aligns)
        assertEquals(listOf(listOf("甲", "10", "正常"), listOf("乙", "20", "")), table.rows)
        assertEquals(4, next)
        assertEquals("这句普通话有一个 | 管道符。", lines[next])
    }

    @Test
    fun `overflowing row is left whole and an invalid separator never creates a table`() {
        val rows = listOf("A | B", "--- | ---", "1 | 2", "| 3 | 4 | 5 |")
        val (table, next) = requireNotNull(parsePipeTable(rows, 0))
        assertEquals(listOf(listOf("1", "2")), table.rows)
        assertEquals("| 3 | 4 | 5 |", rows[next])
        assertNull(parsePipeTable(listOf("A | B", "| --- |"), 0))
        assertNull(parsePipeTable(listOf("A | B", "--- | x"), 0))
    }

    @Test
    fun `short formula and text fit in two columns without scrolling`() {
        val lines = listOf("| 字符 | 数学 |", "| :--- | ---: |", "| 表格中字𠮷 | \$\\sqrt{2}\$ |")
        val (table, _) = requireNotNull(parsePipeTable(lines, 0))
        val widths = tableColumnWidths(table, 328.dp)

        assertEquals(2, widths.size)
        assertTrue(widths[1] >= 116.dp)
        assertEquals(328f, widths.sumOf { it.value.toDouble() }.toFloat(), 0.01f)
    }
}
