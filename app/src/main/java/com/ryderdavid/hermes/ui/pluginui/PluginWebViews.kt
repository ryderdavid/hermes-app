package com.ryderdavid.hermes.ui.pluginui

import android.annotation.SuppressLint
import android.content.Context
import android.content.Intent
import android.graphics.Color
import android.net.Uri
import android.os.Build
import android.os.Message
import android.view.View
import android.webkit.CookieManager
import android.webkit.GeolocationPermissions
import android.webkit.JsResult
import android.webkit.PermissionRequest
import android.webkit.RenderProcessGoneDetail
import android.webkit.ValueCallback
import android.webkit.WebChromeClient
import android.webkit.WebResourceRequest
import android.webkit.WebResourceResponse
import android.webkit.WebSettings
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.webkit.WebViewCompat
import androidx.webkit.WebViewFeature
import com.ryderdavid.hermes.data.pluginui.AtlasEvent
import com.ryderdavid.hermes.data.pluginui.AtlasHost
import java.io.ByteArrayInputStream

/** Opens an http(s) link in the phone's browser; other schemes are ignored. */
internal fun openExternally(context: Context, url: String) {
    val uri = runCatching { Uri.parse(url) }.getOrNull() ?: return
    if (uri.scheme != "https" && uri.scheme != "http") return
    runCatching {
        context.startActivity(Intent(Intent.ACTION_VIEW, uri).addCategory(Intent.CATEGORY_BROWSABLE).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
    }
}

@SuppressLint("SetJavaScriptEnabled")
private fun WebSettings.lockDown() {
    javaScriptEnabled = true
    allowFileAccess = false
    allowContentAccess = false
    @Suppress("DEPRECATION")
    allowFileAccessFromFileURLs = false
    @Suppress("DEPRECATION")
    allowUniversalAccessFromFileURLs = false
    setGeolocationEnabled(false)
    javaScriptCanOpenWindowsAutomatically = false
    mixedContentMode = WebSettings.MIXED_CONTENT_NEVER_ALLOW
    @Suppress("DEPRECATION")
    saveFormData = false
    mediaPlaybackRequiresUserGesture = true
}

/**
 * The chrome client both plugin views share: no permissions, no file choosers, no dialogs. A
 * new window asked for by a tap (a `target=_blank` link) opens in the browser instead.
 */
private open class QuietChrome(private val context: Context, private val logTag: String) : WebChromeClient() {
    private val debuggable = (context.applicationInfo.flags and android.content.pm.ApplicationInfo.FLAG_DEBUGGABLE) != 0

    /** Debug builds only: the page's console in logcat (tag [logTag]), so a page that fails says why. */
    override fun onConsoleMessage(message: android.webkit.ConsoleMessage): Boolean {
        if (debuggable) {
            val line = "${message.messageLevel()} ${message.sourceId().take(80)}:${message.lineNumber()} ${message.message().take(2000)}"
            when (message.messageLevel()) {
                android.webkit.ConsoleMessage.MessageLevel.ERROR -> android.util.Log.e(logTag, line)
                android.webkit.ConsoleMessage.MessageLevel.WARNING -> android.util.Log.w(logTag, line)
                else -> android.util.Log.i(logTag, line)
            }
        }
        return true
    }

    override fun onPermissionRequest(request: PermissionRequest) = request.deny()
    override fun onGeolocationPermissionsShowPrompt(origin: String?, callback: GeolocationPermissions.Callback) = callback.invoke(origin, false, false)
    override fun onShowFileChooser(view: WebView?, cb: ValueCallback<Array<Uri>>?, params: FileChooserParams?): Boolean {
        cb?.onReceiveValue(null)
        return true
    }
    override fun onJsAlert(view: WebView, url: String, message: String, result: JsResult): Boolean { result.cancel(); return true }
    override fun onJsConfirm(view: WebView, url: String, message: String, result: JsResult): Boolean { result.cancel(); return true }
    override fun onJsBeforeUnload(view: WebView, url: String, message: String, result: JsResult): Boolean { result.confirm(); return true }

    override fun onCreateWindow(view: WebView, isDialog: Boolean, isUserGesture: Boolean, resultMsg: Message): Boolean {
        if (!isUserGesture) return false
        // A throwaway view only to learn where the new window was going.
        val catcher = WebView(context)
        catcher.webViewClient = object : WebViewClient() {
            override fun shouldOverrideUrlLoading(v: WebView, request: WebResourceRequest): Boolean {
                openExternally(context, request.url.toString())
                v.post { v.destroy() }
                return true
            }
        }
        (resultMsg.obj as? WebView.WebViewTransport)?.webView = catcher
        resultMsg.sendToTarget()
        return true
    }
}

/**
 * The WebView for one Atlas canvas: the host page from [AtlasHost] at a made-up https origin,
 * with the exported canvas in its sandboxed frame. Only the host origin gets the message
 * object; the host passes on the canvas's messages and answers `ready` with `hello`.
 *
 *  - JavaScript on (the canvas is a script), no file or content access, no DOM storage or
 *    database, no geolocation, permissions, file choosers or dialogs.
 *  - Requests: the two made-up origins are answered from memory; https GETs go to the network
 *    (the canvas's own CSP lets only images and media through); anything else gets a 403.
 *  - Navigation: the main frame never leaves the host page; a link the person taps opens in
 *    the browser. The host page's `frame-src` keeps the canvas frame on its own origin.
 */
class AtlasCanvasWebView(context: Context, private val onEvent: (AtlasEvent) -> Unit) {
    val view: WebView = WebView(context).apply {
        // Without exact (match-parent) layout params the WebView treats its height as
        // wrap-content and lays the page out with a zero-height viewport: the host page's
        // `height:100%` frame was 0 px tall and the canvas never showed.
        layoutParams = android.view.ViewGroup.LayoutParams(android.view.ViewGroup.LayoutParams.MATCH_PARENT, android.view.ViewGroup.LayoutParams.MATCH_PARENT)
    }
    private var hostHtml: String? = null
    private var canvasHtml: String? = null
    private var destroyed = false
    private var listening = false

    init {
        view.settings.apply {
            lockDown()
            domStorageEnabled = false
            @Suppress("DEPRECATION")
            databaseEnabled = false
            setSupportMultipleWindows(true)
            cacheMode = WebSettings.LOAD_NO_CACHE
            setSupportZoom(false)
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) view.importantForAutofill = View.IMPORTANT_FOR_AUTOFILL_NO_EXCLUDE_DESCENDANTS
        view.setBackgroundColor(Color.TRANSPARENT)
        CookieManager.getInstance().setAcceptThirdPartyCookies(view, false)
        view.setDownloadListener { _, _, _, _, _ -> }
        view.webChromeClient = QuietChrome(context, "HermesAtlas")
        view.webViewClient = object : WebViewClient() {
            override fun shouldInterceptRequest(v: WebView, request: WebResourceRequest): WebResourceResponse? = respond(request)

            override fun shouldOverrideUrlLoading(v: WebView, request: WebResourceRequest): Boolean {
                val url = request.url.toString()
                if (AtlasHost.isInternal(url) && !request.isForMainFrame) return false
                if (request.hasGesture()) openExternally(context, url)
                return true
            }

            override fun onRenderProcessGone(v: WebView, detail: RenderProcessGoneDetail): Boolean {
                destroy()
                return true
            }
        }
    }

    /** False when this WebView cannot scope messages to one origin; nothing is loaded then. */
    fun load(hostPage: String, canvas: String): Boolean {
        if (destroyed || hostHtml != null) return false
        if (!WebViewFeature.isFeatureSupported(WebViewFeature.WEB_MESSAGE_LISTENER)) return false
        hostHtml = hostPage
        canvasHtml = canvas
        WebViewCompat.addWebMessageListener(view, AtlasHost.BRIDGE, setOf(AtlasHost.HOST_ORIGIN)) { _, message, origin, isMainFrame, _ ->
            if (destroyed || !isMainFrame || origin.toString().trimEnd('/') != AtlasHost.HOST_ORIGIN) return@addWebMessageListener
            val text = message.data ?: return@addWebMessageListener
            AtlasHost.parse(text)?.let(onEvent)
        }
        listening = true
        view.loadUrl(AtlasHost.HOST_URL)
        return true
    }

    private fun respond(request: WebResourceRequest): WebResourceResponse? {
        val url = request.url
        val get = request.method.equals("GET", ignoreCase = true)
        val origin = "${url.scheme}://${url.host}"
        if (get && url.port == -1 && url.userInfo == null) {
            if (origin == AtlasHost.HOST_ORIGIN && url.path == "/host.html") return html(hostHtml)
            if (origin == AtlasHost.CANVAS_ORIGIN && url.path == "/canvas.html") return html(canvasHtml)
            if (origin == AtlasHost.HOST_ORIGIN || origin == AtlasHost.CANVAS_ORIGIN) return refusal()
            if (url.scheme == "https") return null
        }
        return refusal()
    }

    private fun html(body: String?): WebResourceResponse =
        if (body == null) refusal() else WebResourceResponse("text/html", "utf-8", 200, "OK",
            mapOf("Cache-Control" to "no-store", "X-Content-Type-Options" to "nosniff"), ByteArrayInputStream(body.toByteArray()))

    private fun refusal() = WebResourceResponse("text/plain", "utf-8", 403, "Forbidden", emptyMap(), ByteArrayInputStream(ByteArray(0)))

    fun destroy() {
        if (destroyed) return
        destroyed = true
        if (listening) runCatching { WebViewCompat.removeWebMessageListener(view, AtlasHost.BRIDGE) }
        view.stopLoading()
        view.webChromeClient = null
        (view.parent as? android.view.ViewGroup)?.removeView(view)
        view.loadUrl("about:blank")
        view.destroy()
    }
}

/**
 * The WebView for a live mock-review board. The board is a whole site on its own server, with
 * its own session cookies, so it loads top-level (its CSP forbids framing): JavaScript, DOM
 * storage and first-party cookies on; file and content access, permissions, file choosers and
 * dialogs off. It stays on the board's origin: a tapped link elsewhere opens in the browser.
 *
 * [loadReadOnly] shows the plugin's read-only page (a `data:` URL) instead, with the network off.
 */
class MockBoardWebView(
    context: Context,
    private val onFeedbackSubmitted: (() -> Unit)? = null,
) {
    val view: WebView = WebView(context).apply {
        layoutParams = android.view.ViewGroup.LayoutParams(android.view.ViewGroup.LayoutParams.MATCH_PARENT, android.view.ViewGroup.LayoutParams.MATCH_PARENT)
    }
    private var origin: String? = null
    private var destroyed = false
    private var darkTheme: Boolean? = null
    private var nativeThemeCss: String? = null

    init {
        view.setBackgroundColor(Color.TRANSPARENT)
        view.settings.apply {
            lockDown()
            domStorageEnabled = true
            setSupportMultipleWindows(true)
            builtInZoomControls = true
            displayZoomControls = false
        }
        CookieManager.getInstance().setAcceptCookie(true)
        CookieManager.getInstance().setAcceptThirdPartyCookies(view, false)
        view.setDownloadListener { url, _, _, _, _ -> openExternally(context, url) }
        view.webChromeClient = QuietChrome(context, "HermesMockBoard")
        view.webViewClient = object : WebViewClient() {
            override fun shouldOverrideUrlLoading(v: WebView, request: WebResourceRequest): Boolean {
                val url = request.url
                val o = origin
                if (o != null && "${url.scheme}://${url.authority}" == o) return false
                if (request.hasGesture()) openExternally(context, url.toString())
                return true
            }

            override fun shouldInterceptRequest(v: WebView, request: WebResourceRequest): WebResourceResponse? {
                if (isFeedbackSubmitRequest(request.method, request.url.path)) {
                    v.postDelayed({ if (!destroyed) onFeedbackSubmitted?.invoke() }, 600L)
                }
                return super.shouldInterceptRequest(v, request)
            }

            override fun onPageFinished(v: WebView, url: String?) {
                super.onPageFinished(v, url)
                pushThemeToPage()
            }

            override fun onRenderProcessGone(v: WebView, detail: RenderProcessGoneDetail): Boolean {
                destroy()
                return true
            }
        }
    }

    fun setDarkTheme(isDark: Boolean) {
        if (destroyed || darkTheme == isDark) return
        darkTheme = isDark
        pushThemeToPage()
    }

    fun setNativeThemeCss(css: String) {
        if (destroyed || nativeThemeCss == css) return
        nativeThemeCss = css
        pushThemeToPage()
    }

    private fun pushThemeToPage() {
        if (destroyed) return
        darkTheme?.let { isDark ->
            val mode = if (isDark) "dark" else "light"
            view.evaluateJavascript(
                "(function(){if(window.__hermesSetTheme){window.__hermesSetTheme('$mode');}" +
                    "else{document.documentElement.setAttribute('data-theme','$mode');}})();",
                null,
            )
        }
        nativeThemeCss?.let { css ->
            view.evaluateJavascript(NativePluginThemeCss.jsStyleInjector(css), null)
        }
    }

    fun loadBoard(url: String) {
        if (destroyed) return
        val themedUrl = darkTheme?.let { appendThemeQuery(url, it) } ?: url
        val uri = Uri.parse(themedUrl)
        origin = "${uri.scheme}://${uri.authority}"
        view.settings.blockNetworkLoads = false
        view.loadUrl(themedUrl)
    }

    /** The read-only page of the newest round (`data:text/html;base64,…`). */
    fun loadReadOnly(dataUrl: String) {
        if (destroyed) return
        origin = null
        view.settings.blockNetworkLoads = true
        val rawHtml = decodeDataUrl(dataUrl) ?: "<p>This board could not be shown.</p>"
        val html = nativeThemeCss?.let { NativePluginThemeCss.injectStyle(rawHtml, it) } ?: rawHtml
        view.loadDataWithBaseURL(null, html, "text/html", "utf-8", null)
    }

    fun destroy() {
        if (destroyed) return
        destroyed = true
        view.stopLoading()
        view.webChromeClient = null
        (view.parent as? android.view.ViewGroup)?.removeView(view)
        view.destroy()
        CookieManager.getInstance().flush()
    }

    companion object {
        fun appendThemeQuery(url: String, isDark: Boolean): String {
            val mode = if (isDark) "dark" else "light"
            val hashIdx = url.indexOf('#')
            val base = if (hashIdx >= 0) url.substring(0, hashIdx) else url
            val hash = if (hashIdx >= 0) url.substring(hashIdx) else ""
            if (Regex("([?&])theme=(dark|light)(&|$)").containsMatchIn(base)) {
                return base.replace(Regex("([?&])theme=(dark|light)"), "$1theme=$mode") + hash
            }
            val sep = if ('?' in base) '&' else '?'
            return "$base${sep}theme=$mode$hash"
        }

        fun isFeedbackSubmitRequest(method: String?, path: String?): Boolean {
            if (!method.equals("POST", ignoreCase = true)) return false
            val p = path.orEmpty().lowercase()
            return p.endsWith("/submit") || p.endsWith("/feedback") || p.contains("/rounds/") && p.endsWith("/submit")
        }

        fun decodeDataUrl(dataUrl: String): String? {
            val comma = dataUrl.indexOf(',')
            if (!dataUrl.startsWith("data:text/html") || comma < 0) return null
            val meta = dataUrl.substring(0, comma)
            val payload = dataUrl.substring(comma + 1)
            return runCatching {
                if (meta.endsWith(";base64")) String(java.util.Base64.getDecoder().decode(payload), Charsets.UTF_8)
                else java.net.URLDecoder.decode(payload, "UTF-8")
            }.getOrNull()
        }
    }
}
