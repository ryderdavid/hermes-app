package com.ryderdavid.hermes.ui

import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import com.ryderdavid.hermes.ui.components.MessageState

@Composable
fun LockScreen(onUnlock: () -> Unit) {
    Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.surface) {
        MessageState(Icons.Rounded.Lock, "Hermes is locked", body = "Unlock to see your chats.", actionLabel = "Unlock", onAction = onUnlock)
    }
}
