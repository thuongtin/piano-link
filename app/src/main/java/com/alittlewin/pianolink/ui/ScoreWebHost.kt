package com.alittlewin.pianolink.ui

import android.annotation.SuppressLint
import android.content.Context
import android.os.Handler
import android.os.Looper
import android.util.Log
import android.view.ViewGroup
import android.webkit.JavascriptInterface
import android.webkit.WebResourceRequest
import android.webkit.WebResourceResponse
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.webkit.WebViewAssetLoader
import org.json.JSONArray
import org.json.JSONObject

/**
 * Owns the single WebView that engraves scores with Verovio. It is created once
 * per Activity and re-attached to the player screen, so the 13 MB Verovio module
 * is compiled only once. Only bundled assets are served; navigation is blocked.
 */
@SuppressLint("SetJavaScriptEnabled")
class ScoreWebHost(context: Context) {
    var ready by mutableStateOf(false); private set
    var renderedId by mutableStateOf<String?>(null); private set
    var loadingId by mutableStateOf<String?>(null); private set
    var error by mutableStateOf<String?>(null); private set
    /** Bumped after every render (new piece, zoom or width change); highlights must be re-sent. */
    var renderVersion by mutableIntStateOf(0); private set
    var onMeasureTap: (String) -> Unit = {}

    private val main = Handler(Looper.getMainLooper())
    private var pending: Triple<String, String, String?>? = null
    private var lastActive: String? = null
    private var lastPractice: String? = null
    private var tint = true
    private var follow = true
    private var scale = 38

    private val assetLoader = WebViewAssetLoader.Builder()
        .addPathHandler("/assets/", WebViewAssetLoader.AssetsPathHandler(context))
        .build()

    val webView: WebView = WebView(context).apply {
        settings.javaScriptEnabled = true
        settings.allowFileAccess = false
        settings.allowContentAccess = false
        settings.domStorageEnabled = false
        settings.setSupportZoom(false)
        settings.builtInZoomControls = false
        settings.displayZoomControls = false
        settings.textZoom = 100
        isVerticalScrollBarEnabled = true
        overScrollMode = WebView.OVER_SCROLL_NEVER
        setBackgroundColor(0xFFFBF8F1.toInt())
        webViewClient = object : WebViewClient() {
            override fun shouldInterceptRequest(view: WebView, request: WebResourceRequest): WebResourceResponse? =
                if (request.url.host == HOST) assetLoader.shouldInterceptRequest(request.url)
                else WebResourceResponse("text/plain", "utf-8", 403, "Blocked", emptyMap(), null)
            override fun shouldOverrideUrlLoading(view: WebView, request: WebResourceRequest): Boolean = true
        }
        addJavascriptInterface(Bridge(), "Android")
        loadUrl("https://$HOST/assets/web/score.html")
    }

    private inner class Bridge {
        @JavascriptInterface fun onReady(info: String) = main.post {
            Log.i(TAG, "VEROVIO ready $info")
            ready = true
            js("PL.setTint($tint)"); js("PL.setFollow($follow)"); js("PL.setScale($scale)")
            pending?.let { (id, path, hands) -> pending = null; sendLoad(id, path, hands) }
        }.let { }
        @JavascriptInterface fun onRendered(info: String) = main.post {
            Log.i(TAG, "SCORE rendered $info")
            val id = runCatching { JSONObject(info).getString("id") }.getOrNull()
            renderedId = id; if (loadingId == id) loadingId = null
            lastActive = null; lastPractice = null
            renderVersion++
        }.let { }
        @JavascriptInterface fun onMeasureTap(id: String) = main.post { onMeasureTap.invoke(id) }.let { }
        @JavascriptInterface fun onError(message: String) = main.post {
            Log.e(TAG, "SCORE error $message")
            error = message.lineSequence().firstOrNull()?.take(200); loadingId = null
        }.let { }
    }

    fun load(id: String, scorePath: String, handsJson: String?) {
        if (renderedId == id || loadingId == id) return
        error = null; loadingId = id; renderedId = null; lastActive = null; lastPractice = null
        if (!ready) { pending = Triple(id, scorePath, handsJson); return }
        sendLoad(id, scorePath, handsJson)
    }

    private fun sendLoad(id: String, path: String, hands: String?) {
        val args = JSONArray().put(id).put("/assets/library/$path").put(hands ?: JSONObject.NULL).toString()
        js("PL.load(...$args)")
    }

    /** Lights [ids] and moves the measure cursor; skips the bridge when nothing changed. */
    fun setActive(ids: Collection<String>, measureId: String?) {
        if (!ready || renderedId == null) return
        val call = "PL.setActive(${JSONArray(ids)},${if (measureId == null) "null" else JSONObject.quote(measureId)})"
        if (call == lastActive) return
        lastActive = call
        js(call)
    }

    /**
     * Practice feedback for the sheet: JSON {run, waiting, targets:[{id,pitch,finger}],
     * marks:[{seq,pitch,ok,id,ap,q}]} (see score.js updatePractice). Skips the bridge when unchanged.
     */
    fun setPractice(json: String) {
        if (!ready || renderedId == null || json == lastPractice) return
        lastPractice = json
        js("PL.setPractice(${JSONObject.quote(json)})")
    }

    fun setTint(on: Boolean) { tint = on; if (ready) js("PL.setTint($on)") }
    fun setFollow(on: Boolean) { follow = on; if (ready) js("PL.setFollow($on)") }
    fun setScale(value: Int) { scale = value; if (ready) { lastActive = null; js("PL.setScale($value)") } }

    fun detach() { (webView.parent as? ViewGroup)?.removeView(webView) }

    fun destroy() { detach(); webView.destroy() }

    private fun js(code: String) = webView.evaluateJavascript(code, null)

    companion object {
        const val HOST = "appassets.androidplatform.net"
        private const val TAG = "PianoLinkScore"
    }
}
