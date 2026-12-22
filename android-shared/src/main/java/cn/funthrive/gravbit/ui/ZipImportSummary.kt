package cn.funthrive.gravbit.ui

import cn.funthrive.gravbit.chat.HistoryArchive

internal fun zipImportSummary(r: HistoryArchive.ImportResult, english: Boolean): String {
    if (r.writeFailures > 0 && r.changedIds.isEmpty()) {
        return if (english) "Import failed: could not save conversations on this device." else "导入失败：无法在本机保存对话。"
    }
    return if (english) {
        "Added ${r.addedSessions} conversations and merged ${r.mergedMessages} messages." +
            (if (r.skipped > 0) " Skipped ${r.skipped} invalid entries." else "") +
            (if (r.writeFailures > 0) " Could not save ${r.writeFailures} entries." else "")
    } else {
        "新增 ${r.addedSessions} 个会话，合并 ${r.mergedMessages} 条消息" +
            (if (r.skipped > 0) "，跳过 ${r.skipped} 个无效条目" else "") +
            (if (r.writeFailures > 0) "，${r.writeFailures} 个条目未能保存" else "")
    }
}
