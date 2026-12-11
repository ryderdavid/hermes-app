package com.ryderdavid.hermes.data.selfbuild

import com.ryderdavid.hermes.core.json.HermesJson
import com.ryderdavid.hermes.core.json.arrAt
import com.ryderdavid.hermes.core.json.obj
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject

/*
 * The self-build protocol's objects (docs/self-build-protocol.md §2 and §3), read leniently:
 * unknown keys are ignored, a missing field takes its default, and a state this app does not
 * know becomes [RunState.Unknown] instead of failing the whole list.
 */

/** Where a run is. [Unknown] is any state a newer gateway may add. */
enum class RunState(val wire: String) {
    Filing("filing"),
    NeedsInput("needs_input"),
    Working("working"),
    Checking("checking"),
    Building("building"),
    Ready("ready"),
    Promoting("promoting"),
    Promoted("promoted"),
    Failed("failed"),
    Abandoned("abandoned"),
    RolledBack("rolled_back"),
    Unknown("");

    /** The gateway is doing something and will report again without the person. */
    val inProgress: Boolean get() = this in setOf(Filing, Working, Checking, Building, Promoting)

    /** Nothing more will happen to this run unless the person acts (retry, roll back). */
    val closed: Boolean get() = this in setOf(Promoted, Failed, Abandoned, RolledBack)

    companion object {
        fun fromWire(value: String?): RunState = entries.firstOrNull { it != Unknown && it.wire == value } ?: Unknown
    }
}

enum class BuildTarget(val wire: String, val label: String) {
    App("app", "App"),
    Gateway("gateway", "Gateway");

    companion object {
        fun fromWire(value: String?): BuildTarget? = entries.firstOrNull { it.wire == value }
    }
}

/** What the server will accept for a run now (§2 `actions`). */
object RunAction {
    const val ANSWER = "answer"
    const val ABANDON = "abandon"
    const val RETRY = "retry"
    const val PROMOTE = "promote"
    const val ROLLBACK = "rollback"
}

@Serializable
data class RunOrigin(
    @SerialName("session_id") val sessionId: String? = null,
    @SerialName("session_title") val sessionTitle: String? = null,
    val platform: String? = null,
    @SerialName("project_name") val projectName: String? = null,
)

@Serializable
data class ApkInfo(val sha256: String = "", val size: Long = 0, @SerialName("package") val packageName: String = "")

@Serializable
data class GatewayInfo(val url: String? = null, @SerialName("api_port") val apiPort: Int? = null, val healthy: Boolean? = null)

/**
 * What happened when the gateway installed and started a build on the owner's test device before
 * offering it (protocol §2, `build.device_check`). Absent on builds from an older gateway, which
 * reads as "not tried". "Not tried" is never worded as a pass.
 */
@Serializable
data class DeviceCheck(
    val state: String = STATE_NOT_TRIED,
    val seen: String = "",
    val device: String = "",
    val android: String = "",
    val screenshot: String = "",
    val reason: String = "",
    val fix: String = "",
    /** When the check ran, seconds since 1970. Absent or zero (older gateways) means unknown. */
    val at: Double? = null,
    /** How long the check took. Absent or zero (older gateways) means unknown. */
    val seconds: Double? = null,
) {
    val passed: Boolean get() = state == STATE_PASSED
    val failed: Boolean get() = state == STATE_FAILED
    val hasScreenshot: Boolean get() = screenshot.isNotBlank()

    /** One plain sentence for the run's card and the promote dialog. */
    val line: String get() {
        val where = device.ifBlank { "the test device" } + if (android.isBlank()) "" else " (Android $android)"
        return when {
            passed -> "Opened on $where: ${SEEN[seen] ?: "a screen that was not recognised"}."
            failed -> "Did not open on $where: ${reason.ifBlank { "no reason recorded" }}."
            else -> notTried(reason)
        }
    }

    companion object {
        const val STATE_PASSED = "passed"
        const val STATE_FAILED = "failed"
        const val STATE_NOT_TRIED = "not_tried"
        private val SEEN = mapOf("connected" to "connected", "first_run" to "the first-run screen", "main" to "the main screen")
        fun notTried(reason: String?): String = "Not tried on a device: ${reason?.trim()?.ifEmpty { null } ?: "no test device is set"}."
        /** The sentence for a build's check, which may be absent. */
        fun lineOf(check: DeviceCheck?): String = check?.line ?: notTried(null)

        /**
         * "Checked 11:01, took 22 s." for the improvement's page: only the parts that are known, and
         * null when neither is. The day is added when the check did not run today.
         */
        fun timingOf(
            check: DeviceCheck?,
            now: Long = System.currentTimeMillis(),
            zone: java.time.ZoneId = java.time.ZoneId.systemDefault(),
        ): String? {
            val at = check?.at?.takeIf { it > 0 }?.let { java.time.Instant.ofEpochMilli((it * 1000).toLong()).atZone(zone) }
            val took = check?.seconds?.takeIf { it > 0 }?.let { durationOf(it) }
            val checked = at?.let {
                val today = java.time.Instant.ofEpochMilli(now).atZone(zone).toLocalDate()
                val pattern = if (it.toLocalDate() == today) "HH:mm" else "d MMM, HH:mm"
                "Checked " + it.format(java.time.format.DateTimeFormatter.ofPattern(pattern, java.util.Locale.getDefault()))
            }
            return when {
                checked != null && took != null -> "$checked, took $took."
                checked != null -> "$checked."
                took != null -> "Took $took."
                else -> null
            }
        }

        private fun durationOf(seconds: Double): String {
            val whole = kotlin.math.round(seconds).toLong().coerceAtLeast(1)
            if (whole < 60) return "$whole s"
            val minutes = whole / 60
            val rest = whole % 60
            return if (rest == 0L) "$minutes min" else "$minutes min $rest s"
        }
    }
}

@Serializable
data class Build(
    val id: String = "",
    @SerialName("target") val targetWire: String? = null,
    val channel: String? = null,
    val version: String = "",
    val tag: String? = null,
    val commit: String? = null,
    val notes: String? = null,
    @SerialName("created_at") val createdAt: Double? = null,
    val apk: ApkInfo? = null,
    val gateway: GatewayInfo? = null,
    @SerialName("device_check") val deviceCheck: DeviceCheck? = null,
) {
    val target: BuildTarget? get() = BuildTarget.fromWire(targetWire)
    /** An app build this phone can download and install. */
    val installable: Boolean get() = apk != null && apk.packageName.isNotBlank() && id.isNotBlank()
    val shortCommit: String? get() = commit?.take(7)?.takeIf { it.isNotBlank() }
}

@Serializable
data class RunError(
    val phase: String? = null,
    val summary: String = "",
    @SerialName("log_tail") val logTail: String? = null,
    /** The log's own line that says why, and what to do next (§2; absent on older gateways). */
    val reason: String? = null,
    val next: String? = null,
) {
    /** The reason, when the gateway found one that says more than the summary. */
    val plainReason: String? get() = reason?.trim()?.takeIf { it.isNotEmpty() && it != summary.trim() }
    companion object {
        const val PHASE_PROMOTING = "promoting"
        const val PHASE_INTERRUPTED = "interrupted"
    }
}

@Serializable
data class QuestionOption(val id: String = "", val label: String = "")

@Serializable
data class RunQuestion(val text: String = "", val options: List<QuestionOption> = emptyList())

@Serializable
data class Run(
    val id: String = "",
    @SerialName("created_at") val createdAt: Double = 0.0,
    @SerialName("updated_at") val updatedAt: Double = 0.0,
    @SerialName("state") val stateWire: String = "",
    @SerialName("target") val targetWire: String? = null,
    val kind: String? = null,
    val title: String = "",
    val request: String = "",
    @SerialName("bead_id") val beadId: String? = null,
    val origin: RunOrigin? = null,
    @SerialName("phase_text") val phaseText: String? = null,
    val attempt: Int = 1,
    val build: Build? = null,
    val error: RunError? = null,
    val question: RunQuestion? = null,
    val actions: List<String> = emptyList(),
) {
    val state: RunState get() = RunState.fromWire(stateWire)
    val target: BuildTarget? get() = BuildTarget.fromWire(targetWire)
    fun can(action: String): Boolean = action in actions

    /** A promote that failed (§8): the dev build is still there and can be promoted again. */
    val promoteFailed: Boolean get() = state == RunState.Failed && error?.phase == RunError.PHASE_PROMOTING
    /** Cut off by a gateway restart (§8). */
    val interrupted: Boolean get() = state == RunState.Failed && error?.phase == RunError.PHASE_INTERRUPTED

    /** The title, or the request without its mention while the gateway is still naming it. */
    val displayTitle: String
        get() = title.trim().ifBlank {
            (SelfBuildTag.parse(request)?.body ?: request).lineSequence().firstOrNull { it.isNotBlank() }?.trim()?.take(80).orEmpty()
        }.ifBlank { "Improvement" }
}

@Serializable
data class Channel(val current: Build? = null, val previous: Build? = null) {
    /** The build a rollback returns to; null when there is none, or when it is what already runs. */
    val rollbackTo: Build?
        get() = previous?.takeIf { p -> current != null && p.id != current.id && (p.version.isBlank() || p.version != current.version) }
}

@Serializable
data class ChannelPair(val dev: Channel = Channel(), val stable: Channel = Channel())

@Serializable
data class Channels(val app: ChannelPair = ChannelPair(), val gateway: ChannelPair = ChannelPair()) {
    fun of(target: BuildTarget): ChannelPair = if (target == BuildTarget.App) app else gateway
}

/** The body of `selfbuild.list` and `GET /api/selfbuild/runs`. */
data class RunList(val runs: List<Run>, val channels: Channels?, val enabled: Boolean = true)

object SelfBuildWire {
    const val EVENT = "selfbuild.run"
    const val CHANNEL_DEV = "dev"
    const val CHANNEL_STABLE = "stable"

    fun run(element: JsonElement?): Run? {
        val o = element.obj ?: return null
        return runCatching { HermesJson.decodeFromJsonElement(Run.serializer(), o) }.getOrNull()?.takeIf { it.id.isNotBlank() }
    }

    fun channels(element: JsonElement?): Channels? {
        val o = element.obj ?: return null
        return runCatching { HermesJson.decodeFromJsonElement(Channels.serializer(), o) }.getOrNull()
    }

    fun list(element: JsonElement?): RunList {
        val o = element.obj ?: JsonObject(emptyMap())
        val enabled = (o["enabled"] as? kotlinx.serialization.json.JsonPrimitive)?.content?.lowercase() != "false"
        return RunList(o.arrAt("runs")?.mapNotNull(::run).orEmpty(), channels(o["channels"]), enabled)
    }
}
