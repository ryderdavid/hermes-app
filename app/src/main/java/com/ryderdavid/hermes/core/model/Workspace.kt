package com.ryderdavid.hermes.core.model

import androidx.compose.runtime.Immutable

@Immutable
data class CronJob(
    val id: String,
    val name: String,
    val prompt: String,
    val schedule: String,
    val scheduleDisplay: String,
    val paused: Boolean,
    val lastRunAt: Double?,
    val nextRunAt: Double?,
    val noAgent: Boolean,
)

@Immutable
data class ModelProvider(
    val slug: String,
    val name: String,
    val models: List<ModelOption>,
    val available: Boolean,
    val unavailableReason: String?,
)

@Immutable
data class ModelOption(val id: String, val label: String, val provider: String)

data class CurrentModel(val provider: String?, val model: String?, val reasoningEffort: String?)

@Immutable
data class Project(
    val id: String,
    val name: String,
    val description: String?,
    val primaryPath: String?,
    val archived: Boolean,
    val color: String?,
)

@Immutable
data class Skill(val name: String, val enabled: Boolean, val description: String?)

@Immutable
data class MemoryEntry(val target: String?, val content: String)

@Immutable
data class SearchHit(
    val sessionId: String,
    val title: String?,
    val snippet: String?,
    val startedAt: Double?,
    val lastActive: Double? = null,
    val source: String? = null,
    val archived: Boolean = false,
)

@Immutable
data class KeySlot(
    val id: String,
    val name: String,
    val owner: String?,
    val status: String,
    val source: String?,
    val last4: String?,
)
