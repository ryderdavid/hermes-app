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

/** Who answered a routed turn: the model's label and the route's wire name (`quick` or `delegate`). */
@Immutable
data class AnsweredBy(val label: String, val route: String)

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
        /** Set when auto-route sent this turn somewhere other than the chat's own model. */
        val answeredBy: AnsweredBy? = null,
        /** The gateway's key of a self-build row (`display_metadata.selfbuild_message`, docs/self-build-protocol.md §1). */
        val selfBuildKey: String? = null,
    ) : TranscriptItem

    @Immutable
    data class Tools(override val key: String, val tools: List<ToolActivity>) : TranscriptItem

    @Immutable
    data class Notice(
        override val key: String,
        val text: String,
        val isError: Boolean = false,
        /** The self-build notice key it shares with its stored row (docs/self-build-protocol.md §5). */
        val selfBuildKey: String? = null,
    ) : TranscriptItem

    @Immutable
    data class Request(override val key: String, val request: PendingRequest, val answered: String? = null) : TranscriptItem

    /**
     * "This looks like a new topic": shown under the person's message [messageKey], with its
     * text kept so a tap can ask it again in a branch. Lives only in this session's transcript.
     */
    @Immutable
    data class BranchOffer(override val key: String, val messageKey: String, val text: String, val title: String?, val busy: Boolean = false) : TranscriptItem

    /** What a finished round taught that is worth keeping in the wiki. Lives only in this session's transcript. */
    @Immutable
    data class Capture(
        override val key: String,
        val notes: List<Note>,
        val saving: Boolean = false,
        /** Paths of the notes once written, in the wiki. */
        val saved: List<String>? = null,
        val error: String? = null,
    ) : TranscriptItem {
        @Immutable
        data class Note(val id: String, val title: String, val kind: String, val body: String, val tags: List<String>, val confidence: Double)
    }

    /** A row a feature layers onto the transcript at display time (agent thread cards); never stored. */
    interface Decoration : TranscriptItem
    /** An agent-made UI surface (card, chart, canvas, MCP app); its content lives in the chat's surface store. */
    @Immutable
    data class Surface(override val key: String, val surfaceId: String) : TranscriptItem
}
