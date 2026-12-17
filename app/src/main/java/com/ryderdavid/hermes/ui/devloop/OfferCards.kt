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
import androidx.compose.material.icons.rounded.CallMerge
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Circle
import androidx.compose.material.icons.rounded.ErrorOutline
import androidx.compose.material.icons.rounded.SystemUpdate
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.LoadingIndicator
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.LifecycleResumeEffect
import androidx.lifecycle.compose.LifecycleStartEffect
import com.ryderdavid.hermes.data.devloop.AndroidOfferDevice
import com.ryderdavid.hermes.data.devloop.BuildPhase
import com.ryderdavid.hermes.data.devloop.DevLoop
import com.ryderdavid.hermes.data.devloop.OfferCard
import com.ryderdavid.hermes.data.devloop.OfferDevice
import com.ryderdavid.hermes.data.devloop.OfferProgress
import com.ryderdavid.hermes.data.devloop.PendingCardState
import com.ryderdavid.hermes.data.devloop.PendingChange
import com.ryderdavid.hermes.data.devloop.PhaseStatus
import com.ryderdavid.hermes.data.devloop.installLine
import com.ryderdavid.hermes.data.devloop.installTarget
import com.ryderdavid.hermes.data.devloop.pendingWrapUpPrompt
import com.ryderdavid.hermes.data.devloop.phases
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
 * "Install this build?": an old-style offer from a hand release (`dev_offer_app_build`), kept only
 * for leftover `offered` offers; builds from `main` use [PendingBuildCard]. Version, commit, what
 * changed and which app it installs; Refuse and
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
                is OfferProgress.Downloading -> Busy("Downloading…")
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

/** "3 changes ready to install". */
fun changesLine(n: Int, suffix: String = "") = "$n change${if (n == 1) "" else "s"} $suffix".trim()

/** What the building card says about changes merged after the tap. */
fun lateLine(late: List<PendingChange>): String? = when (late.size) {
    0 -> null
    1 -> "1 more change merged since you tapped (${late[0].title}). It goes in the next build."
    else -> "${late.size} more changes merged since you tapped. They go in the next build."
}

/**
 * The one pending build card (specs batched-app-delivery, pending-build-install-button; mock
 * rounds on the card's board): everything merged into `main` since the build on this phone. States:
 * waiting (Not yet, Build and install), building (steps; you can leave), ready ("Install the new
 * version": GitHub's copy or Hermes's, checked, then Android's own installer; nothing happens
 * before the tap), installed (Keep working, Wrap up all N), wrapped, and failed (Not yet, Try
 * again). [listed]: Home's Needs you lists it, so Keep working / Not yet / Hide can take it out;
 * More > Development shows it whatever the owner dismissed. [onOpenDevelopment] adds Home's quiet
 * link there. While it is on screen the build is polled every 5 s, no notification is posted, and
 * the installed version is read again on every resume.
 */
@Composable
fun PendingBuildCard(
    state: PendingCardState,
    devLoop: DevLoop,
    device: OfferDevice,
    onWrapUp: (String) -> Unit,
    modifier: Modifier = Modifier,
    listed: Boolean = true,
    onOpenDevelopment: (() -> Unit)? = null,
) {
    LifecycleStartEffect(devLoop, device) {
        val detach = devLoop.attachPendingCard(device)
        onStopOrDispose { detach() }
    }
    LifecycleResumeEffect(devLoop) {
        devLoop.recheckInstalled()
        onPauseOrDispose { }
    }
    val haptics = com.ryderdavid.hermes.ui.util.LocalHaptics.current
    val uri = LocalUriHandler.current
    val since = state.pending.base?.version?.takeIf(String::isNotBlank)
    val wrapUp: (com.ryderdavid.hermes.data.devloop.DevOffer) -> Unit = { offer ->
        haptics.confirm()
        onWrapUp(pendingWrapUpPrompt(offer))
        devLoop.wrapUp(offer)
    }
    Card(
        modifier = modifier.fillMaxWidth(),
        shape = MaterialTheme.shapes.extraLarge,
        colors = CardDefaults.cardColors(
            containerColor = LocalHermesColors.current.warningContainer,
            contentColor = LocalHermesColors.current.onWarningContainer,
        ),
    ) {
        Column(Modifier.padding(20.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            when (state) {
                is PendingCardState.Waiting -> {
                    val changes = state.pending.changes
                    Header(changesLine(changes.size, "ready to install"))
                    Meta(listOfNotNull(since?.let { "Since $it on this phone" } ?: "Since the last release", "main").joinToString(" · "))
                    ChangeList(changes, Icons.Rounded.CallMerge)
                    state.error?.let { ErrorLine(it) }
                    if (state.starting) Busy("Starting the build…")
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                        OutlinedButton(
                            onClick = { haptics.reject(); devLoop.notYet() }, enabled = !state.starting && listed,
                            modifier = Modifier.weight(1f), shapes = ButtonDefaults.shapes(),
                        ) { Text("Not yet") }
                        Button(
                            onClick = { haptics.confirm(); devLoop.startBuild() }, enabled = !state.starting,
                            modifier = Modifier.weight(1f), shapes = ButtonDefaults.shapes(),
                        ) { Text("Build and install") }
                    }
                    state.unwrapped?.let { done ->
                        TextButton(onClick = { wrapUp(done) }) { Text("Wrap up ${done.version}") }
                    }
                    FooterLinks(null, onOpenDevelopment)
                }
                is PendingCardState.Building -> {
                    Header("Building the next version")
                    Meta(listOfNotNull(changesLine(state.run.changes.size), state.run.main?.let { "main @ ${it.take(7)}" }).joinToString(" · "))
                    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        state.run.phases().forEach { (phase, status) -> PhaseRow(phase, status) }
                    }
                    lateLine(state.late)?.let { line ->
                        Surface(shape = MaterialTheme.shapes.medium, color = MaterialTheme.colorScheme.surface.copy(alpha = 0.35f), modifier = Modifier.fillMaxWidth()) {
                            Text(line, style = MaterialTheme.typography.bodySmall, modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp))
                        }
                    }
                    Text("You can leave this screen. We notify you when it is ready.", style = MaterialTheme.typography.bodySmall)
                }
                is PendingCardState.Ready -> {
                    val offer = state.offer
                    val p = state.progress
                    Header("${offer.version} is ready")
                    Meta(listOfNotNull(changesLine(offer.changes.size.takeIf { it > 0 } ?: state.run.changes.size), offer.shortCommit?.let { "commit $it" }).joinToString(" · "))
                    Text(installLine(offer, devLoop.runningPackage), style = MaterialTheme.typography.bodySmall)
                    ChangeList(state.run.changes, Icons.Rounded.Check)
                    state.note?.let { Text(it, style = MaterialTheme.typography.bodySmall) }
                    when (p) {
                        is OfferProgress.Failed -> ErrorLine(p.reason)
                        OfferProgress.HandedToInstaller ->
                            Text("Android's installer was opened; this phone still runs an older version.", style = MaterialTheme.typography.bodySmall)
                        else -> Unit
                    }
                    Button(
                        onClick = { haptics.confirm(); devLoop.installPending(offer, device) },
                        enabled = !p.busy && installTarget(offer.packageName, devLoop.runningPackage) != null,
                        modifier = Modifier.fillMaxWidth().testTag(INSTALL_BUTTON_TAG), shapes = ButtonDefaults.shapes(),
                    ) {
                        if (p.busy) {
                            LoadingIndicator(Modifier.size(18.dp), color = LocalContentColor.current)
                            Spacer(Modifier.size(8.dp))
                        }
                        Text(installButtonLabel(p))
                    }
                    if (p is OfferProgress.Failed && listed) {
                        TextButton(onClick = { haptics.reject(); devLoop.hideReady(offer.id) }) { Text("Hide from Needs you") }
                    }
                    FooterLinks(offer.releaseUrl?.let { url -> { uri.openUri(url) } }, onOpenDevelopment)
                }
                is PendingCardState.Installed -> {
                    val offer = state.offer
                    val n = offer.changes.size.takeIf { it > 0 } ?: state.run.changes.size
                    Header("${offer.version} installed")
                    Meta(listOfNotNull(changesLine(n), offer.shortCommit?.let { "commit $it" }).joinToString(" · "))
                    if (state.wrapped) {
                        Text("Wrapped up. New changes merged into main show here as the next build.", style = MaterialTheme.typography.bodyMedium)
                    } else {
                        Text("This phone runs it now.", style = MaterialTheme.typography.bodyMedium)
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                            OutlinedButton(
                                onClick = { devLoop.keepWorking(offer.id) }, enabled = listed,
                                modifier = Modifier.weight(1f), shapes = ButtonDefaults.shapes(),
                            ) { Text("Keep working") }
                            Button(
                                onClick = { wrapUp(offer) },
                                modifier = Modifier.weight(1f), shapes = ButtonDefaults.shapes(),
                            ) {
                                Icon(Icons.Rounded.Archive, null, Modifier.size(18.dp))
                                Spacer(Modifier.size(6.dp))
                                Text("Wrap up all $n")
                            }
                        }
                    }
                    FooterLinks(offer.releaseUrl?.let { url -> { uri.openUri(url) } }, onOpenDevelopment)
                }
                is PendingCardState.Failed -> {
                    val changes = state.pending.changes
                    Header("Build didn't finish")
                    Meta(changesLine(changes.size, since?.let { "since $it" } ?: "waiting"))
                    ErrorLine(listOfNotNull(state.run.step, state.run.error).joinToString(": ").ifEmpty { "The build stopped." })
                    ChangeList(changes, Icons.Rounded.CallMerge)
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                        TextButton(onClick = { haptics.reject(); devLoop.notYet() }, enabled = listed, modifier = Modifier.weight(1f)) { Text("Not yet") }
                        OutlinedButton(
                            onClick = { haptics.confirm(); devLoop.startBuild() },
                            modifier = Modifier.weight(1f), shapes = ButtonDefaults.shapes(),
                        ) { Text("Try again") }
                    }
                    FooterLinks(null, onOpenDevelopment)
                }
            }
        }
    }
}

/** Test tag of the pending card's "Install the new version" button. */
const val INSTALL_BUTTON_TAG = "pending-install"

/** What the Ready card's one button says: its label, or where this tap is. */
fun installButtonLabel(p: OfferProgress): String = when (p) {
    OfferProgress.Approving -> "Getting it ready…"
    is OfferProgress.Downloading -> if (p.fromGitHub) "Downloading from GitHub…" else "Downloading from Hermes…"
    OfferProgress.Verifying -> "Checking the download…"
    else -> "Install the new version"
}

/** "Release notes" (the GitHub release) on the left, Home's "Open in Development" on the right. */
@Composable
private fun FooterLinks(onReleaseNotes: (() -> Unit)?, onOpenDevelopment: (() -> Unit)?) {
    if (onReleaseNotes == null && onOpenDevelopment == null) return
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        onReleaseNotes?.let { TextButton(onClick = it) { Text("Release notes") } }
        Spacer(Modifier.weight(1f))
        onOpenDevelopment?.let { TextButton(onClick = it) { Text("Open in Development") } }
    }
}

@Composable
private fun Header(text: String) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Icon(Icons.Rounded.SystemUpdate, null)
        Spacer(Modifier.size(10.dp))
        Text(text, style = MaterialTheme.typography.titleMediumEmphasized)
    }
}

@Composable
private fun Meta(text: String) = Text(text, style = MaterialTheme.typography.labelLarge)

@Composable
private fun ErrorLine(text: String) =
    Text(text, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error)

/** One row per change: title, then its card and bead (or short commit), then what it changed. */
@Composable
private fun ChangeList(changes: List<PendingChange>, icon: ImageVector) {
    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
        changes.forEach { c ->
            Surface(shape = MaterialTheme.shapes.medium, color = MaterialTheme.colorScheme.surface.copy(alpha = 0.45f), modifier = Modifier.fillMaxWidth()) {
                Row(Modifier.padding(horizontal = 10.dp, vertical = 8.dp), verticalAlignment = Alignment.Top) {
                    Icon(icon, null, Modifier.size(18.dp))
                    Spacer(Modifier.size(10.dp))
                    Column {
                        Text(c.title, style = MaterialTheme.typography.bodyMedium, maxLines = 3, overflow = TextOverflow.Ellipsis)
                        Text(c.ref, style = MaterialTheme.typography.labelSmall, modifier = Modifier.alpha(0.75f))
                        c.changes.forEach { Text("• $it", style = MaterialTheme.typography.bodySmall, maxLines = 2, overflow = TextOverflow.Ellipsis) }
                    }
                }
            }
        }
    }
}

@Composable
private fun PhaseRow(phase: BuildPhase, status: PhaseStatus) {
    Row(verticalAlignment = Alignment.CenterVertically, modifier = if (status == PhaseStatus.Todo) Modifier.alpha(0.5f) else Modifier) {
        when (status) {
            PhaseStatus.Done -> Icon(Icons.Rounded.Check, null, Modifier.size(18.dp))
            PhaseStatus.Running -> LoadingIndicator(Modifier.size(18.dp))
            PhaseStatus.Failed -> Icon(Icons.Rounded.ErrorOutline, null, Modifier.size(18.dp), tint = MaterialTheme.colorScheme.error)
            PhaseStatus.Todo -> Icon(Icons.Rounded.Circle, null, Modifier.size(18.dp).padding(5.dp))
        }
        Spacer(Modifier.size(8.dp))
        Text(if (status == PhaseStatus.Done) phase.done else phase.running, style = MaterialTheme.typography.bodyMedium)
    }
}
