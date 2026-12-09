package com.ryderdavid.hermes.data.surfaces.a2ui

import com.ryderdavid.hermes.data.surfaces.str
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.doubleOrNull
import java.math.BigDecimal
import java.math.RoundingMode
import java.text.NumberFormat
import java.text.SimpleDateFormat
import java.time.Instant
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.OffsetDateTime
import java.time.ZoneId
import java.util.Currency
import java.util.Date
import java.util.Locale
import kotlin.math.abs
import kotlin.math.floor

/**
 * Where a value is read: the data model, the template item's base path (for
 * relative bindings) and its index (for `@index`).
 */
data class A2uiScope(val data: JsonElement, val basePath: String? = null, val index: Int? = null) {
    fun child(path: String, index: Int) = copy(basePath = path, index = index)
}

/**
 * Resolves A2UI dynamic values: literals, `{"@path"}` bindings and
 * `{"@call"}` function calls of the Hermes catalog (the basic catalog's
 * checks and formatters, plus the pure arithmetic functions). Pure Kotlin.
 *
 * Function calls nest at most [MAX_DEPTH] deep; a call this build does not
 * know resolves to null.
 */
object A2uiEval {
    const val MAX_DEPTH = 5

    fun isBinding(value: JsonElement?): Boolean = value is JsonObject && "@path" in value

    /** The absolute data-model path a binding writes to, or null for anything else. */
    fun bindingPath(value: JsonElement?, scope: A2uiScope): String? {
        val path = (value as? JsonObject)?.get("@path").str() ?: return null
        return JsonPointer.absolute(path, scope.basePath)
    }

    fun resolve(value: JsonElement?, scope: A2uiScope, depth: Int = 0): JsonElement? = when (value) {
        null, is JsonNull -> null
        is JsonObject -> when {
            "@path" in value -> value["@path"].str()?.let { JsonPointer.get(scope.data, JsonPointer.absolute(it, scope.basePath)) }
            "@call" in value -> if (depth >= MAX_DEPTH) null else call(value["@call"].str().orEmpty(), value["args"] as? JsonObject, scope, depth + 1)
            else -> value
        }
        else -> value
    }

    fun string(value: JsonElement?, scope: A2uiScope): String = resolve(value, scope).displayText()

    fun stringOrNull(value: JsonElement?, scope: A2uiScope): String? =
        resolve(value, scope)?.takeIf { it !is JsonNull }?.displayText()?.takeIf { it.isNotEmpty() }

    fun number(value: JsonElement?, scope: A2uiScope): Double? = toNumber(resolve(value, scope))

    fun bool(value: JsonElement?, scope: A2uiScope): Boolean = truthy(resolve(value, scope))

    fun stringList(value: JsonElement?, scope: A2uiScope): List<String> = when (val r = resolve(value, scope)) {
        is JsonArray -> r.map { it.displayText() }
        is JsonPrimitive -> if (r.isString && r.content.isNotEmpty()) listOf(r.content) else emptyList()
        else -> emptyList()
    }

    /** Resolves every value of an action's `context`. */
    fun context(raw: JsonObject?, scope: A2uiScope): JsonObject =
        JsonObject(raw.orEmpty().mapValues { (_, v) -> resolve(v, scope) ?: JsonNull })

    fun toNumber(value: JsonElement?): Double? = when (value) {
        is JsonPrimitive -> if (value.isString) value.content.trim().toDoubleOrNull() else value.doubleOrNull ?: value.booleanOrNull?.let { if (it) 1.0 else 0.0 }
        else -> null
    }?.takeIf { it.isFinite() }

    fun truthy(value: JsonElement?): Boolean = when (value) {
        null, is JsonNull -> false
        is JsonPrimitive -> value.booleanOrNull ?: if (value.isString) value.content.isNotEmpty() else (value.doubleOrNull ?: 0.0) != 0.0
        // A validation result object: `{"valid": bool}`.
        is JsonObject -> (value["valid"] as? JsonPrimitive)?.booleanOrNull ?: true
        is JsonArray -> value.isNotEmpty()
    }

    // ---- functions ----

    private fun call(name: String, args: JsonObject?, scope: A2uiScope, depth: Int): JsonElement? {
        val a = args.orEmpty()
        fun arg(key: String) = resolve(a[key], scope, depth)
        fun num(key: String) = toNumber(arg(key)) ?: 0.0
        fun text(key: String) = arg(key).displayText()
        return when (name) {
            "@index" -> JsonPrimitive((scope.index ?: 0) + (toNumber(arg("offset")) ?: 0.0).toInt())
            "add" -> numberResult(num("a") + num("b"))
            "subtract" -> numberResult(num("a") - num("b"))
            "multiply" -> numberResult(num("a") * num("b"))
            "divide" -> numberResult(num("b").let { if (it == 0.0) 0.0 else num("a") / it })
            "min" -> numberResult(minOf(num("a"), num("b")))
            "max" -> numberResult(maxOf(num("a"), num("b")))
            "percent" -> numberResult(num("total").let { if (it == 0.0) 0.0 else num("value") / it * 100 })
            "round" -> {
                val decimals = (toNumber(arg("decimals")) ?: 0.0).toInt().coerceIn(0, 10)
                numberResult(BigDecimal.valueOf(num("value")).setScale(decimals, RoundingMode.HALF_UP).toDouble())
            }
            "and" -> JsonPrimitive(values(a["values"], scope, depth).all(::truthy))
            "or" -> JsonPrimitive(values(a["values"], scope, depth).any(::truthy))
            "not" -> JsonPrimitive(!truthy(arg("value")))
            "required" -> JsonPrimitive(arg("value").let { v -> v != null && v !is JsonNull && v.displayText().isNotBlank() && !(v is JsonArray && v.isEmpty()) })
            "length" -> {
                val len = text("value").length
                val min = toNumber(arg("min"))?.toInt(); val max = toNumber(arg("max"))?.toInt()
                JsonPrimitive((min == null || len >= min) && (max == null || len <= max))
            }
            "numeric" -> {
                val v = toNumber(arg("value"))
                val min = toNumber(arg("min")); val max = toNumber(arg("max"))
                JsonPrimitive(v != null && (min == null || v >= min) && (max == null || v <= max))
            }
            "regex" -> JsonPrimitive(runCatching { Regex(text("pattern")).containsMatchIn(text("value")) }.getOrDefault(false))
            "email" -> JsonPrimitive(Regex("^[^@\\s]+@[^@\\s]+\\.[^@\\s]+$").matches(text("value")))
            "formatString" -> JsonPrimitive(formatString(text("value").ifEmpty { a["value"].str().orEmpty() }, scope, depth))
            "formatNumber" -> JsonPrimitive(formatNumber(num("value"), toNumber(arg("decimals"))?.toInt(), arg("grouping")?.let(::truthy) ?: true))
            "formatCurrency" -> JsonPrimitive(formatCurrency(num("value"), text("currency").ifEmpty { "USD" }, toNumber(arg("decimals"))?.toInt()))
            "formatDate" -> JsonPrimitive(formatDate(arg("value"), text("format").ifEmpty { "yyyy-MM-dd" }))
            "pluralize" -> {
                val count = num("value")
                val key = when {
                    count == 0.0 && a["zero"] != null -> "zero"
                    count == 1.0 && a["one"] != null -> "one"
                    count == 2.0 && a["two"] != null -> "two"
                    else -> "other"
                }
                JsonPrimitive(text(key))
            }
            else -> null
        }
    }

    private fun values(raw: JsonElement?, scope: A2uiScope, depth: Int): List<JsonElement?> = when (raw) {
        is JsonArray -> raw.map { resolve(it, scope, depth) }
        else -> listOf(resolve(raw, scope, depth))
    }

    private fun numberResult(value: Double): JsonPrimitive =
        if (!value.isFinite()) JsonPrimitive(0) else if (value == floor(value) && abs(value) < 1e15) JsonPrimitive(value.toLong()) else JsonPrimitive(value)

    fun formatNumber(value: Double, decimals: Int?, grouping: Boolean): String {
        val f = NumberFormat.getNumberInstance(Locale.getDefault())
        f.isGroupingUsed = grouping
        val d = decimals?.coerceIn(0, 10)
        if (d != null) {
            f.minimumFractionDigits = d; f.maximumFractionDigits = d
        } else {
            f.maximumFractionDigits = if (value == floor(value)) 0 else 2
        }
        return f.format(value)
    }

    fun formatCurrency(value: Double, currency: String, decimals: Int?): String {
        val f = NumberFormat.getCurrencyInstance(Locale.getDefault())
        runCatching { f.currency = Currency.getInstance(currency.uppercase()) }
        decimals?.coerceIn(0, 10)?.let { f.minimumFractionDigits = it; f.maximumFractionDigits = it }
        return f.format(value)
    }

    fun formatDate(value: JsonElement?, pattern: String): String {
        val date: Date = when {
            value is JsonPrimitive && !value.isString -> value.doubleOrNull?.let { Date(it.toLong()) }
            value is JsonPrimitive -> parseDate(value.content)
            else -> null
        } ?: return value.displayText()
        return runCatching { SimpleDateFormat(pattern, Locale.getDefault()).format(date) }.getOrDefault(value.displayText())
    }

    private fun parseDate(text: String): Date? = runCatching { Date.from(Instant.parse(text)) }.getOrNull()
        ?: runCatching { Date.from(OffsetDateTime.parse(text).toInstant()) }.getOrNull()
        ?: runCatching { Date.from(LocalDateTime.parse(text).atZone(ZoneId.systemDefault()).toInstant()) }.getOrNull()
        ?: runCatching { Date.from(LocalDate.parse(text).atStartOfDay(ZoneId.systemDefault()).toInstant()) }.getOrNull()

    /**
     * `formatString`: `${expression}` placeholders, each a data-model path
     * (`/abs` or `rel`) or a function call with named arguments
     * (`formatNumber(value:${/n}, decimals:2)`). `\${` is a literal.
     */
    fun formatString(template: String, scope: A2uiScope, depth: Int = 0): String {
        val out = StringBuilder()
        var i = 0
        while (i < template.length) {
            if (template.startsWith("\\\${", i)) {
                out.append("\${"); i += 3; continue
            }
            if (template.startsWith("\${", i)) {
                val end = matchingBrace(template, i + 2)
                if (end < 0) {
                    out.append(template.substring(i)); break
                }
                out.append(expression(template.substring(i + 2, end).trim(), scope, depth).displayText())
                i = end + 1
                continue
            }
            out.append(template[i]); i++
        }
        return out.toString()
    }

    private fun matchingBrace(s: String, from: Int): Int {
        var depth = 1
        var quote: Char? = null
        var i = from
        while (i < s.length) {
            val c = s[i]
            when {
                quote != null -> if (c == quote) quote = null
                c == '\'' || c == '"' -> quote = c
                c == '{' -> depth++
                c == '}' -> if (--depth == 0) return i
            }
            i++
        }
        return -1
    }

    private val callHead = Regex("^([A-Za-z_@][A-Za-z0-9_]*)\\((.*)\\)$", RegexOption.DOT_MATCHES_ALL)

    private fun expression(expr: String, scope: A2uiScope, depth: Int): JsonElement? {
        if (depth >= MAX_DEPTH) return null
        val m = callHead.matchEntire(expr)
        if (m != null) {
            val args = splitArgs(m.groupValues[2]).mapNotNull { part ->
                val colon = part.indexOf(':').takeIf { it > 0 } ?: return@mapNotNull null
                part.substring(0, colon).trim() to literal(part.substring(colon + 1).trim(), scope, depth)
            }.toMap()
            return call(m.groupValues[1], JsonObject(args.mapValues { it.value ?: JsonNull }), scope, depth + 1)
        }
        return JsonPointer.get(scope.data, JsonPointer.absolute(expr, scope.basePath))
    }

    private fun literal(text: String, scope: A2uiScope, depth: Int): JsonElement? = when {
        text.startsWith("\${") && text.endsWith("}") -> expression(text.substring(2, text.length - 1).trim(), scope, depth + 1)
        (text.startsWith("'") && text.endsWith("'") || text.startsWith("\"") && text.endsWith("\"")) && text.length >= 2 ->
            JsonPrimitive(formatString(text.substring(1, text.length - 1), scope, depth + 1))
        text == "true" || text == "false" -> JsonPrimitive(text == "true")
        text.toDoubleOrNull() != null -> JsonPrimitive(text.toDouble())
        else -> expression(text, scope, depth + 1)
    }

    private fun splitArgs(s: String): List<String> {
        val parts = mutableListOf<String>()
        var depth = 0
        var quote: Char? = null
        val current = StringBuilder()
        for (c in s) {
            when {
                quote != null -> { if (c == quote) quote = null; current.append(c) }
                c == '\'' || c == '"' -> { quote = c; current.append(c) }
                c == '(' || c == '{' -> { depth++; current.append(c) }
                c == ')' || c == '}' -> { depth--; current.append(c) }
                c == ',' && depth == 0 -> { parts += current.toString(); current.clear() }
                else -> current.append(c)
            }
        }
        if (current.isNotBlank()) parts += current.toString()
        return parts
    }
}
