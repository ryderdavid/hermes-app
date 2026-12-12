package com.ryderdavid.hermes.ui.improvements

import android.graphics.BitmapFactory
import android.net.Uri
import androidx.compose.foundation.Image
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.wrapContentHeight
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.LoadingIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.ryderdavid.hermes.core.network.friendlyMessage
import com.ryderdavid.hermes.data.selfbuild.Build
import com.ryderdavid.hermes.data.selfbuild.DeviceCheck
import com.ryderdavid.hermes.ui.util.LocalWorkspace

/**
 * What happened when the gateway opened this build on the owner's test device before offering
 * it: one sentence, and the screenshot the device took when there is one (protocol §2 and §6).
 */
@Composable
internal fun DeviceCheckLine(build: Build) {
    val check = build.deviceCheck
    var showing by remember(build.id) { mutableStateOf(false) }
    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Text(
            DeviceCheck.lineOf(check),
            style = MaterialTheme.typography.bodyMedium,
            // "Not tried" is not a pass: it is said in the quieter colour, never the confirming one.
            color = if (check?.passed == true) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.onSurfaceVariant,
        )
        DeviceCheck.timingOf(check)?.let {
            Text(it, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        check?.fix?.takeIf { it.isNotBlank() && !check.passed }?.let {
            Text(it, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        if (check?.hasScreenshot == true && build.id.isNotBlank()) {
            TextButton(onClick = { showing = true }, modifier = Modifier.heightIn(min = 48.dp)) { Text("See the screenshot") }
        }
    }
    if (showing) DeviceScreenshotDialog(build) { showing = false }
}

/** The run card's one line (under the summary). A tap shows the screenshot when the device took one. */
@Composable
internal fun DeviceCheckCardLine(build: Build, line: String) {
    val canShow = build.deviceCheck?.hasScreenshot == true && build.id.isNotBlank()
    var showing by remember(build.id) { mutableStateOf(false) }
    Text(
        line,
        style = MaterialTheme.typography.bodyMedium,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        maxLines = 2,
        overflow = TextOverflow.Ellipsis,
        modifier = if (!canShow) Modifier else Modifier
            .clip(MaterialTheme.shapes.small)
            .clickable(onClickLabel = "See the screenshot", role = Role.Button) { showing = true }
            .heightIn(min = 48.dp)
            .wrapContentHeight(Alignment.CenterVertically),
    )
    if (showing) DeviceScreenshotDialog(build) { showing = false }
}

private sealed interface Shot {
    data object Loading : Shot
    data class Ready(val image: ImageBitmap) : Shot
    data class Failed(val why: String) : Shot
}

@Composable
internal fun DeviceScreenshotDialog(build: Build, onDismiss: () -> Unit) {
    val dashboard = LocalWorkspace.current.dashboard
    val shot by produceState<Shot>(Shot.Loading, build.id) {
        value = runCatching {
            val (bytes, _) = dashboard.bytes("selfbuild/builds/${Uri.encode(build.id)}/device.png")
            BitmapFactory.decodeByteArray(bytes, 0, bytes.size)?.asImageBitmap()
        }.fold(
            onSuccess = { image -> image?.let { Shot.Ready(it) } ?: Shot.Failed("The gateway sent something that is not a picture.") },
            onFailure = { error ->
                if (error is kotlinx.coroutines.CancellationException) throw error
                Shot.Failed(error.friendlyMessage())
            },
        )
    }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(build.deviceCheck?.device?.takeIf { it.isNotBlank() }?.let { "On $it" } ?: "On the test device") },
        text = {
            Box(Modifier.fillMaxWidth().heightIn(min = 120.dp), contentAlignment = Alignment.Center) {
                when (val s = shot) {
                    Shot.Loading -> LoadingIndicator(Modifier.size(40.dp))
                    is Shot.Failed -> Text("The screenshot could not be loaded. ${s.why}", style = MaterialTheme.typography.bodyMedium)
                    is Shot.Ready -> Image(
                        s.image,
                        contentDescription = "Screenshot of ${build.version} on the test device",
                        contentScale = ContentScale.FillWidth,
                        modifier = Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(vertical = 4.dp),
                    )
                }
            }
        },
        confirmButton = { TextButton(onClick = onDismiss) { Text("Close") } },
    )
}
