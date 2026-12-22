package cn.funthrive.gravbit.ui

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.util.LruCache
import android.webkit.RenderProcessGoneDetail
import android.webkit.WebChromeClient
import android.webkit.WebResourceError
import android.webkit.WebResourceRequest
import android.webkit.WebResourceResponse
import android.webkit.WebView
import android.webkit.WebViewClient
import com.caverock.androidsvg.SVG
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import org.json.JSONArray
import org.json.JSONException
import org.json.JSONObject
import java.io.ByteArrayInputStream
import kotlin.coroutines.resume
import kotlin.math.roundToInt

/** A process-local formula cache shared by conversation views and PNG export. */
internal object MathRender {
    data class Formula(val tex: String, val display: Boolean)
    data class Size(val width: Float, val height: Float)

    data class Rendered(val bitmap: Bitmap, val heightEx: Float, val aspectRatio: Float) {
        fun naturalSizeFor(textSize: Float): Size {
            val height = (textSize * 0.442f * heightEx).coerceAtLeast(1f)
            return Size(height * aspectRatio, height)
        }

        fun sizeFor(textSize: Float, display: Boolean, widthLimit: Float): Size {
            val maxHeight = textSize * if (display) 7f else 2.4f
            val size = naturalSizeFor(textSize)
            val scale = minOf(1f, widthLimit / size.width, maxHeight / size.height)
            return Size(size.width * scale, size.height * scale)
        }
    }

    private data class Cached(val rendered: Rendered?)

    private const val MAX_FORMULA_LENGTH = 12_000
    private const val BATCH_SIZE = 6
    private val evaluationBar = Regex("""\\(Bigl|bigr|Big|big|biggl|biggr)_""")
    private val literalNewline = Regex("""\\n(?![A-Za-z])""")
    private val cache by lazy {
        object : LruCache<Formula, Cached>(4 * 1024 * 1024) {
            override fun sizeOf(key: Formula, value: Cached): Int =
                1024 + 2 * key.tex.length + (value.rendered?.bitmap?.allocationByteCount ?: 0)
        }
    }

    // Job ownership stays with the engine while a caller scrolls away or a streaming paragraph changes.
    // Access to pending and page is confined to Main.
    private val scope by lazy { CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate) }
    private val pending = LinkedHashMap<Formula, CompletableDeferred<Rendered?>>()
    private var draining = false
    private var page: LocalMathPage? = null
    private var preview: Formula? = null

    internal fun sanitizeTex(tex: String): String =
        literalNewline.replace(evaluationBar.replace(tex) { match ->
            match.groupValues[1].trimEnd('l', 'r').let { "\\$it|_" }
        }, "\n")

    fun cached(formula: Formula): Rendered? = cache.get(formula)?.rendered

    suspend fun render(context: Context, formulas: Collection<Formula>): Map<Formula, Rendered?> {
        val results = LinkedHashMap<Formula, Rendered?>()
        renderEach(context, formulas) { formula, image -> results[formula] = image }
        return results
    }

    suspend fun renderEach(
        context: Context,
        formulas: Collection<Formula>,
        onResult: (Formula, Rendered?) -> Unit,
    ) = withContext(Dispatchers.Main.immediate) {
        if (formulas.isEmpty()) return@withContext
        coroutineScope {
            val requests = formulas.distinct().associateWith { formula ->
                when {
                    formula.tex.isBlank() || formula.tex.length > MAX_FORMULA_LENGTH -> CompletableDeferred(null)
                    else -> cache.get(formula)?.let { CompletableDeferred(it.rendered) }
                        ?: pending.getOrPut(formula) { CompletableDeferred() }
                }
            }
            startDrain(context)
            requests.forEach { (formula, result) -> launch { onResult(formula, result.await()) } }
        }
    }

    suspend fun renderPreview(context: Context, formula: Formula): Rendered? = withContext(Dispatchers.Main.immediate) {
        cache.get(formula)?.let { return@withContext it.rendered }
        pending[formula]?.let { return@withContext it.await() }
        if (pending.isNotEmpty() || preview != null) return@withContext null
        preview = formula
        val result = CompletableDeferred<Rendered?>()
        pending[formula] = result
        startDrain(context)
        result.await()
    }

    private fun startDrain(context: Context) {
        if (!draining && pending.isNotEmpty()) {
            draining = true
            scope.launch { drain(context.applicationContext) }
        }
    }

    private suspend fun drain(context: Context) {
        try {
            delay(8)
            while (pending.isNotEmpty()) {
                val formulas = pending.keys.take(BATCH_SIZE)
                val rendered = try {
                    val engine = page ?: LocalMathPage(context).also { page = it }
                    engine.render(formulas)
                } catch (_: RuntimeException) {
                    null
                }
                if (rendered == null) {
                    page?.close()
                    page = null
                    // An unavailable WebView is transient. The next independent view can try again.
                    break
                }
                val images = withContext(Dispatchers.Default) {
                    formulas.indices.map { index -> rasterize(rendered.optJSONObject(index)) }
                }
                formulas.forEachIndexed { index, formula ->
                    val result = images[index]
                    cache.put(formula, Cached(result))
                    pending.remove(formula)?.complete(result)
                    if (preview == formula) preview = null
                }
            }
        } finally {
            val failed = pending.values.toList()
            pending.clear()
            preview = null
            draining = false
            failed.forEach { it.complete(null) }
        }
    }

    private fun rasterize(source: JSONObject?): Rendered? {
        source ?: return null
        return try {
            val svg = SVG.getFromString(source.getString("source"))
            val bounds = svg.documentViewBox ?: return null
            val ratio = bounds.width() / bounds.height()
            val heightEx = source.optDouble("heightEx").toFloat()
            if (!ratio.isFinite() || ratio <= 0f || !heightEx.isFinite() || heightEx <= 0f) return null
            val scale = minOf(192f / bounds.height(), 1536f / bounds.width())
            val width = (bounds.width() * scale).roundToInt().coerceAtLeast(1)
            val height = (bounds.height() * scale).roundToInt().coerceAtLeast(1)
            val bitmap = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
            try {
                svg.setDocumentWidth(width.toFloat())
                svg.setDocumentHeight(height.toFloat())
                svg.renderToCanvas(Canvas(bitmap))
                // Conversation and export both tint formulas. Retain only their antialiased coverage.
                Rendered(bitmap.extractAlpha(), heightEx, ratio)
            } finally {
                bitmap.recycle()
            }
        } catch (_: Exception) {
            null
        }
    }

    @SuppressLint("SetJavaScriptEnabled")
    private class LocalMathPage(context: Context) {
        private val ready = CompletableDeferred<Boolean>()
        private var closed = false
        private val view = WebView(context)

        init {
            view.settings.apply {
                javaScriptEnabled = true
                blockNetworkLoads = true
                allowFileAccess = false
                allowContentAccess = false
            }
            view.webViewClient = object : WebViewClient() {
                override fun shouldOverrideUrlLoading(view: WebView, request: WebResourceRequest): Boolean = true

                override fun shouldInterceptRequest(view: WebView, request: WebResourceRequest): WebResourceResponse? {
                    if (request.url.toString() in localFiles) return null
                    return WebResourceResponse("text/plain", "UTF-8", ByteArrayInputStream(ByteArray(0)))
                }

                override fun onReceivedError(view: WebView, request: WebResourceRequest, error: WebResourceError) {
                    if (request.isForMainFrame) ready.complete(false)
                }

                override fun onRenderProcessGone(view: WebView, detail: RenderProcessGoneDetail): Boolean {
                    close()
                    return true
                }
            }
            view.webChromeClient = object : WebChromeClient() {
                override fun onReceivedTitle(view: WebView, title: String) {
                    if (title == READY_TITLE) ready.complete(true)
                }
            }
            view.loadUrl(PAGE_URL)
        }

        suspend fun render(formulas: List<Formula>): JSONArray? {
            if (withTimeoutOrNull(7000) { ready.await() } != true || closed) return null
            val request = JSONArray()
            formulas.forEach {
                request.put(JSONObject().put("tex", sanitizeTex(it.tex.trim())).put("display", it.display))
            }
            val result = withTimeoutOrNull(5000) {
                suspendCancellableCoroutine<String?> { continuation ->
                    view.evaluateJavascript("window.renderFormulaBatch($request)") { json ->
                        if (continuation.isActive) continuation.resume(json)
                    }
                }
            } ?: return null
            return try {
                JSONArray(result).takeIf { it.length() == formulas.size }
            } catch (_: JSONException) {
                null
            }
        }

        fun close() {
            if (closed) return
            closed = true
            ready.complete(false)
            view.destroy()
        }

        companion object {
            private const val ROOT = "file:///android_asset/math/"
            private const val PAGE_URL = ROOT + "index.html"
            private const val READY_TITLE = "Gravbit formula renderer ready"
            private val localFiles = setOf(PAGE_URL, ROOT + "tex-svg-full.js", ROOT + "renderer.js")
        }
    }
}
