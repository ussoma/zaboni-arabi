package tj.arabic.lessons

import android.annotation.SuppressLint
import android.content.Context
import android.net.Uri
import android.os.Handler
import android.os.Looper
import android.view.ViewGroup
import android.webkit.JavascriptInterface
import android.webkit.RenderProcessGoneDetail
import android.webkit.WebResourceError
import android.webkit.WebResourceRequest
import android.webkit.WebResourceResponse
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import java.io.File
import java.net.HttpURLConnection
import java.net.URL

/**
 * «Вожаҷӯ» and «Хатогиҳо» are the site's own pages, opened inside the app (/app/?app=dict, /app/?app=mist).
 * What is changed on the site is therefore in the app at once, without a new APK. The files are kept on the phone:
 * the server is asked only whether they changed, and without internet the kept copy is used.
 */
class WebPages(private val ctx: Context) {
    private val main = Handler(Looper.getMainLooper())
    private val views = HashMap<String, WebView>()
    private val dir = File(ctx.filesDir, "web").apply { mkdirs() }
    val ready = mutableStateMapOf<String, Boolean>()
    val failed = mutableStateMapOf<String, Boolean>()
    var onBack: () -> Unit = {}

    private fun pageUrl(page: String) = "${BuildConfig.SERVER_URL}/app/?app=$page&lang=${if (Fa.on) "fa" else "tj"}"

    private inner class Bridge {
        @JavascriptInterface fun token(): String = Repo.token.value ?: ""
        @JavascriptInterface fun back() { main.post { onBack() } }
    }

    @SuppressLint("SetJavaScriptEnabled")
    fun view(page: String): WebView {
        val v = views.getOrPut(page) {
            WebView(ctx).apply {
                layoutParams = ViewGroup.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT)
                settings.javaScriptEnabled = true
                settings.domStorageEnabled = true
                settings.allowFileAccess = false
                settings.allowContentAccess = false
                addJavascriptInterface(Bridge(), "ZaApp")
                webViewClient = Client(page)
                loadUrl(pageUrl(page))
            }
        }
        (v.parent as? ViewGroup)?.removeView(v)
        return v
    }

    /** the mistakes list is asked again every time it is opened */
    fun shown(page: String) { if (page == "mist" && ready[page] == true) views[page]?.evaluateJavascript("appOpen()", null) }

    /** the page goes one step back itself, or else the app does */
    fun back(page: String) {
        val v = views[page]
        if (v == null || ready[page] != true) return onBack()
        v.evaluateJavascript("typeof appBack === 'function' && appBack()") { if (it != "true") onBack() }
    }

    fun retry(page: String) { drop(page); failed.remove(page) }
    fun reload() { failed.clear(); views.forEach { (p, v) -> ready.remove(p); v.loadUrl(pageUrl(p)) } }
    private fun drop(page: String) {
        ready.remove(page)
        views.remove(page)?.let { (it.parent as? ViewGroup)?.removeView(it); it.destroy() }
    }
    fun destroy() { views.keys.toList().forEach { drop(it) } }

    private inner class Client(val page: String) : WebViewClient() {
        override fun shouldOverrideUrlLoading(view: WebView, request: WebResourceRequest): Boolean =
            request.url.host != Uri.parse(BuildConfig.SERVER_URL).host // only our own site opens here: the page can ask for the login
        override fun onPageFinished(view: WebView, url: String) { ready[page] = true }
        override fun onReceivedError(view: WebView, request: WebResourceRequest, error: WebResourceError) {
            if (request.isForMainFrame) main.post { failed[page] = true }
        }
        override fun onRenderProcessGone(view: WebView, detail: RenderProcessGoneDetail): Boolean {
            main.post { if (views[page] === view) { failed[page] = true; drop(page) } }
            return true
        }
        override fun shouldInterceptRequest(view: WebView, request: WebResourceRequest): WebResourceResponse? {
            val u = request.url
            if (request.method != "GET" || u.host != Uri.parse(BuildConfig.SERVER_URL).host) return null
            val path = u.path ?: return null
            if (!path.startsWith("/app/") && path != "/api/dict" && path != "/api/i18n/fa") return null
            return runCatching { kept(path, Fa.on) }.getOrNull()
        }
    }

    /** the file from the phone, after asking the server whether there is a newer one */
    private fun kept(path: String, fa: Boolean): WebResourceResponse? {
        val name = if (path == "/app/") "index.html" else (if (fa && path == "/api/dict") "fa_" else "") + path.trim('/').replace(Regex("[^A-Za-z0-9._-]"), "_")
        val file = File(dir, name)
        val tag = File(dir, "$name.tag")
        synchronized(LOCKS.getOrPut(name) { Any() }) {
            try {
                val c = (URL(BuildConfig.SERVER_URL + path).openConnection() as HttpURLConnection).apply {
                    connectTimeout = 10000; readTimeout = 30000; useCaches = false
                    if (fa) setRequestProperty("x-lang", "fa")
                    if (file.exists() && tag.exists()) setRequestProperty("If-None-Match", tag.readText())
                }
                val code = c.responseCode
                if (code == 200) {
                    val tmp = File.createTempFile("dl", null, dir)
                    try {
                        c.inputStream.use { i -> tmp.outputStream().use { o -> i.copyTo(o) } }
                        tag.delete()
                        if (!tmp.renameTo(file)) return null
                        c.getHeaderField("ETag")?.let { tag.writeText(it) }
                    } finally { tmp.delete() }
                } else if (code != 304 && !file.exists()) return null
            } catch (e: java.io.IOException) {
                if (!file.exists()) return null
            }
            val mime = when {
                name == "index.html" -> "text/html"
                name.endsWith(".json") || path.startsWith("/api/") -> "application/json"
                name.endsWith(".woff2") -> "font/woff2"
                name.endsWith(".ttf") -> "font/ttf"
                name.endsWith(".png") -> "image/png"
                name.endsWith(".svg") -> "image/svg+xml"
                name.endsWith(".js") -> "text/javascript"
                name.endsWith(".css") -> "text/css"
                else -> "application/octet-stream"
            }
            return WebResourceResponse(mime, "utf-8", file.inputStream())
        }
    }

    private companion object { val LOCKS = java.util.concurrent.ConcurrentHashMap<String, Any>() }
}

@Composable
fun WebScreen(web: WebPages, page: String, onBack: () -> Unit) {
    SideEffect { web.onBack = onBack }
    BackHandler { web.back(page) }
    LaunchedEffect(page) { web.shown(page) }
    Box(Modifier.fillMaxSize().statusBarsPadding()) {
        if (web.failed[page] == true) {
            Card(Modifier.padding(top = 12.dp)) {
                Text("Саҳифа кушода нашуд. Интернетро санҷед.", color = Ink)
                Spacer(Modifier.height(12.dp))
                Button(onClick = { web.retry(page) }, colors = ButtonDefaults.buttonColors(containerColor = Green)) { Text("Аз нав кӯшиш кардан") }
            }
        } else {
            key(page) { AndroidView(factory = { web.view(page) }, modifier = Modifier.fillMaxSize()) }
            if (web.ready[page] != true) CircularProgressIndicator(Modifier.align(Alignment.Center), color = Green)
        }
    }
}
