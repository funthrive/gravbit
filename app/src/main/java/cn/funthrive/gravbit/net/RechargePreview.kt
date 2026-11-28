package cn.funthrive.gravbit.net

/**
 * 充值在线支付取证开关（隐藏；只有显式 intent extra 才生效，正常启动零影响）。
 * admin #069 未上线期间用于验证「可用态跳转/返回刷新/失败重试」UI 链路；
 * 不参与任何真实下单，也不改余额。
 */
object RechargePreview {
    var enabled = false
    var failCreate = false
    var forceOffline = false
    var paidAfterMs = 6_000L
    private var orderAt = 0L

    fun create(amountMicro: Long): Api.Result<Api.PayOrder> {
        if (failCreate) {
            return Api.Result.Err(503, "PREVIEW_FAIL", "模拟下单失败，请重试")
        }
        orderAt = System.currentTimeMillis()
        return Api.Result.Ok(
            Api.PayOrder(
                id = "preview_" + orderAt,
                status = "pending",
                payUrl = "https://m.alipay.com/",
            )
        )
    }

    fun orders(): Api.Result<List<Api.RechargeOrder>> {
        if (orderAt <= 0L) return Api.Result.Ok(emptyList())
        val paid = System.currentTimeMillis() - orderAt >= paidAfterMs
        return Api.Result.Ok(
            listOf(
                Api.RechargeOrder(
                    id = "preview_" + orderAt,
                    status = if (paid) "paid" else "pending",
                    amountMicro = 0L,
                    channel = "alipay_wap",
                    payUrl = "",
                )
            )
        )
    }

    fun reset() {
        orderAt = 0L
    }
}
