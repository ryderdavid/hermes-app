package com.ryderdavid.hermes.ui.improvements

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.HorizontalDivider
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
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.ryderdavid.hermes.data.selfbuild.Run
import com.ryderdavid.hermes.ui.theme.LocalHermesColors

/** "N fixes are ready on dev" with "Release together": opens the dialog that makes one release of them. */
@Composable
internal fun ReleaseTogetherBar(count: Int, busy: Boolean, onClick: () -> Unit, modifier: Modifier = Modifier) {
    val extra = LocalHermesColors.current
    Surface(
        shape = MaterialTheme.shapes.large,
        color = extra.successContainer,
        contentColor = extra.onSuccessContainer,
        modifier = modifier.fillMaxWidth(),
    ) {
        Row(Modifier.padding(start = 16.dp, end = 8.dp, top = 8.dp, bottom = 8.dp), verticalAlignment = Alignment.CenterVertically) {
            Text(releaseBarText(count), style = MaterialTheme.typography.bodyLarge, modifier = Modifier.weight(1f))
            Spacer(Modifier.width(8.dp))
            if (busy) LoadingIndicator(Modifier.padding(horizontal = 12.dp).size(28.dp), color = extra.onSuccessContainer)
            else Button(
                onClick = onClick,
                shapes = ButtonDefaults.shapes(),
                colors = ButtonDefaults.buttonColors(containerColor = extra.onSuccessContainer, contentColor = extra.successContainer),
                modifier = Modifier.heightIn(min = 48.dp),
            ) { Text("Release together", maxLines = 1) }
        }
    }
}

/**
 * The ready fixes, oldest first, each with what the test device saw and a tick. One line says
 * what releasing the ticked ones makes. Nothing is released with no fix ticked.
 */
@Composable
internal fun ReleaseTogetherDialog(ready: List<Run>, nextApp: String?, onRelease: (List<String>) -> Unit, onDismiss: () -> Unit) {
    val rows = remember(ready) { tickRows(ready) }
    var off by remember(ready) { mutableStateOf(emptySet<String>()) }
    var asked by remember(ready) { mutableStateOf(false) }
    val ticked = ready.filter { it.id !in off }
    val extra = LocalHermesColors.current
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Release together") },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState())) {
                rows.forEach { row ->
                    val on = row.id !in off
                    Row(
                        Modifier
                            .fillMaxWidth()
                            .heightIn(min = 56.dp)
                            .toggleable(value = on, role = Role.Checkbox) {
                                // A fix goes with what it was built on: ticking one ticks those, unticking one unticks what stands on it.
                                off = if (it) tick(ready, off, row.id) else untick(ready, off, row.id)
                                asked = false
                            }
                            .semantics { contentDescription = listOfNotNull(row.title, "Test device: ${row.device}", row.with).joinToString(". ") },
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Checkbox(checked = on, onCheckedChange = null)
                        Spacer(Modifier.width(16.dp))
                        Column(Modifier.weight(1f).padding(vertical = 6.dp)) {
                            Text(row.title, style = MaterialTheme.typography.bodyLarge, color = MaterialTheme.colorScheme.onSurface, maxLines = 2, overflow = TextOverflow.Ellipsis)
                            Text(row.device, style = MaterialTheme.typography.bodySmall, color = if (row.passed) extra.success else extra.warning, maxLines = 2, overflow = TextOverflow.Ellipsis)
                            row.with?.let { Text(it, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 2, overflow = TextOverflow.Ellipsis) }
                        }
                    }
                    HorizontalDivider()
                }
                Text(
                    releaseLine(ticked, nextApp),
                    style = MaterialTheme.typography.bodyMedium,
                    modifier = Modifier.padding(top = 12.dp).semantics { liveRegion = LiveRegionMode.Polite },
                )
                if (asked && ticked.isEmpty()) Text(
                    TICK_ONE,
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.error,
                    modifier = Modifier.padding(top = 4.dp).semantics { liveRegion = LiveRegionMode.Assertive },
                )
            }
        },
        confirmButton = {
            Button(onClick = { if (ticked.isEmpty()) asked = true else onRelease(ticked.map { it.id }) }) { Text("Release") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } },
    )
}
