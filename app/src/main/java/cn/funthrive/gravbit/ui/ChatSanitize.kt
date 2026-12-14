package cn.funthrive.gravbit.ui

/**
 * ChatML 特殊 token 显示过滤器（正式工单：BYOK 直连模型漏出 <|...|> 字面量兜底，统括裁决=两模式统一渲染层出口）。
 *  规则：①剥全部闭合 token `<|xxx|>`；②末尾未闭合 `<|` 开段（后无 `|>` 且 ≤32 字符）裁掉——
 *    天然兜住流式跨 chunk 撕裂（token 被帧边界切开时，半开形态只在渲染尾瞬态出现，裁掉不留字面量闪现）；
 *  归档/fragments 原文保真，绝不回写；复制/分享/预览/气泡/思考块全走此出口。
 */
object ChatSanitize {

    private val CLOSED = Regex("<\\|[^<>|]{0,40}\\|>?")

    fun sanitize(text: String): String {
        if (text.isEmpty()) return text
        var s = CLOSED.replace(text, "")
        // 末尾未闭合 <| 开段裁剪
        val lastOpen = s.lastIndexOf("<|")
        if (lastOpen >= 0) {
            val tail = s.substring(lastOpen)
            if (!tail.contains("|>") && tail.length <= 42) {
                s = s.substring(0, lastOpen)
            }
        }
        return s
    }
}
