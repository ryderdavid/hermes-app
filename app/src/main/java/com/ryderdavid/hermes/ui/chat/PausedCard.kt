package com.ryderdavid.hermes.ui.chat

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.EditNote
import androidx.compose.material.icons.rounded.PauseCircle
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.testTag
import androidx.compose.ui.unit.dp
import com.ryderdavid.hermes.data.chat.LostTurn
import com.ryderdavid.hermes.ui.theme.LocalHermesColors

/** The paused card's body: what is held, in plain words. */
internal fun pausedBody(held: Int): String = when (held) {
    0 -> "Hermes restarted before the last turn finished, so its outcome is unknown. Nothing runs here until you discard it."
    1 -> "Hermes restarted before the last turn finished, so its outcome is unknown. Your message is saved and waits until you discard that turn."
    else -> "Hermes restarted before the last turn finished, so its outcome is unknown. Your $held messages are saved and wait until you discard that turn."
}

/**
 * Shown in place of the working line while the gateway holds this chat behind a lost turn
 * (hermes-app-awg): no agent runs, so nothing ticks. Discard drops the lost turn (never re-run) and
 * lets the saved messages run; New chat starts over, as the gateway's `/reset` advice means.
 */
@Composable
internal fun PausedCard(lost: LostTurn, discarding: Boolean, onDiscard: () -> Unit, onNewChat: () -> Unit, modifier: Modifier = Modifier) {
    val warning = LocalHermesColors.current.warning
    Surface(
        color = MaterialTheme.colorScheme.surfaceContainerHigh,
        shape = RoundedCornerShape(24.dp),
        modifier = modifier.fillMaxWidth().semantics { testTag = "paused-card" },
    ) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Rounded.PauseCircle, null, Modifier.size(22.dp), tint = warning)
                Spacer(Modifier.size(10.dp))
                Text("Paused: the last turn was lost", style = MaterialTheme.typography.titleSmall)
            }
            Text(pausedBody(lost.held), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                Button(
                    onClick = onDiscard,
                    enabled = !discarding,
                    contentPadding = ButtonDefaults.ButtonWithIconContentPadding,
                ) {
                    Text(if (discarding) "Discarding…" else "Discard")
                }
                OutlinedButton(onClick = onNewChat, contentPadding = ButtonDefaults.ButtonWithIconContentPadding) {
                    Icon(Icons.Rounded.EditNote, null, Modifier.size(ButtonDefaults.IconSize))
                    Spacer(Modifier.size(ButtonDefaults.IconSpacing))
                    Text("New chat")
                }
            }
        }
    }
}
