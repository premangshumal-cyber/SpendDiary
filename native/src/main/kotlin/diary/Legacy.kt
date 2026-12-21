package diary

import android.annotation.SuppressLint
import android.content.Context
import android.webkit.*
import com.google.gson.JsonParser
import com.google.gson.stream.JsonReader
import kotlinx.coroutines.*
import java.io.File
import java.io.ByteArrayInputStream
import java.io.StringReader
import kotlin.coroutines.resume

class Recovery(val reason: String) : Exception()

// WebView is created only for the one-time read. There is no JavaScript
// interface. All data crosses as inert values returned by a fixed expression.
object Legacy {
    @Suppress("DEPRECATION")
    fun isUpdate(context: Context): Boolean {
        // Only the v1 package could contain a Capacitor diary. A separate
        // installation uses explicit JSON restore and never probes WebView.
        if (context.packageName != "in.premangshu.spenddiary") return false
        val info = context.packageManager.getPackageInfo(context.packageName,0)
        return info.lastUpdateTime != info.firstInstallTime ||
            File(context.applicationInfo.dataDir,"app_webview").exists()
    }

    @SuppressLint("SetJavaScriptEnabled")
    suspend fun migrate(context: Context, repo: Repository) {
        val html = withContext(Dispatchers.IO) {
            context.assets.open("legacy.html").use { it.readBytes() }
        }
        withContext(Dispatchers.Main) {
            val view = WebView(context)
            val loaded = CompletableDeferred<Unit>()
            val url = "https://localhost/_diary_migration"
            try {
                view.settings.apply {
                    allowFileAccess = false
                    allowContentAccess = false
                    // The manifest omits INTERNET. Intercept the one bundled page
                    // at the original HTTPS origin and reject every other request.
                    domStorageEnabled = true
                    javaScriptEnabled = true
                }
                view.webViewClient = object : WebViewClient() {
                    override fun shouldOverrideUrlLoading(view: WebView, request: WebResourceRequest) = true
                    override fun shouldInterceptRequest(view: WebView, request: WebResourceRequest) =
                        if (request.isForMainFrame && request.url.toString() == url && request.method == "GET")
                            WebResourceResponse("text/html","utf-8",ByteArrayInputStream(html))
                        else WebResourceResponse("text/plain","utf-8",403,"Denied",emptyMap(),null)
                    override fun onPageFinished(view: WebView, page: String) {
                        if (page == url) loaded.complete(Unit)
                    }
                    override fun onRenderProcessGone(view: WebView, detail: RenderProcessGoneDetail): Boolean {
                        loaded.completeExceptionally(Recovery("renderer"))
                        return true
                    }
                }
                view.loadUrl(url)
                withTimeoutOrNull(30_000L) { loaded.await() } ?: throw Recovery("load timeout")
                if (view.js("location.origin === 'https://localhost' && typeof window.diaryBatch === 'function'") != "true")
                    throw Recovery("origin or reader")
                val audit = Audit()
                var next = false
                while (true) {
                    val raw = withTimeoutOrNull(30_000L) {
                        if (next) view.js("window.diaryNext();void 0")
                        var value: String
                        do {
                            delay(20)
                            value = view.js("window.diaryBatch()")
                        } while (value == "null")
                        value
                    } ?: throw Recovery("timeout")
                    val done = withContext(Dispatchers.IO) {
                        val json = JsonParser.parseString(JsonParser.parseString(raw).asString).asJsonObject
                        if (json.has("error")) throw Recovery(json["error"].asString)
                        val batch = json["rows"].asJsonArray.map {
                            Backup.row(JsonReader(StringReader(it.toString()))).also(audit::add)
                        }
                        if (batch.isNotEmpty()) repo.stageLegacy(batch)
                        json["done"].asBoolean.also { finished ->
                            if (finished) {
                                check(audit.count == json["expected"].asInt)
                                repo.cutover(audit,json["reminder"].takeUnless { it.isJsonNull }?.asString)
                            }
                        }
                    }
                    if (done) break
                    next = true
                }
            } finally {
                view.destroy()
            }
        }
    }

    private suspend fun WebView.js(code: String) = suspendCancellableCoroutine<String> { cont ->
        evaluateJavascript(code) { if (cont.isActive) cont.resume(it ?: "null") }
    }
}
