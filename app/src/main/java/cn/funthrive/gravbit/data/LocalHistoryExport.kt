package cn.funthrive.gravbit.data

internal object LocalHistoryExport {
    fun canExport(sessionCount: Int, confirmed: Boolean, screenActive: Boolean): Boolean =
        sessionCount > 0 && confirmed && screenActive

    fun canOpenShare(zipReady: Boolean, screenActive: Boolean): Boolean =
        zipReady && screenActive

    fun disclosure(english: Boolean): String = if (english) {
        "This ZIP contains conversation text, saved thinking and attachment references. It does not back up drafts, settings, the saved API key or original attachment files. Choose a share destination only if you want to give it a copy."
    } else {
        "ZIP 包含对话正文、已保存的思考内容和附件引用，不备份草稿、设置、保存的 API Key 或附件原文件。只有在愿意发送副本时才选择分享对象。"
    }
}
