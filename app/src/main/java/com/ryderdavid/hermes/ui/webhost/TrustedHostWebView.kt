package com.ryderdavid.hermes.ui.webhost

import android.annotation.SuppressLint
import android.content.Context
import android.content.pm.ApplicationInfo
import android.graphics.Color
import android.net.Uri
import android.os.Build
import android.os.Message
import android.util.Log
import android.view.View
import android.webkit.ConsoleMessage
import android.webkit.CookieManager
import android.webkit.GeolocationPermissions
import android.webkit.JsPromptResult
import android.webkit.JsResult
import android.webkit.PermissionRequest
import android.webkit.RenderProcessGoneDetail
import android.webkit.ServiceWorkerClient
import android.webkit.ServiceWorkerController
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
import androidx.webkit.WebSettingsCompat
import androidx.webkit.WebViewCompat
import androidx.webkit.WebViewFeature
import androidx.webkit.WebViewMediaIntegrityApiStatusConfig
import java.io.ByteArrayInputStream
import java.io.InputStream
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicInteger
import org.json.JSONObject

/**
 * A WebView for pages Hermes wrote and bundled with the app (the canvas, and
 * later MCP Apps). It is not the HTML artifact preview: that one shows
 * untrusted documents and has no bridge at all.
 *
 * What this class guarantees, whatever the page does:
 *
 *  - The page is served from [ORIGIN] out of one directory of bundled
 *    assets. Every other request, from the page, a frame or a service
 *    worker, gets an empty 403. Network loads are also blocked in the
 *    WebView settings, and every served file carries [RESPONSE_CSP].
 *  - The only interface is the origin-scoped message object [BRIDGE_NAME]
 *    (`WebViewCompat.addWebMessageListener`). There is no
 *    `addJavascriptInterface` and no `evaluateJavascript`.
 *  - A message reaches [Callbacks.onMessage] only if it came from the main
 *    frame at [ORIGIN], is at most [MAX_MESSAGE_BYTES], and is a JSON object
 *    with `v` 1, this view's channel id and an allowed `type`. Field checks
 *    per type are done again in Dart.
 *  - File and content access, DOM storage, geolocation, camera, microphone,
 *    new windows, downloads, file choosers, dialogs and every navigation
 *    after the first load are refused.
 *
 * Nothing here depends on Flutter, so the instrumentation test drives it
 * directly.
 */
class TrustedHostWebView(
    context: Context,
    private val assets: AssetSource,
    private val callbacks: Callbacks,
    /**
     * Test only: `false` serves files without [RESPONSE_CSP], to measure
     * what the other layers block on their own. The app never passes it.
     */
    private val enforceResponseCsp: Boolean = true,
    /**
     * The WebView profile for this view's trust tier (placement rule W4),
     * used where the WebView supports several; `null` keeps the default
     * profile. Either way the asset origin's storage is cleared on load and
     * teardown, in whichever profile the view uses.
     */
    private val profileName: String? = null,
) {
    /** Opens a bundled file by its path under the asset root, or `null`. */
    fun interface AssetSource {
        fun open(path: String): InputStream?
    }

    interface Callbacks {
        /** A message that passed the gate, as the JSON text the page sent. */
        fun onMessage(json: String)

        /** A message was dropped. [reason] is one of the `DROP_*` codes. */
        fun onDropped(reason: String) {}

        /** The page's renderer process ended; the view is unusable. */
        fun onRenderProcessGone() {}
    }

    /** Counts of what was refused, for tests and the debug log. */
    val refusedRequests = AtomicInteger()
    val servedRequests = AtomicInteger()
    val blockedNavigations = AtomicInteger()
    val deniedPermissions = AtomicInteger()
    val ignoredDownloads = AtomicInteger()
    val refusedWindows = AtomicInteger()
    val dropped = ConcurrentHashMap<String, AtomicInteger>()

    val view: WebView = WebView(context)

    /** A debug build logs the view's attach, detach and destroy. */
    private val debuggable =
        (context.applicationInfo.flags and ApplicationInfo.FLAG_DEBUGGABLE) != 0

    private var channelId: String? = null
    private var allowedTypes: Set<String> = emptySet()
    private var allowedDirectory: String? = null
    private var loadedUrl: String? = null
    private var replyProxy: JavaScriptReplyProxy? = null
    private var destroyed = false

    /** This view's own profile, or `null` for the default one. */
    private var profile: Profile? = null

    init {
        configure()
        if (debuggable) {
            view.addOnAttachStateChangeListener(object : View.OnAttachStateChangeListener {
                override fun onViewAttachedToWindow(v: View) {
                    Log.d(LOG_TAG, "attached to window (${System.identityHashCode(v)})")
                }

                override fun onViewDetachedFromWindow(v: View) {
                    Log.d(LOG_TAG, "detached from window (${System.identityHashCode(v)})")
                }
            })
        }
    }

    @SuppressLint("SetJavaScriptEnabled")
    private fun configure() {
        // Before anything else touches the view: a profile can only be set
        // on a WebView that has not been used.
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
            // Requests for the asset origin never reach the network: they
            // are answered in shouldInterceptRequest.
            blockNetworkLoads = true
            cacheMode = WebSettings.LOAD_NO_CACHE
            @Suppress("DEPRECATION")
            saveFormData = false
            mediaPlaybackRequiresUserGesture = true
            // The page handles pinch itself; the WebView does not zoom.
            setSupportZoom(false)
            builtInZoomControls = false
            displayZoomControls = false
            // Safe Browsing is off for this view, on purpose. It exists to
            // check addresses a WebView navigates to against Google's lists,
            // and to do that it can contact Google (list updates, and for an
            // unknown address a lookup that carries a hash prefix of it).
            // This view only ever shows files bundled with the app, served
            // by respond() below, and refuses every navigation: there is no
            // address to check, so the feature could add nothing but an
            // outside contact. It stays on for the HTML artifact preview,
            // which is another class and shows untrusted documents.
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                safeBrowsingEnabled = false
            }
        }
        // Platform APIs that talk to Google Play or report to third parties.
        if (WebViewFeature.isFeatureSupported(WebViewFeature.WEBVIEW_MEDIA_INTEGRITY_API_STATUS)) {
            WebSettingsCompat.setWebViewMediaIntegrityApiStatus(
                view.settings,
                WebViewMediaIntegrityApiStatusConfig.Builder(
                    WebViewMediaIntegrityApiStatusConfig.WEBVIEW_MEDIA_INTEGRITY_API_DISABLED,
                ).build(),
            )
        }
        if (WebViewFeature.isFeatureSupported(WebViewFeature.ATTRIBUTION_REGISTRATION_BEHAVIOR)) {
            WebSettingsCompat.setAttributionRegistrationBehavior(
                view.settings,
                WebSettingsCompat.ATTRIBUTION_BEHAVIOR_DISABLED,
            )
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            view.importantForAutofill = View.IMPORTANT_FOR_AUTOFILL_NO_EXCLUDE_DESCENDANTS
        }
        view.overScrollMode = View.OVER_SCROLL_NEVER
        view.setBackgroundColor(Color.TRANSPARENT)
        (profile?.cookieManager ?: CookieManager.getInstance())
            .setAcceptThirdPartyCookies(view, false)
        view.setDownloadListener { _, _, _, _, _ -> ignoredDownloads.incrementAndGet() }
        view.webViewClient = Client()
        view.webChromeClient = Chrome()
        installServiceWorkerGuard()
    }

    /**
     * Loads `https://appassets.androidplatform.net/<assetPath>` with
     * `channel` and [query] in the query string. Only files in the same
     * directory as [assetPath], or below it, are served afterwards.
     *
     * Returns `false`, loading nothing, when the WebView on this device has
     * no origin-scoped message listener or [assetPath] is not a plain path.
     */
    fun load(
        assetPath: String,
        channelId: String,
        allowedTypes: Set<String>,
        query: Map<String, String> = emptyMap(),
    ): Boolean {
        if (destroyed || loadedUrl != null) return false
        if (!WebViewFeature.isFeatureSupported(WebViewFeature.WEB_MESSAGE_LISTENER)) return false
        if (!WebViewFeature.isFeatureSupported(WebViewFeature.DOCUMENT_START_SCRIPT)) return false
        if (!isPlainPath(assetPath) || !assetPath.contains('/')) return false
        if (!CHANNEL_PATTERN.matches(channelId)) return false

        this.channelId = channelId
        this.allowedTypes = allowedTypes.toSet()
        allowedDirectory = assetPath.substringBeforeLast('/') + "/"
        clearOriginData()

        WebViewCompat.addWebMessageListener(view, BRIDGE_NAME, setOf(ORIGIN)) {
                _, message, sourceOrigin, isMainFrame, proxy ->
            onPageMessage(message, sourceOrigin, isMainFrame, proxy)
        }

        WebViewCompat.addDocumentStartJavaScript(view, REMOVE_WEBRTC_SCRIPT, setOf(ORIGIN))

        val url = Uri.parse(ORIGIN).buildUpon().encodedPath("/$assetPath")
        for ((key, value) in query) {
            if (key != "channel") url.appendQueryParameter(key, value)
        }
        url.appendQueryParameter("channel", channelId)
        loadedUrl = url.build().toString()
        view.loadUrl(loadedUrl!!)
        return true
    }

    /**
     * Posts [json] to the page. Returns `false` when the page has not
     * spoken yet (there is nobody to reply to), the view is gone, or the
     * message is over [MAX_MESSAGE_BYTES].
     */
    fun send(json: String): Boolean {
        val proxy = replyProxy
        if (destroyed || proxy == null) return false
        if (!withinLimit(json)) return false
        return try {
            proxy.postMessage(json)
            true
        } catch (_: RuntimeException) {
            false
        }
    }

    /** Stops the page and releases the WebView. Safe to call twice. */
    fun destroy() {
        if (destroyed) return
        destroyed = true
        replyProxy = null
        if (loadedUrl != null &&
            WebViewFeature.isFeatureSupported(WebViewFeature.WEB_MESSAGE_LISTENER)
        ) {
            WebViewCompat.removeWebMessageListener(view, BRIDGE_NAME)
        }
        view.stopLoading()
        view.webChromeClient = null
        view.setDownloadListener(null)
        // Out of the hierarchy first, then an empty document so the page's
        // script and DOM are let go, then the WebView itself. After this
        // nothing of this class keeps the renderer process: when no other
        // WebView of the app is alive, WebView decides when to end it.
        (view.parent as? android.view.ViewGroup)?.removeView(view)
        view.loadUrl("about:blank")
        view.removeAllViews()
        view.destroy()
        if (debuggable) {
            Log.d(LOG_TAG, "destroyed (${System.identityHashCode(view)})")
        }
        clearOriginData()
    }

    private fun onPageMessage(
        message: WebMessageCompat,
        sourceOrigin: Uri,
        isMainFrame: Boolean,
        proxy: JavaScriptReplyProxy,
    ) {
        if (destroyed) return
        if (!isMainFrame || sourceOrigin.toString().trimEnd('/') != ORIGIN) {
            return drop(DROP_ORIGIN)
        }
        if (message.type != WebMessageCompat.TYPE_STRING) return drop(DROP_NOT_TEXT)
        val text = message.data ?: return drop(DROP_NOT_TEXT)
        if (!withinLimit(text)) return drop(DROP_OVERSIZE)
        val envelope = try {
            JSONObject(text)
        } catch (_: Exception) {
            return drop(DROP_MALFORMED)
        }
        if (envelope.opt("v") != PROTOCOL_VERSION) return drop(DROP_VERSION)
        if (envelope.opt("channel") != channelId) return drop(DROP_CHANNEL)
        val type = envelope.opt("type")
        if (type !is String || type !in allowedTypes) return drop(DROP_TYPE)
        // Only a page that has sent a valid message for this channel is
        // written back to.
        replyProxy = proxy
        callbacks.onMessage(text)
    }

    private fun drop(reason: String) {
        dropped.getOrPut(reason) { AtomicInteger() }.incrementAndGet()
        callbacks.onDropped(reason)
    }

    /** The response for [request]: the bundled file, or an empty 403. */
    private fun respond(request: WebResourceRequest): WebResourceResponse {
        val file = assetFor(request)
        val stream = file?.let {
            try {
                assets.open(it)
            } catch (_: Exception) {
                null
            }
        }
        if (file == null || stream == null) {
            refusedRequests.incrementAndGet()
            return refusal()
        }
        servedRequests.incrementAndGet()
        val headers = mutableMapOf(
            "Cache-Control" to "no-store",
            "X-Content-Type-Options" to "nosniff",
            "Referrer-Policy" to "no-referrer",
        )
        if (enforceResponseCsp) headers["Content-Security-Policy"] = RESPONSE_CSP
        val mime = MIME_TYPES[file.substringAfterLast('.', "").lowercase()]
            ?: "application/octet-stream"
        val encoding = if (mime.startsWith("text/") || mime.endsWith("javascript") ||
            mime.endsWith("json") || mime.endsWith("xml")
        ) {
            "utf-8"
        } else {
            null
        }
        return WebResourceResponse(mime, encoding, 200, "OK", headers, stream)
    }

    /** The asset path [request] may read, or `null` when it is refused. */
    private fun assetFor(request: WebResourceRequest): String? {
        val directory = allowedDirectory ?: return null
        val url = request.url
        if (!request.method.equals("GET", ignoreCase = true)) return null
        if (url.scheme != "https" || url.host != ASSET_HOST || url.port != -1) return null
        if (url.userInfo != null) return null
        val path = url.path?.removePrefix("/") ?: return null
        if (!isPlainPath(path) || !path.startsWith(directory)) return null
        return path
    }

    private fun useOwnProfile(): Profile? {
        val name = profileName ?: return null
        if (!WebViewFeature.isFeatureSupported(WebViewFeature.MULTI_PROFILE)) return null
        return try {
            val own = ProfileStore.getInstance().getOrCreateProfile(name)
            WebViewCompat.setProfile(view, name)
            own
        } catch (_: RuntimeException) {
            // Refused: the view stays on the default profile, still cleared.
            null
        }
    }

    private fun installServiceWorkerGuard() {
        // Service worker requests bypass WebViewClient. The page cannot
        // register one (the CSP has worker-src 'none'), and if that ever
        // failed its requests would end here. Process-wide, but the app has
        // no other service worker.
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.N) return
        guardServiceWorkers(ServiceWorkerController.getInstance())
        profile?.let { guardServiceWorkers(it.serviceWorkerController) }
    }

    private fun guardServiceWorkers(controller: ServiceWorkerController) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.N) return
        controller.apply {
            serviceWorkerWebSettings.apply {
                allowContentAccess = false
                allowFileAccess = false
                blockNetworkLoads = true
            }
            setServiceWorkerClient(object : ServiceWorkerClient() {
                override fun shouldInterceptRequest(request: WebResourceRequest) = refusal()
            })
        }
    }

    /**
     * Forgets what a page may have stored for the asset origin, so one
     * document's page leaves nothing for the next. DOM storage is off;
     * cookies and IndexedDB cannot be turned off per WebView.
     */
    private fun clearOriginData() {
        try {
            (profile?.webStorage ?: WebStorage.getInstance()).deleteOrigin(ORIGIN)
            val cookies = profile?.cookieManager ?: CookieManager.getInstance()
            for (url in listOfNotNull("$ORIGIN/", loadedUrl)) {
                val path = Uri.parse(url).path.orEmpty()
                val names = cookies.getCookie(url)?.split(';').orEmpty()
                    .map { it.substringBefore('=').trim() }.filter { it.isNotEmpty() }
                for (name in names) {
                    var scope = path
                    while (true) {
                        cookies.setCookie(url, "$name=; Max-Age=0; Path=${scope.ifEmpty { "/" }}")
                        if (scope.isEmpty() || scope == "/") break
                        scope = scope.trimEnd('/').substringBeforeLast('/', "")
                        cookies.setCookie(url, "$name=; Max-Age=0; Path=$scope/")
                    }
                }
            }
            cookies.flush()
        } catch (_: RuntimeException) {
            // No WebView provider: nothing was stored either.
        }
    }

    private inner class Client : WebViewClient() {
        override fun shouldInterceptRequest(
            view: WebView,
            request: WebResourceRequest,
        ): WebResourceResponse = respond(request)

        // The first load comes from loadUrl and is not asked about. Every
        // later navigation, to any address, is refused.
        override fun shouldOverrideUrlLoading(view: WebView, request: WebResourceRequest): Boolean {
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
        ): Boolean {
            refusedWindows.incrementAndGet()
            return false
        }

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

        // The page's console is not copied into the app's log.
        override fun onConsoleMessage(consoleMessage: ConsoleMessage): Boolean = true
    }

    companion object {
        private const val LOG_TAG = "TrustedHostWebView"
        const val ASSET_HOST = "appassets.androidplatform.net"
        const val ORIGIN = "https://$ASSET_HOST"
        const val BRIDGE_NAME = "hermesCanvasHost"
        const val PROTOCOL_VERSION = 1
        const val MAX_MESSAGE_BYTES = 524288

        const val DROP_ORIGIN = "origin"
        const val DROP_NOT_TEXT = "not_text"
        const val DROP_OVERSIZE = "oversize"
        const val DROP_MALFORMED = "malformed"
        const val DROP_VERSION = "version"
        const val DROP_CHANNEL = "channel"
        const val DROP_TYPE = "type"

        /**
         * Sent with every served file, so it holds even if a page's own
         * `<meta>` policy is missing. `connect-src 'none'` is what stops
         * WebSocket, which no WebView callback sees.
         *
         * `require-trusted-types-for 'script'` with `trusted-types 'none'`
         * makes the browser refuse every string handed to a DOM sink that
         * parses markup or script (`innerHTML`, `srcdoc`, `document.write`,
         * a script's `src` or text): no policy can be created, so no string
         * can be turned into one. A document string can then not become
         * markup even through a mistake in the page. The bundled canvas
         * page runs under it unchanged (React builds the DOM with element
         * APIs). Images are `data:` URLs only: the page creates no `blob:`.
         */
        const val RESPONSE_CSP =
            "default-src 'none'; script-src 'self'; style-src 'self'; " +
                "img-src data:; connect-src 'none'; worker-src 'none'; " +
                "frame-src 'none'; object-src 'none'; base-uri 'none'; " +
                "form-action 'none'; frame-ancestors 'none'; webrtc 'block'; " +
                "require-trusted-types-for 'script'; trusted-types 'none'"

        /**
         * WebRTC sends UDP that no WebView setting, callback or CSP
         * directive stops (measured: STUN requests reached a listener with
         * everything else in place). This fixed script runs before any page
         * script in every frame of the asset origin and removes the API.
         * It contains nothing from a document.
         */
        const val REMOVE_WEBRTC_SCRIPT =
            "(function(){'use strict';var g=globalThis;" +
                "['RTCPeerConnection','webkitRTCPeerConnection','RTCDataChannel'," +
                "'RTCIceTransport','RTCDtlsTransport','RTCSctpTransport'," +
                "'RTCRtpSender','RTCRtpReceiver','RTCRtpTransceiver'," +
                "'WebTransport','PresentationRequest'].forEach(function(n){" +
                "try{Object.defineProperty(g,n,{value:undefined,writable:false," +
                "configurable:false,enumerable:false});}catch(e){try{delete g[n];}catch(_){}}" +
                "});})();"

        private val CHANNEL_PATTERN = Regex("[A-Za-z0-9_-]{22,128}")
        private val SEGMENT_PATTERN = Regex("[A-Za-z0-9_-][A-Za-z0-9._-]*")

        private val MIME_TYPES = mapOf(
            "html" to "text/html",
            "js" to "text/javascript",
            "mjs" to "text/javascript",
            "css" to "text/css",
            "json" to "application/json",
            "svg" to "image/svg+xml",
            "png" to "image/png",
            "jpg" to "image/jpeg",
            "jpeg" to "image/jpeg",
            "webp" to "image/webp",
            "woff2" to "font/woff2",
            "wasm" to "application/wasm",
        )

        /** `a/b/c.ext`: no empty, dot-leading or escaped segments. */
        fun isPlainPath(path: String): Boolean =
            path.isNotEmpty() && path.length <= 512 &&
                path.split('/').all { SEGMENT_PATTERN.matches(it) }

        /** Whether [text] is at most [MAX_MESSAGE_BYTES] as UTF-8. */
        fun withinLimit(text: String): Boolean {
            if (text.length > MAX_MESSAGE_BYTES) return false
            if (text.length * 3 <= MAX_MESSAGE_BYTES) return true
            return text.toByteArray(Charsets.UTF_8).size <= MAX_MESSAGE_BYTES
        }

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
