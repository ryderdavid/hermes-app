package com.ryderdavid.hermes.data.push

import android.content.Context
import android.os.Build
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.NetworkType
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import com.ryderdavid.hermes.AppContainer
import com.ryderdavid.hermes.HermesApplication
import com.ryderdavid.hermes.core.network.DashboardApi
import com.ryderdavid.hermes.core.network.friendlyMessage
import com.ryderdavid.hermes.data.prefs.ClientPreferences
import com.ryderdavid.hermes.push.PushHost
import com.ryderdavid.hermes.push.PushProvider
import com.ryderdavid.hermes.push.PushProviders
import com.ryderdavid.hermes.service.StayConnectedService
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.util.concurrent.TimeUnit

/**
 * "Deliver updates": keeps what runs in step with the setting. Stay connected is a foreground
 * service holding the workspace socket; Firebase is the optional extension, found through
 * [PushProviders] so this app never names a Firebase class.
 */
class PushController(private val context: Context, private val container: AppContainer) : PushHost {
    private val prefs = ClientPreferences(context)
    private val provider: PushProvider? = PushProviders.discover(context)
    val store: PushStore = DataStorePushStore(prefs)

    /** Whether this build carries a push extension that can work for this app's package. */
    val extensionAvailable: Boolean = provider?.isAvailable(context) == true

    /** Pairings with each server's mobile connector (install key sealed by the Keystore). */
    private val pairings: PairingStore = DataStorePairingStore(prefs)

    /** Stock Hermes: pair through the gateway's mobile connector, register with the push relay. */
    private val gateway = RelayPushGateway(
        dashboard = { id -> container.connections.resolve(id)?.let(::DashboardApi) },
        connection = { id -> container.connections.get(id) },
        store = pairings,
    )
    private val chatPushes = com.ryderdavid.hermes.service.ChatPushNotifier(context)
    val registrar = PushRegistrar(
        source = provider?.takeIf { extensionAvailable }?.let { p ->
            object : PushSource {
                override val id: String = p.id
                override val projectId: String? get() = p.projectId(context)
                override suspend fun enable(): String = p.enable(context)
                override suspend fun disable() = p.disable(context)
            }
        },
        gateway = gateway,
        store = store,
        app = context.packageName,
        deviceName = Build.MODEL?.takeIf { it.isNotBlank() } ?: "Android",
    )

    private val _gatewayFcm = MutableStateFlow<Boolean?>(null)
    /** Whether the current server's push relay says it can send through Firebase; null while unknown or without a mobile connector. */
    val gatewayFcm: StateFlow<Boolean?> = _gatewayFcm.asStateFlow()

    /** Call once, when the process starts. */
    fun start() {
        provider?.start(context, this)
        val scope = container.appScope
        // The service follows the setting, in whatever process this is (boot, an update, the app).
        scope.launch { desired().collect { StayConnectedService.sync(context, it) } }
        // What the current server can do, for the settings row; and with Firebase chosen, a newly
        // opened server is registered too.
        scope.launch {
            container.workspace.map { it?.connection?.id }.distinctUntilChanged().collectLatest { id ->
                _gatewayFcm.value = null
                if (id == null) return@collectLatest
                val offered = refreshCapabilities()
                if (offered && prefs.current().delivery == DeliveryMode.Firebase && id !in store.registered()) {
                    withContext(Dispatchers.IO) { registrar.enable(id) }
                }
            }
        }
        scope.launch {
            prefs.settings.map { it.delivery == DeliveryMode.Firebase }.distinctUntilChanged().collect { PushRefreshWorker.schedule(context, it) }
        }
    }

    private fun desired() = prefs.settings
        .map { Delivery.staysConnected(it.delivery, it.notifications.enabled) }
        .distinctUntilChanged()

    /** Starts or stops the service to match the setting now; for a boot or update receiver. */
    suspend fun syncService() = StayConnectedService.sync(context, desired().first())

    /** Asks the current server what it can do. True when Firebase can be offered. */
    suspend fun refreshCapabilities(): Boolean {
        val id = container.workspace.value?.connection?.id ?: return false
        val caps = try {
            withContext(Dispatchers.IO) { gateway.capabilities(id) }
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            return Delivery.firebaseOffered(extensionAvailable, _gatewayFcm.value)
        }
        if (container.workspace.value?.connection?.id == id) _gatewayFcm.value = caps?.fcmAvailable == true
        return Delivery.firebaseOffered(extensionAvailable, caps?.fcmAvailable)
    }

    /**
     * Applies a choice from Settings. Returns a sentence when it could not be done; the stored
     * choice then stays as it was.
     */
    suspend fun choose(mode: DeliveryMode): String? {
        val was = prefs.current().delivery
        if (mode == was) return null
        if (mode == DeliveryMode.Firebase) {
            val id = container.workspace.value?.connection?.id ?: return "Open a server first."
            when (val outcome = withContext(Dispatchers.IO) { registrar.enable(id) }) {
                // Says that a token was received, never the token.
                PushOutcome.Registered -> android.util.Log.i("HermesPush", "Firebase gave a token; this phone is registered with the gateway")
                is PushOutcome.Refused -> return outcome.message
                is PushOutcome.Failed -> return outcome.message
            }
        }
        prefs.setDelivery(mode)
        if (was == DeliveryMode.Firebase) {
            // Off the gateways and off Google, after the choice is already stored.
            container.appScope.launch(Dispatchers.IO) { registrar.disable() }
        }
        return null
    }

    override fun onNewToken(providerId: String, token: String) {
        container.appScope.launch(Dispatchers.IO) {
            if (prefs.current().delivery == DeliveryMode.Firebase) registrar.onNewToken(token)
        }
    }

    override fun onMessage(providerId: String, data: Map<String, String>) {
        container.appScope.launch(Dispatchers.IO) {
            val preview = data["sealed"]?.let { sealedPreviewFor(data["install_id"]) }
            when (val route = PushRouting.route(data, preview)) {
                is PushRoute.Chat -> chatPushes.post(route.push, prefs.current().notifications)
                is PushRoute.Server -> container.serverNotices.post(route.notice)
                null -> Unit
            }
        }
    }

    /** The preview key of the paired server whose install sent a sealed message. */
    private suspend fun sealedPreviewFor(installId: String?): SealedPreview? {
        val ids = (registrar.targets() + listOfNotNull(container.workspace.value?.connection?.id)).distinct()
        for (id in ids) {
            val p = runCatching { pairings.get(id) }.getOrNull() ?: continue
            if (p.previewKey != null && (installId == null || installId == p.installId)) return SealedPreview(p.previewKey, p.installId)
        }
        return null
    }
}

/** Registers again once a day while Firebase is chosen (docs/push-protocol.md §2). */
class PushRefreshWorker(context: Context, params: WorkerParameters) : CoroutineWorker(context, params) {
    override suspend fun doWork(): Result {
        val container = (applicationContext as? HermesApplication)?.container ?: return Result.success()
        if (ClientPreferences(applicationContext).current().delivery != DeliveryMode.Firebase) return Result.success()
        val outcomes = try {
            container.push.registrar.refresh()
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            android.util.Log.w("HermesPush", "daily registration failed: ${e.friendlyMessage()}")
            return Result.retry()
        }
        return if (outcomes.values.any { it is PushOutcome.Failed }) Result.retry() else Result.success()
    }

    companion object {
        private const val WORK = "push-register"

        fun schedule(context: Context, enabled: Boolean) {
            val work = runCatching { WorkManager.getInstance(context) }.getOrNull() ?: return
            if (!enabled) {
                work.cancelUniqueWork(WORK)
                return
            }
            val request = PeriodicWorkRequestBuilder<PushRefreshWorker>(1, TimeUnit.DAYS)
                .setConstraints(Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED).build())
                .build()
            work.enqueueUniquePeriodicWork(WORK, ExistingPeriodicWorkPolicy.KEEP, request)
        }
    }
}
