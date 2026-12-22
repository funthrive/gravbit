package cn.funthrive.gravbit.data

internal enum class ByokSetupAction { WAIT, ENTER_KEY, SAVE_AND_OPEN, OPEN_SAVED }

internal fun byokSetupAction(opening: Boolean, typedKey: Boolean, savedKey: Boolean): ByokSetupAction = when {
    opening -> ByokSetupAction.WAIT
    typedKey -> ByokSetupAction.SAVE_AND_OPEN
    savedKey -> ByokSetupAction.OPEN_SAVED
    else -> ByokSetupAction.ENTER_KEY
}
