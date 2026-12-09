package com.ryderdavid.hermes.ui.webhost

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Color
import android.net.Uri
import android.os.Build
import android.os.Message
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
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.webkit.Profile
import androidx.webkit.ProfileStore
import androidx.webkit.WebViewCompat
import androidx.webkit.WebViewFeature
import java.io.ByteArrayInputStream

/**
 * Preparing model-written HTML (tier T2) for a view: pure Kotlin, from
 * Flutter `lib/core/utils/html_artifact_preview.dart`.
 */
object ArtifactHtml {
    /** Largest artifact that mounts a view. */
    const val MAX_BYTES = 5 * 1024 * 1024

    /**
     * No network at all: inline script and style run, images, fonts and
     * media come only from `data:`/`blob:`.
     */
    const val CSP = "default-src 'none'; script-src 'unsafe-inline'; style-src 'unsafe-inline'; " +
        "img-src data: blob:; font-src data:; media-src data: blob:; connect-src 'none'; " +
        "frame-src 'none'; worker-src 'none'; form-action 'none'; base-uri 'none'; " +
        "object-src 'none'; webrtc 'block'"

    private val cspMeta = Regex(
        """<meta\s+[^>]*http-equiv\s*=\s*["']?content-security-policy["']?[^>]*>""",
        RegexOption.IGNORE_CASE,
    )

    private val adaptiveColorSchemeMeta = Regex(
        """<meta\s+(?:[^>]*\bname\s*=\s*["']?hermes-color-scheme["']?[^>]*\bcontent\s*=\s*["']?adaptive["']?|[^>]*\bcontent\s*=\s*["']?adaptive["']?[^>]*\bname\s*=\s*["']?hermes-color-scheme["']?)[^>]*>""",
        RegexOption.IGNORE_CASE,
    )

    private val schemeScript = Regex(
        """<script>document\.documentElement\.setAttribute\('data-hermes-color-scheme','(?:light|dark)'\);</script>""",
    )

    private val prologue = "<meta http-equiv=\"Content-Security-Policy\" content=\"$CSP\">" +
        "<script>${TrustedHostWebView.REMOVE_WEBRTC_SCRIPT}</script>"

    /** BOM, whitespace, XML declarations, comments and doctypes that must stay first. */
    private val leadingProlog = Regex(
        """^\uFEFF?(?:\s+|<\?[^>]*>|<!--(?:-?>|[\s\S]*?--!?>)|<!doctype[^>]*>)*""",
        RegexOption.IGNORE_CASE,
    )

    /** True when the document opts into following the Hermes app's light/dark theme. */
    fun isAdaptiveColorScheme(html: String): Boolean = adaptiveColorSchemeMeta.containsMatchIn(html)

    /**
     * Drops any CSP meta the document ships, then puts the preview policy
     * and the WebRTC removal right after the leading doctype and comments,
     * before every element. When [darkTheme] is provided and the document
     * declares `<meta name="hermes-color-scheme" content="adaptive">`, also
     * stamps `data-hermes-color-scheme` on `<html>`. Idempotent.
     */
    fun inject(html: String, darkTheme: Boolean? = null): String {
        val stripped = html.replace(prologue, "").replace(schemeScript, "").replace(cspMeta, "")
        val at = leadingProlog.find(stripped)?.takeIf { it.range.first == 0 }?.let { it.range.last + 1 } ?: 0
        val scheme = if (darkTheme != null && isAdaptiveColorScheme(stripped)) {
            val value = if (darkTheme) "dark" else "light"
            "<script>document.documentElement.setAttribute('data-hermes-color-scheme','$value');</script>"
        } else {
            ""
        }
        return stripped.substring(0, at) + prologue + scheme + stripped.substring(at)
    }
}

/**
 * A WebView for one model-written HTML document (tier T2; Flutter
 * `HtmlArtifactPreview`): JavaScript runs, but there is no bridge of any
 * kind, file and content access are off, every navigation is refused, the
 * network is blocked (setting, CSP and an empty 403 for every request),
 * and storage lives in the `hermes-t2` profile where the WebView has
 * profiles. Safe Browsing stays on.
 */
class ArtifactWebView(context: Context, private val inline: Boolean = false) {
    val view: WebView = WebView(context)
    private var profile: Profile? = null
    private var destroyed = false

    init {
        configure()
    }

    @SuppressLint("SetJavaScriptEnabled")
    private fun configure() {
        profile = if (WebViewFeature.isFeatureSupported(WebViewFeature.MULTI_PROFILE)) {
            runCatching {
                val own = ProfileStore.getInstance().getOrCreateProfile(TrustTier.T2.profileName)
                WebViewCompat.setProfile(view, TrustTier.T2.profileName)
                own
            }.getOrNull()
        } else null
        view.settings.apply {
            javaScriptEnabled = true
            allowFileAccess = false
            allowContentAccess = false
            domStorageEnabled = false
            setGeolocationEnabled(false)
            setSupportMultipleWindows(false)
            javaScriptCanOpenWindowsAutomatically = false
            mixedContentMode = WebSettings.MIXED_CONTENT_NEVER_ALLOW
            blockNetworkLoads = true
            cacheMode = WebSettings.LOAD_NO_CACHE
            mediaPlaybackRequiresUserGesture = true
            useWideViewPort = true
            loadWithOverviewMode = true
            setSupportZoom(!inline)
            builtInZoomControls = !inline
            displayZoomControls = false
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            view.importantForAutofill = View.IMPORTANT_FOR_AUTOFILL_NO_EXCLUDE_DESCENDANTS
        }
        // A browser's page: model HTML is written for a white canvas, and a
        // page that sets no colours would draw black text on a dark theme.
        view.setBackgroundColor(Color.WHITE)
        (profile?.cookieManager ?: CookieManager.getInstance()).setAcceptThirdPartyCookies(view, false)
        view.setDownloadListener { _, _, _, _, _ -> }
        view.webViewClient = object : WebViewClient() {
            // The document itself arrives as a data: URL; refusing it shows an
            // error page. data: and about: never touch the network.
            override fun shouldInterceptRequest(view: WebView, request: WebResourceRequest): WebResourceResponse? =
                if (request.url.scheme in setOf("data", "about")) null else refusal()
            override fun shouldOverrideUrlLoading(view: WebView, request: WebResourceRequest) = true
            @Deprecated("Deprecated in Java")
            override fun shouldOverrideUrlLoading(view: WebView, url: String) = true
            override fun onRenderProcessGone(view: WebView, detail: RenderProcessGoneDetail) = true
        }
        view.webChromeClient = object : WebChromeClient() {
            override fun onPermissionRequest(request: PermissionRequest) = request.deny()
            override fun onGeolocationPermissionsShowPrompt(origin: String, callback: GeolocationPermissions.Callback) =
                callback.invoke(origin, false, false)
            override fun onCreateWindow(view: WebView, isDialog: Boolean, isUserGesture: Boolean, resultMsg: Message) = false
            override fun onShowFileChooser(webView: WebView, filePathCallback: ValueCallback<Array<Uri>>, fileChooserParams: FileChooserParams): Boolean {
                filePathCallback.onReceiveValue(null)
                return true
            }
            override fun onJsAlert(view: WebView, url: String, message: String, result: JsResult): Boolean { result.cancel(); return true }
            override fun onJsConfirm(view: WebView, url: String, message: String, result: JsResult): Boolean { result.cancel(); return true }
            override fun onJsPrompt(view: WebView, url: String, message: String, defaultValue: String?, result: JsPromptResult): Boolean { result.cancel(); return true }
            override fun onConsoleMessage(consoleMessage: ConsoleMessage) = true
        }
    }

    /** Loads [html] with the policy injected, under an opaque base URL. */
    fun load(html: String, darkTheme: Boolean? = null) {
        if (destroyed) return
        val adaptive = darkTheme != null && ArtifactHtml.isAdaptiveColorScheme(html)
        view.setBackgroundColor(if (adaptive) Color.TRANSPARENT else Color.WHITE)
        view.loadDataWithBaseURL(null, ArtifactHtml.inject(html, darkTheme), "text/html", "utf-8", null)
    }

    fun destroy() {
        if (destroyed) return
        destroyed = true
        view.stopLoading()
        (view.parent as? android.view.ViewGroup)?.removeView(view)
        view.loadUrl("about:blank")
        view.destroy()
        // Only the T2 profile is wiped whole: no other page uses it.
        runCatching { profile?.webStorage?.deleteAllData() }
    }

    private fun refusal() = WebResourceResponse("text/plain", "utf-8", 403, "Forbidden", mapOf("Cache-Control" to "no-store"), ByteArrayInputStream(ByteArray(0)))
}
