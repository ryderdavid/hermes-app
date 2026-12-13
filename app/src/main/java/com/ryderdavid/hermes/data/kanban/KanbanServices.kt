package com.ryderdavid.hermes.data.kanban

import com.ryderdavid.hermes.data.workspace.Workspace

/** A workspace's Kanban clients: the plugin's REST, the optional beads bridge and the live events stream, all on the dashboard origin. */
class KanbanServices(val source: KanbanSource, val beads: BeadsSource, val events: (board: String, since: Long?) -> kotlinx.coroutines.flow.Flow<KanbanLive>) {
    companion object {
        fun of(workspace: Workspace): KanbanServices {
            val dashboard = workspace.dashboard
            val stream = KanbanEvents.forDashboard(dashboard, workspace.connection.dashboardBaseUrl)
            return KanbanServices(KanbanClient(dashboard), BeadsBridgeClient(dashboard.requester()), stream::stream)
        }
    }
}
