package cn.funthrive.gravbit.ui

internal enum class IntegratedCamera { BACK, FRONT }

internal data class IntegratedCameraFeatures(val back: Boolean, val front: Boolean) {
    val canSwitch: Boolean get() = back && front
    val preferred: IntegratedCamera? get() = when {
    back -> IntegratedCamera.BACK
    front -> IntegratedCamera.FRONT
    else -> null
    }
}

internal fun byokCameraUnavailable(english: Boolean): String =
    if (english) "No supported built-in camera. You can still type or choose a file."
    else "未找到可用的内置摄像头，仍可输入文字或选择文件。"
