package cn.funthrive.gravbit.chat

/** gate `error.notice`：色值与右侧关闭胶囊由服务端下发；缺省灰底无胶囊 */
data class ErrorNotice(
    val color: String = "gray",
    val closePill: Boolean = false,
)

/** 聊天错误：code/message 展示，notice 仅用于输入框上方提示条 */
data class ChatError(
    val code: String,
    val message: String,
    val notice: ErrorNotice? = null,
)
