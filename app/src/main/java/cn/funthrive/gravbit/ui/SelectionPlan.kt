package cn.funthrive.gravbit.ui

import cn.funthrive.gravbit.chat.ChatMessage
import cn.funthrive.gravbit.chat.Fragment

internal data class AssistantSelectionPlan(val blocks: List<String>, val fragmentStarts: Map<Int, Int>) {
    fun startFor(fragmentIndex: Int): Int = fragmentStarts[fragmentIndex] ?: 0
}

internal fun assistantSelectionPlan(
    message: ChatMessage,
    renderedFragments: Map<Int, List<String>>,
): AssistantSelectionPlan {
    val blocks = ArrayList<String>()
    val starts = HashMap<Int, Int>()
    for ((index, fragment) in message.fragments.withIndex()) {
        when (fragment) {
            is Fragment.Think, is Fragment.Response -> {
                starts[index] = blocks.size
                blocks += renderedFragments[index].orEmpty()
            }
            else -> Unit
        }
    }
    return AssistantSelectionPlan(blocks, starts)
}
