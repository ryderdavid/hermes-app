package com.ryderdavid.hermes.data.chat

import com.ryderdavid.hermes.core.json.HermesJson
import com.ryderdavid.hermes.core.json.arrAt
import com.ryderdavid.hermes.core.json.bool
import com.ryderdavid.hermes.core.json.double
import com.ryderdavid.hermes.core.json.long
import com.ryderdavid.hermes.core.json.obj
import com.ryderdavid.hermes.core.json.objAt
import com.ryderdavid.hermes.core.json.str
import com.ryderdavid.hermes.core.model.PendingRequest
import com.ryderdavid.hermes.core.model.ToolActivity
import com.ryderdavid.hermes.core.model.ToolState
import com.ryderdavid.hermes.data.surfaces.SurfaceEventType
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive

private val terminalStatuses = setOf("error", "failed", "interrupted", "cancelled", "canceled")

private fun JsonObject.toolId(): String? = str("tool_id", "toolCallId", "tool_call_id", "id")

private fun JsonElement?.compact(): String? = when (this) {
    null -> null
    is JsonPrimitive -> content
    else -> HermesJson.encodeToString(JsonElement.serializer(), this)
}

/**
 * A finished tool's result as JSON text, kept only when it can name a Kanban card the chat
 * started (kanban-jobs-in-chat): other results can be whole files and are not needed here.
 */
private fun toolResult(p: JsonObject): String? {
    val text = p["result"].compact() ?: return null
    if ("\"request_id\"" !in text && "\"task_id\"" !in text) return null
    return text.take(MAX_TOOL_RESULT_CHARS)
}

private const val MAX_TOOL_RESULT_CHARS = 8000

/** Maps one gateway socket event to transport-neutral events. */
fun mapGatewayEvent(type: String, p: JsonObject): List<ChatEvent> = when (type) {
    "message.start" -> listOf(ChatEvent.MessageStart)
    "message.delta" -> p.str("text")?.let { listOf(ChatEvent.TextDelta(it)) }.orEmpty()
    "message.interim" -> listOf(ChatEvent.Interim(p.str("text")))
    "message.complete" -> buildList {
        add(ChatEvent.MessageComplete(p.str("rendered", "text"), com.ryderdavid.hermes.data.assist.parseAnsweredBy(p.objAt("answered_by"))))
        usage(p.objAt("usage"))?.let(::add)
        if (p.str("status") in terminalStatuses) add(ChatEvent.TurnError("The turn ended: ${p.str("status")}"))
        else add(ChatEvent.TurnEnd)
    }
    "turn.end" -> listOfNotNull(usage(p.objAt("usage")), ChatEvent.TurnEnd)
    "turn.error", "error" -> listOf(ChatEvent.TurnError(p.str("message", "error") ?: "The turn failed"))
    "status.update" -> {
        val kind = p.str("kind")
        when (kind) {
            "compacted", "ready" -> listOf(ChatEvent.Status(null))
            "compacting", "compressing" -> listOf(ChatEvent.Status(p.str("text") ?: "Compacting context…"))
            else -> listOf(ChatEvent.Status(p.str("text")))
        }
    }
    // Stock clears its spinner text with an empty delta.
    "thinking.delta" -> when {
        p.str("text") != null -> listOf(ChatEvent.Status(p.str("text")))
        p["text"] != null -> listOf(ChatEvent.Status(null))
        else -> emptyList()
    }
    "reasoning.delta" -> p.str("text")?.let { listOf(ChatEvent.Reasoning(it, replace = false)) }.orEmpty()
    "reasoning.available" -> p.str("text")?.let { listOf(ChatEvent.Reasoning(it, replace = true)) }.orEmpty()
    "tool.start" -> parseTool(p)?.let { listOf(ChatEvent.ToolStarted(it)) }.orEmpty()
    "tool.generating", "tool.progress", "tool.purpose" -> p.toolId()?.let {
        listOf(ChatEvent.ToolUpdated(it, p.str("preview", "detail"), p.str("purpose")))
    }.orEmpty()
    "tool.complete" -> p.toolId()?.let {
        listOf(ChatEvent.ToolFinished(it, p.str("summary"), toolError(p), p.double("duration_s"), toolResult(p)))
    }.orEmpty()
    "session.title" -> p.str("title")?.let { listOf(ChatEvent.Title(it)) }.orEmpty()
    "session.usage", "session.info" -> listOfNotNull(usage(p.objAt("usage")), if (type == "session.info") ChatEvent.ThreadSignal(type, p) else null)
    "notice" -> p.str("message", "text")?.let { listOf(ChatEvent.Notice(it)) }.orEmpty()
    // Stock asks approvals and clarify questions as session events with a prompt id, answered by
    // approval.respond / clarify.respond, and settles them with an event (whoever answered).
    "approval.request", "clarify.request" -> parsePrompt(p)?.let { listOf(ChatEvent.Request(it)) }.orEmpty()
    "approval.settled", "clarify.settled" -> p.str("prompt_id")?.let { listOf(ChatEvent.RequestCancelled(it)) }.orEmpty()
    // Pending approvals an interrupt or reap dropped (resolved as deny, not by the person).
    "approval.cancelled" -> p.arrAt("request_ids")?.mapNotNull { (it as? JsonPrimitive)?.content?.let(ChatEvent::RequestCancelled) }.orEmpty()
    "notification.show" -> p.str("text")?.let { listOf(ChatEvent.Notice(it, p.str("level") == "error")) }.orEmpty()
    "background.complete", "review.summary" -> (p.str("headline") ?: p.str("text"))?.let { listOf(ChatEvent.Notice(it)) }.orEmpty()
    "model.progress" -> {
        val phase = if (p.str("phase") == "load") "Loading model" else "Reading prompt"
        val pct = p.double("progress")?.let { " ${(it * 100).toInt()}%" }.orEmpty()
        listOf(ChatEvent.Status("$phase$pct"))
    }
    "request.cancel" -> p.str("id")?.let { listOf(ChatEvent.RequestCancelled(it)) }.orEmpty()
    else -> when {
        type.startsWith("subagent.") -> listOf(ChatEvent.ThreadSignal(type, p))
        SurfaceEventType.isRouted(type) -> listOf(ChatEvent.Surface(type, p))
        else -> emptyList()
    }
}

/**
 * A tool's error, if it failed. Stock sends `is_error` and the tool's result as JSON text
 * (`{"error": "BLOCKED: ..."}`); older gateways sent `error` or a parsed `result` object.
 */
private fun toolError(p: JsonObject): String? {
    p.str("error")?.takeIf { it.isNotBlank() }?.let { return it }
    val result: JsonObject? = p.objAt("result") ?: (p["result"] as? JsonPrimitive)?.takeIf { it.isString }?.content?.let {
        runCatching { HermesJson.parseToJsonElement(it).obj }.getOrNull()
    }
    result?.str("error")?.takeIf { it.isNotBlank() }?.let { return it }
    if (p.bool("is_error") == true) return p.str("result_text")?.takeIf { it.isNotBlank() } ?: "The tool failed"
    return null
}

private fun usage(u: JsonObject?): ChatEvent.Usage? {
    u ?: return null
    val used = u.long("context_used", "total_tokens", "prompt_tokens")
    val max = u.long("context_max", "context_window")
    return if (used == null && max == null) null else ChatEvent.Usage(used, max)
}

fun parseTool(p: JsonObject): ToolActivity? {
    val id = p.toolId() ?: return null
    val status = p.str("status")
    return ToolActivity(
        id = id,
        name = p.str("name", "tool", "label") ?: "tool",
        purpose = p.str("purpose"),
        purposeDone = p.str("purpose_done"),
        category = p.str("action_category"),
        emoji = p.str("emoji"),
        args = p["args"].compact() ?: p.str("context"),
        preview = p.str("preview", "detail"),
        state = when (status) {
            "completed" -> ToolState.Done
            "failed" -> ToolState.Failed
            else -> ToolState.Running
        },
    )
}

/** Maps a gateway server request (approval, clarify, sudo, secret) to a card. */
private const val RECOMMENDED_SUFFIX = " (Recommended)"

/**
 * A stock prompt (`approval.request` / `clarify.request` payload, or a row of a snapshot's
 * `prompts`) as a card. It has no server request id ([PendingRequest.wireId] null); its
 * [PendingRequest.requestId] is the `prompt_id` that approval.respond / clarify.respond take.
 * A clarify prompt holds one question, whose id is the prompt id.
 */
fun parsePrompt(p: JsonObject): PendingRequest? {
    val promptId = p.str("prompt_id") ?: return null
    val choices = p.arrAt("choices")?.mapNotNull { (it as? JsonPrimitive)?.content }.orEmpty()
    return when (p.str("kind") ?: if (p.str("question") != null) "clarify" else "approval") {
        "clarify" -> {
            val marked = choices.firstOrNull { it.endsWith(RECOMMENDED_SUFFIX) }?.removeSuffix(RECOMMENDED_SUFFIX)?.trim()
            PendingRequest.Clarify(
                requestId = promptId,
                wireId = null,
                questions = listOf(
                    PendingRequest.Clarify.Question(
                        id = promptId,
                        text = p.str("question") ?: "",
                        choices = choices.map { it.removeSuffix(RECOMMENDED_SUFFIX).trim() },
                        recommended = marked,
                        multiSelect = p.bool("multi_select") ?: false,
                    ),
                ),
            )
        }
        "approval" -> PendingRequest.Approval(
            requestId = promptId,
            wireId = null,
            command = p.str("command") ?: p.str("description") ?: "A command",
            description = p.str("description"),
            toolName = p.str("tool_name"),
            allowPermanent = if (choices.isEmpty()) true else "always" in choices,
            cardOnly = false,
        )
        else -> null
    }
}

fun parseServerRequest(wireId: String, method: String, p: JsonObject): PendingRequest? {
    val requestId = p.str("request_id") ?: wireId
    return when (method) {
        "approval" -> PendingRequest.Approval(
            requestId = requestId,
            wireId = wireId,
            command = p.str("command") ?: p.str("description") ?: "A command",
            description = p.str("description"),
            toolName = p.str("tool_name"),
            allowPermanent = p.bool("allow_permanent") ?: true,
            cardOnly = p.bool("card_only") ?: false,
        )
        "clarify" -> PendingRequest.Clarify(
            requestId = requestId,
            wireId = wireId,
            questions = p.arrAt("questions")?.mapNotNull { q ->
                val o = q.obj ?: return@mapNotNull null
                // The gateway marks its suggestion in the text ("staging (Recommended)"); show the
                // plain choice with the app's own mark, and answer with the plain choice.
                val raw = o.arrAt("choices")?.mapNotNull { c -> (c as? JsonPrimitive)?.content ?: c.obj?.str("label", "text") }.orEmpty()
                val marked = raw.firstOrNull { it.endsWith(RECOMMENDED_SUFFIX) }?.removeSuffix(RECOMMENDED_SUFFIX)?.trim()
                PendingRequest.Clarify.Question(
                    id = o.str("qid", "id") ?: "q",
                    text = o.str("question", "text") ?: "",
                    choices = raw.map { it.removeSuffix(RECOMMENDED_SUFFIX).trim() },
                    recommended = o.str("recommended") ?: marked,
                    multiSelect = o.bool("multi_select") ?: false,
                )
            } ?: listOfNotNull(
                p.str("question")?.let { PendingRequest.Clarify.Question("q", it, emptyList(), null, false) },
            ),
        )
        "scope_decision" -> {
            val current = p.objAt("current_scope")
            val dest = p.objAt("destination")
            PendingRequest.Scope(
                // The gateway's consent id (sd_...): what scope.decision.respond takes.
                requestId = p.str("request_id") ?: wireId,
                wireId = wireId,
                revision = p.double("revision")?.toInt(),
                currentMode = current?.str("mode") ?: "unscoped",
                currentProjectName = current?.str("project_name"),
                destinationProjectId = dest?.str("project_id"),
                destinationProjectName = dest?.str("project_name"),
                destinationRoot = dest?.str("root"),
                subagentId = p.str("subagent_id"),
                subagentGoal = p.str("subagent_goal"),
                operation = p.str("operation"),
                accessMode = p.str("access_mode"),
                targetPath = p.str("target_path"),
                effectSummary = p.str("effect_summary"),
                allowedDecisions = p.arrAt("allowed_decisions")?.mapNotNull { (it as? JsonPrimitive)?.content }
                    ?.takeIf { it.isNotEmpty() } ?: listOf("deny"),
            )
        }
        "sudo" -> PendingRequest.Secret(requestId, wireId, "The agent needs your sudo password", null, isSudo = true)
        "secret", "agent_credential" -> PendingRequest.Secret(
            requestId, wireId, p.str("prompt") ?: "The agent needs a secret", p.str("env_var"), isSudo = false,
        )
        else -> null
    }
}
