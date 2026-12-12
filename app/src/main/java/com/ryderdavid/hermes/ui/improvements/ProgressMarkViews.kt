package com.ryderdavid.hermes.ui.improvements

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.HelpOutline
import androidx.compose.material.icons.rounded.Autorenew
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.ErrorOutline
import androidx.compose.material.icons.rounded.RadioButtonUnchecked
import androidx.compose.material.icons.rounded.WarningAmber
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.LoadingIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.ryderdavid.hermes.data.selfbuild.Build
import com.ryderdavid.hermes.data.selfbuild.ProgressDevice
import com.ryderdavid.hermes.data.selfbuild.Run
import com.ryderdavid.hermes.data.selfbuild.SelfBuildWire
import com.ryderdavid.hermes.data.update.InstallState
import com.ryderdavid.hermes.ui.theme.LocalHermesColors
import com.ryderdavid.hermes.ui.util.LocalAppContainer

/** The run's three marks, kept current with the release app installed on this phone. */
@Composable
fun rememberProgressMarks(run: Run): ProgressMarks? {
    val installed by LocalAppContainer.current.installer.installedRelease.collectAsStateWithLifecycle()
    return remember(run, installed) { progressMarks(run, installed) }
}

/** A mark's shape and colour. The shape differs per state, so colour is never the only signal. */
@Composable
private fun markIcon(state: MarkState): Pair<ImageVector, Color> {
    val scheme = MaterialTheme.colorScheme
    val extra = LocalHermesColors.current
    return when (state) {
        MarkState.Done -> Icons.Rounded.CheckCircle to extra.success
        MarkState.Todo -> Icons.Rounded.RadioButtonUnchecked to scheme.onSurfaceVariant
        MarkState.Doing -> Icons.Rounded.Autorenew to scheme.primary
        MarkState.Failed -> Icons.Rounded.ErrorOutline to scheme.error
        MarkState.NotTried -> Icons.Rounded.WarningAmber to extra.warning
        MarkState.Unknown -> Icons.AutoMirrored.Rounded.HelpOutline to scheme.onSurfaceVariant
    }
}

/**
 * The build whose screenshot belongs to the test device mark, or null: the mark may show the dev
 * build's result after a promote, and that build is no longer the run's.
 */
private fun screenshotBuild(run: Run): Build? {
    val build = run.build ?: return null
    val from = run.marksSource.device?.from ?: return null
    val shown = if (build.channel == SelfBuildWire.CHANNEL_STABLE) ProgressDevice.FROM_RELEASE else ProgressDevice.FROM_DEV
    return build.takeIf { from == shown && it.deviceCheck?.hasScreenshot == true && it.id.isNotBlank() }
}

/**
 * The three marks side by side on a run's card, each with its name and a few words under it.
 * TalkBack reads each as one sentence. The test device mark opens the device's screenshot when
 * there is one.
 */
@Composable
internal fun ProgressMarksRow(run: Run, marks: ProgressMarks, modifier: Modifier = Modifier) {
    val shot = screenshotBuild(run)
    var showing by remember(run.id) { mutableStateOf(false) }
    Row(modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        marks.all.forEachIndexed { index, mark ->
            val tap = if (index == 0 && shot != null) Modifier
                .clip(MaterialTheme.shapes.small)
                .clickable(onClickLabel = "See the screenshot", role = Role.Button) { showing = true }
            else Modifier
            MarkColumn(mark, Modifier.weight(1f).then(tap))
        }
    }
    if (showing && shot != null) DeviceScreenshotDialog(shot) { showing = false }
}

@Composable
private fun MarkColumn(mark: Mark, modifier: Modifier = Modifier) {
    val (icon, tint) = markIcon(mark.state)
    Column(
        modifier.heightIn(min = 48.dp).clearAndSetSemantics { contentDescription = mark.sentence },
        verticalArrangement = Arrangement.spacedBy(2.dp),
    ) {
        Icon(icon, null, Modifier.size(20.dp), tint = tint)
        Text(mark.label, style = MaterialTheme.typography.labelMediumEmphasized, maxLines = 1, overflow = TextOverflow.Ellipsis)
        Text(mark.text, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 3, overflow = TextOverflow.Ellipsis)
    }
}

/** The three marks in full, one under the other, for the improvement's own page. */
@Composable
internal fun ProgressMarksList(marks: ProgressMarks, modifier: Modifier = Modifier) {
    Column(modifier, verticalArrangement = Arrangement.spacedBy(10.dp)) {
        marks.all.forEach { mark ->
            val (icon, tint) = markIcon(mark.state)
            Row(Modifier.fillMaxWidth().clearAndSetSemantics { contentDescription = mark.sentence }, verticalAlignment = Alignment.Top) {
                Icon(icon, null, Modifier.padding(top = 2.dp).size(20.dp), tint = tint)
                Spacer(Modifier.width(12.dp))
                Column {
                    Text(mark.label, style = MaterialTheme.typography.labelLargeEmphasized)
                    Text(mark.detail.trim().trimEnd('.') + ".", style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
        }
    }
}

/** A fix that is on main and on this phone (or live): one row, one green check. */
@Composable
internal fun DoneRow(run: Run, marks: ProgressMarks, actions: ImprovementActions) {
    val line = doneLine(run, marks)
    Row(
        Modifier
            .fillMaxWidth()
            .clickable(onClickLabel = "See the details", role = Role.Button) { actions.review(run) }
            .heightIn(min = 64.dp)
            .padding(horizontal = 16.dp, vertical = 10.dp)
            .semantics(mergeDescendants = true) { contentDescription = "Done. ${run.displayTitle}. $line." },
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(Icons.Rounded.CheckCircle, null, Modifier.size(28.dp), tint = LocalHermesColors.current.success)
        Spacer(Modifier.width(16.dp))
        Column(Modifier.weight(1f)) {
            Text(run.displayTitle, style = MaterialTheme.typography.titleMedium, maxLines = 2, overflow = TextOverflow.Ellipsis)
            Text(line, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 2, overflow = TextOverflow.Ellipsis)
        }
    }
}

/**
 * "N fixes are on main but not on this phone" with Update: the main channel's own
 * verify-and-install, for its current release. One Update finishes all N, because every release
 * holds the ones before it.
 */
@Composable
internal fun UpdateBar(count: Int, release: Build, firstInstall: Boolean, actions: ImprovementActions, modifier: Modifier = Modifier) {
    val states by LocalAppContainer.current.installer.states.collectAsStateWithLifecycle()
    val install = states[release.id] ?: InstallState.Idle
    val note = when (install) {
        is InstallState.Downloading -> install.fraction?.let { "Downloading ${release.version}, ${(it * 100).toInt()}%" } ?: "Downloading ${release.version}"
        InstallState.Verifying -> "Checking ${release.version}"
        InstallState.AwaitingConfirmation -> "Confirm the install in Android's dialog"
        InstallState.NeedsPermission -> "Android needs your OK before Hermes can install updates."
        is InstallState.Failed -> install.reason
        else -> null
    }
    Surface(
        shape = MaterialTheme.shapes.large,
        color = MaterialTheme.colorScheme.primaryContainer,
        contentColor = MaterialTheme.colorScheme.onPrimaryContainer,
        modifier = modifier.fillMaxWidth(),
    ) {
        Row(Modifier.padding(start = 16.dp, end = 8.dp, top = 8.dp, bottom = 8.dp), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text(updateBarText(count), style = MaterialTheme.typography.bodyLarge)
                if (note != null) Text(note, style = MaterialTheme.typography.bodySmall, maxLines = 3, overflow = TextOverflow.Ellipsis)
            }
            Spacer(Modifier.width(8.dp))
            when {
                install.busy -> LoadingIndicator(Modifier.padding(horizontal = 12.dp).size(28.dp), color = MaterialTheme.colorScheme.onPrimaryContainer)
                install == InstallState.NeedsPermission -> TextButton(onClick = actions::allowInstalls, modifier = Modifier.heightIn(min = 48.dp)) { Text("Allow") }
                else -> Button(
                    onClick = { actions.install(release) },
                    shapes = ButtonDefaults.shapes(),
                    modifier = Modifier.heightIn(min = 48.dp).semantics { contentDescription = "${if (firstInstall) "Install" else "Update to"} ${release.version}" },
                ) { Text(if (firstInstall) "Install" else "Update", maxLines = 1) }
            }
        }
    }
}
