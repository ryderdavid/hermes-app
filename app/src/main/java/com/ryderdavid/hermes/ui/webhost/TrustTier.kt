package com.ryderdavid.hermes.ui.webhost

/**
 * Trust tiers (Flutter `lib/core/trusted_host/trust_tier.dart`, openspec
 * `surface-trust-tiers`): T0 drawn by native Compose code, T1 pages Hermes
 * wrote and bundled, T2 model-written HTML, T3 third-party code.
 *
 * Which renderer has which tier is decided in one place,
 * [rendererTier]: by the renderer id, never by anything in a payload.
 */
enum class TrustTier(val wire: String) {
    T0("t0"),
    T1("t1"),
    T2("t2"),
    T3("t3");

    /** T0 is drawn by Compose and never gets a WebView. */
    val isNative: Boolean get() = this == T0

    /** Only T1 pages talk to the app, over the origin-scoped bridge. */
    val hasBridge: Boolean get() = this == T1 || this == T3

    /**
     * The WebView profile this tier's views use where the device's WebView
     * supports several (placement rule W4), so no tier can read another's
     * storage. Each tier still clears its storage on load and teardown.
     */
    val profileName: String get() = "hermes-$wire"

    /**
     * Whether a view hosting this tier may be handed content of [content]'s
     * tier (placement rule W3): never across tiers, never for T3 (a fresh
     * view each time), never for native T0.
     */
    fun mayHost(content: TrustTier): Boolean = content == this && this != T3 && !isNative

    companion object {
        /**
         * The tier of each envelope renderer. A renderer missing here has no
         * tier and is never drawn: its card shows the fallback text.
         */
        private val byRenderer = mapOf(
            "a2ui" to T0,
            "canvas" to T1,
            "mock" to T1,
            "vega_lite" to T1,
            "mcp_app" to T3,
        )

        fun rendererTier(renderer: String): TrustTier? = byRenderer[renderer]

        /** A `MEDIA:` line naming an `.html` file: the model wrote it. */
        val mediaHtml = T2
    }
}
