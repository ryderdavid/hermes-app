package com.ryderdavid.hermes.ui.webhost

import android.content.Context
import android.util.Log
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.serialization.json.JsonObject

/** One bundled page: where it lives under `assets/` and which messages it may send. */
data class HostPage(val assetPath: String, val protocol: PageProtocol) {
    companion object {
        /** The only bundled directories a trusted host page may come from. */
        val ALLOWED_ROOTS = listOf("hermes/canvas/", "hermes/mock_studio/", "hermes/vega_lite/")

        val Canvas = HostPage("hermes/canvas/index.html", CanvasPageProtocol)
        val VegaLite = HostPage("hermes/vega_lite/index.html", VegaLitePageProtocol)
        val MockStudio = HostPage("hermes/mock_studio/index.html", MockStudioPageProtocol)
    }
}

/**
 * Owns one trusted (T1) host page (Flutter `TrustedHostController`): its
 * channel id, the [TrustedHostWebView] that shows it, and the validated
 * messages in both directions. Main thread only.
 */
class TrustedHost(context: Context, val page: HostPage, tier: TrustTier = TrustTier.T1) : TrustedHostWebView.Callbacks {
    init {
        require(!tier.isNative) { "T0 is drawn natively and has no WebView" }
    }

    val channelId: String = HostProtocol.newChannelId()
    private val validator = HostMessageValidator(channelId, page.protocol)
    private val assets = context.applicationContext.assets

    val webView = TrustedHostWebView(
        context,
        { path -> assets.open(path) },
        this,
        profileName = tier.profileName,
    )

    private val _messages = MutableSharedFlow<HostMessage>(extraBufferCapacity = 64)
    /** Validated messages from the page. Dropped ones never appear. */
    val messages: SharedFlow<HostMessage> = _messages

    private val _ready = MutableStateFlow(false)
    /** The page said `ready`. A page kept for reuse does not say it again. */
    val ready: StateFlow<Boolean> = _ready.asStateFlow()

    private val _failed = MutableStateFlow(false)
    /** The page could not load, or its renderer process ended. */
    val failed: StateFlow<Boolean> = _failed.asStateFlow()

    var destroyed = false
        private set
    private var loadStarted = false

    /** Loads the page once; `false` when the device cannot host it. */
    fun load(query: Map<String, String> = emptyMap()): Boolean {
        if (destroyed || loadStarted) return false
        loadStarted = true
        val allowed = HostPage.ALLOWED_ROOTS.any { page.assetPath.startsWith(it) }
        val ok = allowed && webView.load(page.assetPath, channelId, page.protocol.pageTypes.toSet(), query - "channel")
        if (!ok) _failed.value = true
        return ok
    }

    /** Posts [message] with `v` and `channel` set. `false` before the page spoke, or when it is gone. */
    fun send(message: JsonObject): Boolean {
        if (destroyed || _failed.value) return false
        val json = HostProtocol.encode(channelId, message) ?: return false
        return webView.send(json)
    }

    override fun onMessage(json: String) {
        if (destroyed) return
        val message = validator.validate(json) ?: return
        if (message.type == "ready") _ready.value = true
        _messages.tryEmit(message)
    }

    override fun onDropped(reason: String) {
        validator.noteNativeDrop()
        Log.d(TAG, "dropped page message: $reason")
    }

    override fun onRenderProcessGone() {
        _failed.value = true
    }

    fun destroy() {
        if (destroyed) return
        destroyed = true
        webView.destroy()
    }

    private companion object {
        const val TAG = "TrustedHost"
    }
}
