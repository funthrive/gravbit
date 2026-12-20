package cn.funthrive.gravbit.data

internal enum class ByokIssue {
    AUTH, OFFLINE, TIMEOUT, FUNDS, LIMITED, REDIRECT;

    fun guidance(english: Boolean): String = when (this) {
        AUTH -> if (english) "DeepSeek rejected the credential or access. Check your API key and the model's access, then retry." else "DeepSeek 拒绝了凭证或访问。请检查 API Key 和模型权限后重试。"
        OFFLINE -> if (english) "Could not reach DeepSeek. Check your internet connection, then retry the message." else "无法连接 DeepSeek。请检查网络连接后重试消息。"
        TIMEOUT -> if (english) "DeepSeek did not respond in time. Any text already received is kept. Check the connection before retrying." else "DeepSeek 未及时响应。已接收的内容会保留，请检查连接后重试。"
        FUNDS -> if (english) "Check the balance on your DeepSeek account. This app does not take payments." else "请检查 DeepSeek 账号的余额。此应用不收款。"
        REDIRECT -> if (english) "DeepSeek returned a redirect. The app did not follow it or forward your key. Try again later." else "DeepSeek 返回了重定向；应用未继续跳转或转发 Key。请稍后重试。"
        LIMITED -> if (english) "DeepSeek is busy or rate-limiting requests. Wait a moment before retrying." else "DeepSeek 当前繁忙或限制了请求频率，请稍后重试。"
    }

    companion object {
        fun classify(status: Int, code: String): ByokIssue? = when {
            status == 401 || status == 403 -> AUTH
            status == 0 && code == "NETWORK" -> OFFLINE
            code == "TIMEOUT" -> TIMEOUT
            status == 402 || code == "INSUFFICIENT_BALANCE" -> FUNDS
            status in 300..399 -> REDIRECT
            status == 429 || status == 503 -> LIMITED
            else -> null
        }
    }
}

