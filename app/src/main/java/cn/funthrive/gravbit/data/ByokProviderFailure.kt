package cn.funthrive.gravbit.data

internal data class ByokProviderFailure(val code: String, val message: String) {
    fun localized(english: Boolean): String =
        if (english) message.substringBefore(" / ") else message.substringAfter(" / ")
}

/** Provider body/code, filenames and exception messages are deliberately not input. */
internal fun byokProviderFailure(status: Int): ByokProviderFailure = when (status) {
    0 -> ByokProviderFailure("NETWORK", "Could not reach DeepSeek. / 无法连接 DeepSeek。")
    401, 403 -> ByokProviderFailure("BYOK_NO_KEY", "Check your DeepSeek API key and access. / 请检查 API Key 和模型权限。")
    402 -> ByokProviderFailure("INSUFFICIENT_BALANCE", "Check your DeepSeek balance. / 请检查 DeepSeek 余额。")
    429, 503 -> ByokProviderFailure("RATE_LIMITED", "DeepSeek is busy. Try again later. / DeepSeek 繁忙，请稍后重试。")
    504 -> ByokProviderFailure("TIMEOUT", "DeepSeek did not respond in time. / DeepSeek 未及时响应。")
    in 300..399 -> ByokProviderFailure("REDIRECT", "DeepSeek redirect was not followed. / 未跟随 DeepSeek 的重定向。")
    else -> ByokProviderFailure("PROVIDER_FAILURE", "DeepSeek could not complete this request. / DeepSeek 未能完成请求。")
}


/** Stable UI labels; old provider text is never interpreted or displayed by this tile. */
internal fun byokAttachmentFailureLabel(code: String, english: Boolean): String {
    val labels = when (code) {
        "BYOK_NO_KEY" -> "Check API key" to "检查 API Key"
        "NETWORK" -> "Connection failed" to "连接失败"
        "TIMEOUT" -> "Timed out" to "请求超时"
        "RATE_LIMITED" -> "Try again later" to "稍后重试"
        "INSUFFICIENT_BALANCE" -> "Check balance" to "检查余额"
        "FILE_TOO_LARGE" -> "File too large" to "文件过大"
        "UNSUPPORTED_TYPE", "BYOK_UNSUPPORTED" -> "Not supported" to "格式不支持"
        "CANCELLED" -> "Canceled" to "已取消"
        "BYOK_LOCAL_COPY_MISSING" -> "Choose file again" to "重新选择文件"
        "BYOK_MANUAL_RETRY" -> "Tap Retry" to "请点重试"
        else -> "Upload failed" to "上传失败"
    }
    return if (english) labels.first else labels.second
}
