package cn.funthrive.gravbit.net

/**
 * #259：拆分本地限流预检——滚动 1h 窗口内已发起次数达 5 → 秒拒不发请求（消灭白传 75s 后 429）。
 *
 * 与 gate 窗口对齐说明：
 * - gate：每用户固定 1h **内存**桶，5 次/时，按"收到请求"计数，gate 重启清零；
 * - 客户端：进程内滚动 1h 窗口（独立于桶边界），按"预检通过后真正发起"计数；
 * - 客户端在两种边界上更严格（可接受的安全裕量）：① gate 重启清桶后客户端仍拒；
 *   ② 网络层失败（gate 根本没收到）也计入本地预算；
 * - 重试（#259 网络类失败自动重试一次）不重复计数——一次逻辑拆分记 1 次；
 * - 时钟源=System.currentTimeMillis，客户端自洽（不依赖 gate 服务器钟）。
 * 纯 Kotlin 无 Android 依赖，JVM 单测直接覆盖（可实例化隔离）。
 */
class SplitRateLimit(private val max: Int = 5, private val windowMs: Long = 3_600_000L) {

    private val attempts = ArrayDeque<Long>()

    /** 预检：窗口内已发起次数达上限 → true（调用方秒拒显示「请求频繁」，不发请求）。 */
    @Synchronized
    fun blocked(now: Long = System.currentTimeMillis()): Boolean {
        trim(now)
        return attempts.size >= max
    }

    /** 预检通过、即将真正发起请求时记录一次（一次逻辑拆分=1 次，重试不另计）。 */
    @Synchronized
    fun record(now: Long = System.currentTimeMillis()) {
        trim(now)
        attempts.addLast(now)
    }

    /** 窗口内已发起次数（测试/诊断用）。 */
    @Synchronized
    fun size(now: Long = System.currentTimeMillis()): Int {
        trim(now)
        return attempts.size
    }

    @Synchronized
    private fun trim(now: Long) {
        while (attempts.isNotEmpty() && now - attempts.first() > windowMs) attempts.removeFirst()
    }
}

/** 生产单例：聊天页拆分路径使用。 */
object SplitRateLimiter {
    val gate = SplitRateLimit()
}
