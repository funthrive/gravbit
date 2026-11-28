package cn.funthrive.gravbit.ui

import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberUpdatedState
import java.util.concurrent.CopyOnWriteArrayList

/**
 * #107 统一返回协调器：所有浮层/抽屉/选段只登记回调，不再各自挂 BackHandler。
 * 根层 AppRoot 只有一个 BackHandler，按 priority 降序询问；返回 true 表示已消费。
 * 固定优先级：键盘(系统/根先处理) > 选段/消息菜单 50-60 > 选择器/弹层 40 > 摄像头 30 > 抽屉 10 > 页面 > 桌面。
 */
object BackStack {
    class Layer(val key: String, val priority: Int, val onBack: () -> Boolean)

    private val layers = CopyOnWriteArrayList<Layer>()

    fun add(layer: Layer) {
        layers.removeAll { it.key == layer.key }
        layers.add(layer)
    }

    fun remove(layer: Layer) {
        layers.remove(layer)
    }

    fun handle(): Boolean {
        val ordered = layers.sortedByDescending { it.priority }
        for (layer in ordered) {
            if (layer.onBack()) return true
        }
        return false
    }
}

/** 浮层登记：key 稳定、priority 见类注释；回调里返回 false 表示当前层未激活。 */
@Composable
fun BackLayer(key: String, priority: Int, onBack: () -> Boolean) {
    val cb by rememberUpdatedState(onBack)
    DisposableEffect(key) {
        val layer = BackStack.Layer(key, priority) { cb() }
        BackStack.add(layer)
        onDispose { BackStack.remove(layer) }
    }
}
