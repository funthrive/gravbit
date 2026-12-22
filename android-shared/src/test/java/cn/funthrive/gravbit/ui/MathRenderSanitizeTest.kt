package cn.funthrive.gravbit.ui

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** #241-B：MathRender.sanitizeTex——\Bigl_ 求值竖线规整 + 字面 \n 还原真实换行。 */
class MathRenderSanitizeTest {

    @Test
    fun `bigl underscore becomes big bar underscore`() {
        // #241 旧版实际产物是 \Bigl|_（l 未去掉，KaTeX 仍 400）——回归断言
        val out = MathRender.sanitizeTex("""=\frac{u^4}{4}\Bigl_1^3""")
        assertEquals("""=\frac{u^4}{4}\Big|_1^3""", out)
        assertFalse(out.contains("""\Bigl"""))
    }

    @Test
    fun `size and case variants strip trailing l or r`() {
        assertEquals("""\Big|_1^2""", MathRender.sanitizeTex("""\Bigl_1^2"""))
        assertEquals("""\Big|_1^2""", MathRender.sanitizeTex("""\Big_1^2"""))
        assertEquals("""\big|_1^2""", MathRender.sanitizeTex("""\bigr_1^2"""))
        assertEquals("""\big|_1^2""", MathRender.sanitizeTex("""\big_1^2"""))
        assertEquals("""\bigg|_1^2""", MathRender.sanitizeTex("""\biggl_1^2"""))
        assertEquals("""\bigg|_1^2""", MathRender.sanitizeTex("""\biggr_1^2"""))
    }

    @Test
    fun `valid delimiters untouched`() {
        assertEquals("""\Bigl(""", MathRender.sanitizeTex("""\Bigl("""))
        assertEquals("""\Big)""", MathRender.sanitizeTex("""\Big)"""))
        assertEquals("""\Big|_1^3""", MathRender.sanitizeTex("""\Big|_1^3"""))
        assertEquals("""\left(x\right)""", MathRender.sanitizeTex("""\left(x\right)"""))
    }

    @Test
    fun `literal backslash-n becomes real newline`() {
        val bs = "" + Char(92)
        val src = """\[
=\frac12\int_1^3 u^3du""" + bs + "n" + """=\frac18(81-1)=10
\]"""
        val out = MathRender.sanitizeTex(src)
        assertTrue(out.contains("""\frac12\int_1^3 u^3du""" + "\n" + """=\frac18"""))
        assertFalse(out.contains(bs + "n" + "="))
    }

    @Test
    fun `commands starting with n untouched`() {
        assertEquals("""\neq""", MathRender.sanitizeTex("""\neq"""))
        assertEquals("""\nonumber""", MathRender.sanitizeTex("""\nonumber"""))
        assertEquals("""\notag""", MathRender.sanitizeTex("""\notag"""))
    }

    @Test
    fun `owner block sanitizes to gate-acceptable form`() {
        // 属主原文逐字（\Bigl_1^3 坏 LaTeX + 多行块）——规整后必须含 \Big|_1^3
        val src = """
=\frac12\int_1^3 u^3du
=\frac12\cdot \frac{u^4}{4}\Bigl_1^3
=\frac18(81-1)=10
"""
        val out = MathRender.sanitizeTex(src.trim())
        assertTrue(out.contains("""\Big|_1^3"""))
        assertFalse(out.contains("""\Bigl|"""))
        assertTrue(out.contains("""\frac12"""))
    }
}
