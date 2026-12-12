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

/** What an app said about its own build (§11). */
@Serializable
data class ClientBuild(
    val channel: String = "main",
    val version: String? = null,
    @SerialName("dev_build") val devBuild: Int? = null,
    @SerialName("dev_bead") val devBead: String? = null,
    @SerialName("dev_commit") val devCommit: String? = null,
) {
    val isDev: Boolean get() = channel == SelfBuildWire.CHANNEL_DEV
}

/** A fix this one was built on (§12): it was in the dev build the request was sent from. */
@Serializable
data class BuiltOn(
    @SerialName("run_id") val runId: String = "",
    @SerialName("bead_id") val beadId: String? = null,
    val title: String = "",
) {
    /** The title, or the bead when the fix has no title yet. */
    val name: String get() = title.trim().ifBlank { beadId.orEmpty() }.ifBlank { "another fix" }
}

/** Where a request came from (§11): the gateway the owner was talking to and the app that sent it. */
@Serializable
data class RunSource(val gateway: String? = null, val app: ClientBuild? = null) {
    val fromDevGateway: Boolean get() = gateway == SelfBuildWire.ROLE_DEV

    /** "Sent from dev build 14 on the dev gateway", for the improvement's page; null when nothing is known. */
    val line: String? get() {
        val where = when (gateway) { SelfBuildWire.ROLE_DEV -> "the dev gateway"; "main" -> "the main gateway"; else -> return null }
        val from = when {
            app == null -> null
            app.isDev -> if (app.devBuild != null) "dev build ${app.devBuild}" else "a dev build"
            else -> "the main app"
        }
        return if (from == null) "Sent on $where" else "Sent from $from on $where"
    }
}

@Serializable
data class ApkInfo(
    val sha256: String = "",
    val size: Long = 0,
    @SerialName("package") val packageName: String = "",
    /** The APK's Android version code (§2). Absent on builds made before 2026-12-12. */
    @SerialName("version_code") val versionCode: Long? = null,
)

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
    /** A change to both halves: the other half's build (§2 `build.also`). */
    val also: List<Build> = emptyList(),
) {
    val target: BuildTarget? get() = BuildTarget.fromWire(targetWire)
    /** An app build this phone can download and install. */
    val installable: Boolean get() = apk != null && apk.packageName.isNotBlank() && id.isNotBlank()
    val shortCommit: String? get() = commit?.take(7)?.takeIf { it.isNotBlank() }
}

/**
 * How far a fix has got (§2 `progress`): what the test device did with its builds, and whether it
 * is on main and as which release. Absent on an older gateway; [Run.marksSource] then builds the
 * same two marks from the run's state and its build.
 */
@Serializable
data class Progress(val device: ProgressDevice? = null, val main: ProgressMain = ProgressMain())

/** The latest device check of the run that was really tried, and which build it came from. */
@Serializable
data class ProgressDevice(
    val state: String = DeviceCheck.STATE_NOT_TRIED,
    val seen: String = "",
    val device: String = "",
    val android: String = "",
    val reason: String = "",
    val from: String = FROM_DEV,
) {
    /** The same result as a [DeviceCheck], for the sentence and the colours it already has. */
    val check: DeviceCheck get() = DeviceCheck(state = state, seen = seen, device = device, android = android, reason = reason)

    companion object {
        const val FROM_DEV = "dev"
        const val FROM_RELEASE = "release"
    }
}

@Serializable
data class ProgressMain(
    val state: String = STATE_TODO,
    val version: String? = null,
    @SerialName("version_code") val versionCode: Long? = null,
    val tag: String? = null,
    val at: Double? = null,
    /** How many fixes the release carried; 1 or absent means this fix alone. */
    val with: Int? = null,
) {
    companion object {
        const val STATE_TODO = "todo"
        const val STATE_DOING = "doing"
        const val STATE_DONE = "done"
        const val STATE_FAILED = "failed"
    }
}

@Serializable
data class RunError(
    val phase: String? = null,
    val summary: String = "",
    @SerialName("log_tail") val logTail: String? = null,
    /** The log's own line that says why, and what to do next (§2; absent on older gateways). */
    val reason: String? = null,
    val next: String? = null,
    /** Nothing was changed and the dev build is still ready (§2): a held deploy, or a fix left out of a release. */
    val held: Boolean = false,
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

/** An epic worked as one run (OpenSpec `selfbuild-all-work`, mock): how many of its beads are done. */
@Serializable
data class RunEpic(val id: String = "", val title: String = "", val done: Int = 0, val total: Int = 0)

/** One bead of an epic run. [stateWire] is `waiting`, `working`, `done`, `asked` or `left_out`. */
@Serializable
data class EpicBead(val id: String = "", val title: String = "", @SerialName("state") val stateWire: String = "")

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
    val progress: Progress? = null,
    /** Where the request came from (§11). Absent on runs filed before 2026-12-11 and from older gateways. */
    val source: RunSource? = null,
    /** The waiting fixes this one was built on when it was filed (§12). Empty: an ordinary fix. */
    @SerialName("built_on") val builtOn: List<BuiltOn> = emptyList(),
    /**
     * The fixes of [builtOn] that are not on main now (§13). While there is one the run has no
     * `promote`: it goes to main with them (Release together) or after them.
     */
    @SerialName("waits_for") val waitsFor: List<BuiltOn> = emptyList(),
    /** Only from a dev gateway (§10): what this run offers on the main gateway and not here. */
    @SerialName("main_actions") val mainActions: List<String> = emptyList(),
    /** How the work arrived: `submit` or `epic`. Absent: a request. */
    val entry: String? = null,
    /** Only on an epic run. */
    val epic: RunEpic? = null,
    val beads: List<EpicBead> = emptyList(),
) {
    val state: RunState get() = RunState.fromWire(stateWire)
    val target: BuildTarget? get() = BuildTarget.fromWire(targetWire)
    fun can(action: String): Boolean = action in actions
    /** The gateway that answered does not do [action]; the main gateway does (§10). */
    fun onMainOnly(action: String): Boolean = action !in actions && action in mainActions

    /** A promote that failed (§8): the dev build is still there and can be promoted again. */
    val promoteFailed: Boolean get() = state == RunState.Failed && error?.phase == RunError.PHASE_PROMOTING
    /** Cut off by a gateway restart (§8). */
    val interrupted: Boolean get() = state == RunState.Failed && error?.phase == RunError.PHASE_INTERRUPTED

    /**
     * The two marks the gateway knows. From `progress` when the gateway sends it; from the run's
     * state and its build otherwise (an older gateway), which is what the page showed before.
     */
    val marksSource: Progress
        get() = progress ?: Progress(
            device = build?.let { b -> (b.deviceCheck ?: DeviceCheck()).let { ProgressDevice(it.state, it.seen, it.device, it.android, it.reason, if (b.channel == SelfBuildWire.CHANNEL_STABLE) ProgressDevice.FROM_RELEASE else ProgressDevice.FROM_DEV) } },
            main = when {
                state == RunState.Promoted -> ProgressMain(ProgressMain.STATE_DONE, build?.version?.ifBlank { null }, build?.apk?.versionCode, build?.tag, build?.createdAt)
                state == RunState.Promoting -> ProgressMain(ProgressMain.STATE_DOING)
                promoteFailed -> ProgressMain(ProgressMain.STATE_FAILED)
                else -> ProgressMain()
            },
        )

    /** True when the fix changes the app, alone or with the gateway: its third mark is "This phone". */
    val hasAppHalf: Boolean
        get() = target == BuildTarget.App || build?.let { b -> (listOf(b) + b.also).any { it.target == BuildTarget.App } } == true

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
data class RunList(
    val runs: List<Run>,
    val channels: Channels?,
    val enabled: Boolean = true,
    /** What the owner can do with the list as a whole (§4). Empty from a gateway that sends none. */
    val actions: List<String> = emptyList(),
    /** Which gateway answered (§10): "dev", or null for the main gateway and any older one. */
    val gatewayRole: String? = null,
) {
    /** A dev gateway: it shows the main gateway's runs and hands requests to it; it releases nothing. */
    val fromDevGateway: Boolean get() = gatewayRole == SelfBuildWire.ROLE_DEV
}

object SelfBuildWire {
    const val EVENT = "selfbuild.run"
    /** A list action (§4): the gateway can release several ready fixes as one release. */
    const val ACTION_PROMOTE_ALL = "promote_all"
    /** The list's action that says `selfbuild.dev_gateway` has an address to give (§4, §15). */
    const val ACTION_DEV_GATEWAY = "dev_gateway"
    const val CHANNEL_DEV = "dev"
    const val CHANNEL_STABLE = "stable"
    /** `gateway.role` of the list (§10). */
    const val ROLE_DEV = "dev"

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
        val actions = o.arrAt("actions")?.mapNotNull { (it as? kotlinx.serialization.json.JsonPrimitive)?.takeIf { p -> p.isString }?.content }.orEmpty()
        val role = (o["gateway"].obj?.get("role") as? kotlinx.serialization.json.JsonPrimitive)?.takeIf { it.isString }?.content
        return RunList(o.arrAt("runs")?.mapNotNull(::run).orEmpty(), channels(o["channels"]), enabled, actions, role)
    }
}
