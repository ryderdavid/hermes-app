package com.ryderdavid.hermes.ui.onboarding

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.togetherWith
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Bolt
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.Devices
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialShapes
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.toShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.ryderdavid.hermes.R
import com.ryderdavid.hermes.ui.servers.ServerEditScreen

/** First run: a welcome page, then the server form. */
@Composable
fun OnboardingFlow() {
    var adding by rememberSaveable { mutableStateOf(false) }
    BackHandler(enabled = adding) { adding = false }
    AnimatedContent(
        adding,
        transitionSpec = {
            if (targetState) (slideInHorizontally { it / 3 } + fadeIn()) togetherWith (slideOutHorizontally { -it / 3 } + fadeOut())
            else (slideInHorizontally { -it / 3 } + fadeIn()) togetherWith (slideOutHorizontally { it / 3 } + fadeOut())
        },
        label = "onboarding",
    ) { showForm ->
        if (showForm) ServerEditScreen(id = null, onDone = {}, onBack = { adding = false })
        else Welcome(onStart = { adding = true })
    }
}

@Composable
private fun Welcome(onStart: () -> Unit) {
    Box(Modifier.fillMaxSize().safeDrawingPadding().padding(24.dp), contentAlignment = Alignment.Center) {
        Column(
            Modifier.widthIn(max = 480.dp).fillMaxWidth(),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Surface(
                color = MaterialTheme.colorScheme.primaryContainer,
                shape = MaterialShapes.Cookie12Sided.toShape(),
                modifier = Modifier.size(132.dp),
            ) {
                Box(contentAlignment = Alignment.Center) {
                    Icon(
                        painterResource(R.drawable.splash_glyph), null,
                        tint = MaterialTheme.colorScheme.onPrimaryContainer, modifier = Modifier.size(132.dp),
                    )
                }
            }
            Spacer(Modifier.height(32.dp))
            Text("Hermes", style = MaterialTheme.typography.displayMediumEmphasized, textAlign = TextAlign.Center)
            Spacer(Modifier.height(8.dp))
            Text(
                "Your agent, in your pocket. Connect to the Hermes gateway running on your computer or server.",
                style = MaterialTheme.typography.bodyLarge,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = TextAlign.Center,
            )
            Spacer(Modifier.height(32.dp))
            Column(verticalArrangement = Arrangement.spacedBy(16.dp)) {
                Point(Icons.Rounded.Bolt, "Live replies with every tool step as it happens")
                Point(Icons.Rounded.Devices, "Approve commands and answer questions from anywhere")
                Point(Icons.Rounded.Lock, "Keys stay on this phone, sealed by the Android Keystore")
            }
            Spacer(Modifier.height(40.dp))
            Button(
                onClick = onStart,
                modifier = Modifier.fillMaxWidth().height(64.dp),
                shapes = ButtonDefaults.shapes(),
            ) { Text("Add a server", style = MaterialTheme.typography.titleMedium) }
            Spacer(Modifier.height(8.dp))
            com.ryderdavid.hermes.ui.backup.RestoreFromBackupButton()
        }
    }
}

@Composable
private fun Point(icon: ImageVector, text: String) {
    androidx.compose.foundation.layout.Row(verticalAlignment = Alignment.CenterVertically) {
        Surface(color = MaterialTheme.colorScheme.secondaryContainer, shape = MaterialTheme.shapes.medium, modifier = Modifier.size(40.dp)) {
            Box(contentAlignment = Alignment.Center) { Icon(icon, null, tint = MaterialTheme.colorScheme.onSecondaryContainer) }
        }
        Spacer(Modifier.size(16.dp))
        Text(text, style = MaterialTheme.typography.bodyLarge)
    }
}
