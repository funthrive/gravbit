package cn.funthrive.gravbit

/**
 * #107 进程级退后台静默 grace（单一 owner，避免多 Activity 实例各挂一个 45s runnable）。
 * - onStart/onForeground：取消延迟，回到前台直接续
 * - 全部 Activity stop 后：45s 内不调 Presence.onHidden、不打断流式/同步；超时才静默收尾
 * - 无通知、无守护进程。
 */
object LifecycleGrace {
    private const val DELAY_MS = 45_000L
    private val handler = android.os.Handler(android.os.Looper.getMainLooper())
    @Volatile private var started = 0

    private val hidden = Runnable {
        if (started == 0) {
            cn.funthrive.gravbit.net.Presence.onHidden()
            if (cn.funthrive.gravbit.ui.Session.booted) {
                cn.funthrive.gravbit.ui.Session.cookies.persist()
            }
            android.util.Log.d("GravbitLifecycle", "hidden grace fired (45s, started=0)")
        }
    }

    fun onForeground() {
        started += 1
        handler.removeCallbacks(hidden)
        android.util.Log.d("GravbitLifecycle", "foreground cancel grace started=$started")
    }

    fun onBackground() {
        started = (started - 1).coerceAtLeast(0)
        handler.removeCallbacks(hidden)
        if (started == 0) {
            handler.postDelayed(hidden, DELAY_MS)
            android.util.Log.d("GravbitLifecycle", "background schedule grace 45s started=0")
        } else {
            android.util.Log.d("GravbitLifecycle", "background keep alive started=$started")
        }
    }
}
