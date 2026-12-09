package com.ryderdavid.hermes.data.threads

import androidx.compose.runtime.Immutable

/*
 * A thread is one background subagent of a chat (the gateway's delegate
 * workers). Ported from the Flutter client's `models/agent_thread.dart` and
 * `models/model_run.dart`. Times are epoch milliseconds.
 */

/** What a thread is doing, as the roster shows it. */
enum class AgentThreadState {
    /** A follow-up waiting for a free background slot. */
    Queued,
    Running,

    /** Waiting for an answer to a question it asked. */
    NeedsYou,
    Done,
    Failed,

    /** Interrupted by the user. */
    Stopped;

    /** Still holds, or waits for, a background slot. */
    val isActive: Boolean get() = this == Queued || this == Running || this == NeedsYou

    /** Has a live agent that can be tailed, steered and stopped. */
    val isLive: Boolean get() = this == Running || this == NeedsYou

    val isFinished: Boolean get() = !isActive
}

/** A question a thread is waiting on. */
@Immutable
data class AgentThreadQuestion(
    val questionId: String,
    val text: String,
    val options: List<String> = emptyList(),
    val askedAt: Long? = null,
    val expiresAt: Long? = null,
)

/** The step a running thread is on: its sentence and how many calls it made in it. */
@Immutable
data class AgentThreadStep(val id: String, val text: String? = null, val calls: Int = 0, val at: Long? = null)

/** One runtime setting of a worker (its model or reasoning effort), with where it came from. */
@Immutable
data class AgentThreadRuntimeSetting(
    val requested: String? = null,
    val value: String? = null,
    val source: String? = null,
    val confirmed: Boolean? = null,
    val state: String? = null,
)

/** What a worker runs on: the gateway's `runtime` object. */
@Immutable
data class AgentThreadRuntime(
    /** `external` for a worker outside Hermes, `hermes` for a native child. */
    val kind: String,
    val agent: String? = null,
    val agentVersion: String? = null,
    val model: AgentThreadRuntimeSetting? = null,
    val effort: AgentThreadRuntimeSetting? = null,
    val terminalReason: String? = null,
) {
    val isExternal: Boolean get() = kind == "external"
}

/** How the served model compares with the requested one. */
enum class ModelRunMatch { Same, Different, NotReported }

/** One model run a thread made through a model CLI (`model_runs`). */
@Immutable
data class ModelRun(
    val runId: String,
    val cli: String,
    val requested: String,
    val served: List<String>? = null,
    val servedLabel: String? = null,
    val source: String? = null,
    val mismatch: Boolean? = null,
    val ok: Boolean? = null,
    val startedAt: Long? = null,
    val durationSeconds: Double? = null,
    val warnings: List<String> = emptyList(),
) {
    val match: ModelRunMatch
        get() = when {
            served.isNullOrEmpty() -> ModelRunMatch.NotReported
            mismatch == true -> ModelRunMatch.Different
            else -> ModelRunMatch.Same
        }

    /** The served model as the row names it: the CLI's label, else its ids. */
    val servedName: String? get() = if (served.isNullOrEmpty()) null else servedLabel ?: served.joinToString(", ")

    companion object {
        /** [current] plus [incoming], one entry per run id, oldest first; at most [max] kept. */
        fun merge(current: List<ModelRun>, incoming: List<ModelRun>?, max: Int = 32): List<ModelRun> {
            if (incoming.isNullOrEmpty()) return current
            val byId = LinkedHashMap<String, ModelRun>()
            current.forEach { byId[it.runId] = it }
            incoming.forEach { byId[it.runId] = it }
            val merged = byId.values.toList()
            return if (merged.size <= max) merged else merged.takeLast(max)
        }
    }
}

@Immutable
data class AgentThread(
    /** The gateway's `subagent_id`; stays the same when a finished thread is continued. */
    val id: String,
    /** The task the coordinator gave the thread. Empty until known. */
    val goal: String,
    val state: AgentThreadState,
    val delegationId: String? = null,
    val model: String? = null,
    val runtime: AgentThreadRuntime? = null,
    val workerState: String? = null,
    val toolCount: Int = 0,
    /** When the thread was first started; does not move when continued. */
    val spawnedAt: Long? = null,
    /** When the current run started. */
    val startedAt: Long? = null,
    val endedAt: Long? = null,
    /** The gateway's own measure of a finished run. */
    val durationSeconds: Double? = null,
    val lastTool: String? = null,
    /** False when the gateway says this thread does not take steer text. */
    val acceptingSteer: Boolean? = null,
    /** The stored session holding the thread's transcript. */
    val childSessionId: String? = null,
    val pendingQuestion: AgentThreadQuestion? = null,
    /** The result text of a finished thread, when an event carried it. */
    val summary: String? = null,
    /** The gateway's raw end status (`completed`, `failed`, `timeout`, ...). */
    val outcome: String? = null,
    /** The thread's generated title; the goal stands in until there is one. */
    val title: String? = null,
    val step: AgentThreadStep? = null,
    /** What the call running now is doing, in the present tense. */
    val runningPurpose: String? = null,
    /** A finished thread's result in one sentence. */
    val resultLine: String? = null,
    val modelRuns: List<ModelRun> = emptyList(),
) {
    /** What a running thread is doing now: its step's sentence, or the running call's purpose once that is stale. */
    fun currentAction(now: Long): String? {
        val text = step?.text
        val at = step?.at
        val purpose = runningPurpose
        if (text != null && at != null && purpose != null && now - at > STALE_STEP_AFTER_MS) return purpose
        return text ?: purpose
    }

    /** How long the thread has run, or ran, in milliseconds. */
    fun elapsedMs(now: Long): Long? {
        val seconds = durationSeconds
        if (state.isFinished && seconds != null) return (seconds * 1000).toLong()
        val start = startedAt ?: return null
        val end = if (state.isFinished) endedAt ?: now else now
        return (end - start).coerceAtLeast(0)
    }

    /** The title, else the goal's first line, else a generic name. */
    val displayTitle: String
        get() = title ?: goal.trim().lineSequence().firstOrNull()?.trim()?.takeIf { it.isNotEmpty() } ?: "Thread"

    companion object {
        /** A step's sentence older than this gives way to the running call's purpose. */
        const val STALE_STEP_AFTER_MS = 30_000L
    }
}
