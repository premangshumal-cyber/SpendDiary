package diary

import android.annotation.SuppressLint
import android.content.Context
import android.webkit.*
import com.google.gson.JsonParser
import com.google.gson.stream.JsonReader
import kotlinx.coroutines.*
import java.io.File
import java.io.StringReader
import kotlin.coroutines.resume

class Recovery(val reason: String) : Exception()

// WebView is created only for the one-time read. There is no JavaScript
// interface. All data crosses as inert values returned by a fixed expression.
object Legacy {
    @Suppress("DEPRECATION")
    fun isUpdate(context: Context): Boolean {
        val info = context.packageManager.getPackageInfo(context.packageName,0)
        return info.lastUpdateTime != info.firstInstallTime ||
            File(context.applicationInfo.dataDir,"app_webview").exists()
    }

    @SuppressLint("SetJavaScriptEnabled")
    suspend fun migrate(context: Context, repo: Repository) {
        val html = withContext(Dispatchers.IO) {
            context.assets.open("legacy.html").bufferedReader().use { it.readText() }
        }
        withContext(Dispatchers.Main) {
            val view = WebView(context)
            try {
                view.settings.apply {
                    allowFileAccess = false
                    allowContentAccess = false
                    blockNetworkLoads = true
                    domStorageEnabled = true
                    javaScriptEnabled = true
                }
                view.webViewClient = object : WebViewClient() {
                    override fun shouldOverrideUrlLoading(view: WebView, request: WebResourceRequest) = true
                    override fun shouldInterceptRequest(view: WebView, request: WebResourceRequest) =
                        WebResourceResponse("text/plain","UTF-8",null)
                    override fun onRenderProcessGone(view: WebView, detail: RenderProcessGoneDetail) = true
                }
                view.loadDataWithBaseURL("https://localhost/",html,"text/html","UTF-8",null)
                val audit = Audit()
                var next = false
                while (true) {
                    val raw = withTimeoutOrNull(30_000L) {
                        if (next) view.js("page();void 0")
                        var value: String
                        do {
                            delay(20)
                            value = view.js("typeof result === 'object' ? result : null")
                        } while (value == "null")
                        value
                    } ?: throw Recovery("timeout")
                    val done = withContext(Dispatchers.IO) {
                        val json = JsonParser.parseString(raw).asJsonObject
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
