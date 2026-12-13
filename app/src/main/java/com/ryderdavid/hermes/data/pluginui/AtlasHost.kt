package com.ryderdavid.hermes.data.pluginui

import com.ryderdavid.hermes.core.json.HermesJson
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.doubleOrNull
import kotlinx.serialization.json.put

/** What an exported Atlas canvas tells the page that frames it (the plugin's `src/host/embed.ts`, protocol 1). */
sealed interface AtlasEvent {
    data class Ready(val id: String?, val revision: Int?, val title: String?) : AtlasEvent

    data class Height(val height: Int) : AtlasEvent

    /** What the person changed: the whole canvas as it is now, and readable lines about it. */
    data class State(val canvas: JsonObject, val changes: List<String>, val changed: Boolean) : AtlasEvent

    /** Text for the chat composer. Never sent by itself. */
    data class Action(val text: String) : AtlasEvent

    data object Fullscreen : AtlasEvent
}

/**
 * The tiny host page around an exported canvas, and the reading of the canvas's messages.
 *
 * The export speaks its postMessage protocol only when it is framed, so the WebView loads a host
 * page (origin [HOST_ORIGIN]) holding the canvas in a sandboxed iframe (origin [CANVAS_ORIGIN],
 * served from memory; `allow-scripts` without `allow-same-origin`, so the canvas runs in an opaque
 * origin with no storage). The host relays only well-formed `atlas-canvas` messages from that
 * iframe to the app through an origin-scoped message listener, and answers `ready` with `hello`.
 * Pure Kotlin.
 */
object AtlasHost {
    const val HOST_ORIGIN = "https://atlas-host.hermes.invalid"
    const val CANVAS_ORIGIN = "https://atlas-canvas.hermes.invalid"
    const val HOST_URL = "$HOST_ORIGIN/host.html"
    const val CANVAS_URL = "$CANVAS_ORIGIN/canvas.html"
    const val BRIDGE = "AtlasHost"
    const val PROTOCOL = 1

    /** A message larger than this is dropped (a canvas is at most 256 KB as stored). */
    const val MAX_MESSAGE_CHARS = 1_500_000
    const val MAX_ACTION_CHARS = 8_000

    /** Reads one relayed message; anything that is not a known, well-formed canvas message is null. */
    fun parse(text: String): AtlasEvent? {
        if (text.length > MAX_MESSAGE_CHARS) return null
        val o = runCatching { HermesJson.parseToJsonElement(text) as? JsonObject }.getOrNull() ?: return null
        if ((o["source"] as? JsonPrimitive)?.content != "atlas-canvas") return null
        if ((o["version"] as? JsonPrimitive)?.doubleOrNull != PROTOCOL.toDouble()) return null
        return when ((o["type"] as? JsonPrimitive)?.takeIf { it.isString }?.content) {
            "ready" -> AtlasEvent.Ready(o.text("id"), (o["revision"] as? JsonPrimitive)?.doubleOrNull?.toInt(), o.text("title"))
            "height" -> (o["height"] as? JsonPrimitive)?.doubleOrNull?.toInt()?.takeIf { it in 1..100_000 }?.let { AtlasEvent.Height(it) }
            "state" -> {
                val canvas = o["canvas"] as? JsonObject ?: return null
                if (canvas.text("id") == null) return null
                val changes = (o["changes"] as? JsonArray).orEmpty().mapNotNull { (it as? JsonPrimitive)?.takeIf { p -> p.isString }?.content }
                val changed = (o["changed"] as? JsonPrimitive)?.booleanOrNull ?: changes.isNotEmpty()
                AtlasEvent.State(canvas, changes, changed)
            }
            "action" -> o.text("text")?.trim()?.takeIf { it.isNotEmpty() }?.take(MAX_ACTION_CHARS)?.let { AtlasEvent.Action(it) }
            "fullscreen" -> AtlasEvent.Fullscreen
            else -> null
        }
    }

    /** `hello`: the host's theme, the language, and the state it kept (a saved draft), with the title hidden (the sheet shows it). */
    fun hello(dark: Boolean, state: JsonObject?, locale: String = "en"): JsonObject = buildJsonObject {
        put("source", "atlas-host")
        put("version", PROTOCOL)
        put("type", "hello")
        put("theme", if (dark) "dark" else "light")
        put("locale", locale)
        put("hideTitle", true)
        if (state != null) put("state", state)
    }

    /**
     * The host page. [hello] is embedded as JSON (with `<` escaped so no text in it can close
     * the script); [background] is a CSS colour for behind the frame.
     */
    fun hostPage(hello: JsonObject, background: String): String {
        val helloJson = HermesJson.encodeToString(JsonObject.serializer(), hello)
            .replace("<", "\\u003c").replace("\u2028", "\\u2028").replace("\u2029", "\\u2029")
        val bg = background.takeIf { Regex("^#[0-9a-fA-F]{6}$").matches(it) } ?: "#ffffff"
        return """<!doctype html>
<html><head><meta charset="utf-8">
<meta name="viewport" content="width=device-width,initial-scale=1">
<meta http-equiv="Content-Security-Policy" content="default-src 'none'; script-src 'unsafe-inline'; style-src 'unsafe-inline'; frame-src $CANVAS_ORIGIN">
<style>html,body{margin:0;height:100%;background:$bg}iframe{border:0;width:100%;height:100%;display:block}</style>
</head><body>
<iframe id="canvas" title="Canvas" src="$CANVAS_URL" sandbox="allow-scripts allow-popups allow-popups-to-escape-sandbox"></iframe>
<script>
(function () {
  var frame = document.getElementById('canvas');
  var hello = $helloJson;
  window.addEventListener('message', function (event) {
    if (event.source !== frame.contentWindow) return;
    var d = event.data;
    if (!d || typeof d !== 'object' || d.source !== 'atlas-canvas' || d.version !== $PROTOCOL || typeof d.type !== 'string') return;
    if (d.type === 'ready') frame.contentWindow.postMessage(hello, '*');
    try { $BRIDGE.postMessage(JSON.stringify(d)); } catch (e) {}
  });
})();
</script>
</body></html>"""
    }

    /** Whether a navigation stays inside the canvas view; anything else opens in the browser (http/https) or is refused. */
    fun isInternal(url: String): Boolean = url.startsWith("$HOST_ORIGIN/") || url.startsWith("$CANVAS_ORIGIN/") || url == "about:blank" || url.startsWith("about:srcdoc")
}
