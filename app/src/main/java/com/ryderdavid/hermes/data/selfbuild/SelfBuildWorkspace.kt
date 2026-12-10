package com.ryderdavid.hermes.data.selfbuild

import com.ryderdavid.hermes.core.network.DashboardApi
import com.ryderdavid.hermes.core.network.GatewaySocket
import com.ryderdavid.hermes.core.network.RpcException
import com.ryderdavid.hermes.core.network.SocketState
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.emptyFlow
import kotlinx.coroutines.flow.flow
import kotlinx.serialization.json.JsonObject

/**
 * The repository for one workspace. It is the app-wide listener for `selfbuild.run`: it reads
 * the shared socket's events for every session, beside the per-chat transports, which keep
 * dropping events of chats they do not own. Without a socket it lists over REST.
 */
fun selfBuildRepository(scope: CoroutineScope, socket: GatewaySocket?, dashboard: DashboardApi, connectionId: String): SelfBuildRepository =
    SelfBuildRepository(
        scope = scope,
        backend = object : SelfBuildBackend {
            override val hasSocket: Boolean get() = socket != null
            override val socketReady: Boolean get() = socket?.state?.value == SocketState.Ready
            // Self-build belongs to the owner, not to a profile: no profile scoping.
            override suspend fun rpc(method: String, params: JsonObject) =
                (socket ?: throw RpcException(-1, "Not connected to the gateway", "transport_closed")).call(method, params, scoped = false)
            override suspend fun restList(limit: Int) = dashboard.request("GET", "selfbuild/runs", mapOf("limit" to limit), scoped = false)
        },
        events = socket?.events ?: emptyFlow(),
        // Each time the socket becomes ready: the first connect and every reconnect.
        socketReady = socket?.state?.let { state ->
            flow {
                var wasReady = false
                state.collect { now ->
                    val ready = now == SocketState.Ready
                    if (ready && !wasReady) emit(Unit)
                    wasReady = ready
                }
            }
        } ?: emptyFlow(),
        store = SelfBuildStores.installed,
        connectionId = connectionId,
    )
