package cn.funthrive.gravbit.ui

/** #110 debug-only 输入预填（Base64 UTF-8 extra）；release 不写入。 */
object ComposerPrefill {
    @Volatile var text: String? = null
    fun take(): String? { val t = text; text = null; return t }
}

/** #113 debug-only 故障注入/计时；release 不设置。 */
object DebugFaults {
    @Volatile var failUpload: Boolean = false
}
