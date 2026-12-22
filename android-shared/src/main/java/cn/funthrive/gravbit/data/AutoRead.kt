package cn.funthrive.gravbit.data

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue

/** R16-5：自动朗读开关（会话内状态；回复完成时自动朗读整条回答） */
object AutoRead {
    var enabled by mutableStateOf(false)
}
