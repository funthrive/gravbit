package cn.funthrive.gravbit.data

internal enum class AttachmentOnMount { KEEP, AWAIT_MANUAL_RETRY, MISSING_ORIGINAL }

internal fun restoredByokAttachment(state: String, activeLocalJob: Boolean, originalExists: Boolean): AttachmentOnMount =
    when {
        state == "ready" || activeLocalJob -> AttachmentOnMount.KEEP
        !originalExists -> AttachmentOnMount.MISSING_ORIGINAL
        state == "failed" -> AttachmentOnMount.KEEP
        else -> AttachmentOnMount.AWAIT_MANUAL_RETRY
    }
