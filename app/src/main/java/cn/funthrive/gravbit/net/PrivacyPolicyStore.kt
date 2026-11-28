package cn.funthrive.gravbit.net

import android.content.Context
import android.text.Html
import java.io.File

/**
 * 隐私政策自动同步：
 * - 每次打开隐私页拉取网页 /privacy（网页 legal/privacy.html 同源渲染），抽取 main 内容转 Markdown；
 * - 成功后写入 filesDir 缓存；
 * - 网络失败/页面异常时用上次缓存，再退回随包 assets/privacy_policy.md。
 */
object PrivacyPolicyStore {
    private const val CACHE = "privacy_policy_cache.md"

    private val blockTag = Regex(
        "<(h1|h2|h3|p|li|tr|blockquote)\\b[^>]*>(.*?)</\\1>",
        setOf(RegexOption.DOT_MATCHES_ALL, RegexOption.IGNORE_CASE),
    )
    private val cellTag = Regex(
        "<t[hd]\\b[^>]*>(.*?)</t[hd]>",
        setOf(RegexOption.DOT_MATCHES_ALL, RegexOption.IGNORE_CASE),
    )
    private val anyTag = Regex("<[^>]+>")

    fun load(context: Context): String {
        val remote = runCatching { fetchRemote() }.getOrNull()
        if (!remote.isNullOrBlank()) {
            runCatching { File(context.filesDir, CACHE).writeText(remote) }
            android.util.Log.d("GravbitPrivacy", "source=remote chars=${remote.length}")
            return remote
        }
        val cached = runCatching {
            val f = File(context.filesDir, CACHE)
            if (f.exists()) f.readText() else ""
        }.getOrDefault("")
        if (cached.isNotBlank()) {
            android.util.Log.d("GravbitPrivacy", "source=cache chars=${cached.length}")
            return cached
        }
        val bundled = context.assets.open("privacy_policy.md").bufferedReader().use { it.readText() }
        android.util.Log.d("GravbitPrivacy", "source=asset chars=${bundled.length}")
        return bundled
    }

    private fun fetchRemote(): String? {
        val resp = Http.request("/privacy", readTimeoutMs = 15_000)
        if (resp.status != 200) return null
        val html = resp.text()
        val main = Regex("<main\\b[^>]*>(.*?)</main>", setOf(RegexOption.DOT_MATCHES_ALL, RegexOption.IGNORE_CASE))
            .find(html)?.groupValues?.getOrNull(1) ?: return null
        return htmlToMarkdown(main)
    }

    private fun htmlToMarkdown(main: String): String {
        val cleaned = main
            .replace(Regex("<(script|style|img|footer)\\b[^>]*>.*?</\\1>", setOf(RegexOption.DOT_MATCHES_ALL, RegexOption.IGNORE_CASE)), "")
            .replace(Regex("<img\\b[^>]*>", RegexOption.IGNORE_CASE), "")
        val out = ArrayList<String>()
        val tableHeaders = ArrayList<String>()

        fun textOf(s: String): String {
            val noTags = anyTag.replace(s, "")
            val decoded = runCatching {
                Html.fromHtml(noTags, Html.FROM_HTML_MODE_LEGACY).toString()
            }.getOrDefault(noTags)
            return decoded.replace('\u00a0', ' ').replace(Regex("\\s+"), " ").trim()
        }

        for (m in blockTag.findAll(cleaned)) {
            val tag = m.groupValues[1].lowercase()
            val body = m.groupValues[2]
            when (tag) {
                "h1" -> {} // 顶栏已显示“隐私政策”
                "h2" -> out.add("## " + textOf(body))
                "h3" -> out.add("### " + textOf(body))
                "p" -> textOf(body).takeIf { it.isNotBlank() }?.let { out.add(it) }
                "li" -> textOf(body).takeIf { it.isNotBlank() }?.let { out.add("- " + it) }
                "blockquote" -> textOf(body).takeIf { it.isNotBlank() }?.let { out.add("> " + it) }
                "tr" -> {
                    val cells = cellTag.findAll(body).map { textOf(it.groupValues[1]) }.filter { it.isNotBlank() }.toList()
                    if (cells.isEmpty()) continue
                    val isHeader = body.contains(Regex("<th\\b", RegexOption.IGNORE_CASE))
                    if (isHeader) {
                        tableHeaders.clear(); tableHeaders.addAll(cells)
                    } else if (tableHeaders.isNotEmpty() && cells.size == tableHeaders.size) {
                        out.add("- " + cells.indices.joinToString("；") { "${tableHeaders[it]}：${cells[it]}" })
                    } else {
                        out.add("- " + cells.joinToString("；"))
                    }
                }
            }
            out.add("")
        }
        // 兜底：没有抽到块级内容时用纯文本
        if (out.none { it.isNotBlank() }) {
            return textOf(cleaned)
        }
        val lines = ArrayList<String>()
        var blank = false
        for (l in out) {
            if (l.isBlank()) {
                if (!blank) lines.add("")
                blank = true
            } else {
                lines.add(l)
                blank = false
            }
        }
        return lines.joinToString("\n").trim() + "\n"
    }
}
