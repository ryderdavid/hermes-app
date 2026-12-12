package com.ryderdavid.hermes.data.selfbuild

import com.ryderdavid.hermes.core.json.HermesJson
import com.ryderdavid.hermes.core.json.obj
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.JsonElement

/*
 * The release status object (docs/self-build-protocol.md §9): what is live, what is released and
 * what is waiting, for the gateway and the app. Read leniently, like the run objects: unknown
 * keys are ignored and a missing field takes its default. `hermes release status` prints the
 * same object, so this page and a terminal cannot disagree.
 */

@Serializable
data class ReleaseCommit(val commit: String = "", val short: String = "", val at: Long = 0, val subject: String = "")

@Serializable
data class ReleaseLive(
    val commit: String = "",
    val short: String = "",
    val tags: List<String> = emptyList(),
    val subject: String = "",
    @SerialName("deployed_at") val deployedAt: Long? = null,
)

@Serializable
data class ReleaseGateway(
    val branch: String = "",
    val live: ReleaseLive? = null,
    val waiting: List<ReleaseCommit> = emptyList(),
    @SerialName("waiting_count") val waitingCount: Int = 0,
    val problem: String? = null,
)

@Serializable
data class ReleaseAppRelease(val version: String = "", val tag: String = "", val short: String = "", val at: Long? = null)

@Serializable
data class ReleaseDevBuild(val version: String? = null, val commit: String? = null)

@Serializable
data class ReleaseApp(
    val branch: String = "",
    @SerialName("latest_release") val latestRelease: ReleaseAppRelease? = null,
    val waiting: List<ReleaseCommit> = emptyList(),
    @SerialName("waiting_count") val waitingCount: Int = 0,
    @SerialName("dev_build") val devBuild: ReleaseDevBuild? = null,
    @SerialName("runner_knows") val runnerKnows: Boolean? = null,
    val problem: String? = null,
)

@Serializable
data class ReleaseBranchRun(val id: String = "", val state: String = "")

@Serializable
data class ReleaseBranch(
    val branch: String = "",
    val short: String = "",
    val at: Long = 0,
    val subject: String = "",
    val ahead: Int? = null,
    val halves: List<String> = emptyList(),
    val pushed: String = "",
    val run: ReleaseBranchRun? = null,
)

@Serializable
data class ReleaseNotMerged(val count: Int = 0, val shown: Int = 0, val branches: List<ReleaseBranch> = emptyList())

@Serializable
data class ReleaseHealth(
    val gateway: String = "unknown",
    val dashboard: String = "unknown",
    @SerialName("dev_gateway") val devGateway: String = "unknown",
    /** The readiness check: "ok", or what a build is missing on the gateway's machine. */
    @SerialName("build_ready") val buildReady: String = "unknown",
)

@Serializable
data class ReleaseMainCheckout(val path: String = "", val branch: String? = null, val expected: String = "", val dirty: Int = 0, val ok: Boolean = true)

@Serializable
data class ReleaseCutOff(@SerialName("session_id") val sessionId: String = "", val at: Double? = null, val reason: String? = null)

@Serializable
data class ReleaseDeployWaiting(val sha: String? = null, val since: Double? = null)

@Serializable
data class ReleasePaused(val since: Double? = null, val reason: String? = null)

/** A release command started from a client (§9). [text] is its last line of output. */
@Serializable
data class ReleaseAction(
    val id: String = "",
    val kind: String = "",
    val state: String = "",
    val text: String = "",
    @SerialName("started_at") val startedAt: Double? = null,
    @SerialName("when_idle") val whenIdle: Boolean = false,
) {
    val running: Boolean get() = state == STATE_RUNNING
    /** Nothing was changed because Hermes was working: the offer is "when idle". */
    val held: Boolean get() = state == STATE_HELD
    val failed: Boolean get() = state == STATE_FAILED

    companion object {
        const val STATE_RUNNING = "running"
        const val STATE_HELD = "held"
        const val STATE_FAILED = "failed"
        const val DEPLOY_GATEWAY = "deploy_gateway"
        const val ROLLBACK_GATEWAY = "rollback_gateway"
        const val RELEASE_APP = "release_app"
        const val ROLLBACK_APP = "rollback_app"
        const val LAND = "land"
        const val RECORD = "record"
        const val RESTART_DASHBOARD = "restart_dashboard"
        const val START_DEV_GATEWAY = "start_dev_gateway"
    }
}

/**
 * Whether one half of dev is main plus the fixes that wait (§14). [text] says it in a line;
 * [settings] are names only. [truedUp] is null when it cannot be told (nothing installed yet).
 */
@Serializable
data class ReleaseDevHalf(
    @SerialName("trued_up") val truedUp: Boolean? = null,
    val text: String = "",
    val commit: String? = null,
    val commits: Int = 0,
    val settings: List<String> = emptyList(),
    val version: String? = null,
) {
    val behind: Boolean get() = truedUp == false
}

/** The dev gateway and the dev app against main (§14). Absent from an older gateway. */
@Serializable
data class ReleaseDev(
    val gateway: ReleaseDevHalf = ReleaseDevHalf(),
    val app: ReleaseDevHalf = ReleaseDevHalf(),
) {
    val behind: Boolean get() = gateway.behind || app.behind
}

@Serializable
data class ReleaseStatus(
    @SerialName("generated_at") val generatedAt: Double = 0.0,
    val headline: String = "",
    val enabled: Boolean = true,
    val gateway: ReleaseGateway = ReleaseGateway(),
    val app: ReleaseApp = ReleaseApp(),
    @SerialName("not_merged") val notMerged: ReleaseNotMerged = ReleaseNotMerged(),
    val health: ReleaseHealth = ReleaseHealth(),
    /** Whether dev is trued up with main (§14); null from a gateway that does not say. */
    val dev: ReleaseDev? = null,
    @SerialName("main_checkout") val mainCheckout: ReleaseMainCheckout = ReleaseMainCheckout(),
    @SerialName("cut_off") val cutOff: List<ReleaseCutOff> = emptyList(),
    @SerialName("deploy_waiting") val deployWaiting: ReleaseDeployWaiting? = null,
    val paused: ReleasePaused? = null,
    val actions: List<ReleaseAction> = emptyList(),
) {
    /** The command that is running now, if any: one runs at a time. */
    val runningAction: ReleaseAction? get() = actions.firstOrNull { it.running }

    /** The newest command, when it ended without doing its work: shown until the next one starts. */
    val lastTrouble: ReleaseAction? get() = actions.firstOrNull()?.takeIf { it.held || it.failed }

    /**
     * True for the project whose folder is the self-build repository: the folder is matched, not
     * the name, and a trailing slash does not matter.
     */
    fun isFor(projectFolder: String?): Boolean {
        val mine = mainCheckout.path.trimEnd('/')
        return mine.isNotEmpty() && projectFolder?.trimEnd('/') == mine
    }

    /** What Home says when something here waits for the person; null when nothing does. */
    fun needsYou(readyRuns: Int, withCutOff: Boolean = true): String? {
        val parts = buildList {
            if (health.dashboard != OK && health.dashboard != UNKNOWN) add("the dashboard is down")
            if (health.gateway != OK && health.gateway != UNKNOWN) add("the gateway is down")
            lastTrouble?.let { add(if (it.held) "a deploy is waiting for you" else "a release command failed") }
            if (withCutOff && cutOff.isNotEmpty()) add(if (cutOff.size == 1) "1 chat was cut off by a restart" else "${cutOff.size} chats were cut off by a restart")
            if (readyRuns > 0) add(if (readyRuns == 1) "1 improvement is ready to promote" else "$readyRuns improvements are ready to promote")
            if (gateway.waitingCount > 0) add(countOf(gateway.waitingCount, "change") + " waiting for a deploy")
            if (app.waitingCount > 0) add(countOf(app.waitingCount, "change") + " waiting for an app release")
        }
        return parts.takeIf { it.isNotEmpty() }?.joinToString(", ")?.replaceFirstChar { it.uppercase() }
    }

    companion object {
        const val OK = "ok"
        const val UNKNOWN = "unknown"
        fun countOf(n: Int, noun: String): String = if (n == 1) "1 $noun" else "$n ${noun}s"
    }
}

object ReleaseWire {
    fun status(element: JsonElement?): ReleaseStatus? {
        val o = element.obj ?: return null
        return runCatching { HermesJson.decodeFromJsonElement(ReleaseStatus.serializer(), o) }.getOrNull()?.takeIf { it.generatedAt > 0 }
    }

    fun action(element: JsonElement?): ReleaseAction? {
        val o = element.obj?.get("action").obj ?: return null
        return runCatching { HermesJson.decodeFromJsonElement(ReleaseAction.serializer(), o) }.getOrNull()?.takeIf { it.id.isNotBlank() }
    }
}
