package cn.funthrive.gravbit.ui

/** Hold the row representation for an interrupted reader, never for a different reply. */
internal object ReadingCompletionPolicy {
    fun heldReply(following: Boolean, pausedReply: Long?, lastReply: Long?): Long? =
        pausedReply?.takeIf { !following && it == lastReply }

    fun layoutReply(generatingReply: Long?, heldReply: Long?): Long? =
        generatingReply ?: heldReply

    fun thoughtOpen(manualOpen: Boolean?, generatingOrHeld: Boolean, autoCollapse: Boolean): Boolean =
        manualOpen ?: (generatingOrHeld || !autoCollapse)
}

