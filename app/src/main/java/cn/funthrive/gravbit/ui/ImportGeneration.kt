package cn.funthrive.gravbit.ui

/** Opaque owner for one screen; call only on the Main dispatcher. */
internal class ImportGeneration {
    class Token internal constructor()
    private var current: Token? = null
    fun begin(): Token? {
        if (current != null) return null
        return Token().also { current = it }
    }
    fun isCurrent(token: Token): Boolean = token === current
    fun finish(token: Token): Boolean {
        if (!isCurrent(token)) return false
        current = null
        return true
    }
    fun invalidate() { current = null }
}
