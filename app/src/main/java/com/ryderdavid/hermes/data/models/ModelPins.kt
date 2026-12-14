package com.ryderdavid.hermes.data.models

import android.content.Context
import com.ryderdavid.hermes.core.model.CurrentModel
import com.ryderdavid.hermes.core.model.ModelOption
import com.ryderdavid.hermes.core.model.ModelProvider
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update

/** A model's identity across lists: provider and id. */
val ModelOption.pinKey: String get() = "$provider/$id"

/**
 * Models pinned in the model picker, per server (hermes-agent-df8). Pins live on this
 * phone; the picker lists them in a Pinned section above the providers.
 */
interface ModelPinStore {
    val pins: StateFlow<Map<String, Set<String>>>
    fun toggle(connectionId: String, model: ModelOption)
}

object ModelPins {
    @Volatile var installed: ModelPinStore? = null
}

class SharedPrefsModelPinStore(context: Context) : ModelPinStore {
    private val prefs = context.applicationContext.getSharedPreferences("hermes_model_pins", Context.MODE_PRIVATE)
    private val _pins = MutableStateFlow(prefs.all.mapNotNull { (k, v) -> (v as? Set<*>)?.let { k to it.filterIsInstance<String>().toSet() } }.toMap())
    override val pins: StateFlow<Map<String, Set<String>>> = _pins.asStateFlow()

    override fun toggle(connectionId: String, model: ModelOption) {
        _pins.update { all ->
            val current = all[connectionId].orEmpty()
            val next = if (model.pinKey in current) current - model.pinKey else current + model.pinKey
            prefs.edit().putStringSet(connectionId, next).apply()
            all + (connectionId to next)
        }
    }
}

class MemoryModelPinStore : ModelPinStore {
    private val _pins = MutableStateFlow<Map<String, Set<String>>>(emptyMap())
    override val pins: StateFlow<Map<String, Set<String>>> = _pins.asStateFlow()
    override fun toggle(connectionId: String, model: ModelOption) = _pins.update { all ->
        val current = all[connectionId].orEmpty()
        all + (connectionId to if (model.pinKey in current) current - model.pinKey else current + model.pinKey)
    }
}

/** One group of rows in the model picker. */
data class ModelSection(
    val key: String,
    val title: String,
    val note: String?,
    val rows: List<ModelRow>,
)

data class ModelRow(val model: ModelOption, val available: Boolean, val pinned: Boolean)

object ModelPicker {
    private fun ModelOption.matches(query: String, providerName: String) =
        query.isBlank() || label.contains(query, true) || id.contains(query, true) || providerName.contains(query, true)

    /**
     * Pinned models first (in the order the providers list them), then every provider's
     * models. A pinned model also stays under its provider. Both honour [query].
     */
    fun sections(providers: List<ModelProvider>, query: String, pins: Set<String>): List<ModelSection> {
        val pinnedRows = providers.flatMap { p ->
            p.models.filter { it.pinKey in pins && it.matches(query, p.name) }.map { ModelRow(it, p.available, true) }
        }.distinctBy { it.model.pinKey }
        val pinned = if (pinnedRows.isEmpty()) emptyList() else listOf(ModelSection("pinned", "Pinned", null, pinnedRows))
        return pinned + providers.mapNotNull { p ->
            val rows = p.models.filter { it.matches(query, p.name) }.map { ModelRow(it, p.available, it.pinKey in pins) }
            if (rows.isEmpty()) null else ModelSection("p-${p.slug}", p.name, p.unavailableReason.takeIf { !p.available }, rows)
        }
    }

    /** True for the row that is the profile default. */
    fun isDefault(model: ModelOption, default: CurrentModel?): Boolean =
        default?.model != null && model.id == default.model && (default.provider == null || default.provider == model.provider)

    /** The default model's display name: its label in [providers] when listed there, else its id. */
    fun defaultName(default: CurrentModel?, providers: List<ModelProvider>): String? {
        val id = default?.model?.takeIf { it.isNotBlank() } ?: return null
        val listed = providers.asSequence().flatMap { it.models.asSequence() }.firstOrNull { isDefault(it, default) }
        return listed?.label ?: id
    }

    /**
     * Concise display name for the model selector pill, e.g.:
     *   "gemini-4-neon" -> "Neon"
     *   "gemini-4-hydrogen" -> "Hydrogen"
     *   "gemini-2.5-pro" -> "2.5 Pro"
     *   "claude-sonnet-4-6" -> "Sonnet 4.6"
     *   "gpt-4o-mini" -> "4o Mini"
     */
    fun shortName(raw: String): String {
        val stripped = raw.trim()
            .substringAfterLast('/')
            .substringBefore(':')
            .substringBefore('@')
            .replace(Regex("-\\d{8}$"), "")
            .replace(Regex("-\\d{4}-\\d{2}-\\d{2}$"), "")
        if (stripped.isEmpty()) return raw

        val lower = stripped.lowercase()
        // Gemini models: codenames like gemini-4-neon -> "Neon", gemini-4-hydrogen -> "Hydrogen";
        // tiered names like gemini-2.5-pro -> "2.5 Pro", gemini-2.5-flash-lite -> "2.5 Flash Lite".
        if (lower.startsWith("gemini-")) {
            val rest = stripped.removePrefix("gemini-").removePrefix("Gemini-")
            val parts = rest.split('-').filter { it.isNotBlank() }
            if (parts.size >= 2 && parts[0].all { it.isDigit() || it == '.' }) {
                val tierWords = setOf("pro", "flash", "ultra", "nano", "lite", "exp", "preview", "thinking")
                val tail = parts.drop(1)
                if (tail.size == 1 && tail[0].lowercase() !in tierWords) {
                    return tail[0].replaceFirstChar { it.uppercase() }
                }
                return (listOf(parts[0]) + tail.map { it.replaceFirstChar { c -> c.uppercase() } }).joinToString(" ")
            }
            return parts.joinToString(" ") { it.replaceFirstChar { c -> c.uppercase() } }
        }

        // Claude models: claude-sonnet-4-6 -> "Sonnet 4.6", claude-3-5-sonnet -> "Sonnet 3.5"
        if (lower.startsWith("claude-")) {
            val parts = stripped.substring(7).split('-').filter { it.isNotBlank() }
            val family = parts.firstOrNull { it.lowercase() in setOf("opus", "sonnet", "haiku") }
            val nums = parts.filter { it.all { c -> c.isDigit() || c == '.' } }
            if (family != null) {
                val ver = nums.joinToString(".")
                val famCap = family.replaceFirstChar { it.uppercase() }
                return if (ver.isNotEmpty()) "$famCap $ver" else famCap
            }
        }

        // OpenAI GPT models: gpt-4o-mini -> "4o Mini", gpt-5 -> "GPT-5"
        if (lower.startsWith("gpt-")) {
            val rest = stripped.substring(4)
            val parts = rest.split('-').filter { it.isNotBlank() }
            if (parts.size == 1 && parts[0].all { it.isDigit() || it == '.' }) {
                return "GPT-${parts[0]}"
            }
            return parts.joinToString(" ") { p ->
                if (p.first().isDigit()) p else p.replaceFirstChar { it.uppercase() }
            }
        }

        // DeepSeek: deepseek-r1 -> "R1", deepseek-v3 -> "V3"
        if (lower.startsWith("deepseek-")) {
            return stripped.substring(9).split('-').filter { it.isNotBlank() }
                .joinToString(" ") { it.uppercase() }
        }

        return stripped
    }

    /** The composer pill: short name of the chat's own pick, else "<short default> (default)"; null when neither is known. */
    fun pillLabel(selected: ModelOption?, defaultName: String?): String? =
        selected?.label?.let { shortName(it) } ?: defaultName?.let { "${shortName(it)} (default)" }

    /** The active provider slug for the composer pill icon. */
    fun pillProvider(selected: ModelOption?, default: CurrentModel?): String? =
        selected?.provider ?: default?.provider
}
