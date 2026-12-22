package cn.funthrive.gravbit.data

/** Called under the request owner's lock. A queued or failed request cannot consume a draft. */
internal class ConfirmedDraftSend {
    private var persisted = false
    private var acknowledged = false

    fun recordStorageResult(saved: Boolean) {
        if (saved) persisted = true
    }

    fun canDispatch(currentOwner: Boolean): Boolean = currentOwner && persisted

    fun acknowledge(currentOwner: Boolean, clearOldDraft: () -> Unit): Boolean {
        if (!canDispatch(currentOwner) || acknowledged) return false
        acknowledged = true
        clearOldDraft()
        return true
    }
}

internal data class DraftAttachmentStamp(val id: String, val revision: Int)
internal data class DraftSendStamp(val text: String, val attachments: List<DraftAttachmentStamp>)
