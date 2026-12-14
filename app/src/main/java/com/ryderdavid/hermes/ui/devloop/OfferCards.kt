package com.ryderdavid.hermes.ui.devloop

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Archive
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.SystemUpdate
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.LoadingIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import com.ryderdavid.hermes.data.devloop.AndroidOfferDevice
import com.ryderdavid.hermes.data.devloop.DevLoop
import com.ryderdavid.hermes.data.devloop.OfferCard
import com.ryderdavid.hermes.data.devloop.OfferDevice
import com.ryderdavid.hermes.data.devloop.OfferProgress
import com.ryderdavid.hermes.data.devloop.installLine
import com.ryderdavid.hermes.ui.theme.LocalHermesColors

/** This phone's installer side, for [DevLoop.approve]. */
@Composable
fun rememberOfferDevice(): OfferDevice {
    val context = LocalContext.current
    return remember(context) { AndroidOfferDevice(context) }
}

/** "3.0.0-compose.48 (48)". */
fun versionLine(version: String, versionCode: Long) = if (versionCode > 0) "$version ($versionCode)" else version

/** Show the post-install wrap-up / keep-working lifecycle card once Android's installer has been launched. */
fun shouldShowPostInstallLifecycle(progress: OfferProgress): Boolean = progress == OfferProgress.HandedToInstaller

/** Chat message sent when the user chooses "Wrap up" after installing an offered release. */
fun postInstallWrapUpPrompt(version: String, commit: String?): String {
    val label = listOfNotNull(version.takeIf(String::isNotBlank), commit?.let { "($it)" }).joinToString(" ")
    return "Release $label is installed. Please wrap up: close the tracked Beads issue(s) and archive the OpenSpec change."
}

/**
 * "Install this build?": the approval a build needs before it goes on the owner's phone (spec
 * app-on-stock-hermes). Version, commit, what changed and which app it installs; Refuse and
 * Approve. After Approve, Android's own installer asks to confirm, and a post-install lifecycle
 * card offers "Keep working" or "Wrap up" (close Beads + archive OpenSpec).
 */
@Composable
fun OfferApprovalCard(
    card: OfferCard,
    devLoop: DevLoop,
    device: OfferDevice,
    modifier: Modifier = Modifier,
    onWrapUp: ((String) -> Unit)? = null,
) {
    val offer = card.offer
    val p = card.progress
    val haptics = com.ryderdavid.hermes.ui.util.LocalHaptics.current
    val waiting = p == OfferProgress.Idle || p is OfferProgress.Failed
    Card(
        modifier = modifier.fillMaxWidth(),
        shape = MaterialTheme.shapes.extraLarge,
        colors = CardDefaults.cardColors(
            containerColor = LocalHermesColors.current.warningContainer,
            contentColor = LocalHermesColors.current.onWarningContainer,
        ),
    ) {
        Column(Modifier.padding(20.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Rounded.SystemUpdate, null)
                Spacer(Modifier.size(10.dp))
                Text("Install this build?", style = MaterialTheme.typography.titleMediumEmphasized)
            }
            Text(
                listOfNotNull(versionLine(offer.version, offer.versionCode), offer.shortCommit?.let { "commit $it" }, if (offer.dryRun) "trial offer" else null)
                    .joinToString(" · "),
                style = MaterialTheme.typography.labelLarge,
            )
            Text(installLine(offer, devLoop.runningPackage), style = MaterialTheme.typography.bodySmall)
            if (offer.summary.isNotBlank()) Text(offer.summary, style = MaterialTheme.typography.bodyMedium)
            if (offer.changes.isNotEmpty()) {
                Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    offer.changes.forEach { Text("• $it", style = MaterialTheme.typography.bodyMedium) }
                }
            }
            when (p) {
                OfferProgress.Approving -> Busy("Approving…")
                OfferProgress.Refusing -> Busy("Refusing…")
                OfferProgress.Downloading -> Busy("Downloading…")
                OfferProgress.Verifying -> Busy("Checking the download…")
                OfferProgress.HandedToInstaller -> Text(
                    "Approved. Android's installer asks you to confirm.",
                    style = MaterialTheme.typography.bodyMedium,
                )
                is OfferProgress.Failed -> Text(p.reason, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error)
                OfferProgress.Idle -> Unit
            }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                when {
                    shouldShowPostInstallLifecycle(p) -> {
                        OutlinedButton(
                            onClick = { devLoop.dismiss(offer.id) },
                            modifier = Modifier.weight(1f),
                            shapes = ButtonDefaults.shapes(),
                        ) { Text("Keep working") }
                        if (onWrapUp != null) {
                            Button(
                                onClick = {
                                    haptics.confirm()
                                    onWrapUp(postInstallWrapUpPrompt(offer.version, offer.shortCommit))
                                    devLoop.dismiss(offer.id)
                                },
                                modifier = Modifier.weight(1f),
                                shapes = ButtonDefaults.shapes(),
                            ) {
                                Icon(Icons.Rounded.Archive, null, Modifier.size(18.dp))
                                Spacer(Modifier.size(6.dp))
                                Text("Wrap up")
                            }
                        } else if (card.installable) {
                            OutlinedButton(
                                onClick = { haptics.confirm(); devLoop.approve(offer, device) },
                                modifier = Modifier.weight(1f),
                                shapes = ButtonDefaults.shapes(),
                            ) { Text("Install again") }
                        }
                    }
                    p is OfferProgress.Failed && offer.state != com.ryderdavid.hermes.data.devloop.OfferState.Offered -> {
                        TextButton(onClick = { devLoop.dismiss(offer.id) }, modifier = Modifier.weight(1f)) { Text("Dismiss") }
                        if (card.installable) {
                            OutlinedButton(
                                onClick = { haptics.confirm(); devLoop.approve(offer, device) },
                                modifier = Modifier.weight(1f), shapes = ButtonDefaults.shapes(),
                            ) { Text("Try again") }
                        }
                    }
                    else -> {
                        OutlinedButton(
                            onClick = { haptics.reject(); devLoop.refuse(offer) }, enabled = waiting,
                            modifier = Modifier.weight(1f), shapes = ButtonDefaults.shapes(),
                        ) { Text("Refuse") }
                        Button(
                            onClick = { haptics.confirm(); devLoop.approve(offer, device) }, enabled = waiting && card.installable,
                            modifier = Modifier.weight(1f), shapes = ButtonDefaults.shapes(),
                        ) { Text("Approve") }
                    }
                }
            }
        }
    }
}

@Composable
private fun Busy(text: String) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        LoadingIndicator(Modifier.size(20.dp))
        Spacer(Modifier.size(8.dp))
        Text(text, style = MaterialTheme.typography.bodyMedium)
    }
}
