package cn.funthrive.gravbit.net

import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test

class DeleteQuoteTest {
    private fun quote(): JSONObject {
        val o = JSONObject().put("ok", true).put("blockers", JSONArray())
        listOf("gift_clear", "temp_clear", "recharge_refund", "membership_refund", "membership_temp_deduct", "total_refund")
            .forEach { o.put(it + "_micro", 0).put(it + "_display", "0.00") }
        return o.put("recharge_refund_micro", 2_000_000)
            .put("recharge_refund_display", "2.00")
            .put("membership_refund_micro", 2_300_000)
            .put("membership_refund_display", "2.30")
            .put("total_refund_micro", 4_300_000)
            .put("total_refund_display", "4.30")
    }

    private fun parse(o: JSONObject) = Api.parseDeleteQuoteResponse(o.toString())

    @Test fun validAmountsAndBlockersRemainServerSupplied() {
        val ready = parse(quote())
        assertTrue(ready.ok)
        assertEquals("4.30", ready.totalRefundDisplay)
        assertEquals(4_300_000L, ready.totalRefundMicro)
        val blocked = parse(quote().put("ok", false).put("blockers", JSONArray().put("ALIPAY_UNAVAILABLE")))
        assertFalse(blocked.ok)
        assertEquals(listOf("ALIPAY_UNAVAILABLE"), blocked.blockers)
        assertEquals("0.0001", parse(quote().put("gift_clear_micro", 100).put("gift_clear_display", "0.0001")).giftClearDisplay)
    }

    @Test fun missingOrContradictoryStatusCannotBecomeZeroQuote() {
        val malformed = listOf(
            JSONObject(),
            quote().removeField("total_refund_micro"),
            quote().removeField("total_refund_display"),
            quote().put("ok", false),
            quote().put("blockers", JSONArray().put("REQUEST_IN_PROGRESS")),
            quote().put("ok", "true"),
            quote().put("blockers", JSONArray().put("")),
        )
        malformed.forEach { input -> assertThrows(Exception::class.java) { parse(input) } }
    }

    @Test fun malformedAmountsCannotEnableDeletion() {
        listOf(
            quote().put("total_refund_micro", -1),
            quote().put("total_refund_micro", "4300000"),
            quote().put("total_refund_micro", 1.5),
            quote().put("total_refund_display", "4.3"),
            quote().put("total_refund_display", "4.30元"),
            quote().put("total_refund_display", "0.00"),
            quote().put("total_refund_micro", 1_000_000).put("total_refund_display", "1.00"),
        ).forEach { input -> assertThrows(Exception::class.java) { parse(input) } }
    }

    private fun JSONObject.removeField(key: String): JSONObject = apply { remove(key) }
}
