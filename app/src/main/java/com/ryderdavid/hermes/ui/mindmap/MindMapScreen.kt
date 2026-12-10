package com.ryderdavid.hermes.ui.mindmap

import android.content.ClipData
import android.content.Context
import android.content.Intent
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.union
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.FormatIndentDecrease
import androidx.compose.material.icons.automirrored.rounded.FormatIndentIncrease
import androidx.compose.material.icons.automirrored.rounded.FormatListBulleted
import androidx.compose.material.icons.automirrored.rounded.Redo
import androidx.compose.material.icons.automirrored.rounded.Undo
import androidx.compose.material.icons.rounded.AccountTree
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.CenterFocusStrong
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.DriveFileRenameOutline
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.FitScreen
import androidx.compose.material.icons.rounded.IosShare
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material.icons.rounded.SubdirectoryArrowRight
import androidx.compose.material.icons.rounded.SyncProblem
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.DropdownMenuGroup
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.DropdownMenuPopup
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.InputChip
import androidx.compose.material3.InputChipDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.MenuDefaults
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.core.content.FileProvider
import androidx.lifecycle.viewmodel.compose.viewModel
import com.ryderdavid.hermes.data.mindmap.MindMapExport
import com.ryderdavid.hermes.data.mindmap.mindMapFileName
import com.ryderdavid.hermes.ui.components.FluentIcons
import com.ryderdavid.hermes.ui.components.HermesScaffold
import com.ryderdavid.hermes.ui.components.LoadingState
import com.ryderdavid.hermes.ui.components.LocalHeaderInset
import com.ryderdavid.hermes.ui.components.TooltipIconButton
import com.ryderdavid.hermes.ui.util.LocalAppContainer
import com.ryderdavid.hermes.ui.util.LocalHaptics
import java.io.File
import kotlinx.coroutines.launch

/** The mind map editor: the map (or its outline), with the few controls a map needs. */
@Composable
fun MindMapScreen(name: String, onBack: () -> Unit) {
    val container = LocalAppContainer.current
    val vm = viewModel(key = "mindmap-$name") { MindMapViewModel(container.mindMaps, container.mindMapAssist, name, container.appScope) }
    val snackbar = remember { SnackbarHostState() }
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val haptics = LocalHaptics.current
    val handle = remember { MapViewHandle() }
    val density = LocalDensity.current
    val typography = MaterialTheme.typography
    val measurer = rememberTextMeasurer(cacheSize = 0)
    var menu by remember { mutableStateOf(false) }
    var renaming by remember { mutableStateOf(false) }
    var deleting by remember { mutableStateOf(false) }

    LaunchedEffect(vm.message) {
        val text = vm.message ?: return@LaunchedEffect
        vm.message = null
        snackbar.showSnackbar(text)
    }

    fun share(fileName: String, mime: String, content: () -> String) {
        scope.launch {
            vm.save()
            runCatching { shareText(context, fileName, mime, content()) }.onFailure { vm.message = "Couldn't share this map" }
        }
    }

    HermesScaffold(
        title = vm.title,
        onBack = onBack,
        collapsible = false,
        snackbarHostState = snackbar,
        contentWindowInsets = WindowInsets(0, 0, 0, 0),
        actions = {
            TooltipIconButton(Icons.AutoMirrored.Rounded.Undo, "Undo", { haptics.tick(); vm.undo() }, enabled = vm.canUndo)
            TooltipIconButton(Icons.AutoMirrored.Rounded.Redo, "Redo", { haptics.tick(); vm.redo() }, enabled = vm.canRedo)
            if (vm.outline) {
                TooltipIconButton(Icons.Rounded.AccountTree, "Map view", { vm.outline = false })
            } else {
                TooltipIconButton(Icons.AutoMirrored.Rounded.FormatListBulleted, "Outline view", { vm.outline = true })
            }
            Box {
                TooltipIconButton(Icons.Rounded.MoreVert, "More", { menu = true })
                DropdownMenuPopup(expanded = menu, onDismissRequest = { menu = false }) {
                    val selected = vm.selectedId
                    val focused = vm.focusId != null
                    val canFocus = selected != null && selected != vm.map.root.id && selected != vm.focusId
                    val items = buildList {
                        if (!vm.outline) add(MenuEntry("Fit to screen", Icons.Rounded.FitScreen) { handle.fit() })
                        if (canFocus) add(MenuEntry("Focus on branch", Icons.Rounded.CenterFocusStrong) { vm.focus(selected!!) })
                        else if (focused) add(MenuEntry("Exit focus", Icons.Rounded.Close) { vm.exitFocus() })
                        else add(MenuEntry("Focus on branch", Icons.Rounded.CenterFocusStrong, enabled = false) {})
                        add(MenuEntry("Export OPML", Icons.Rounded.IosShare) {
                            share(mindMapFileName(vm.title) + ".opml", "text/x-opml") { MindMapExport.opml(vm.map) }
                        })
                        add(MenuEntry("Export Canvas", Icons.Rounded.IosShare) {
                            share(mindMapFileName(vm.title) + ".canvas", "application/json") {
                                // The whole map, laid out two-sided at this phone's text size, in dp.
                                val metrics = MapMetrics(density, typography)
                                val scene = SceneBuilder(metrics, measurer).build(MindMapExport.unfolded(vm.map.root), true, null, "", "", null, animate = false)
                                MindMapExport.canvas(scene.layout.scaled(1f / metrics.density))
                            }
                        })
                        add(MenuEntry("Share Markdown", Icons.Rounded.IosShare) {
                            share(mindMapFileName(vm.title) + ".md", "text/markdown") { vm.markdown() }
                        })
                        add(MenuEntry("Rename", Icons.Rounded.DriveFileRenameOutline) { renaming = true })
                        add(MenuEntry("Delete", Icons.Rounded.DeleteOutline) { deleting = true })
                    }
                    DropdownMenuGroup(shapes = MenuDefaults.groupShape(0, 1)) {
                        items.forEachIndexed { i, entry ->
                            DropdownMenuItem(
                                text = { Text(entry.label) },
                                leadingIcon = { Icon(entry.icon, null) },
                                enabled = entry.enabled,
                                onClick = { menu = false; entry.action() },
                                shape = MenuDefaults.itemShape(i, items.size).shape,
                            )
                        }
                    }
                }
            }
        },
    ) { _ ->
        val top = LocalHeaderInset.current
        val navBottom = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()
        Box(Modifier.fillMaxSize()) {
            when {
                vm.loading -> LoadingState()
                vm.outline -> MindMapOutline(vm, PaddingValues(top = top + 8.dp + (if (vm.focusId != null) 44.dp else 0.dp) + (if (vm.conflict != null) 72.dp else 0.dp), bottom = navBottom + 320.dp))
                else -> MindMapCanvas(vm, topInset = top + (if (vm.focusId != null) 44.dp else 0.dp), bottomInset = navBottom, handle = handle)
            }

            Column(
                Modifier.padding(top = top).padding(horizontal = 12.dp).fillMaxWidth(),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                AnimatedVisibility(vm.conflict != null) {
                    ConflictBanner(onKeepMine = vm::keepMine, onLoadTheirs = vm::loadTheirs)
                }
                AnimatedVisibility(vm.focusId != null, enter = fadeIn() + scaleIn(initialScale = 0.9f), exit = fadeOut() + scaleOut(targetScale = 0.9f)) {
                    val text = vm.focusId?.let { vm.map.find(it)?.text }.orEmpty()
                    InputChip(
                        selected = true,
                        onClick = vm::exitFocus,
                        label = { Text("Focused on ${text.ifBlank { "this branch" }}", maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.widthIn(max = 240.dp)) },
                        leadingIcon = { Icon(Icons.Rounded.CenterFocusStrong, null, Modifier.size(InputChipDefaults.IconSize)) },
                        trailingIcon = { Icon(Icons.Rounded.Close, "Exit focus", Modifier.size(InputChipDefaults.IconSize)) },
                    )
                }
            }

            // One bar at the bottom: typing tools while the keyboard is up, node tools while a node is selected.
            val editing = vm.editing
            val selected = vm.selectedId
            val mode = when {
                vm.loading -> 0
                editing != null -> 1
                !vm.outline && vm.ghosts?.loading == false -> 3
                selected != null && !vm.outline -> 2
                else -> 0
            }
            Box(
                Modifier
                    .align(Alignment.BottomCenter)
                    .windowInsetsPadding(WindowInsets.ime.union(WindowInsets.navigationBars))
                    .padding(horizontal = 12.dp)
                    .padding(bottom = 12.dp),
            ) {
                AnimatedContent(mode, transitionSpec = { (fadeIn() + scaleIn(initialScale = 0.92f)) togetherWith (fadeOut() + scaleOut(targetScale = 0.92f)) using androidx.compose.animation.SizeTransform(clip = false) }, label = "bar") { m ->
                    when (m) {
                        1 -> EditBar(vm)
                        2 -> SelectionBar(vm)
                        3 -> SuggestionBar(vm)
                        else -> Spacer(Modifier.size(1.dp))
                    }
                }
            }
        }
    }

    if (renaming) {
        RenameDialog(vm.title, onDismiss = { renaming = false }, onSave = { renaming = false; vm.rename(it) })
    }
    if (deleting) {
        val count = vm.map.nodeCount
        AlertDialog(
            onDismissRequest = { deleting = false },
            title = { Text("Delete this map?") },
            text = { Text("“${vm.title}” and its ${if (count == 1) "1 node" else "$count nodes"} will be removed. This can't be undone.") },
            confirmButton = {
                TextButton(
                    onClick = {
                        deleting = false
                        scope.launch { vm.deleteMap(); onBack() }
                    },
                    colors = ButtonDefaults.textButtonColors(contentColor = MaterialTheme.colorScheme.error),
                ) { Text("Delete") }
            },
            dismissButton = { TextButton(onClick = { deleting = false }) { Text("Cancel") } },
        )
    }
}

private class MenuEntry(val label: String, val icon: ImageVector, val enabled: Boolean = true, val action: () -> Unit)

/** The floating pill the bottom bars share, matching the header's pills. */
@Composable
private fun BarPill(content: @Composable () -> Unit) {
    Surface(
        shape = CircleShape,
        color = MaterialTheme.colorScheme.surfaceContainerHigh,
        shadowElevation = 3.dp,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.4f)),
    ) {
        Row(
            Modifier.height(56.dp).horizontalScroll(rememberScrollState()).padding(horizontal = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(2.dp),
        ) { content() }
    }
}

/** Above the keyboard while typing: the next node, in one tap. */
@Composable
private fun EditBar(vm: MindMapViewModel) {
    val id = vm.editing?.id
    val isRoot = id == vm.display.id
    val haptics = LocalHaptics.current
    BarPill {
        TextButton(onClick = { haptics.tick(); vm.finishEdit(MindMapViewModel.Then.Sibling) }, enabled = !isRoot) {
            Icon(Icons.Rounded.Add, null, Modifier.size(18.dp))
            Spacer(Modifier.width(6.dp))
            Text("Sibling")
        }
        TextButton(onClick = { haptics.tick(); vm.finishEdit(MindMapViewModel.Then.Child) }) {
            Icon(Icons.Rounded.SubdirectoryArrowRight, null, Modifier.size(18.dp))
            Spacer(Modifier.width(6.dp))
            Text("Child")
        }
        TooltipIconButton(Icons.AutoMirrored.Rounded.FormatIndentDecrease, "Outdent", { id?.let(vm::outdent) }, enabled = !isRoot)
        TooltipIconButton(Icons.AutoMirrored.Rounded.FormatIndentIncrease, "Indent", { id?.let(vm::indent) }, enabled = !isRoot)
        Spacer(Modifier.width(2.dp))
        FilledTonalButton(onClick = { vm.finishEdit(MindMapViewModel.Then.Stop) }) { Text("Done") }
    }
}

/** With a node selected in the map: what you can do to it that is not adding. */
@Composable
private fun SelectionBar(vm: MindMapViewModel) {
    val id = vm.selectedId ?: return
    val isRoot = id == vm.display.id
    val haptics = LocalHaptics.current
    BarPill {
        if (vm.assist.available) {
            val busy = vm.ghosts?.let { it.parentId == id && it.loading } == true
            FilledTonalButton(onClick = { haptics.tick(); vm.expand(id) }, enabled = !busy) {
                Icon(FluentIcons.Sparkle, null, Modifier.size(18.dp))
                Spacer(Modifier.width(6.dp))
                Text("Expand")
            }
            Spacer(Modifier.width(2.dp))
        }
        TooltipIconButton(Icons.Rounded.Edit, "Edit text", { vm.startEdit(id) })
        if (!isRoot) {
            TooltipIconButton(Icons.Rounded.CenterFocusStrong, "Focus on branch", { vm.focus(id) })
            TooltipIconButton(Icons.Rounded.DeleteOutline, "Delete", { haptics.reject(); vm.delete(id) })
        }
    }
}

/** Suggestions are only ever added by the person: one by one on the map, or all at once here. */
@Composable
private fun SuggestionBar(vm: MindMapViewModel) {
    val count = vm.ghosts?.items?.size ?: return
    val haptics = LocalHaptics.current
    BarPill {
        Spacer(Modifier.width(12.dp))
        Icon(FluentIcons.Sparkle, null, Modifier.size(18.dp), tint = MaterialTheme.colorScheme.primary)
        Spacer(Modifier.width(8.dp))
        Text(if (count == 1) "1 suggestion" else "$count suggestions", style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Spacer(Modifier.width(8.dp))
        TextButton(onClick = { vm.dismissGhosts() }) { Text("Dismiss", color = MaterialTheme.colorScheme.onSurfaceVariant) }
        FilledTonalButton(onClick = { haptics.confirm(); vm.acceptAllGhosts() }) { Text("Add all") }
    }
}

@Composable
private fun ConflictBanner(onKeepMine: () -> Unit, onLoadTheirs: () -> Unit) {
    Surface(
        shape = MaterialTheme.shapes.extraLarge,
        color = MaterialTheme.colorScheme.tertiaryContainer,
        contentColor = MaterialTheme.colorScheme.onTertiaryContainer,
        shadowElevation = 3.dp,
        modifier = Modifier.widthIn(max = 560.dp).fillMaxWidth(),
    ) {
        Row(Modifier.padding(start = 16.dp, end = 6.dp, top = 6.dp, bottom = 6.dp), verticalAlignment = Alignment.CenterVertically) {
            Icon(Icons.Rounded.SyncProblem, null, Modifier.size(20.dp))
            Spacer(Modifier.width(10.dp))
            Text("This map was changed somewhere else.", style = MaterialTheme.typography.bodyMedium, modifier = Modifier.weight(1f))
            TextButton(onClick = onLoadTheirs) { Text("Load theirs") }
            TextButton(onClick = onKeepMine) { Text("Keep mine") }
        }
    }
}

@Composable
private fun RenameDialog(current: String, onDismiss: () -> Unit, onSave: (String) -> Unit) {
    var value by remember { mutableStateOf(TextFieldValue(current, TextRange(0, current.length))) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Rename map") },
        text = {
            OutlinedTextField(
                value, { value = it },
                label = { Text("Name") },
                singleLine = true,
                shape = MaterialTheme.shapes.large,
            )
        },
        confirmButton = { TextButton(onClick = { onSave(value.text.trim()) }, enabled = value.text.isNotBlank()) { Text("Save") } },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } },
    )
}

/** Writes [content] to the app's shared cache folder and opens the share sheet on it. */
private fun shareText(context: Context, fileName: String, mime: String, content: String) {
    val dir = File(context.cacheDir, "shared").apply { mkdirs() }
    dir.listFiles()?.forEach { it.delete() } // Only the latest shared file is kept.
    val file = File(dir, fileName).apply { writeText(content) }
    val uri = FileProvider.getUriForFile(context, "${context.packageName}.files", file)
    val send = Intent(Intent.ACTION_SEND).apply {
        type = mime
        putExtra(Intent.EXTRA_STREAM, uri)
        clipData = ClipData.newRawUri(fileName, uri)
        addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
    }
    context.startActivity(Intent.createChooser(send, fileName))
}
