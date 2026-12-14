package cn.funthrive.gravbit.ui

/** R53 取证开关（隐藏；仅显式 intent extra 生效），用于无真实邀请码时验证倒计时重置规则。 */
object RegisterPreview {
    var enabled = false
    var email = ""
    var emailCode = ""
    var sentEmail = ""
    var sentAt = 0L
    var cooldown = 0
}
