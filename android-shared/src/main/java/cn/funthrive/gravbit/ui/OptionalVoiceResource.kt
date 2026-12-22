package cn.funthrive.gravbit.ui

/** The caller owns the UI-thread lifecycle and requests permission before obtaining a resource. */
internal class OptionalVoiceResource<T: Any> {
    private var value: T? = null
    private var closed = false
    fun current(): T? = value
    fun obtain(allowed: Boolean, create: () -> T?): T? {
        if (closed || !allowed) return null
        return value ?: create()?.also { value = it }
    }
    fun close(destroy: (T) -> Unit) {
        closed = true
        val resource = value
        value = null
        resource?.let(destroy)
    }
}

internal fun byokOptionalPermissionText(camera: Boolean, english: Boolean): String = when {
    camera && english -> "Camera permission wasn't granted. You can still type or choose a file."
    camera -> "未授予相机权限，仍可输入文字或选择文件。"
    english -> "Microphone permission wasn't granted. You can still type."
    else -> "未授予麦克风权限，仍可输入文字。"
}
