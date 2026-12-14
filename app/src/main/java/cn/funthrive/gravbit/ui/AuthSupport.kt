package cn.funthrive.gravbit.ui

/** 统一认证共用校验与错误码文案（公开口径）。 */
internal fun authEmailValid(s: String): Boolean =
    Regex("""^[A-Za-z0-9._%+-]+@[A-Za-z0-9.-]+\.[A-Za-z]{2,}$""").matches(s.trim())

internal fun authPhoneValid(s: String): Boolean =
    Regex("""^1[3-9]\d{9}$""").matches(s.trim())

internal fun authIdentifierIsPhone(s: String): Boolean =
    s.trim().isNotEmpty() && !s.contains('@')

internal fun authErrorText(code: String, message: String): String = when (code) {
    "EMAIL_REQUIRED" -> "请填写邮箱"
    "PHONE_REQUIRED" -> "请填写手机号"
    "QQ_REQUIRED" -> "请先完成 QQ 授权"
    "PHONE_CODE_INVALID" -> "手机验证码不正确"
    "EMAIL_CODE_INVALID" -> "邮箱验证码不正确"
    "PHONE_TAKEN", "PHONE_EXISTS" -> "该手机号已注册，请直接登录"
    "EMAIL_EXISTS" -> "该邮箱已注册，请直接登录"
    "QQ_TICKET_INVALID" -> "QQ 授权已失效，请重新授权"
    "REGISTER_METHOD_UNAVAILABLE" -> "当前注册方式暂不可用，请稍后再试"
    "INVALID_PHONE", "PHONE_INVALID" -> "手机号格式不正确（11 位大陆手机号）"
    "RATE_LIMITED" -> message.ifBlank { "操作太频繁，请稍后再试" }
    "UNAUTHORIZED", "INVALID_CREDENTIALS" -> "账号或密码不正确"
    else -> message.ifBlank { "操作失败，请稍后重试" }
}
