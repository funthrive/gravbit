package cn.funthrive.gravbit.ui

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import java.io.File
import java.net.HttpURLConnection
import java.net.URI
import java.net.URL
import java.security.MessageDigest

/**
 * 网站 favicon 缓存子层（R9-修正2 项1；官方 s_046/s_023/s_041：favicon 三层堆叠/工具行/搜索结果弹层）。
 * 零第三方依赖：HttpURLConnection 直取 https://<domain>/favicon.ico，
 * 内存 LruCache + filesDir/favicons 磁盘缓存；失败回退=首字母确定性彩圈（不发网络请求污染主流程）。
 */
object FaviconCache {
    private val mem = android.util.LruCache<String, Bitmap>(64)
    private val inflight = java.util.Collections.synchronizedSet(HashSet<String>())

    fun domainOf(url: String?): String? {
        if (url.isNullOrBlank()) return null
        return try {
            val h = URI(url).host ?: return null
            h.removePrefix("www.").lowercase()
        } catch (_: Exception) {
            null
        }
    }

    fun cached(domain: String): Bitmap? = mem.get(domain)

    /** IO 线程调用；单飞防同域并发拉取 */
    fun loadBlocking(ctx: Context, domain: String): Bitmap? {
        mem.get(domain)?.let { return it }
        if (!inflight.add(domain)) return null
        try {
            val dir = File(ctx.filesDir, "favicons")
            if (!dir.exists()) dir.mkdirs()
            val disk = File(dir, sha1(domain) + ".img")
            if (disk.exists()) {
                val b = BitmapFactory.decodeFile(disk.absolutePath)
                if (b != null) {
                    mem.put(domain, b)
                    return b
                }
            }
            val bytes = fetch(domain) ?: return null
            val bmp = BitmapFactory.decodeByteArray(bytes, 0, bytes.size) ?: return null
            try {
                disk.writeBytes(bytes)
            } catch (_: Exception) {
            }
            mem.put(domain, bmp)
            return bmp
        } catch (_: Exception) {
            return null
        } finally {
            inflight.remove(domain)
        }
    }

    private fun fetch(domain: String): ByteArray? {
        for (scheme in listOf("https", "http")) {
            try {
                val c = URL("$scheme://$domain/favicon.ico").openConnection() as HttpURLConnection
                c.connectTimeout = 4000
                c.readTimeout = 4000
                c.instanceFollowRedirects = true
                c.setRequestProperty("User-Agent", "Mozilla/5.0 (Android) Gravbit/1.0")
                if (c.responseCode != 200) {
                    c.disconnect()
                    continue
                }
                val bytes = c.inputStream.use { it.readBytes() }
                c.disconnect()
                if (bytes.size in 64..262144) return bytes
            } catch (_: Exception) {
            }
        }
        return null
    }

    private fun sha1(s: String): String =
        MessageDigest.getInstance("SHA-1").digest(s.toByteArray())
            .joinToString("") { "%02x".format(it) }
}

/** 内存命中同步返回，否则 IO 拉取 */
@Composable
fun rememberFavicon(url: String?): ImageBitmap? {
    val ctx = LocalContext.current
    val domain = remember(url) { FaviconCache.domainOf(url) }
    if (domain == null) return null
    var bmp by remember(domain) { mutableStateOf(FaviconCache.cached(domain)?.asImageBitmap()) }
    LaunchedEffect(domain) {
        if (bmp == null) {
            val b = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
                FaviconCache.loadBlocking(ctx, domain)
            }
            if (b != null) bmp = b.asImageBitmap()
        }
    }
    return bmp
}

/** 确定性回退色（站点无 favicon / 拉取未完成） */
fun faviconFallbackColor(seed: String?): Color {
    val palette = listOf(0xFF5B8DEF, 0xFF34A853, 0xFFEB6A3A, 0xFF8E6CEF, 0xFFE5484D, 0xFF0FA3A3)
    val h = (seed ?: "").hashCode()
    return Color(palette[Math.floorMod(h, palette.size)])
}

/** 单个圆形 favicon（有图用图，无图=首字母彩圈；ring=白色描边区分叠放层） */
@Composable
fun FaviconDot(url: String?, siteName: String?, size: Dp = 16.dp, ring: Boolean = true) {
    val bmp = rememberFavicon(url)
    val label = siteName?.trim()?.take(1).orEmpty().ifBlank { "网" }
    val dark = cn.funthrive.gravbit.ui.theme.LocalGravbitDark.current
    val colors = androidx.compose.material3.MaterialTheme.colorScheme
    val ringColor = if (dark) colors.outlineVariant else colors.surfaceContainerLowest
    val dotBackground = when {
        dark -> cn.funthrive.gravbit.ui.theme.gravbitRowBg()
        bmp != null -> colors.surfaceContainerLowest
        else -> faviconFallbackColor(siteName ?: url)
    }
    Box(
        modifier = Modifier
            .size(size)
            .clip(CircleShape)
            .then(if (ring) Modifier.border(1.dp, ringColor, CircleShape) else Modifier)
            .background(dotBackground),
        contentAlignment = Alignment.Center,
    ) {
        if (bmp != null) {
            Image(bitmap = bmp, contentDescription = null, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize())
        } else {
            Text(label, color = if (dark) colors.onSurfaceVariant else colors.surfaceContainerLowest, fontSize = (size.value * 0.55f).sp, fontWeight = FontWeight.SemiBold)
        }
    }
}

/** 三层堆叠（官方 s_046：右侧后层压左层，白色描边分隔） */
@Composable
fun FaviconStack(urls: List<String>, size: Dp = 16.dp, max: Int = 3) {
    val list = urls.filter { it.isNotBlank() }.distinctBy { FaviconCache.domainOf(it) }.take(max)
    if (list.isEmpty()) return
    Box(Modifier.size(width = size + (size * 0.62f) * (list.size - 1), height = size)) {
        list.forEachIndexed { i, u ->
            Box(Modifier.offset(x = size * 0.62f * i)) {
                FaviconDot(u, FaviconCache.domainOf(u), size = size)
            }
        }
    }
}
