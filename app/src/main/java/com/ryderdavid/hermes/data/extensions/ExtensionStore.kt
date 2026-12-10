package com.ryderdavid.hermes.data.extensions

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

/** What the person chose: which packs are on, their own imported packs, and the values they set. */
@Serializable
internal data class ExtensionChoices(
    /** Pack id to on/off. A pack not listed follows its default: [DEFAULT_ON] built-ins on, the rest off. */
    val enabled: Map<String, Boolean> = emptyMap(),
    /** Raw manifests the person added, newest last. */
    val imported: List<String> = emptyList(),
    /** Pack id to (variable id to value). */
    val variables: Map<String, Map<String, String>> = emptyMap(),
)

/** A starter with the pack it belongs to and the pack's variable values. */
data class StarterEntry(val extension: Extension, val starter: ExtensionManifest.Starter, val variables: Map<String, String>) {
    val key get() = "${extension.id}/${starter.id}"
}

data class ReplyActionEntry(val extension: Extension, val action: ExtensionManifest.ReplyAction, val variables: Map<String, String>) {
    val key get() = "${extension.id}/${action.id}"
}

/** Every pack known to this phone with the person's choices applied. */
data class ExtensionState(
    val extensions: List<Extension> = emptyList(),
    private val on: Set<String> = emptySet(),
    private val values: Map<String, Map<String, String>> = emptyMap(),
) {
    fun isEnabled(id: String) = id in on

    /** A pack's variables: what the person set, else each variable's default. */
    fun variables(ext: Extension): Map<String, String> {
        val set = values[ext.id].orEmpty()
        return ext.manifest.variables.associate { v -> v.id to (set[v.id]?.takeIf { it.isNotBlank() } ?: v.default) }
    }

    val enabled: List<Extension> = extensions.filter { it.id in on }
    val starters: List<StarterEntry> = enabled.flatMap { e -> val vars = variables(e); e.manifest.starters.map { StarterEntry(e, it, vars) } }
    val replyActions: List<ReplyActionEntry> = enabled.flatMap { e -> val vars = variables(e); e.manifest.replyActions.map { ReplyActionEntry(e, it, vars) } }
    val linkRules: List<CompiledLinkRule> = compileLinkRules(enabled.map { it to variables(it) })
}

private val Context.extensionStore: DataStore<Preferences> by preferencesDataStore("hermes_extensions")

/**
 * Packs on this phone: the ones shipped in the app (`assets/extensions`) and the ones the
 * person imported. Only a general-purpose pack is on to begin with; the rest wait for a switch.
 */
class ExtensionStore(private val context: Context, scope: CoroutineScope) {
    private val key = stringPreferencesKey("choices")
    private val json = Json { ignoreUnknownKeys = true }
    private val builtIns: List<Extension> by lazy { readBuiltIns() }

    val state: StateFlow<ExtensionState> = context.extensionStore.data
        .map { p -> build(decode(p[key])) }
        .stateIn(scope, SharingStarted.Eagerly, ExtensionState())

    private fun decode(raw: String?): ExtensionChoices =
        raw?.let { runCatching { json.decodeFromString(ExtensionChoices.serializer(), it) }.getOrNull() } ?: ExtensionChoices()

    private suspend fun build(choices: ExtensionChoices): ExtensionState = withContext(Dispatchers.Default) {
        val builtInIds = builtIns.mapTo(HashSet()) { it.id }
        val imported = choices.imported.mapNotNull { raw -> runCatching { Extension(ExtensionParser.parse(raw), builtIn = false) }.getOrNull() }
            .filter { it.id !in builtInIds }.distinctBy { it.id }
        val all = builtIns + imported
        val on = all.filter { e -> choices.enabled[e.id] ?: (e.builtIn && e.id in DEFAULT_ON) }.mapTo(HashSet()) { it.id }
        ExtensionState(all, on, choices.variables)
    }

    private fun readBuiltIns(): List<Extension> = runCatching {
        context.assets.list(ASSET_DIR).orEmpty().filter { it.endsWith(".json") }.sorted().mapNotNull { name ->
            runCatching {
                val raw = context.assets.open("$ASSET_DIR/$name").bufferedReader().use { it.readText() }
                Extension(ExtensionParser.parse(raw), builtIn = true)
            }.getOrNull()
        }
    }.getOrDefault(emptyList()).sortedBy { BUILT_IN_ORDER.indexOf(it.id).let { i -> if (i < 0) Int.MAX_VALUE else i } }

    private suspend fun edit(change: (ExtensionChoices) -> ExtensionChoices) {
        context.extensionStore.edit { p -> p[key] = json.encodeToString(ExtensionChoices.serializer(), change(decode(p[key]))) }
    }

    suspend fun setEnabled(id: String, on: Boolean) = edit { it.copy(enabled = it.enabled + (id to on)) }

    suspend fun setVariable(id: String, variable: String, value: String) = edit { c ->
        c.copy(variables = c.variables + (id to (c.variables[id].orEmpty() + (variable to value.take(200)))))
    }

    /**
     * Adds a pack from [raw], switched on, replacing an imported pack of the same id.
     * Throws [ExtensionException] when the file is not a pack or uses a built-in pack's id.
     */
    suspend fun import(raw: String): ExtensionManifest {
        val manifest = ExtensionParser.parse(raw)
        if (builtIns.any { it.id == manifest.id }) throw ExtensionException("\"${manifest.id}\" is the id of a pack that ships with the app. Give yours another id.")
        edit { c ->
            val kept = c.imported.filter { old -> runCatching { ExtensionParser.parse(old).id }.getOrNull().let { it != null && it != manifest.id } }
            if (kept.size >= MAX_IMPORTED) throw ExtensionException("This phone already holds $MAX_IMPORTED imported packs. Remove one first.")
            c.copy(imported = kept + raw, enabled = c.enabled + (manifest.id to true))
        }
        return manifest
    }

    suspend fun remove(id: String) = edit { c ->
        c.copy(
            imported = c.imported.filter { old -> runCatching { ExtensionParser.parse(old).id }.getOrNull() != id },
            enabled = c.enabled - id,
            variables = c.variables - id,
        )
    }

    /** The pack as a file someone else can import. */
    fun export(ext: Extension): String = prettyJson.encodeToString(ExtensionManifest.serializer(), ext.manifest)

    companion object {
        const val ASSET_DIR = "extensions"
        const val MAX_IMPORTED = 24
        /** Built-in packs that are on until the person turns them off: only the one that suits anybody. */
        val DEFAULT_ON = setOf("hermes.thinking")
        private val BUILT_IN_ORDER = listOf("hermes.thinking", "hermes.visuals", "hermes.decide", "hermes.mocks", "hermes.canvas", "hermes.unattended", "hermes.fanout", "hermes.beads", "hermes.openspec", "hermes.obsidian")
        private val prettyJson = Json { prettyPrint = true; encodeDefaults = false }
    }
}
