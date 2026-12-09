package com.ryderdavid.hermes.core.model

import androidx.compose.runtime.Immutable

enum class ToolState { Running, Done, Failed }

/** One tool call as the transcript shows it. */
@Immutable
data class ToolActivity(
    val id: String,
    val name: String,
    val purpose: String? = null,
    val purposeDone: String? = null,
    val category: String? = null,
    val emoji: String? = null,
    val args: String? = null,
    val preview: String? = null,
    val summary: String? = null,
    val error: String? = null,
    val durationSeconds: Double? = null,
    val state: ToolState = ToolState.Running,
) {
    val headline: String
        get() = when (state) {
            ToolState.Done -> purposeDone ?: purpose ?: friendlyToolName(name)
            else -> purpose ?: friendlyToolName(name)
        }
}

fun friendlyToolName(raw: String): String {
    val base = raw.substringAfterLast("__").substringAfterLast('.')
    return base.replace('_', ' ').replace('-', ' ')
        .trim().replaceFirstChar { it.uppercase() }
        .ifEmpty { "Tool" }
}

/** Something the agent is waiting on the person for. */
sealed interface PendingRequest {
    val requestId: String
    val wireId: String?

    @Immutable
    data class Approval(
        override val requestId: String,
        override val wireId: String?,
        val command: String,
        val description: String?,
        val toolName: String?,
        val allowPermanent: Boolean,
        val cardOnly: Boolean,
    ) : PendingRequest

    @Immutable
    data class Clarify(
        override val requestId: String,
        override val wireId: String?,
        val questions: List<Question>,
    ) : PendingRequest {
        data class Question(
            val id: String,
            val text: String,
            val choices: List<String>,
            val recommended: String?,
            val multiSelect: Boolean,
        )
    }

    @Immutable
    data class Secret(
        override val requestId: String,
        override val wireId: String?,
        val prompt: String,
        val envVar: String?,
        val isSudo: Boolean,
    ) : PendingRequest

    /**
     * The agent wants a path outside the chat's project (`scope_decision`). Unanswered, the gateway
     * denies it as expired, and its shell sandbox keeps the agent out of that folder.
     */
    @Immutable
    data class Scope(
        override val requestId: String,
        override val wireId: String?,
        val revision: Int?,
        /** unscoped | quick_chat | project */
        val currentMode: String,
        val currentProjectName: String?,
        val destinationProjectId: String?,
        val destinationProjectName: String?,
        val destinationRoot: String?,
        val subagentId: String?,
        val subagentGoal: String?,
        val operation: String?,
        val accessMode: String?,
        val targetPath: String?,
        val effectSummary: String?,
        /** In the gateway's order, from bind | switch | allow_once | deny. */
        val allowedDecisions: List<String>,
    ) : PendingRequest {
        val crossProject: Boolean get() = currentMode == "project"
        val destinationLabel: String
            get() = destinationProjectName ?: destinationRoot?.trimEnd('/')?.substringAfterLast('/')?.ifEmpty { null } ?: "the project"
        val currentLabel: String
            get() = when (currentMode) {
                "project" -> currentProjectName ?: "Current project"
                "quick_chat" -> "Quick Chat (unassigned)"
                else -> "Unassigned"
            }
        /** One line for lists and notifications. */
        val summary: String get() = "Open ${targetPath ?: destinationRoot ?: destinationLabel}?"
    }
}

enum class Role { User, Assistant }

/** One row in a chat transcript. */
@Immutable
sealed interface TranscriptItem {
    val key: String

    @Immutable
    data class Message(
        override val key: String,
        val role: Role,
        val text: String,
        val reasoning: String? = null,
        val streaming: Boolean = false,
        val timestamp: Long? = null,
        val imageUris: List<String> = emptyList(),
        val failed: Boolean = false,
    ) : TranscriptItem

    @Immutable
    data class Tools(override val key: String, val tools: List<ToolActivity>) : TranscriptItem

    @Immutable
    data class Notice(override val key: String, val text: String, val isError: Boolean = false) : TranscriptItem

    @Immutable
    data class Request(override val key: String, val request: PendingRequest, val answered: String? = null) : TranscriptItem

    /** A row a feature layers onto the transcript at display time (agent thread cards); never stored. */
    interface Decoration : TranscriptItem
    /** An agent-made UI surface (card, chart, canvas, MCP app); its content lives in the chat's surface store. */
    @Immutable
    data class Surface(override val key: String, val surfaceId: String) : TranscriptItem
}
