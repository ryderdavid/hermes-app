package com.ryderdavid.hermes.data.update

import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.PackageInstaller
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build as OsBuild
import android.provider.Settings
import androidx.core.content.ContextCompat
import androidx.core.content.pm.PackageInfoCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.ProcessLifecycleOwner
import com.ryderdavid.hermes.core.network.DashboardApi
import com.ryderdavid.hermes.data.selfbuild.Build
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.util.concurrent.ConcurrentHashMap

/**
 * Installs the builds the gateway publishes (docs/self-build-protocol.md §6 and §7): streams the
 * APK from `/api/selfbuild/builds/{id}/apk` with the dashboard's auth, checks its SHA-256 and
 * package name, then hands it to Android's `PackageInstaller`. An update of this app itself asks
 * for no confirmation where Android allows that (API 31+); any other install shows Android's own
 * confirmation. One instance per process.
 */
class ApkInstaller(private val context: Context, private val scope: CoroutineScope) {
    private val _states = MutableStateFlow<Map<String, InstallState>>(emptyMap())
    /** Build id -> where its install is. Builds never touched are absent ([InstallState.Idle]). */
    val states: StateFlow<Map<String, InstallState>> = _states.asStateFlow()

    private val _installed = MutableStateFlow<Map<String, String?>>(emptyMap())
    /** Package name -> the versionName installed on this phone, for the main and the dev app. */
    val installed: StateFlow<Map<String, String?>> = _installed.asStateFlow()

    private val _installedRelease = MutableStateFlow<InstalledRelease?>(null)
    /** The release app on this phone, with its version code; null when it is not installed. */
    val installedRelease: StateFlow<InstalledRelease?> = _installedRelease.asStateFlow()

    private val jobs = ConcurrentHashMap<String, Job>()
    /** A build waiting for "Install unknown apps" to be allowed; continued when the app is back in front. */
    @Volatile private var waitingForPermission: Pair<Build, DashboardApi>? = null

    /** Called when Android wants a confirmation the app cannot show (it is in the background). */
    @Volatile var onNeedsConfirmation: ((Build) -> Unit)? = null

    init {
        refreshInstalled()
        // Either app being installed, updated or removed changes what the buttons should say.
        val filter = IntentFilter().apply {
            addAction(Intent.ACTION_PACKAGE_ADDED)
            addAction(Intent.ACTION_PACKAGE_REPLACED)
            addAction(Intent.ACTION_PACKAGE_REMOVED)
            addDataScheme("package")
        }
        ContextCompat.registerReceiver(context, object : BroadcastReceiver() {
            override fun onReceive(c: Context, intent: Intent) = refreshInstalled()
        }, filter, ContextCompat.RECEIVER_NOT_EXPORTED)
    }

    fun state(buildId: String): InstallState = _states.value[buildId] ?: InstallState.Idle

    fun refreshInstalled() {
        _installed.value = CHANNEL_PACKAGES.associateWith(::installedVersion)
        _installedRelease.value = try {
            val info = context.packageManager.getPackageInfo(MAIN_PACKAGE, 0)
            InstalledRelease(PackageInfoCompat.getLongVersionCode(info).takeIf { it > 0 }, info.versionName)
        } catch (e: PackageManager.NameNotFoundException) {
            null
        }
    }

    fun installedVersion(packageName: String): String? = try {
        context.packageManager.getPackageInfo(packageName, 0).versionName
    } catch (e: PackageManager.NameNotFoundException) {
        null
    }

    fun status(build: Build): InstallStatus? {
        val pkg = build.apk?.packageName?.takeIf { it.isNotBlank() } ?: return null
        return installStatus(build, _installed.value[pkg] ?: installedVersion(pkg))
    }

    fun canRequestInstalls(): Boolean = context.packageManager.canRequestPackageInstalls()

    /** True when this build can go on without Android asking: an update of this very app, already allowed. */
    fun silentPossible(build: Build): Boolean =
        OsBuild.VERSION.SDK_INT >= 31 && build.apk?.packageName == context.packageName && canRequestInstalls()

    /** The system's "Install unknown apps" page for this app. */
    fun permissionIntent(): Intent =
        Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES, Uri.parse("package:${context.packageName}"))
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)

    /** The app came back to the front: pick up an install that waited for the permission. */
    fun onForeground() {
        refreshInstalled()
        val waiting = waitingForPermission ?: return
        if (canRequestInstalls()) {
            waitingForPermission = null
            install(waiting.first, waiting.second)
        }
    }

    /** Starts (or leaves running) the install of [build]. Progress shows in [states]. */
    fun install(build: Build, dashboard: DashboardApi) {
        if (jobs[build.id]?.isActive == true) return
        val flow = ApkInstallFlow(
            dir = File(context.cacheDir, "updates"),
            download = { b, target, progress -> dashboard.download("selfbuild/builds/${Uri.encode(b.id)}/apk", target, onProgress = progress) },
            archivePackage = ::archivePackage,
            canInstall = ::canRequestInstalls,
            commit = ::commit,
        )
        jobs[build.id] = scope.launch(Dispatchers.IO) {
            var last = 0L
            val final = flow.run(build) { state ->
                // Progress arrives per 64 KB; ten updates a second is plenty for a bar.
                val now = System.currentTimeMillis()
                if (state !is InstallState.Downloading || now - last > 100) {
                    last = now
                    _states.update { it + (build.id to state) }
                }
            }
            if (final is InstallState.NeedsPermission) waitingForPermission = build to dashboard
            if (final is InstallState.Installed) withContext(Dispatchers.Main) { refreshInstalled() }
        }
    }

    /** Stops a download or a check that is under way; the button offers the install again. */
    fun cancel(buildId: String) {
        jobs.remove(buildId)?.cancel()
        if (waitingForPermission?.first?.id == buildId) waitingForPermission = null
        _states.update { it - buildId }
    }

    /** Forgets a failure so the button offers the install again. */
    fun clear(buildId: String) {
        if (jobs[buildId]?.isActive == true) return
        _states.update { it - buildId }
    }

    /** Opens an installed channel app; false when it has no launcher (not installed). */
    fun open(packageName: String): Boolean {
        val intent = context.packageManager.getLaunchIntentForPackage(packageName) ?: return false
        return runCatching { context.startActivity(intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }.isSuccess
    }

    private fun archivePackage(file: File): String? =
        runCatching { context.packageManager.getPackageArchiveInfo(file.path, 0)?.packageName }.getOrNull()

    private suspend fun commit(build: Build, file: File, onPending: () -> Unit): CommitResult {
        val pkg = build.apk?.packageName ?: return CommitResult.Failure("This build has no app to install.")
        val installer = context.packageManager.packageInstaller
        val params = PackageInstaller.SessionParams(PackageInstaller.SessionParams.MODE_FULL_INSTALL).apply {
            setAppPackageName(pkg)
            setSize(file.length())
            if (OsBuild.VERSION.SDK_INT >= 31 && pkg == context.packageName) {
                setRequireUserAction(PackageInstaller.SessionParams.USER_ACTION_NOT_REQUIRED)
            }
            if (OsBuild.VERSION.SDK_INT >= 33) setPackageSource(PackageInstaller.PACKAGE_SOURCE_OTHER)
        }
        val sessionId = try {
            installer.createSession(params)
        } catch (e: Exception) {
            return CommitResult.Failure("Android would not start the install: ${e.message ?: e.javaClass.simpleName}")
        }
        val results = InstallResults.open(sessionId)
        val self = pkg == context.packageName
        // Replacing this app ends this process, so the result is read by SelfUpdateReceiver.
        if (self) com.ryderdavid.hermes.service.SelfUpdateMarker.set(context)
        try {
            installer.openSession(sessionId).use { session ->
                session.openWrite("base.apk", 0, file.length()).use { out ->
                    file.inputStream().use { it.copyTo(out, 64 * 1024) }
                    session.fsync(out)
                }
                val callback = PendingIntent.getBroadcast(
                    context, sessionId,
                    Intent(context, InstallResultReceiver::class.java)
                        .setAction(InstallResultReceiver.ACTION_RESULT)
                        .putExtra(InstallResultReceiver.EXTRA_SESSION, sessionId),
                    PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_MUTABLE,
                )
                session.commit(callback.intentSender)
            }
            while (true) {
                val result = results.receive()
                when (result.status) {
                    PackageInstaller.STATUS_PENDING_USER_ACTION -> {
                        onPending()
                        val confirm = result.confirm
                        val inFront = ProcessLifecycleOwner.get().lifecycle.currentState.isAtLeast(Lifecycle.State.STARTED)
                        val shown = confirm != null && inFront &&
                            runCatching { context.startActivity(confirm.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }.isSuccess
                        if (!shown) {
                            // Nothing can be shown from the background: drop this session and let
                            // the person finish from the notification, in the app.
                            runCatching { installer.abandonSession(sessionId) }
                            onNeedsConfirmation?.invoke(build)
                            return CommitResult.Failure("Open Hermes to finish installing.")
                        }
                    }
                    PackageInstaller.STATUS_SUCCESS -> return CommitResult.Success
                    PackageInstaller.STATUS_FAILURE_ABORTED -> return CommitResult.Failure("The install was cancelled.")
                    else -> return CommitResult.Failure(describe(result.status, result.message))
                }
            }
        } catch (e: kotlinx.coroutines.CancellationException) {
            runCatching { installer.abandonSession(sessionId) }
            throw e
        } catch (e: Exception) {
            runCatching { installer.abandonSession(sessionId) }
            return CommitResult.Failure("Android could not install the build: ${e.message ?: e.javaClass.simpleName}")
        } finally {
            // Still running means this app was not replaced (failed, cancelled or another package).
            if (self) com.ryderdavid.hermes.service.SelfUpdateMarker.clear(context)
            InstallResults.close(sessionId)
        }
    }

    private fun describe(status: Int, message: String?): String = when (status) {
        PackageInstaller.STATUS_FAILURE_BLOCKED -> "Android blocked the install."
        PackageInstaller.STATUS_FAILURE_CONFLICT -> "The build conflicts with the app that is installed (a different signing key, or a newer version)."
        PackageInstaller.STATUS_FAILURE_INCOMPATIBLE -> "The build does not fit this phone."
        PackageInstaller.STATUS_FAILURE_INVALID -> "Android could not read the build."
        PackageInstaller.STATUS_FAILURE_STORAGE -> "There is not enough free space to install the build."
        else -> "Android could not install the build."
    } + (message?.takeIf { it.isNotBlank() }?.let { " ($it)" } ?: "")

    companion object {
        const val MAIN_PACKAGE = "com.ryderdavid.hermes_you.compose"
        const val DEV_PACKAGE = "com.ryderdavid.hermes_you.compose.dev"
        val CHANNEL_PACKAGES = listOf(MAIN_PACKAGE, DEV_PACKAGE)

        /** "Hermes Dev" for the dev package, "Hermes" for the main one. */
        fun appName(packageName: String?): String = if (packageName == DEV_PACKAGE) "Hermes Dev" else "Hermes"
    }
}

/** One callback from the package installer for a session. */
class InstallResult(val status: Int, val message: String?, val confirm: Intent?)

/** Carries the installer's callbacks from [InstallResultReceiver] to the coroutine that committed the session. */
internal object InstallResults {
    private val channels = ConcurrentHashMap<Int, Channel<InstallResult>>()
    fun open(sessionId: Int): Channel<InstallResult> = Channel<InstallResult>(Channel.UNLIMITED).also { channels[sessionId] = it }
    fun close(sessionId: Int) { channels.remove(sessionId)?.close() }
    fun deliver(sessionId: Int, result: InstallResult) { channels[sessionId]?.trySend(result) }
}

/** Not exported: only the system's package installer, through this app's own PendingIntent, reaches it. */
class InstallResultReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action != ACTION_RESULT) return
        val session = intent.getIntExtra(EXTRA_SESSION, intent.getIntExtra(PackageInstaller.EXTRA_SESSION_ID, -1))
        val status = intent.getIntExtra(PackageInstaller.EXTRA_STATUS, PackageInstaller.STATUS_FAILURE)
        val confirm: Intent? = if (status == PackageInstaller.STATUS_PENDING_USER_ACTION) {
            if (OsBuild.VERSION.SDK_INT >= 33) intent.getParcelableExtra(Intent.EXTRA_INTENT, Intent::class.java)
            else @Suppress("DEPRECATION") intent.getParcelableExtra(Intent.EXTRA_INTENT)
        } else null
        InstallResults.deliver(session, InstallResult(status, intent.getStringExtra(PackageInstaller.EXTRA_STATUS_MESSAGE), confirm))
    }

    companion object {
        const val ACTION_RESULT = "com.ryderdavid.hermes.INSTALL_RESULT"
        const val EXTRA_SESSION = "hermes_session"
    }
}
