package com.ryderdavid.hermes.core.network

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.withTimeoutOrNull

/**
 * An optional backend a gateway may or may not have. Stock Hermes has none of these; the Hermes
 * fork this app grew up with had all of them. The app shows a feature only on a server that has
 * its backend (spec app-on-stock-hermes: "Features without a backend are hidden").
 *
 * [probe] is a harmless read sent once per connect with empty params: "unknown method" (-32601)
 * means the family is absent; any other answer (a result, or a refusal of the empty params)
 * means it is there. A family without one ([Gemini], dashboard routes) is read by the workspace
 * with a GET of its route: 404 means absent.
 */
enum class GatewayFeature(
    val probe: String? = null,
    private val prefixes: List<String> = emptyList(),
    private val methods: Set<String> = emptySet(),
) {
    /** `assist.*`: triage and auto-route, topic branches, notes and mind maps, wiki capture, assist settings. */
    Assist(probe = "assist.settings.get", prefixes = listOf("assist.")),
    /** The fork's interactive surfaces: cards, charts, canvases and MCP app views. */
    Surfaces(probe = "ui.surface.list", prefixes = listOf("ui.surface.", "ui.canvas.", "ui.mcp.")),
    /** Provider keys and sign-ins on the gateway (More > Keys). */
    Keys(probe = "keys.list", prefixes = listOf("keys.")),
    /** Project scope consent answered by id (`scope.decision.respond`). */
    Scope(probe = "scope.get", prefixes = listOf("scope.")),
    /** The fork's thread extras: stored thread transcripts, answering and continuing threads, coordinator mode. */
    ThreadExtras(
        probe = "subagent.transcript",
        methods = setOf("subagent.transcript", "subagent.reply", "subagent.continue", "session.mode.set"),
    ),
    /** Kanban cards a chat launched, and their transcripts. */
    KanbanThreads(probe = "kanban.threads", methods = setOf("kanban.threads", "kanban.thread.transcript")),
    /** A project's Beads board. */
    Beads(probe = "projects.beads", prefixes = listOf("projects.beads")),
    /** Epic runs on a project's board. */
    EpicRuns(probe = "epic_runs.live", prefixes = listOf("epic_runs.")),
    /** The fork's Gemini settings (REST `/api/gemini/...`). */
    Gemini,
    /** The dev-loop plugin (REST `/api/plugins/dev-loop/...`): More > Development and build approvals. */
    DevLoop,
    ;

    /** Whether socket method [method] belongs to this family. */
    fun covers(method: String): Boolean = method in methods || prefixes.any { method.startsWith(it) }

    companion object {
        /** The family a socket method belongs to, or null for a method every gateway has. */
        fun of(method: String): GatewayFeature? = entries.firstOrNull { it.covers(method) }
    }
}

/** A gated method was not sent: this server has no backend for it. Reads as "unknown method" to callers. */
class FeatureAbsentException(method: String, val feature: GatewayFeature) :
    RpcException(UNKNOWN_METHOD, "Not available on this Hermes ($method)", "feature_absent")

const val UNKNOWN_METHOD = -32601

/**
 * Which optional backends one server has, learned once per connect and re-checked on reconnect.
 * A family is "unknown" until its probe answers; unknown counts as absent for showing things, and
 * a gated call made while probes run waits for them. An "unknown method" answer at any time turns
 * the family off for this server; it is never shown as an error.
 */
class GatewayFeatures {
    private val _present = MutableStateFlow<Map<GatewayFeature, Boolean>>(emptyMap())
    /** What is known: true present, false absent; a missing key is unknown. */
    val known: StateFlow<Map<GatewayFeature, Boolean>> = _present.asStateFlow()

    fun has(feature: GatewayFeature): Boolean = _present.value[feature] == true

    fun isAbsent(feature: GatewayFeature): Boolean = _present.value[feature] == false

    fun set(feature: GatewayFeature, present: Boolean) = _present.update { it + (feature to present) }

    /** The server said "unknown method" for one of [feature]'s methods. */
    fun markAbsent(feature: GatewayFeature) = set(feature, false)

    /**
     * Probes every socket family through [call] (empty params). Earlier results stay until each
     * probe answers, so a reconnect does not hide and re-show what was already there.
     */
    suspend fun probeSocket(call: suspend (method: String) -> Unit) = kotlinx.coroutines.coroutineScope {
        GatewayFeature.entries.filter { it.probe != null }.map { feature ->
            launch {
                val present = try {
                    call(feature.probe!!)
                    true
                } catch (e: RpcException) {
                    when {
                        e.code == UNKNOWN_METHOD -> false
                        // Not answered (the socket dropped): leave it as it was.
                        e.reason == "connection_closed" || e.reason == "transport_closed" || e.code == -1 -> null
                        else -> true
                    }
                } catch (e: kotlinx.coroutines.TimeoutCancellationException) {
                    null
                }
                if (present != null) set(feature, present)
            }
        }
        Unit
    }

    /**
     * Before a gated call: waits (up to [timeoutMs]) while the probes run, then throws
     * [FeatureAbsentException] unless [feature] is known present. Nothing is sent for an absent family.
     */
    suspend fun require(method: String, feature: GatewayFeature, timeoutMs: Long = 15_000) {
        if (has(feature)) return
        if (_present.value[feature] == null && feature.probe != null) {
            withTimeoutOrNull(timeoutMs) { _present.first { it[feature] != null } }
        }
        if (!has(feature)) throw FeatureAbsentException(method, feature)
    }
}
