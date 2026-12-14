package cn.funthrive.gravbit.ui

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * #241-B：属主补充案例后的解析器形态矩阵。
 * 案例① 同句混合 `\(u=2x+1\)` 成功/`\(du=2dx\)` 泄漏——parse 配对正确（无状态泄漏），
 * 泄漏发生在渲染层；案例② 多行 `\[…\]`（定界符独占行）——parse 识别为单块，
 * 老包泄漏真因=块内 `\Bigl_1^3` 缺定界符 gate 400。web 参考实现（parse.ts
 * normalizeMathDelimiters）同样只认单反斜杠且 `[\s\S]*?` 跨行——Android 与其对齐。
 */
class MathTextMatrix241bTest {

    /** 案例②：`\[ / \]` 各独占一行，body 三行含 \frac12 与 \Bigl_1^3 —— 必须识别为单个块公式 */
    @Test
    fun `multiline display bracket delimiters on own lines`() {
        val src = """\[
=\frac12\int_1^3 u^3du
=\frac12\cdot \frac{u^4}{4}\Bigl_1^3
=\frac18(81-1)=10
\]"""
        val segs = MathText.parse(src)
        assertEquals(1, segs.size)
        val b = segs[0] as MathText.Seg.B
        assertTrue(b.tex.contains("""\frac12"""))
        assertTrue(b.tex.contains("""\int_1^3"""))
        assertTrue(b.tex.contains("""\Bigl_1^3"""))
        assertTrue(b.raw.startsWith("\\["))
        assertTrue(b.raw.endsWith("\\]"))
    }

    /** 矩阵：单行 \[ \] */
    @Test
    fun `single line display bracket`() {
        val segs = MathText.parse("""\[\int_0^1 (2x+1)^3\,dx\]""")
        assertEquals(1, segs.size)
        val b = segs[0] as MathText.Seg.B
        assertEquals("""\int_0^1 (2x+1)^3\,dx""", b.tex)
    }

    /** 矩阵：$$ 单行 / 多行 */
    @Test
    fun `dollar display single and multiline`() {
        val one = MathText.parse("""${'$'}${'$'}a^2+b^2=c^2${'$'}${'$'}""")
        assertEquals(1, one.size)
        assertTrue(one[0] is MathText.Seg.B)
        val multi = MathText.parse("""${'$'}${'$'}
F(s)=\int_0^\infty e^{-st}f(t)dt
${'$'}${'$'}""")
        assertEquals(1, multi.size)
        val b = multi[0] as MathText.Seg.B
        assertTrue(b.tex.contains("e^{-st}"))
    }

    /** 案例①：同一句内两个行内公式全部正确配对（混合文本无正则状态泄漏） */
    @Test
    fun `owner mixed inline sentence pairs both formulas`() {
        val segs = MathText.parse("令 \\(u=2x+1\\)，则 \\(du=2dx\\)，所以")
        val isegs = segs.filterIsInstance<MathText.Seg.I>()
        assertEquals(2, isegs.size)
        assertEquals("u=2x+1", isegs[0].tex)
        assertEquals("du=2dx", isegs[1].tex)
        assertEquals("du=2dx", isegs[1].raw.drop(2).dropLast(2))
    }

    /** 属主回复逐字回放：题目2/3 上下文 + 单行块×2 + 混合行内 + 多行块 */
    @Test
    fun `owner full reply fragment segments in order`() {
        val reply = """**题目 2**

\[\int \frac{1}{x\ln x}\,dx=\ln|\ln x|+C\]

**题目 3**

\[\int_0^1 (2x+1)^3\,dx\]

令 \(u=2x+1\)，则 \(du=2dx\)，所以

\[
=\frac12\int_1^3 u^3du
=\frac12\cdot \frac{u^4}{4}\Bigl_1^3
=\frac18(81-1)=10
\]"""
        val segs = MathText.parse(reply)
        val bs = segs.filterIsInstance<MathText.Seg.B>()
        assertEquals(3, bs.size)
        assertTrue(bs[0].tex.contains("""\frac{1}{x\ln x}"""))
        assertTrue(bs[1].tex.contains("""\int_0^1"""))
        assertTrue(bs[2].tex.contains("""\Bigl_1^3"""))
        val isegs = segs.filterIsInstance<MathText.Seg.I>()
        assertEquals(2, isegs.size)
        assertEquals("u=2x+1", isegs[0].tex)
        assertEquals("du=2dx", isegs[1].tex)
        assertFalse(segs.any { it is MathText.Seg.P })
    }

    /** 矩阵：表格单元格行内公式 */
    @Test
    fun `table cell inline formula`() {
        val segs = MathText.parse("""\(x=0\)""")
        assertEquals(1, segs.size)
        assertTrue(segs[0] is MathText.Seg.I)
        assertEquals("x=0", (segs[0] as MathText.Seg.I).tex)
    }

    /** 矩阵：流式中未闭合 \[ 与 \( —— 占位不发渲染 */
    @Test
    fun `unclosed display and inline stay pending mid-stream`() {
        val block = MathText.parse("text \\[\\int_0^1 x^2")
        assertTrue(block.last() is MathText.Seg.P)
        val inline = MathText.parse("令 \\(u=2x")
        assertTrue(inline.last() is MathText.Seg.P)
    }

    /** 模型输出转义形式 \\(du=2dx\\)（存储态双反斜杠）时保持字面文本，不误开公式——与 web 行为一致 */
    @Test
    fun `double backslash escaped delimiters stay literal text`() {
        val segs = MathText.parse("""\\(du=2dx\\)""")
        assertTrue(segs.none { it is MathText.Seg.I || it is MathText.Seg.B })
        assertTrue(segs.joinToString("") { (it as? MathText.Seg.T)?.s ?: "" }.contains("du=2dx"))
    }

    /** \frac12 单字符参数：Unicode 降级（流式占位/BYOK）显示 1/2 而非残留命令名 */
    @Test
    fun `unicode fallback handles frac single char args`() {
        assertEquals("1/2", MathText.texToUnicode("""\frac12"""))
        assertTrue(MathText.texToUnicode("""\frac12\int_1^3 u^3du""").contains("1/2"))
        assertEquals("u⁴/4", MathText.texToUnicode("""\frac{u^4}{4}"""))
        assertEquals("z₁₆=16²", MathText.texToUnicode("""z_{16}=16^2"""))
    }
}
