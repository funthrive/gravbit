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
import cn.funthrive.gravbit.chat.SearchResult
import java.io.ByteArrayOutputStream
import java.io.File
import java.net.HttpURLConnection
import java.net.URI
import java.net.URL
import java.security.MessageDigest
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * 优先使用检索结果指定的站点图标，缺失或加载失败时读取站点的 favicon.ico。
 * 同一个图标在搜索行和来源列表中共享内存和磁盘缓存。
 */
object FaviconCache {
    private const val MAX_BYTES = 256 * 1024
    private val mem = android.util.LruCache<String, Bitmap>(64)
    private val locks = Array(32) { Any() }

    fun domainOf(url: String?): String? {
        if (url.isNullOrBlank()) return null
        return try {
            val h = URI(url).host ?: return null
            h.removePrefix("www.").lowercase()
        } catch (_: Exception) {
            null
        }
    }

    internal fun siteIconUrl(value: String?): URL? {
        val uri = value?.trim()?.takeIf { it.length in 1..2048 }?.let { runCatching { URI(it) }.getOrNull() }
            ?: return null
        if (!uri.scheme.equals("https", ignoreCase = true) || uri.host == null ||
            uri.userInfo != null || uri.fragment != null || uri.port !in listOf(-1, 443)
        ) return null
        return runCatching { uri.toURL() }.getOrNull()
    }

    private fun iconKey(siteIcon: URL): String = "site-icon:" + siteIcon.toExternalForm()

    fun cached(domain: String?, siteIcon: URL?): Bitmap? =
        (siteIcon?.let(::iconKey) ?: domain)?.let(mem::get)

    suspend fun load(ctx: Context, domain: String?, siteIcon: URL?): Bitmap? = withContext(Dispatchers.IO) {
        siteIcon?.let { icon -> loadCached(ctx, iconKey(icon)) { fetch(icon, followRedirects = false) } }
            ?: domain?.let {
                loadCached(ctx, it) {
                    fetch(URL("https://$it/favicon.ico")) ?: fetch(URL("http://$it/favicon.ico"))
                }
            }
    }

    private fun loadCached(ctx: Context, key: String, fetchBytes: () -> ByteArray?): Bitmap? =
        synchronized(locks[Math.floorMod(key.hashCode(), locks.size)]) {
            mem.get(key)?.let { return@synchronized it }
            val dir = File(ctx.filesDir, "favicons")
            if (!dir.exists()) dir.mkdirs()
            val disk = File(dir, sha1(key) + ".img")
            if (disk.length() in 1L..MAX_BYTES.toLong()) {
                val cached = runCatching { decode(disk.readBytes()) }.getOrNull()
                if (cached != null) {
                    mem.put(key, cached)
                    return@synchronized cached
                }
            }
            val bytes = runCatching(fetchBytes).getOrNull() ?: return@synchronized null
            val bitmap = decode(bytes) ?: return@synchronized null
            runCatching { disk.writeBytes(bytes) }
            mem.put(key, bitmap)
            bitmap
        }

    private fun fetch(url: URL, followRedirects: Boolean = true): ByteArray? {
        val connection = url.openConnection() as HttpURLConnection
        return try {
            connection.connectTimeout = 4000
            connection.readTimeout = 4000
            connection.instanceFollowRedirects = followRedirects
            connection.setRequestProperty("User-Agent", "Mozilla/5.0 (Android) Gravbit/1.0")
            if (connection.responseCode != HttpURLConnection.HTTP_OK || connection.contentLength > MAX_BYTES) return null
            connection.inputStream.use { input ->
                val bytes = ByteArrayOutputStream()
                val buffer = ByteArray(4096)
                while (true) {
                    val read = input.read(buffer)
                    if (read == -1) break
                    if (bytes.size() + read > MAX_BYTES) return null
                    bytes.write(buffer, 0, read)
                }
                bytes.toByteArray()
            }
        } catch (_: Exception) {
            null
        } finally {
            connection.disconnect()
        }
    }

    private fun decode(bytes: ByteArray): Bitmap? {
        val options = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeByteArray(bytes, 0, bytes.size, options)
        val edge = maxOf(options.outWidth, options.outHeight)
        if (edge !in 1..4096) return null
        options.inJustDecodeBounds = false
        options.inSampleSize = Integer.highestOneBit((edge / 128).coerceAtLeast(1))
        return BitmapFactory.decodeByteArray(bytes, 0, bytes.size, options)
    }

    private fun sha1(s: String): String =
        MessageDigest.getInstance("SHA-1").digest(s.toByteArray())
            .joinToString("") { "%02x".format(it) }
}

/** 内存命中同步返回，否则 IO 拉取 */
@Composable
fun rememberFavicon(url: String?, siteIcon: String?): ImageBitmap? {
    val ctx = LocalContext.current
    val domain = remember(url) { FaviconCache.domainOf(url) }
    val iconUrl = remember(siteIcon) { FaviconCache.siteIconUrl(siteIcon) }
    var bmp by remember(domain, siteIcon) { mutableStateOf(FaviconCache.cached(domain, iconUrl)?.asImageBitmap()) }
    LaunchedEffect(domain, siteIcon) {
        if (bmp == null) {
            bmp = FaviconCache.load(ctx, domain, iconUrl)?.asImageBitmap()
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
fun FaviconDot(url: String?, siteName: String?, size: Dp = 16.dp, ring: Boolean = true, siteIcon: String? = null) {
    val bmp = rememberFavicon(url, siteIcon)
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
fun FaviconStack(results: List<SearchResult>, size: Dp = 16.dp, max: Int = 3) {
    val list = results.filter { it.url.isNotBlank() }.distinctBy { FaviconCache.domainOf(it.url) }.take(max)
    if (list.isEmpty()) return
    Box(Modifier.size(width = size + (size * 0.62f) * (list.size - 1), height = size)) {
        list.forEachIndexed { i, result ->
            Box(Modifier.offset(x = size * 0.62f * i)) {
                FaviconDot(result.url, FaviconCache.domainOf(result.url), size = size, siteIcon = result.siteIcon)
            }
        }
    }
}
