package com.ryderdavid.hermes

import android.content.Intent
import androidx.lifecycle.lifecycleScope
import kotlinx.coroutines.launch
import android.os.Bundle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.biometric.BiometricManager.Authenticators.BIOMETRIC_WEAK
import androidx.biometric.BiometricManager.Authenticators.DEVICE_CREDENTIAL
import androidx.biometric.BiometricPrompt
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.core.content.ContextCompat
import androidx.core.splashscreen.SplashScreen.Companion.installSplashScreen
import androidx.fragment.app.FragmentActivity
import androidx.lifecycle.DefaultLifecycleObserver
import androidx.lifecycle.LifecycleOwner
import androidx.lifecycle.ProcessLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.ryderdavid.hermes.service.TurnKeepAliveService
import com.ryderdavid.hermes.service.TurnNotifier
import com.ryderdavid.hermes.ui.HermesApp
import com.ryderdavid.hermes.ui.LockScreen
import com.ryderdavid.hermes.ui.shell.LaunchRequest
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking

class MainActivity : FragmentActivity() {
    private val launchRequests = MutableStateFlow<LaunchRequest?>(null)
    private var unlocked by mutableStateOf(false)
    private val container get() = (application as HermesApplication).container

    override fun onCreate(savedInstanceState: Bundle?) {
        installSplashScreen()
        // No system scrim behind the navigation buttons: the app draws its own footer or
        // surface there, so it always matches the current theme (floating-headers D3).
        enableEdgeToEdge(
            navigationBarStyle = androidx.activity.SystemBarStyle.auto(
                android.graphics.Color.TRANSPARENT,
                android.graphics.Color.TRANSPARENT,
            ),
        )
        if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.Q) {
            window.isNavigationBarContrastEnforced = false
        }
        super.onCreate(savedInstanceState)
        unlocked = savedInstanceState?.getBoolean(KEY_UNLOCKED) ?: false
        handleIntent(intent)

        ProcessLifecycleOwner.get().lifecycle.addObserver(object : DefaultLifecycleObserver {
            override fun onStop(owner: LifecycleOwner) {
                container.notifier.onBackgrounded(container.workspace.value)
                unlocked = false
            }

            override fun onStart(owner: LifecycleOwner) {
                TurnKeepAliveService.stop(this@MainActivity)
                // Back from "Install unknown apps": an install that waited for it goes on.
                container.installer.onForeground()
            }
        })

        setContent {
            val settings by container.preferences.settings.collectAsStateWithLifecycle(initialValue = null)
            val s = settings
            if (s != null && s.biometricLock && !unlocked) {
                com.ryderdavid.hermes.ui.theme.HermesTheme(s.appearance) { LockScreen(onUnlock = ::authenticate) }
                androidx.compose.runtime.LaunchedEffect(Unit) { authenticate() }
            } else {
                HermesApp(container, launchRequests, onLaunchHandled = { launchRequests.value = null })
            }
        }
    }

    override fun onSaveInstanceState(outState: Bundle) {
        super.onSaveInstanceState(outState)
        outState.putBoolean(KEY_UNLOCKED, unlocked)
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        handleIntent(intent)
    }

    private fun handleIntent(intent: Intent?) {
        intent ?: return
        // A dev build opened by the main app takes the server that app is using (DevHandoff).
        // It starts on the dev gateway, with the main gateway saved one tap away; when the dev
        // gateway does not answer it starts on the main gateway and says so.
        com.ryderdavid.hermes.data.selfbuild.DevHandoff.received(this, intent)?.let { servers ->
            lifecycleScope.launch {
                servers.other?.let { container.connections.save(it.connection, it.secrets) }
                container.connections.save(servers.selected.connection, servers.selected.secrets)
                container.reopen(servers.selected.id)
                servers.note?.let { android.widget.Toast.makeText(this@MainActivity, it, android.widget.Toast.LENGTH_LONG).show() }
            }
            return
        }
        launchRequests.value = when (intent.action) {
            Intent.ACTION_SEND -> {
                val text = listOfNotNull(intent.getStringExtra(Intent.EXTRA_SUBJECT), intent.getStringExtra(Intent.EXTRA_TEXT))
                    .joinToString("\n").trim()
                if (text.isNotEmpty()) LaunchRequest.Share(text) else LaunchRequest.NewChat
            }
            ACTION_NEW_CHAT -> LaunchRequest.NewChat
            TurnNotifier.ACTION_OPEN_CHAT -> LaunchRequest.OpenChat(
                intent.getStringExtra(TurnNotifier.EXTRA_CHAT_KEY),
                intent.getStringExtra(TurnNotifier.EXTRA_SESSION_ID),
            )
            com.ryderdavid.hermes.service.ImprovementNotifier.ACTION_OPEN_IMPROVEMENT -> LaunchRequest.OpenImprovement(
                intent.getStringExtra(com.ryderdavid.hermes.service.ImprovementNotifier.EXTRA_RUN_ID),
                intent.getStringExtra(com.ryderdavid.hermes.service.ImprovementNotifier.EXTRA_OP),
            )
            else -> launchRequests.value
        }
    }

    private fun authenticate() {
        val prompt = BiometricPrompt(
            this,
            ContextCompat.getMainExecutor(this),
            object : BiometricPrompt.AuthenticationCallback() {
                override fun onAuthenticationSucceeded(result: BiometricPrompt.AuthenticationResult) {
                    unlocked = true
                }
            },
        )
        prompt.authenticate(
            BiometricPrompt.PromptInfo.Builder()
                .setTitle("Unlock Hermes")
                .setAllowedAuthenticators(BIOMETRIC_WEAK or DEVICE_CREDENTIAL)
                .build(),
        )
    }

    companion object {
        const val ACTION_NEW_CHAT = "com.ryderdavid.hermes.NEW_CHAT"
        private const val KEY_UNLOCKED = "unlocked"
    }
}
