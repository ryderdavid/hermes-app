package com.ryderdavid.hermes.ui.files

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.material.icons.rounded.ArrowUpward
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Folder
import androidx.compose.material.icons.rounded.FolderOpen
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.ryderdavid.hermes.core.network.friendlyMessage
import com.ryderdavid.hermes.data.files.ServerFolderListing
import com.ryderdavid.hermes.data.files.ServerFolderSource
import com.ryderdavid.hermes.data.files.breadcrumbs
import com.ryderdavid.hermes.ui.components.LoadingState
import com.ryderdavid.hermes.ui.components.MessageState
import com.ryderdavid.hermes.ui.components.TooltipIconButton
import com.ryderdavid.hermes.ui.components.segmentShape

/**
 * A full-screen browser of folders on the gateway host (Flutter
 * ServerFolderPicker): directories only, ending in "Use this folder".
 * Nothing above a locked dashboard root can be reached.
 */
@Composable
fun ServerFolderPickerDialog(source: ServerFolderSource, onDismiss: () -> Unit, onPick: (String) -> Unit) {
    var listing by remember { mutableStateOf<ServerFolderListing?>(null) }
    var requested by remember { mutableStateOf<String?>(null) }
    var error by remember { mutableStateOf<String?>(null) }
    var loading by remember { mutableStateOf(true) }
    var generation by remember { mutableIntStateOf(0) }

    LaunchedEffect(requested, generation) {
        loading = true
        error = null
        try {
            listing = source.list(requested)
        } catch (e: Throwable) {
            if (e is kotlinx.coroutines.CancellationException) throw e
            error = e.friendlyMessage()
        }
        loading = false
    }

    Dialog(onDismissRequest = onDismiss, properties = DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false)) {
        BackHandler(enabled = listing?.parent != null) { requested = listing?.parent }
        Scaffold(
            topBar = {
                TopAppBar(
                    title = { Text("Choose a folder") },
                    navigationIcon = { TooltipIconButton(Icons.Rounded.Close, "Close", onDismiss) },
                    actions = {
                        listing?.parent?.let { up -> TooltipIconButton(Icons.Rounded.ArrowUpward, "Up one folder", { requested = up }) }
                    },
                    colors = TopAppBarDefaults.topAppBarColors(containerColor = MaterialTheme.colorScheme.surface),
                )
            },
            bottomBar = {
                val current = listing
                Surface(color = MaterialTheme.colorScheme.surfaceContainer) {
                    Row(
                        Modifier.fillMaxWidth().navigationBarsPadding().padding(horizontal = 16.dp, vertical = 12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(
                            current?.path ?: "",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f),
                        )
                        Spacer(Modifier.size(12.dp))
                        Button(onClick = { current?.let { onPick(it.path) } }, enabled = current != null && !loading, shapes = ButtonDefaults.shapes()) {
                            Text("Use this folder")
                        }
                    }
                }
            },
            containerColor = MaterialTheme.colorScheme.surface,
        ) { padding ->
            Box(Modifier.fillMaxSize().padding(padding)) {
                val current = listing
                when {
                    error != null -> MessageState(
                        Icons.Rounded.FolderOpen, "Couldn't open this folder", body = error,
                        actionLabel = "Try again", onAction = { generation++ }, isError = true,
                    )
                    current == null || loading && current.directories.isEmpty() -> LoadingState()
                    else -> FolderBrowser(current, onOpen = { requested = it })
                }
            }
        }
    }
}

@Composable
private fun FolderBrowser(listing: ServerFolderListing, onOpen: (String) -> Unit) {
    LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(16.dp, 0.dp, 16.dp, 24.dp)) {
        item(key = "crumbs") {
            Column(Modifier.padding(bottom = 8.dp)) {
                Row(
                    Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    val crumbs = breadcrumbs(listing.path, listing.lockedRoot)
                    crumbs.forEachIndexed { i, (label, target) ->
                        if (i > 0) Icon(Icons.AutoMirrored.Rounded.KeyboardArrowRight, null, Modifier.size(16.dp), tint = MaterialTheme.colorScheme.onSurfaceVariant)
                        TextButton(onClick = { onOpen(target) }, enabled = i < crumbs.lastIndex) { Text(label, maxLines = 1) }
                    }
                }
                listing.lockedRoot?.let {
                    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(start = 12.dp)) {
                        Icon(Icons.Rounded.Lock, null, Modifier.size(16.dp), tint = MaterialTheme.colorScheme.onSurfaceVariant)
                        Spacer(Modifier.size(6.dp))
                        Text("The dashboard only allows folders inside $it", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
            }
        }
        if (listing.directories.isEmpty()) {
            item(key = "empty") {
                Box(Modifier.fillMaxWidth().heightIn(min = 280.dp)) {
                    MessageState(Icons.Rounded.FolderOpen, "No folders inside", body = "You can use this folder, or go up and pick another.")
                }
            }
        }
        itemsIndexed(listing.directories, key = { _, d -> d.path }) { i, dir ->
            val shape = segmentShape(i, listing.directories.size)
            Surface(
                onClick = { onOpen(dir.path) },
                shape = shape,
                color = MaterialTheme.colorScheme.surfaceContainer,
                modifier = Modifier.fillMaxWidth().padding(bottom = 2.dp).clip(shape),
            ) {
                Row(Modifier.heightIn(min = 56.dp).padding(horizontal = 16.dp, vertical = 12.dp), verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Rounded.Folder, null, tint = MaterialTheme.colorScheme.primary)
                    Spacer(Modifier.size(16.dp))
                    Text(dir.name, style = MaterialTheme.typography.bodyLarge, modifier = Modifier.weight(1f), maxLines = 1, overflow = TextOverflow.Ellipsis)
                    Icon(Icons.AutoMirrored.Rounded.KeyboardArrowRight, null, tint = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
        }
    }
}
