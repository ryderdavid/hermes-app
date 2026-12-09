package com.ryderdavid.hermes.ui.webhost

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Color
import android.net.Uri
import android.os.Build
import android.os.Message
import android.os.SystemClock
import android.view.MotionEvent
import android.view.View
import android.webkit.ConsoleMessage
import android.webkit.CookieManager
import android.webkit.GeolocationPermissions
import android.webkit.JsPromptResult
import android.webkit.JsResult
import android.webkit.PermissionRequest
import android.webkit.RenderProcessGoneDetail
import android.webkit.ValueCallback
import android.webkit.WebChromeClient
import android.webkit.WebResourceRequest
import android.webkit.WebResourceResponse
import android.webkit.WebSettings
import android.webkit.WebStorage
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.webkit.JavaScriptReplyProxy
import androidx.webkit.Profile
import androidx.webkit.ProfileStore
import androidx.webkit.WebMessageCompat
import androidx.webkit.WebViewCompat
import androidx.webkit.WebViewFeature
import java.io.ByteArrayInputStream
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicInteger
import org.json.JSONObject

/**
 * The WebView for one MCP App view (openspec `mcp-apps-host`, trust tier
 * T3, task 3.3). It is not [TrustedHostWebView]: that one serves only pages
 * Hermes bundled. Here the view document is third-party code read from the
 * gateway (`ui.mcp.resource`), so it gets its own, untrusted path:
 *
 *  - One fresh WebView per view, never reused (placement rule W3), in the
 *    `hermes-t3` profile where the WebView supports profiles (W4). That
 *    profile is used by nothing else; its storage is wiped on load and on
 *    teardown.
 *  - A Hermes host page at [HOST_ORIGIN] holds the view in a nested
 *    `sandbox="allow-scripts"` frame (genUI D16): the view runs in an opaque
 *    origin, with no storage, and cannot reach the host page.
 *  - The only interface is the origin-scoped message object [BRIDGE_NAME],
 *    given to the host page alone. The host page passes on every message
 *    its window receives, marked with whether it came from the view's own
 *    frame; Dart forwards only those to the gateway mediator.
 *  - The view document carries a CSP built from the declared `csp` of its
 *    server: `connect-src` lists `connectDomains` only ('none' when there
 *    are none). Requests to any other host get an empty 403 here as well,
 *    and with no declared domain at all network loads are off.
 *  - WebRTC is removed before any script of the view (best effort: genUI
 *    D15 found that WebRTC from a fresh blank frame and `preconnect` are
 *    not closed by this WebView; the per-server opt-in states that).
 *  - File and content access, geolocation, camera, microphone, new
 *    windows, downloads, file choosers and dialogs are refused. Navigation
 *    of the view frame is stopped by the host page's `frame-src`: this
 *    WebView does not call shouldOverrideUrlLoading for that subframe
 *    (hmy-b9hc.5.3, Fire tablet WebView 138). The override below still
 *    refuses the main frame and any WebView that does call it.
 *
 * The time since the last real touch on the view is measured here and sent
 * with each message; the page cannot set it.
 */
class McpAppWebView(
    context: Context,
    private val callbacks: Callbacks,
    private val profileName: String? = PROFILE,
) {
    interface Callbacks {
        /** A message the host page passed on, as the view posted it. */
        fun onMessage(fromView: Boolean, text: String, gestureAgeMs: Long?)

        /** A message was dropped by the native gate. */
        fun onDropped(reason: String) {}

        /** The view's renderer process ended; the view is unusable. */
        fun onRenderProcessGone() {}
    }

    val refusedRequests = AtomicInteger()
    val blockedNavigations = AtomicInteger()
    val deniedPermissions = AtomicInteger()
    val ignoredDownloads = AtomicInteger()
    val dropped = ConcurrentHashMap<String, AtomicInteger>()

    val view: WebView = WebView(context)

    private var channelId: String? = null
    private var viewHtml: String? = null
    private var viewCsp: String = ""
    private var allowedHosts: List<DomainRule> = emptyList()
    private var replyProxy: JavaScriptReplyProxy? = null
    private var loaded = false
    private var destroyed = false
    private var lastGestureAt: Long? = null
    private var profile: Profile? = null

    init {
        configure()
    }

    @SuppressLint("SetJavaScriptEnabled", "ClickableViewAccessibility")
    private fun configure() {
        profile = useOwnProfile()
        view.settings.apply {
            javaScriptEnabled = true
            allowFileAccess = false
            allowContentAccess = false
            @Suppress("DEPRECATION")
            allowFileAccessFromFileURLs = false
            @Suppress("DEPRECATION")
            allowUniversalAccessFromFileURLs = false
            domStorageEnabled = false
            @Suppress("DEPRECATION")
            databaseEnabled = false
            setGeolocationEnabled(false)
            setSupportMultipleWindows(false)
            javaScriptCanOpenWindowsAutomatically = false
            mixedContentMode = WebSettings.MIXED_CONTENT_NEVER_ALLOW
            cacheMode = WebSettings.LOAD_NO_CACHE
            @Suppress("DEPRECATION")
            saveFormData = false
            mediaPlaybackRequiresUserGesture = true
            setSupportZoom(false)
            builtInZoomControls = false
            displayZoomControls = false
            // Safe Browsing stays on: this view reaches third-party hosts.
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            view.importantForAutofill = View.IMPORTANT_FOR_AUTOFILL_NO_EXCLUDE_DESCENDANTS
        }
        view.overScrollMode = View.OVER_SCROLL_NEVER
        view.setBackgroundColor(Color.TRANSPARENT)
        (profile?.cookieManager ?: CookieManager.getInstance())
            .setAcceptThirdPartyCookies(view, false)
        view.setDownloadListener { _, _, _, _, _ -> ignoredDownloads.incrementAndGet() }
        // A real touch, not something the page can produce.
        view.setOnTouchListener { _, event ->
            if (event.actionMasked == MotionEvent.ACTION_UP) {
                lastGestureAt = SystemClock.uptimeMillis()
            }
            false
        }
        view.webViewClient = Client()
        view.webChromeClient = Chrome()
    }

    /**
     * Loads the host page with [html] in its view frame. [csp] is the
     * declared `{connectDomains, resourceDomains, frameDomains,
     * baseUriDomains}`. Returns `false`, loading nothing, when the WebView
     * has no origin-scoped messaging or the arguments are refused.
     */
    fun load(html: String, csp: Map<String, List<String>>, channelId: String): Boolean {
        if (destroyed || loaded) return false
        if (!WebViewFeature.isFeatureSupported(WebViewFeature.WEB_MESSAGE_LISTENER)) return false
        if (!WebViewFeature.isFeatureSupported(WebViewFeature.DOCUMENT_START_SCRIPT)) return false
        if (!CHANNEL_PATTERN.matches(channelId)) return false
        if (html.isEmpty() || html.length > MAX_DOCUMENT_CHARS) return false
        loaded = true
        this.channelId = channelId

        val connect = domains(csp["connectDomains"])
        val resource = domains(csp["resourceDomains"])
        val frame = domains(csp["frameDomains"])
        val baseUri = domains(csp["baseUriDomains"])
        viewCsp = viewCspFor(connect, resource, frame, baseUri)
        viewHtml = withWebRtcRemoved(html)
        allowedHosts = (connect + resource + frame).mapNotNull(DomainRule::parse)
        // Nothing declared: no network at all.
        view.settings.blockNetworkLoads = allowedHosts.isEmpty()
        wipeStorage()

        WebViewCompat.addWebMessageListener(view, BRIDGE_NAME, setOf(HOST_ORIGIN)) {
                _, message, sourceOrigin, isMainFrame, proxy ->
            onHostMessage(message, sourceOrigin, isMainFrame, proxy)
        }
        WebViewCompat.addDocumentStartJavaScript(
            view,
            TrustedHostWebView.REMOVE_WEBRTC_SCRIPT,
            setOf("*"),
        )
        view.loadUrl(
            Uri.parse(HOST_URL).buildUpon().appendQueryParameter("channel", channelId).build().toString(),
        )
        return true
    }

    /** Posts one JSON-RPC message (JSON text) into the view's frame. */
    fun post(json: String): Boolean {
        val proxy = replyProxy
        if (destroyed || proxy == null) return false
        val envelope = JSONObject()
            .put("v", PROTOCOL_VERSION)
            .put("channel", channelId)
            .put("type", "post")
            .put("message", json)
            .toString()
        if (!TrustedHostWebView.withinLimit(envelope)) return false
        return try {
            proxy.postMessage(envelope)
            true
        } catch (_: RuntimeException) {
            false
        }
    }

    /** Stops the view and destroys the WebView. Safe to call twice. */
    fun destroy() {
        if (destroyed) return
        destroyed = true
        replyProxy = null
        if (loaded && WebViewFeature.isFeatureSupported(WebViewFeature.WEB_MESSAGE_LISTENER)) {
            WebViewCompat.removeWebMessageListener(view, BRIDGE_NAME)
        }
        view.stopLoading()
        view.webChromeClient = null
        view.setDownloadListener(null)
        view.setOnTouchListener(null)
        (view.parent as? android.view.ViewGroup)?.removeView(view)
        view.loadUrl("about:blank")
        view.removeAllViews()
        view.destroy()
        wipeStorage()
    }

    private fun onHostMessage(
        message: WebMessageCompat,
        sourceOrigin: Uri,
        isMainFrame: Boolean,
        proxy: JavaScriptReplyProxy,
    ) {
        if (destroyed) return
        if (!isMainFrame || sourceOrigin.toString().trimEnd('/') != HOST_ORIGIN) {
            return drop(DROP_ORIGIN)
        }
        if (message.type != WebMessageCompat.TYPE_STRING) return drop(DROP_MALFORMED)
        val text = message.data ?: return drop(DROP_MALFORMED)
        if (!TrustedHostWebView.withinLimit(text)) return drop(DROP_OVERSIZE)
        val envelope = try {
            JSONObject(text)
        } catch (_: Exception) {
            return drop(DROP_MALFORMED)
        }
        if (envelope.opt("v") != PROTOCOL_VERSION) return drop(DROP_MALFORMED)
        if (envelope.opt("channel") != channelId) return drop(DROP_CHANNEL)
        when (envelope.opt("type")) {
            "host_ready" -> replyProxy = proxy
            "view_message" -> {
                val body = envelope.opt("message") as? String ?: return drop(DROP_MALFORMED)
                val fromView = envelope.opt("from_view") == true
                val age = lastGestureAt?.let { SystemClock.uptimeMillis() - it }
                callbacks.onMessage(fromView, body, age)
            }
            else -> drop(DROP_TYPE)
        }
    }

    private fun drop(reason: String) {
        dropped.getOrPut(reason) { AtomicInteger() }.incrementAndGet()
        callbacks.onDropped(reason)
    }

    private fun respond(request: WebResourceRequest): WebResourceResponse? {
        val url = request.url
        val get = request.method.equals("GET", ignoreCase = true)
        val origin = "${url.scheme}://${url.host}"
        if (get && url.port == -1 && url.userInfo == null) {
            if (origin == HOST_ORIGIN) {
                return when (url.path) {
                    "/host.html" -> page("text/html", HOST_HTML, HOST_CSP)
                    "/host.js" -> page("text/javascript", HOST_JS, HOST_CSP)
                    else -> refusal()
                }
            }
            if (origin == VIEW_ORIGIN) {
                val html = viewHtml
                return if (url.path == "/view.html" && html != null) {
                    page("text/html", html, viewCsp)
                } else {
                    refusal()
                }
            }
        }
        // A declared host goes to the network; anything else is refused.
        return if (allowedHosts.any { it.matches(url) }) null else refusal()
    }

    private fun useOwnProfile(): Profile? {
        val name = profileName ?: return null
        if (!WebViewFeature.isFeatureSupported(WebViewFeature.MULTI_PROFILE)) return null
        return try {
            val own = ProfileStore.getInstance().getOrCreateProfile(name)
            WebViewCompat.setProfile(view, name)
            own
        } catch (_: RuntimeException) {
            null
        }
    }

    /**
     * Wipes what MCP App views may have stored. In the T3 profile that is
     * everything (no other page uses it); on the default profile only the
     * two Hermes origins are cleared.
     */
    private fun wipeStorage() {
        try {
            val own = profile
            if (own != null) {
                own.webStorage.deleteAllData()
                own.cookieManager.removeAllCookies(null)
                own.cookieManager.flush()
            } else {
                WebStorage.getInstance().deleteOrigin(HOST_ORIGIN)
                WebStorage.getInstance().deleteOrigin(VIEW_ORIGIN)
            }
        } catch (_: RuntimeException) {
            // No WebView provider: nothing was stored either.
        }
    }

    private inner class Client : WebViewClient() {
        override fun shouldInterceptRequest(view: WebView, request: WebResourceRequest): WebResourceResponse? {
            val response = respond(request)
            if (response != null && response.statusCode == 403) refusedRequests.incrementAndGet()
            return response
        }

        // The host page comes from loadUrl; the view frame's own document
        // may load once. Every other navigation is refused.
        override fun shouldOverrideUrlLoading(view: WebView, request: WebResourceRequest): Boolean {
            if (!request.isForMainFrame && request.url.toString() == VIEW_URL) return false
            blockedNavigations.incrementAndGet()
            return true
        }

        @Deprecated("Deprecated in Java")
        override fun shouldOverrideUrlLoading(view: WebView, url: String): Boolean {
            blockedNavigations.incrementAndGet()
            return true
        }

        override fun onRenderProcessGone(view: WebView, detail: RenderProcessGoneDetail): Boolean {
            callbacks.onRenderProcessGone()
            return true
        }
    }

    private inner class Chrome : WebChromeClient() {
        override fun onPermissionRequest(request: PermissionRequest) {
            deniedPermissions.incrementAndGet()
            request.deny()
        }

        override fun onGeolocationPermissionsShowPrompt(
            origin: String,
            callback: GeolocationPermissions.Callback,
        ) {
            deniedPermissions.incrementAndGet()
            callback.invoke(origin, false, false)
        }

        override fun onCreateWindow(
            view: WebView,
            isDialog: Boolean,
            isUserGesture: Boolean,
            resultMsg: Message,
        ): Boolean = false

        override fun onShowFileChooser(
            webView: WebView,
            filePathCallback: ValueCallback<Array<Uri>>,
            fileChooserParams: FileChooserParams,
        ): Boolean {
            filePathCallback.onReceiveValue(null)
            return true
        }

        override fun onJsAlert(view: WebView, url: String, message: String, result: JsResult): Boolean {
            result.cancel()
            return true
        }

        override fun onJsConfirm(view: WebView, url: String, message: String, result: JsResult): Boolean {
            result.cancel()
            return true
        }

        override fun onJsPrompt(
            view: WebView,
            url: String,
            message: String,
            defaultValue: String?,
            result: JsPromptResult,
        ): Boolean {
            result.cancel()
            return true
        }

        override fun onJsBeforeUnload(view: WebView, url: String, message: String, result: JsResult): Boolean {
            result.cancel()
            return true
        }

        // The view's console is not copied into the app's log.
        override fun onConsoleMessage(consoleMessage: ConsoleMessage): Boolean = true
    }

    /** One declared origin pattern: a scheme and host, the host maybe starting with a `*.` wildcard, and an optional port. */
    internal data class DomainRule(val scheme: String, val host: String, val wildcard: Boolean, val port: Int) {
        fun matches(url: Uri): Boolean {
            val urlScheme = url.scheme ?: return false
            val urlHost = url.host?.lowercase() ?: return false
            val schemeOk = urlScheme == scheme ||
                (scheme == "https" && urlScheme == "wss") || (scheme == "wss" && urlScheme == "https")
            if (!schemeOk) return false
            if (port != -1 && url.port != port) return false
            return if (wildcard) urlHost.endsWith(".$host") else urlHost == host
        }

        companion object {
            fun parse(pattern: String): DomainRule? {
                val match = DOMAIN_PATTERN.matchEntire(pattern) ?: return null
                val scheme = match.groupValues[1].lowercase()
                var host = match.groupValues[2].lowercase()
                val wildcard = host.startsWith("*.")
                if (wildcard) host = host.removePrefix("*.")
                if (host.contains('*') || host.isEmpty()) return null
                val port = match.groupValues[3].takeIf { it.isNotEmpty() }?.toIntOrNull() ?: -1
                return DomainRule(scheme, host, wildcard, port)
            }
        }
    }

    companion object {
        const val PROFILE = "hermes-t3"
        const val HOST_ORIGIN = "https://mcp-app-host.invalid"
        const val HOST_URL = "$HOST_ORIGIN/host.html"
        const val VIEW_ORIGIN = "https://mcp-app-view.invalid"
        const val VIEW_URL = "$VIEW_ORIGIN/view.html"
        const val BRIDGE_NAME = "hermesMcpHost"
        const val PROTOCOL_VERSION = 1

        /** `ui.mcp.resource` caps a document at 2 MiB. */
        const val MAX_DOCUMENT_CHARS = 2 * 1024 * 1024

        const val DROP_ORIGIN = "origin"
        const val DROP_OVERSIZE = "oversize"
        const val DROP_MALFORMED = "malformed"
        const val DROP_CHANNEL = "channel"
        const val DROP_TYPE = "type"

        private val CHANNEL_PATTERN = Regex("[A-Za-z0-9_-]{22,128}")

        /** A CSP source a server may declare; anything else is left out. */
        private val DOMAIN_PATTERN = Regex("^(https|wss|http|ws)://([A-Za-z0-9*][A-Za-z0-9.*-]{0,252})(?::([0-9]{1,5}))?/?$")

        private fun domains(raw: List<String>?): List<String> =
            raw.orEmpty().filter { DOMAIN_PATTERN.matches(it) }.map { it.trimEnd('/') }.distinct().take(64)

        private fun sources(list: List<String>, none: String = "'none'"): String =
            if (list.isEmpty()) none else list.joinToString(" ")

        /** The view document's CSP: the MCP Apps default, widened only by what the server declared. */
        internal fun viewCspFor(
            connect: List<String>,
            resource: List<String>,
            frame: List<String>,
            baseUri: List<String>,
        ): String {
            val res = resource.joinToString(" ").let { if (it.isEmpty()) "" else " $it" }
            return "default-src 'none'; " +
                "script-src 'unsafe-inline'$res; style-src 'unsafe-inline'$res; " +
                "img-src data: blob:$res; font-src data:$res; media-src data: blob:$res; " +
                "connect-src ${sources(connect)}; frame-src ${sources(frame)}; " +
                "base-uri ${sources(baseUri)}; form-action 'none'; object-src 'none'; " +
                "worker-src 'none'; frame-ancestors $HOST_ORIGIN; sandbox allow-scripts"
        }

        const val HOST_CSP =
            "default-src 'none'; script-src 'self'; style-src 'unsafe-inline'; " +
                "frame-src $VIEW_ORIGIN; connect-src 'none'; img-src 'none'; " +
                "base-uri 'none'; form-action 'none'; object-src 'none'; frame-ancestors 'none'; " +
                "require-trusted-types-for 'script'; trusted-types 'none'"

        /**
         * The host page: the view in a sandboxed frame, nothing else.
         * host.js is not deferred: it runs, and listens, before the frame
         * exists, so a view that posts as its first statement is heard.
         */
        const val HOST_HTML =
            "<!doctype html><html><head><meta charset=\"utf-8\">" +
                "<meta name=\"viewport\" content=\"width=device-width,initial-scale=1\">" +
                "<style>html,body{margin:0;height:100%;background:transparent}" +
                // Fixed, not 100%: a WebView loaded before it is laid out keeps a
                // zero-height layout viewport, and percentage heights follow it.
                "iframe{border:0;position:fixed;inset:0;width:100%;height:100%;display:block}</style>" +
                "<script src=\"host.js\"></script></head><body>" +
                "<iframe id=\"view\" sandbox=\"allow-scripts\" referrerpolicy=\"no-referrer\" " +
                "src=\"$VIEW_URL\" title=\"MCP App\"></iframe></body></html>"

        /**
         * Passes each message its window receives to native, marked with
         * whether `event.source` is the view frame's window, and posts what
         * native sends into that frame. It holds no policy. It runs before
         * the frame element is parsed, so the frame is looked up when used.
         */
        const val HOST_JS =
            "(function(){'use strict';var b=window.hermesMcpHost;if(!b)return;" +
                "var c=new URLSearchParams(location.search).get('channel');" +
                "function w(){var f=document.getElementById('view');return f&&f.contentWindow;}" +
                "function s(o){try{b.postMessage(JSON.stringify(o));}catch(e){}}" +
                "window.addEventListener('message',function(e){var t;" +
                "try{t=JSON.stringify(e.data);}catch(x){return;}if(typeof t!=='string')return;" +
                "var v=w();s({v:1,channel:c,type:'view_message',from_view:!!v&&e.source===v,message:t});});" +
                "b.onmessage=function(e){var m;try{m=JSON.parse(e.data);}catch(x){return;}" +
                "if(!m||m.v!==1||m.channel!==c||m.type!=='post'||typeof m.message!=='string')return;" +
                "var d;try{d=JSON.parse(m.message);}catch(x){return;}" +
                "var v=w();if(v)v.postMessage(d,'*');};" +
                "s({v:1,channel:c,type:'host_ready'});})();"

        private const val WEBRTC_INLINE = "<script>" + TrustedHostWebView.REMOVE_WEBRTC_SCRIPT + "</script>"
        private val DOCTYPE = Regex("^\\s*<!doctype[^>]*>", RegexOption.IGNORE_CASE)

        /**
         * [html] with the WebRTC removal first, so it runs before the view's
         * own script; after a doctype, which must stay first.
         */
        internal fun withWebRtcRemoved(html: String): String {
            val doctype = DOCTYPE.find(html) ?: return WEBRTC_INLINE + html
            return html.substring(0, doctype.range.last + 1) + WEBRTC_INLINE +
                html.substring(doctype.range.last + 1)
        }

        private fun page(mime: String, body: String, csp: String) = WebResourceResponse(
            mime,
            "utf-8",
            200,
            "OK",
            mapOf(
                "Cache-Control" to "no-store",
                "X-Content-Type-Options" to "nosniff",
                "Referrer-Policy" to "no-referrer",
                "Content-Security-Policy" to csp,
            ),
            ByteArrayInputStream(body.toByteArray(Charsets.UTF_8)),
        )

        private fun refusal() = WebResourceResponse(
            "text/plain",
            "utf-8",
            403,
            "Forbidden",
            mapOf("Cache-Control" to "no-store"),
            ByteArrayInputStream(ByteArray(0)),
        )
    }
}
