package cn.funthrive.gravbit.ui

import cn.funthrive.gravbit.R

/** 统一认证共用校验与错误码文案（公开口径）。 */
internal fun authEmailValid(s: String): Boolean =
    Regex("""^[A-Za-z0-9._%+-]+@[A-Za-z0-9.-]+\.[A-Za-z]{2,}$""").matches(s.trim())

internal fun authPhoneValid(s: String): Boolean =
    Regex("""^1[3-9]\d{9}$""").matches(s.trim())

internal fun authIdentifierIsPhone(s: String): Boolean =
    s.trim().isNotEmpty() && !s.contains('@')

internal fun authErrorText(strings: InterfaceStrings, code: String, message: String): String = when (code) {
    "EMAIL_REQUIRED" -> strings.text(R.string.advanced_auth_email_required)
    "PHONE_REQUIRED" -> strings.text(R.string.advanced_auth_phone_required)
    "QQ_REQUIRED" -> strings.text(R.string.advanced_auth_qq_required)
    "PHONE_CODE_INVALID" -> strings.text(R.string.advanced_auth_phone_bad_code)
    "EMAIL_CODE_INVALID" -> strings.text(R.string.advanced_auth_email_bad_code)
    "PHONE_TAKEN", "PHONE_EXISTS" -> strings.text(R.string.advanced_auth_phone_exists)
    "EMAIL_EXISTS" -> strings.text(R.string.advanced_auth_email_exists)
    "QQ_TICKET_INVALID" -> strings.text(R.string.advanced_auth_qq_expired)
    "REGISTER_METHOD_UNAVAILABLE" -> strings.text(R.string.flow_register_unavailable)
    "INVALID_PHONE", "PHONE_INVALID" -> strings.text(R.string.advanced_auth_phone_format)
    "RATE_LIMITED" -> message.ifBlank { strings.text(R.string.advanced_auth_rate) }
    "UNAUTHORIZED", "INVALID_CREDENTIALS" -> strings.text(R.string.advanced_auth_bad_credentials)
    else -> message.ifBlank { strings.text(R.string.advanced_auth_fallback) }
}
