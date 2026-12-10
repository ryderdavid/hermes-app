package com.ryderdavid.hermes.ui

import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.ryderdavid.hermes.AppContainer
import com.ryderdavid.hermes.data.prefs.Appearance
import com.ryderdavid.hermes.ui.components.LoadingState
import com.ryderdavid.hermes.ui.onboarding.OnboardingFlow
import com.ryderdavid.hermes.ui.shell.LaunchRequest
import com.ryderdavid.hermes.ui.shell.MainShell
import com.ryderdavid.hermes.ui.theme.HermesTheme
import com.ryderdavid.hermes.ui.util.LocalAppContainer
import com.ryderdavid.hermes.ui.util.LocalWorkspace
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.first

@Composable
fun HermesApp(
    container: AppContainer,
    launchRequests: StateFlow<LaunchRequest?>,
    onLaunchHandled: () -> Unit,
) {
    val settings by container.preferences.settings.collectAsStateWithLifecycle(initialValue = null)
    HermesTheme(settings?.appearance ?: Appearance()) {
        val haptics = com.ryderdavid.hermes.ui.util.rememberHaptics(settings?.haptics ?: true)
        val extensions by container.extensions.state.collectAsStateWithLifecycle()
        CompositionLocalProvider(
            LocalAppContainer provides container,
            com.ryderdavid.hermes.ui.util.LocalHaptics provides haptics,
            com.ryderdavid.hermes.ui.extensions.LocalExtensions provides extensions,
        ) {
            Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.surface) {
                val connections by container.connections.connections.collectAsStateWithLifecycle(initialValue = null)
                val workspace by container.workspace.collectAsStateWithLifecycle()
                val list = connections
                when {
                    list == null -> LoadingState()
                    list.isEmpty() -> OnboardingFlow()
                    workspace == null -> {
                        LaunchedEffect(list) {
                            val last = container.connections.lastConnectionId.first()
                            val id = list.firstOrNull { it.id == last }?.id ?: list.first().id
                            container.open(id)
                        }
                        LoadingState()
                    }
                    else -> CompositionLocalProvider(LocalWorkspace provides workspace!!) {
                        MainShell(workspace!!, launchRequests, onLaunchHandled)
                        com.ryderdavid.hermes.ui.settings.LaunchUpdatePrompt()
                    }
                }
            }
        }
    }
}
