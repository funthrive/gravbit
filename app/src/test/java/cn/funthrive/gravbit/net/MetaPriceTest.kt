package cn.funthrive.gravbit.net

import org.junit.Assert.assertEquals
import org.junit.Test

class MetaPriceTest {
    @Test fun steps_to_three_decimals_per_k() {
        assertEquals("¥0.001/K", Meta.priceText(1_000))
        assertEquals("¥0.005/K", Meta.priceText(5_000))
        assertEquals("¥0.010/K", Meta.priceText(10_000))
        assertEquals("¥0.015/K", Meta.priceText(15_000))
        assertEquals("¥0.025/K", Meta.priceText(25_000))
        assertEquals("¥0.005/K", Meta.priceText(7_046))
        assertEquals("¥0.025/K", Meta.priceText(26_364))
    }

    @Test fun below_half_cent_uses_milli_step_and_minimum() {
        assertEquals("¥0.001/K", Meta.priceText(0))
        assertEquals("¥0.001/K", Meta.priceText(1_499))
        assertEquals("¥0.002/K", Meta.priceText(1_500))
        assertEquals("¥0.004/K", Meta.priceText(4_499))
        assertEquals("¥0.005/K", Meta.priceText(4_500))
    }
}
