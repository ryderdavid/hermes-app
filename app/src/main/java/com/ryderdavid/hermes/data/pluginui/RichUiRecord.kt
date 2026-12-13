package com.ryderdavid.hermes.data.pluginui

import com.ryderdavid.hermes.data.surfaces.a2ui.JsonPointer
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.doubleOrNull

/** Why a rich-ui record could not be read; the card then shows its summary, or a quiet failure. */
class RichUiProblem(message: String) : Exception(message)

/** One component of a rich-ui surface: its id, its catalog type and its own properties. */
data class RichComponent(val id: String, val type: String, val props: JsonObject)

/** One evidence source from `/meta/sources`. */
data class RichSource(val id: String, val kind: String?, val label: String, val url: String?, val accessedAt: String?, val note: String?)

/**
 * A hermes-rich-ui card (catalog `hermes-rich-ui/1`, A2UI v1.0 `createSurface`, docs/CONTRACTS.md
 * of the plugin): a flat component table rooted at `root` and a data model `{data, meta}`. Values
 * bind with `{"path": "/data/…"}` or `{"path": "/meta/…"}`. Read-only by design: nothing on a card
 * acts on the agent. The envelope's `session_id` is not kept: it can name another session.
 */
data class RichCard(
    val cardId: String?,
    val catalogId: String?,
    val components: Map<String, RichComponent>,
    val model: JsonElement,
) {
    val root: RichComponent? get() = components["root"]

    /** `meta.title`, else the root card's title when it is literal. */
    val title: String? get() = RichUi.string(JsonPointer.get(model, "/meta/title"), model)
        ?: root?.let { RichUi.string(it.props["title"], model) }

    /** The authored plain-text summary: the fallback when the card cannot be drawn. */
    val summary: String? get() = RichUi.string(JsonPointer.get(model, "/meta/summary"), model)

    val sources: List<RichSource>
        get() = (JsonPointer.get(model, "/meta/sources") as? JsonArray).orEmpty().mapNotNull { e ->
            val o = e as? JsonObject ?: return@mapNotNull null
            val id = o.text("id") ?: return@mapNotNull null
            RichSource(id, o.text("kind"), o.text("label") ?: id, o.text("url")?.takeIf(RichUi::safeHttpsUrl), o.text("accessed_at"), o.text("note"))
        }
}

/** The 27 component types of `hermes-rich-ui/1`, and the pure readings the renderer needs. */
object RichUi {
    const val CATALOG_ID = "hermes-rich-ui/1"

    val COMPONENTS = setOf(
        "Card", "Stack", "Grid", "Divider", "Tabs", "Accordion", "Heading", "Text", "Callout", "Badge",
        "Metric", "Progress", "KeyValueList", "Image", "DataTable", "Chart", "Timeline", "SourceList",
        "Checklist", "ChipSet", "CodeBlock", "ImageGallery", "AsOf", "Sparkline", "BarList", "HeatMap", "PhaseTracker",
    )

    /** The plugin's own budget is 64 components; anything far beyond it is not drawn. */
    const val MAX_COMPONENTS = 256

    /**
     * Reads what the dashboard route answers (`{"ok":true,"card":{envelope, surface}}`), a stored
     * record (`{envelope, surface}`), a surface message (`{version, createSurface}`) or a bare
     * `createSurface` body (the plugin's own fixtures).
     */
    fun parse(json: JsonElement): RichCard {
        val top = json as? JsonObject ?: throw RichUiProblem("not an object")
        if (top["ok"] is JsonPrimitive && (top["ok"] as JsonPrimitive).booleanOrNull == false) {
            throw RichUiProblem((top["error"] as? JsonPrimitive)?.content ?: "refused")
        }
        val record = top["card"] as? JsonObject ?: top
        val surface = record["surface"] as? JsonObject ?: record
        val create = surface["createSurface"] as? JsonObject ?: surface
        val list = create["components"] as? JsonArray ?: throw RichUiProblem("no components")
        if (list.size > MAX_COMPONENTS) throw RichUiProblem("too many components")
        val components = LinkedHashMap<String, RichComponent>()
        list.forEach { raw ->
            val o = raw as? JsonObject ?: return@forEach
            val id = o.text("id") ?: return@forEach
            val type = o.text("component") ?: return@forEach
            components[id] = RichComponent(id, type, o)
        }
        if ("root" !in components) throw RichUiProblem("no root")
        val model = create["dataModel"] ?: JsonObject(emptyMap())
        val cardId = (record["envelope"] as? JsonObject)?.text("card_id") ?: create.text("surfaceId")
        return RichCard(cardId, create.text("catalogId"), components, model)
    }

    // ---- values ----

    fun isBinding(value: JsonElement?): Boolean = value is JsonObject && value["path"] is JsonPrimitive && value.size == 1

    /** A literal as it is; a `{"path"}` binding read from [model] (only `/data/…` and `/meta/…`). */
    fun resolve(value: JsonElement?, model: JsonElement): JsonElement? {
        if (!isBinding(value)) return value?.takeIf { it !is JsonNull }
        val path = ((value as JsonObject)["path"] as JsonPrimitive).content
        if (!path.startsWith("/data/") && !path.startsWith("/meta/") && path != "/data" && path != "/meta") return null
        return JsonPointer.get(model, path)?.takeIf { it !is JsonNull }
    }

    fun string(value: JsonElement?, model: JsonElement): String? = when (val r = resolve(value, model)) {
        is JsonPrimitive -> r.content.takeIf { it.isNotEmpty() }
        else -> null
    }

    fun number(value: JsonElement?, model: JsonElement): Double? = when (val r = resolve(value, model)) {
        is JsonPrimitive -> if (r.isString) null else r.doubleOrNull?.takeIf { it.isFinite() }
        else -> null
    }

    fun bool(value: JsonElement?): Boolean? = (value as? JsonPrimitive)?.takeIf { !it.isString }?.booleanOrNull

    fun int(value: JsonElement?): Int? = (value as? JsonPrimitive)?.takeIf { !it.isString }?.doubleOrNull?.toInt()

    /** A list prop, literal or bound. Anything else is empty. */
    fun list(value: JsonElement?, model: JsonElement): List<JsonElement> = (resolve(value, model) as? JsonArray).orEmpty()

    fun objects(value: JsonElement?, model: JsonElement): List<JsonObject> = list(value, model).mapNotNull { it as? JsonObject }

    /** The components a container shows, in order: `children`, or each tab's or item's `child`. */
    fun childIds(c: RichComponent): List<String> = when (c.type) {
        "Tabs" -> (c.props["tabs"] as? JsonArray).orEmpty().mapNotNull { (it as? JsonObject)?.text("child") }
        "Accordion" -> (c.props["items"] as? JsonArray).orEmpty().mapNotNull { (it as? JsonObject)?.text("child") }
        else -> (c.props["children"] as? JsonArray).orEmpty().mapNotNull { (it as? JsonPrimitive)?.takeIf { p -> p.isString }?.content }
    }

    /** `https://` without credentials or control/space characters: the catalog's URL rule. */
    fun safeHttpsUrl(url: String): Boolean {
        if (!url.startsWith("https://") || url.length > 4096) return false
        if (url.any { Character.isISOControl(it) || Character.isWhitespace(it) || Character.getType(it) == Character.FORMAT.toInt() }) return false
        val authority = url.removePrefix("https://").substringBefore('/').substringBefore('?').substringBefore('#')
        return authority.isNotEmpty() && '@' !in authority
    }

    // ---- numbers ----

    /**
     * A number the way a card prints it (a simplified `fmt.mjs` of the plugin): `null` is
     * "Unavailable", never 0. `fraction` is a share of 1 shown as a percent; `percent` is already
     * a percent; `currency` takes a symbol or ISO code from [unit] (USD otherwise). An explicit
     * [precision] fixes the decimals; otherwise large values are compacted (12.3k, 4.5M).
     */
    fun formatNumber(value: Double?, format: String? = null, unit: String? = null, precision: Int? = null): String {
        if (value == null || !value.isFinite()) return UNAVAILABLE
        val u = unit?.trim().orEmpty()
        val code = currencyCode(u)
        val scaled = if (format == "fraction") value * 100 else value
        val p = precision?.takeIf { it in 0..6 }
        val money = format == "currency" || (format == null && code != null)
        val pct = format == "percent" || format == "fraction" || (format == null && u == "%")
        val a = kotlin.math.abs(scaled)
        val body = when {
            p != null -> grouped(a, p, p)
            a >= 100_000 -> compact(a)
            money -> if (a % 1.0 != 0.0) grouped(a, 2, 2) else grouped(a, 0, 0)
            a == 0.0 -> "0"
            a >= 1000 -> grouped(Math.round(a).toDouble(), 0, 0)
            a >= 1 -> grouped(a, 0, 2)
            else -> java.math.BigDecimal(a).round(java.math.MathContext(3)).stripTrailingZeros().toPlainString()
        }
        val negative = scaled < 0 && body.any { it in '1'..'9' }
        val sign = if (negative) "−" else ""
        return when {
            money -> sign + currencySymbol(code ?: "USD") + body + if (code == null && u.isNotEmpty()) " $u" else ""
            pct -> sign + body + "%" + if (u.isNotEmpty() && u != "%") " $u" else ""
            u.isEmpty() -> sign + body
            u.first() in "°‰×/" -> sign + body + u
            u.first() == ' ' -> sign + body + u
            else -> "$sign$body $u"
        }
    }

    const val UNAVAILABLE = "Unavailable"

    private fun grouped(v: Double, min: Int, max: Int): String {
        val f = java.text.NumberFormat.getNumberInstance(java.util.Locale.US)
        f.minimumFractionDigits = min; f.maximumFractionDigits = max; f.isGroupingUsed = true
        return f.format(v)
    }

    private fun compact(a: Double): String {
        val tiers = listOf(1e12 to "T", 1e9 to "B", 1e6 to "M", 1e3 to "k")
        val (div, suffix) = tiers.first { a >= it.first }
        val n = a / div
        val text = java.math.BigDecimal(n).round(java.math.MathContext(3)).stripTrailingZeros().toPlainString()
        return text + suffix
    }

    private val symbols = mapOf("$" to "USD", "€" to "EUR", "£" to "GBP", "¥" to "JPY")

    private fun currencyCode(unit: String): String? = symbols[unit] ?: unit.takeIf { Regex("^[A-Z]{3}$").matches(it) && runCatching { java.util.Currency.getInstance(it) }.isSuccess }

    private fun currencySymbol(code: String): String = when (code) {
        "USD" -> "$"; "EUR" -> "€"; "GBP" -> "£"; "JPY" -> "¥"
        else -> "$code "
    }

    /**
     * The change from [previous] to [value]: the signed difference and the percent change, or
     * null when either is missing. The percent is null when [previous] is 0.
     */
    fun delta(value: Double?, previous: Double?): Pair<Double, Double?>? {
        if (value == null || previous == null) return null
        val d = value - previous
        return d to (if (previous == 0.0) null else d / kotlin.math.abs(previous) * 100)
    }
}

internal fun JsonObject.text(key: String): String? = (this[key] as? JsonPrimitive)?.takeIf { it.isString }?.content
