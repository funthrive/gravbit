package cn.funthrive.gravbit.data

import java.io.File

/** Only the supplied private key file is in scope. No session data is passed here. */
internal fun removeSavedByokKey(file: File): Boolean =
    runCatching { !file.exists() || (file.isFile && file.delete()) }.getOrDefault(false)

internal enum class ByokEraseChoice { CANCEL, EXPORT, CONFIRM }

internal fun applyByokEraseChoice(
    choice: ByokEraseChoice,
    openExport: () -> Unit,
    eraseConversations: () -> Unit,
) {
    when (choice) {
        ByokEraseChoice.CANCEL -> Unit
        ByokEraseChoice.EXPORT -> openExport()
        ByokEraseChoice.CONFIRM -> eraseConversations()
    }
}

