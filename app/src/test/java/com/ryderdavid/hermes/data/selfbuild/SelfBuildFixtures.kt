package com.ryderdavid.hermes.data.selfbuild

internal const val DEV_PKG = "com.ryderdavid.hermes_you.compose.dev"

internal fun run(
    id: String,
    state: String,
    created: Double = 100.0,
    updated: Double = created,
    attempt: Int = 1,
    session: String? = "ws-1",
    request: String = "@Hermes fix it",
    title: String = "Fix it",
    target: String? = "app",
    build: Build? = null,
    error: RunError? = null,
    question: RunQuestion? = null,
    actions: List<String> = emptyList(),
    phase: String? = null,
    bead: String? = "hc-1",
) = Run(
    id = id, createdAt = created, updatedAt = updated, stateWire = state, targetWire = target, title = title, request = request,
    beadId = bead, origin = session?.let { RunOrigin(sessionId = it) }, phaseText = phase, attempt = attempt, build = build,
    error = error, question = question, actions = actions,
)

internal fun appBuild(id: String = "app-dev-0007", version: String = "3.0.0-compose.16-dev.7", pkg: String = DEV_PKG, sha: String = "ab", channel: String = "dev") =
    Build(id = id, targetWire = "app", channel = channel, version = version, notes = "- The list keeps its rows.\n- Tested.", apk = ApkInfo(sha, 10, pkg))

internal fun gatewayBuild(id: String = "gateway-dev-0003", version: String = "0.14.3-dev.3") =
    Build(id = id, targetWire = "gateway", channel = "dev", version = version, gateway = GatewayInfo("https://host:9121", 8652, true))
