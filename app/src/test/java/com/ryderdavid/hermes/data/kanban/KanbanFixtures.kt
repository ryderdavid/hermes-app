package com.ryderdavid.hermes.data.kanban

import com.ryderdavid.hermes.core.model.Connection
import com.ryderdavid.hermes.core.model.ConnectionSecrets
import com.ryderdavid.hermes.core.model.ResolvedConnection
import com.ryderdavid.hermes.core.network.DashboardApi
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer

/**
 * Real replies captured from a stock Hermes v1.0.3 gateway (board `ext-trial`, 2026-12-13), with
 * local paths and names replaced. `board.json` has a running card (`t_c78504ba`, run 4), a blocked
 * one and two done; `task-after-stop.json` is that card after `POST /runs/4/terminate`.
 */
object KanbanFixtures {
    fun text(name: String): String =
        requireNotNull(javaClass.classLoader?.getResourceAsStream("kanban/$name")) { "missing fixture $name" }.bufferedReader().readText()

    fun json(name: String) = MockResponse().setHeader("Content-Type", "application/json").setBody(text(name))

    /** A dashboard behind a proxy that adds auth, so requests go straight to [server]. */
    fun dashboard(server: MockWebServer) = DashboardApi(
        ResolvedConnection(Connection(id = "c", label = "c", host = "localhost", dashboardProxied = true), ConnectionSecrets()),
        baseOverride = server.url("/").toString().trimEnd('/'),
    )
}
