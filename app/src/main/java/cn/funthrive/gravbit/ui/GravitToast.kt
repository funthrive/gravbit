package cn.funthrive.gravbit.ui

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import cn.funthrive.gravbit.ui.theme.GravbitTokens

/**
 * 全局深色胶囊 Toast（视觉锚点批 Round 4，对照官方 61934669）：
 * 屏幕居中、深色圆角胶囊、短句；出现=淡入+轻缩放，消失=淡出（动效第一公民，不用系统 Toast 灰盒）。
 * 用法：GravitToast.show("已复制")；宿主=GravitToastHost()（挂在 ChatScreen 顶层 Box）。
 */
object GravitToast {
    var message by mutableStateOf<String?>(null)
        private set
    var durationMs by mutableStateOf(1600L)
        private set
    private var seq = 0L

    fun show(text: String, duration: Long = 1600L) {
        seq += 1
        durationMs = duration
        message = text
    }

    /** 由 Host 在展示 1.6s 后调用（与 seq 配对防误清新消息） */
    internal fun expireIfShown(minSeq: Long) {
        if (seq >= minSeq) message = null
    }
}

@Composable
fun GravitToastHost() {
    val msg = GravitToast.message
    Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
        AnimatedVisibility(
            visible = msg != null,
            enter = fadeIn(tween(160)) + scaleIn(tween(180), initialScale = 0.92f),
            exit = fadeOut(tween(220)),
        ) {
            LaunchedEffect(msg) {
                kotlinx.coroutines.delay(GravitToast.durationMs)
                GravitToast.expireIfShown(0)
            }
            msg?.let {
                Text(
                    it,
                    fontSize = 14.sp,
                    color = androidx.compose.ui.graphics.Color.White,
                    modifier = Modifier
                        .background(GravbitTokens.ToastBg, RoundedCornerShape(24.dp))
                        .padding(horizontal = 18.dp, vertical = 10.dp),
                )
            }
        }
    }
}
