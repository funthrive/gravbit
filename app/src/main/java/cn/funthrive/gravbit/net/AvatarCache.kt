package cn.funthrive.gravbit.net

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch

/** 侧栏头像加载：GET /api/v1/me/avatar（带 Cookie，no-store）→ Bitmap 内存态；BYOK/失败回退品牌 mark */
object AvatarCache {

    private val io = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    var avatar by mutableStateOf<Bitmap?>(null)
        private set
    var version by mutableStateOf(0L)
        private set

    /** 平台模式刷新头像；BYOK 零外发直接清空（显示本地默认 mark） */
    fun refresh(force: Boolean = false) {
        if (cn.funthrive.gravbit.data.ByokStore.isByok) {
            avatar = null
            return
        }
        if (!force && avatar != null) return
        io.launch {
            try {
                val path = cn.funthrive.gravbit.ui.Session.me?.avatarUrl ?: return@launch
                if (path.isBlank()) { avatar = null; return@launch }
                val resp = Http.request(path, readTimeoutMs = 8000) // 实测=GET me.avatar_url（/avatar/<uid>）；/api/v1/me/avatar 404
                if (resp.status == 200 && resp.body.size in 1..(4 shl 20)) {
                    avatar = BitmapFactory.decodeByteArray(resp.body, 0, resp.body.size)
                    version = System.currentTimeMillis()
                } else if (resp.status == 404) {
                    avatar = null
                }
            } catch (_: Exception) {
            }
        }
    }

    fun clear() {
        avatar = null
    }
}
