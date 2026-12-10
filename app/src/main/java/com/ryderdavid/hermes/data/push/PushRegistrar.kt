package com.ryderdavid.hermes.data.push

import com.ryderdavid.hermes.core.network.HttpException
import com.ryderdavid.hermes.core.network.friendlyMessage
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

/** What the registrar remembers on this phone. Not a setting, so not in backups. */
interface PushStore {
    /** A random id made once per install; never a hardware id. */
    suspend fun deviceId(): String

    /** Servers this phone is registered with: connection id -> when it last registered (ms). */
    suspend fun registered(): Map<String, Long>
    suspend fun setRegistered(connectionId: String, atMs: Long?)
}

class MemoryPushStore(private val id: String = "device-0001") : PushStore {
    private val map = linkedMapOf<String, Long>()
    override suspend fun deviceId(): String = id
    override suspend fun registered(): Map<String, Long> = map.toMap()
    override suspend fun setRegistered(connectionId: String, atMs: Long?) {
        if (atMs == null) map.remove(connectionId) else map[connectionId] = atMs
    }
}

/** A push extension as the registrar uses it; the app wraps a `PushProvider` with its context. */
interface PushSource {
    val id: String
    val projectId: String?
    suspend fun enable(): String
    suspend fun disable()
}

sealed interface PushOutcome {
    data object Registered : PushOutcome

    /** The gateway said no (409, 400): its own sentence. */
    data class Refused(val message: String) : PushOutcome

    /** Could not be done now (no network, no Google Play services). */
    data class Failed(val message: String) : PushOutcome
}

/**
 * Registers this phone with the gateways that should wake it, and takes it off again
 * (docs/push-protocol.md §2, §3). All state is in [store], so any process can carry on.
 */
class PushRegistrar(
    private val source: PushSource?,
    private val gateway: PushGateway,
    private val store: PushStore,
    private val app: String,
    private val deviceName: String,
    private val now: () -> Long = System::currentTimeMillis,
) {
    private val lock = Mutex()

    /** Turns delivery on for [connectionId]: gets a token and gives it to that gateway. */
    suspend fun enable(connectionId: String): PushOutcome = lock.withLock {
        val source = source ?: return PushOutcome.Failed("This build has no Firebase support.")
        val token = try {
            source.enable()
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            return PushOutcome.Failed("Firebase gave no token: ${e.message ?: "unknown error"}")
        }
        put(source, connectionId, token)
    }

    /** Firebase replaced the token: every registered gateway gets the new one. */
    suspend fun onNewToken(token: String): Map<String, PushOutcome> = lock.withLock {
        val source = source ?: return emptyMap()
        store.registered().keys.associateWith { put(source, it, token) }
    }

    /** The daily refresh: registers again where the last time is [olderThanMs] ago or more. */
    suspend fun refresh(olderThanMs: Long = DAY_MS): Map<String, PushOutcome> = lock.withLock {
        val source = source ?: return emptyMap()
        val due = store.registered().filterValues { now() - it >= olderThanMs }.keys
        if (due.isEmpty()) return emptyMap()
        val token = try {
            source.enable()
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            return due.associateWith { PushOutcome.Failed("Firebase gave no token: ${e.message ?: "unknown error"}") }
        }
        due.associateWith { put(source, it, token) }
    }

    /**
     * Turns delivery off everywhere. A gateway that cannot be reached now is forgotten anyway:
     * the token is dropped on this phone, so Google reports it unregistered and the gateway
     * removes it on its next send (§4).
     */
    suspend fun disable() = lock.withLock {
        val deviceId = store.deviceId()
        for (connectionId in store.registered().keys) {
            try {
                gateway.unregister(connectionId, deviceId)
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
            }
            store.setRegistered(connectionId, null)
        }
        try {
            source?.disable()
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
        }
    }

    /** The servers a "sync now" message is for: every one this phone registered with. */
    suspend fun targets(): Set<String> = store.registered().keys

    private suspend fun put(source: PushSource, connectionId: String, token: String): PushOutcome = try {
        gateway.register(connectionId, store.deviceId(), PushRegistration(source.id, token, app, deviceName, source.projectId))
        store.setRegistered(connectionId, now())
        PushOutcome.Registered
    } catch (e: CancellationException) {
        throw e
    } catch (e: HttpException) {
        if (e.code == 409 || e.code == 400) {
            // Refused for good: stop counting on this gateway.
            store.setRegistered(connectionId, null)
            PushOutcome.Refused(e.message?.takeIf { it.isNotBlank() } ?: "The gateway refused this phone (HTTP ${e.code}).")
        } else PushOutcome.Failed(e.friendlyMessage())
    } catch (e: Exception) {
        PushOutcome.Failed(e.friendlyMessage())
    }

    companion object {
        const val DAY_MS = 24 * 60 * 60 * 1000L
    }
}
