package cn.funthrive.gravbit.ui

import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.BaselineShift
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.sp
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** #192：块公式 + 独立 \tag 行并回公式；失败形态矩阵的分段口径。 */
class MathTextParseTest {

    @Test
    fun `nested emphasis works across a soft break without interpreting code delimiters`() {
        val rendered = MarkdownRender.toAnnotated(
            "先看**‘粗体\n*斜体* 与 `**原样**`’**，再看***两者***。\\*保留* 和 snake_case。",
            TextStyle(fontSize = 16.sp),
        )
        assertEquals("先看‘粗体\n斜体 与 **原样**’，再看两者。*保留* 和 snake_case。", rendered.text)
        assertTrue(rendered.spanStyles.any {
            it.item.fontWeight == FontWeight.Bold && rendered.text.substring(it.start, it.end) == "‘粗体\n斜体 与 **原样**’"
        })
        assertTrue(rendered.spanStyles.any {
            it.item.fontStyle == FontStyle.Italic && rendered.text.substring(it.start, it.end) == "斜体"
        })
        assertEquals(2, rendered.spanStyles.count { rendered.text.substring(it.start, it.end) == "两者" })
    }

    @Test
    fun `text scripts use a relative font size and keep code and unmatched tags literal`() {
        val rendered = MarkdownRender.toAnnotated(
            "**H<sub>2</sub>O 和 x<SUP>n+1</SUP>**，`<sub>原样</sub>`，<sup>未闭合",
            TextStyle(fontSize = 18.sp),
        )
        assertEquals("H2O 和 xn+1，<sub>原样</sub>，<sup>未闭合", rendered.text)
        val scripts = rendered.spanStyles.filter { it.item.baselineShift != null }
        assertEquals(listOf("2", "n+1"), scripts.map { rendered.text.substring(it.start, it.end) })
        assertEquals(listOf(BaselineShift.Subscript, BaselineShift.Superscript), scripts.map { it.item.baselineShift })
        assertTrue(scripts.all { it.item.fontSize == 0.75.em })
    }

    @Test
    fun `script tags cannot shrink another line of prose`() {
        val source = "x<sup>1\n这一行是 **普通正文**\n</sup> 和 H<sub>2</sub>O"
        val rendered = MarkdownRender.toAnnotated(source, TextStyle(fontSize = 18.sp))

        assertEquals("x<sup>1\n这一行是 普通正文\n</sup> 和 H2O", rendered.text)
        val script = rendered.spanStyles.single { it.item.baselineShift != null }
        assertEquals("2", rendered.text.substring(script.start, script.end))
    }

    @Test
    fun `currency prose and USD symbols do not become formulas`() {
        val source = "报价 \$12.50/月（**含税**），也可用 US\$ 结算。"
        val paragraph = prepareParagraph(source, TextStyle(fontSize = 16.sp), null)

        assertTrue(paragraph.mathRows.isEmpty())
        assertEquals("报价 \$12.50/月（含税），也可用 US\$ 结算。", paragraph.text)
        assertEquals(listOf(MathText.Seg.T("报价 \$19/月（含税+运费")), MathText.parse("报价 \$19/月（含税+运费"))
        assertEquals(
            listOf("x^2", "20\\text{，元}", "1，2", "1", "2x+1"),
            MathText.parse("报价\$12.50/月，公式\$x^2\$；\$20\\text{，元}\$、\$1，2\$、\$1\$、\$2x+1\$")
                .filterIsInstance<MathText.Seg.I>().map { it.tex },
        )
    }

    @Test
    fun `currency keeps following markdown while a wrapped formula keeps its selection offsets`() {
        val formula = "\$x_1^2\$"
        val source = "价格 \$499，**先看\n公式 $formula**。"
        val row = prepareParagraph(source, TextStyle(fontSize = 16.sp), null).mathRows.single() as MathRow.Line
        assertEquals("价格 \$499，先看\n公式 $formula。", row.text)
        val slot = row.formulas.single()
        assertEquals("价格 \$499，先看\n公式 ", row.slice(0, slot.marker.first).text)
        assertEquals("。", row.slice(slot.marker.last + 1, row.annotated.length).text)
        assertEquals(formula, row.text.substring(slot.displayedRange))
        assertTrue(row.annotated.spanStyles.any {
            it.item.fontWeight == FontWeight.Bold && it.start < slot.marker.first && it.end > slot.marker.last
        })
    }

    @Test
    fun `fallback citations stay visible after inline and display formulas`() {
        val style = TextStyle(fontSize = 16.sp)
        for (text in listOf("推导 \\(x_2\\)。", "推导\n\\[x_2\\]")) {
            val paragraph = prepareParagraph(text, style, { it.toString() }, labels = listOf("3"))
            val row = paragraph.mathRows.last() as MathRow.Line
            val citation = row.annotated.getStringAnnotations("cite", 0, row.annotated.length).single()
            assertEquals("3", citation.item)
            assertEquals("3", row.text.substring(row.textOffset(citation.start), row.textOffset(citation.end)))
            val suffix = if (text.endsWith("\\]")) "\n 3 " else " 3 "
            assertEquals(text + suffix, paragraph.text)
        }
    }

    @Test
    fun `matching backtick runs keep code literal in Markdown and math`() {
        val code = "𠮷 ` 👩🏽‍💻 e\u0301 | \$x\$"
        val span = "`` $code ``"
        val styled = MarkdownRender.toAnnotated("前 $span 后", TextStyle(fontSize = 16.sp))
        assertEquals("前 $code 后", styled.text)
        assertTrue(styled.spanStyles.any {
            it.item.fontFamily == FontFamily.Monospace && styled.text.substring(it.start, it.end) == code
        })
        val tex = "\\(y^2\\)"
        assertEquals(
            listOf(MathText.Seg.T("前 $span 后 "), MathText.Seg.I("y^2", tex)),
            MathText.parse("前 $span 后 $tex"),
        )
    }

    @Test
    fun `unclosed inline code does not consume actual formula`() {
        assertEquals(
            listOf(MathText.Seg.T("未闭合 `` 但是 "), MathText.Seg.I("y", "\$y\$")),
            MathText.parse("未闭合 `` 但是 \$y\$"),
        )
    }

    @Test
    fun `fenced body keeps dollar syntax and a shorter delimiter literal`() {
        val code = "  ````text\n\n\$x\$\n```\n𠮷\n````"
        val rendered = MarkdownRender.toAnnotated(code, TextStyle(fontSize = 16.sp))
        assertEquals("\n\$x\$\n```\n𠮷", rendered.text)
        assertEquals(
            listOf(MathText.Seg.T("$code\n"), MathText.Seg.I("y", "\$y\$")),
            MathText.parse("$code\n\$y\$"),
        )
    }

    @Test
    fun `quote math selection keeps original formula and hard line breaks`() {
        val quote = "开头 **原文**\n\n公式 \\(\\frac{1}{2}\\) 和 e\u0301"
        assertEquals(
            "开头 原文\n\n公式 \\(\\frac{1}{2}\\) 和 e\u0301",
            prepareParagraph(quote, TextStyle(fontSize = 16.sp), null, preserveBlankLines = true).text,
        )
    }

    @Test
    fun `mixed quote markers keep display math and closing prose together`() {
        val cases = "f(x) = \\begin{cases}x^2, & x \\le 1 \\\\\nax + b, & x > 1\\end{cases}"
        val closing = "\\] 若 \\(f(x)\\) 连续，求 \\(a,b\\)"
        val text = "> 设函数\n> \\[\n$cases\n$closing\n解析：代入边界值。"
        val chunks = parseMdChunks(splitBodyBlocks(text).single().text)
        val quote = "设函数\n\\[\n$cases\n$closing"
        assertEquals(listOf(MdChunk.Q(quote), MdChunk.P("解析：代入边界值。")), chunks)
        val formula = MathText.parse(quote).filterIsInstance<MathText.Seg.B>().single()
        assertEquals("\n$cases\n", formula.tex)
        assertEquals("\\[\n$cases\n\\]", formula.raw)
        val selection = prepareParagraph(quote, TextStyle(), null, preserveBlankLines = true).text
        assertTrue(selection.contains(formula.raw))
        assertTrue(selection.endsWith("若 \\(f(x)\\) 连续，求 \\(a,b\\)"))
    }

    @Test
    fun `prepared response uses the same formula slots and original text for selection and export`() {
        val inline = "\\(\\boxed{\\frac{1}{3}}\\)"
        val display = "\\[\n\\int_0^1 x^2\\,dx\n\\]"
        val literal = "\$x\$ 👩🏽‍💻 e\u0301"
        val raw = "> 求值 $inline[citation:2]\n> $display 尾句。\n\n" +
            "| 原样 | 公式 |\n| --- | --- |\n| `$literal` | $inline |\n\n" +
            "```text\n  $literal\n```"
        val blocks = responseMarkdownBlocks(raw).map { prepareBlock(it.text, TextStyle(fontSize = 16.sp), emptyList()) { it.toString() } }
        val quote = requireNotNull(blocks[0].parts.single().paragraph)
        assertEquals("求值 ${inline}2\n$display\n 尾句。", quote.text)
        val line = quote.mathRows.first() as MathRow.Line
        val cite = line.annotated.getStringAnnotations("cite", 0, line.annotated.length).single()
        assertEquals("2", line.text.substring(line.textOffset(cite.start), line.textOffset(cite.end)))
        val placement = line.formulas.single()
        assertEquals(inline, line.text.substring(line.textOffset(placement.marker.first), line.textOffset(placement.marker.last + 1)))

        val table = requireNotNull(blocks[1].parts.single().table)
        assertEquals("原样\t公式\n$literal\t$inline", table.text)
        assertEquals(inline, table.text.substring(table.rowOffsets[1][1]))
        assertEquals(emptyList<MathRender.Formula>(), table.rows[1][0].mathRows.formulaRequests())
        assertEquals(listOf(placement.request), table.rows[1][1].mathRows.formulaRequests())
        assertEquals("  $literal", blocks[2].selectionText)
    }

    @Test
    fun `blank lines and optional quote markers stay inside the display formula`() {
        val tex = "\\begin{aligned}\na &= b \\\\ \n\nc &= d\n\\end{aligned}"
        val text = "> 计算：\n> \$\$\n> \\begin{aligned}\na &= b \\\\ \n\n> c &= d\n\\end{aligned}\n> \$\$\n\n引用后的段落。"
        val blocks = splitBodyBlocks(text)
        assertEquals(2, blocks.size)
        val quote = (parseMdChunks(blocks.first().text)?.single() as MdChunk.Q).text
        assertEquals("\n$tex\n", MathText.parse(quote).filterIsInstance<MathText.Seg.B>().single().tex)
        assertEquals("引用后的段落。", blocks.last().text)
    }

    @Test
    fun `display formula can share delimiter lines with content in a thinking paragraph`() {
        val tex = "\\begin{aligned}\na &= b \\\\ \n\nc &= d\n\\end{aligned}"
        for ((open, close) in listOf("\\[" to "\\]", "\$\$" to "\$\$")) {
            val raw = "$open$tex$close"
            val source = "开始。\n\n$raw\n\n结束。"
            val blocks = responseMarkdownBlocks(source)
            assertEquals(listOf("开始。", raw, "结束。"), blocks.map { it.text })
            val formula = requireNotNull(prepareBlock(blocks[1].text, TextStyle(), emptyList(), citeResolver = null)
                .parts.single().paragraph).mathRows.filterIsInstance<MathRow.Block>().single()
            assertEquals(MathRender.Formula(tex, display = true), formula.request)
        }

        val quoted = "> 推导：\n> \\[$tex\\] 尾句。\n\n结束。"
        val quote = parseMdChunks(responseMarkdownBlocks(quoted).first().text)?.single() as MdChunk.Q
        assertEquals("推导：\n\\[$tex\\] 尾句。", quote.text)
    }

    @Test
    fun `unclosed quote math does not consume later fenced code or display math`() {
        val text = "> 未输入完\n> \\[\n\n```tex\n\\]\n```\n\n\\[\nx^2\n\\]"
        val blocks = splitBodyBlocks(text)
        assertEquals(3, blocks.size)
        assertEquals(listOf(MdChunk.Q("未输入完\n\\[")), parseMdChunks(blocks[0].text))
        assertEquals(listOf(MdChunk.C("\\]", "tex")), parseMdChunks(blocks[1].text))
        assertEquals("\nx^2\n", MathText.parse(blocks[2].text).filterIsInstance<MathText.Seg.B>().single().tex)
    }

    @Test
    fun `tag line after display dollar merges into block`() {
        val src = "\$\$F(s)=L[t]\$\$\n\\tag{1}\n\$\$G(s)=L[e^{at}]\$\$"
        val segs = MathText.parse(src)
        assertEquals(2, segs.size)
        val b0 = segs[0] as MathText.Seg.B
        assertEquals("F(s)=L[t]\n\\tag{1}", b0.tex)
        assertTrue(b0.raw.contains("\\tag{1}"))
        val b1 = segs[1] as MathText.Seg.B
        assertEquals("G(s)=L[e^{at}]", b1.tex)
    }

    @Test
    fun `tag star and nonumber also merge`() {
        val src = "\\[A\\]\n\\tag*{2}\n\\[B\\]\n\\nonumber\n\\[C\\]\n\\notag"
        val segs = MathText.parse(src)
        assertEquals(3, segs.size)
        assertEquals("A\n\\tag*{2}", (segs[0] as MathText.Seg.B).tex)
        assertEquals("B\n\\nonumber", (segs[1] as MathText.Seg.B).tex)
        assertEquals("C\n\\notag", (segs[2] as MathText.Seg.B).tex)
    }

    @Test
    fun `non tag line after block stays text`() {
        val src = "\$\$A\$\$\n\\tagx{1}\n"
        val segs = MathText.parse(src)
        assertTrue(segs[0] is MathText.Seg.B)
        assertTrue(segs.any { it is MathText.Seg.T && it.s.contains("tagx") })
    }

    @Test
    fun `empty formula keeps raw for plain fallback`() {
        val segs = MathText.parse("\$\$\$\$")
        val b = segs[0] as MathText.Seg.B
        assertEquals("", b.tex)
        assertEquals("\$\$\$\$", b.raw)
    }

    @Test
    fun `unclosed dollar stays pending`() {
        val segs = MathText.parse("text\n\$\$F(s)=x")
        assertTrue(segs.last() is MathText.Seg.P)
        assertTrue((segs.last() as MathText.Seg.P).raw.startsWith("\$\$F(s)=x"))
    }

    @Test
    fun `pending inline stays beside prose and older formulas keep their requests`() {
        val previous = "\\(s=1\\)"
        val prefix = "已知 $previous，再代入 \\(\\alpha^2 + \\frac{3}{4}"
        val paragraph = prepareParagraph(prefix, TextStyle(), null)
        val line = paragraph.mathRows.single() as MathRow.Line
        assertEquals(prefix, paragraph.text)
        assertEquals(listOf(true, false), line.formulas.map { it.formula.complete })
        assertEquals(listOf(line.formulas.first().request), paragraph.mathRows.formulaRequests())
        assertEquals("α² + 3/4", formulaPreview(line.formulas.last().formula.tex))
    }

    @Test
    fun `blank lines within streaming display math stay inside the preview`() {
        val tex = "\\begin{aligned}\na &= \\alpha^2 \\\\\n\nb &= \\frac{3}{4}"
        val pending = "说明。\n\n\\[\n$tex"
        val splitter = StreamingMarkdownBlocks()
        val source = splitter.blocks(pending)
        assertEquals(2, source.size)
        val block = prepareBlock(source.last().text, TextStyle(), emptyList(), streaming = true, citeResolver = null)
        val row = block.parts.single().paragraph!!.mathRows.single() as MathRow.Pending
        assertEquals("\\[\n$tex", block.selectionText)
        val preview = formulaPreview(row.formula.tex)
        assertTrue(preview.contains("b = 3/4"))
        assertFalse(preview.contains("begin"))
        assertEquals(MathRender.Formula("$tex\\end{aligned}", display = true), provisionalFormula(row.formula.tex, display = true))
        val completed = "$pending\n\\end{aligned}\n\\]\n\n后续正文"
        assertEquals(responseMarkdownBlocks(completed), splitter.blocks(completed))
    }

    @Test
    fun `invalid syntax still routes to block for render fallback`() {
        val segs = MathText.parse("\$\$\\frac{\$\$")
        val b = segs[0] as MathText.Seg.B
        assertEquals("\\frac{", b.tex)
    }

    /** #241：\(…\) 行内+嵌套括号+混合文本解析用例 */
    @Test
    fun `paren inline with nested parens and mixed text`() {
        val segs = MathText.parse("极大值点 \\(x=0\\)，极大值 \\(f(0)=2\\)")
        val isegs = segs.filterIsInstance<MathText.Seg.I>()
        assertEquals(2, isegs.size)
        assertEquals("x=0", isegs[0].tex)
        assertEquals("f(0)=2", isegs[1].tex)
    }

    @Test
    fun `paren inline after CJK comma still parsed`() {
        val segs = MathText.parse("令 \\(u=2x+1\\)，则 \\(du=2dx\\)，所以")
        val isegs = segs.filterIsInstance<MathText.Seg.I>()
        assertEquals(2, isegs.size)
        assertEquals("du=2dx", isegs[1].tex)
    }
}
