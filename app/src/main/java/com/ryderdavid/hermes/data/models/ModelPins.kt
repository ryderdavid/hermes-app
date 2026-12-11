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

    /** The composer pill: the chat's own pick, else "<default model> (default)"; null when neither is known. */
    fun pillLabel(selected: ModelOption?, defaultName: String?): String? =
        selected?.label ?: defaultName?.let { "$it (default)" }
}
