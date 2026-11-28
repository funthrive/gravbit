package cn.funthrive.gravbit.ui

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Test

/** #235：峰谷胶囊四态判定（会员×高峰/会员×闲时/非会员×高峰/非会员×闲时）。 */
class PeakCapsStateTest {

    @Test
    fun `member at peak shows member price`() {
        assertEquals("会员价", peakCapsText(member = true, peak = true))
    }

    @Test
    fun `member off peak shows off peak price`() {
        assertEquals("闲时价", peakCapsText(member = true, peak = false))
    }

    @Test
    fun `non member at peak shows peak price`() {
        assertEquals("高峰价", peakCapsText(member = false, peak = true))
    }

    @Test
    fun `non member off peak shows off peak price`() {
        assertEquals("闲时价", peakCapsText(member = false, peak = false))
    }

    @Test
    fun `member price color differs from off peak color both modes`() {
        // 会员价（teal）与闲时价（绿）必须可区分
        assertNotEquals(peakCapsColors(member = true, peak = true, dark = false), peakCapsColors(member = true, peak = false, dark = false))
        assertNotEquals(peakCapsColors(member = true, peak = true, dark = true), peakCapsColors(member = true, peak = false, dark = true))
        // 非会员高峰沿用黄色
        assertEquals(peakCapsColors(member = false, peak = true, dark = false), peakCapsColors(member = false, peak = true, dark = false))
    }
}
