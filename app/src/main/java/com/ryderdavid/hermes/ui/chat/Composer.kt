package com.ryderdavid.hermes.ui.chat

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.ArrowUpward
import androidx.compose.material.icons.rounded.AttachFile
import androidx.compose.material.icons.rounded.Bolt
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Description
import androidx.compose.material.icons.rounded.ExpandMore
import androidx.compose.material.icons.rounded.Image
import androidx.compose.material.icons.rounded.Stop
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.DropdownMenuPopup
import androidx.compose.material3.DropdownMenuGroup
import androidx.compose.material3.MenuDefaults
import androidx.compose.material3.FilledIconButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.InputChip
import androidx.compose.material3.LoadingIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import coil3.compose.AsyncImage
import com.ryderdavid.hermes.data.chat.Attachment

/**
 * The chat composer: a floating extraLarge card on surfaceContainerHigh with
 * the text field on top and one row of controls under it. Send becomes Stop
 * while a turn runs (icon swap with a spatial scale; the button's shape
 * morphs on press via IconButtonDefaults.shapes()).
 */
@Composable
fun Composer(
    text: TextFieldValue,
    onTextChange: (TextFieldValue) -> Unit,
    attachments: List<Attachment>,
    attaching: Boolean,
    running: Boolean,
    canSend: Boolean,
    sendOnEnter: Boolean,
    modelLabel: String?,
    onSend: () -> Unit,
    onStop: () -> Unit,
    onPickImages: () -> Unit,
    onPickFiles: () -> Unit,
    onRemoveAttachment: (Attachment) -> Unit,
    onOpenModels: () -> Unit,
    modifier: Modifier = Modifier,
    listening: Boolean = false,
    folded: Boolean = false,
    onUnfold: () -> Unit = {},
    voiceInput: (@Composable () -> Unit)? = null,
    onOpenStarters: (() -> Unit)? = null,
    /** On Home the composer starts a new chat: no attachments or model yet, those belong to the chat. */
    launcher: Boolean = false,
    placeholder: String = "Message Hermes",
) {
    val isFolded = folded && !listening
    val showStop = running && !canSend
    // One tap on the folded pill both unfolds it and puts the cursor in the field:
    // the tap arms this flag, and the expanded field claims focus once it is composed.
    val fieldFocus = remember { FocusRequester() }
    val keyboard = LocalSoftwareKeyboardController.current
    var focusOnUnfold by remember { mutableStateOf(false) }
    LaunchedEffect(isFolded, focusOnUnfold) {
        if (!isFolded && focusOnUnfold) {
            fieldFocus.requestFocus()
            keyboard?.show()
            focusOnUnfold = false
        }
    }
    Surface(
        color = MaterialTheme.colorScheme.surfaceContainerHigh,
        shape = if (isFolded) CircleShape else MaterialTheme.shapes.extraLarge,
        // Floats over the transcript: M3 Expressive level-3 elevation, with a hairline
        // outline so the bubble reads in dark theme where shadows barely show.
        shadowElevation = 6.dp,
        tonalElevation = 3.dp,
        // Dictation outlines the composer in primary so the listening state reads at a glance.
        border = if (listening) BorderStroke(2.dp, MaterialTheme.colorScheme.primary)
            else BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.4f)),
        modifier = modifier.widthIn(max = 840.dp).fillMaxWidth(),
    ) {
        if (isFolded) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = 52.dp)
                    .padding(horizontal = 6.dp, vertical = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                if (launcher) Spacer(Modifier.size(10.dp)) else AttachMenu(onPickImages, onPickFiles)
                val preview = text.text.replace('\n', ' ').trim()
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .heightIn(min = 48.dp)
                        .clickable(onClickLabel = "Expand composer") {
                            focusOnUnfold = true
                            onUnfold()
                        }
                        .padding(horizontal = 6.dp),
                    contentAlignment = Alignment.CenterStart,
                ) {
                    Text(
                        text = preview.ifEmpty { if (running) "Steer the agent…" else placeholder },
                        style = MaterialTheme.typography.bodyLarge,
                        color = if (preview.isEmpty()) MaterialTheme.colorScheme.onSurfaceVariant else MaterialTheme.colorScheme.onSurface,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                voiceInput?.invoke()
                FilledIconButton(
                    onClick = { if (showStop) onStop() else onSend() },
                    enabled = showStop || canSend,
                    shapes = IconButtonDefaults.shapes(),
                    colors = if (showStop) IconButtonDefaults.filledIconButtonColors(
                        containerColor = MaterialTheme.colorScheme.inverseSurface,
                        contentColor = MaterialTheme.colorScheme.inverseOnSurface,
                    ) else IconButtonDefaults.filledIconButtonColors(),
                    modifier = Modifier.size(44.dp),
                ) {
                    AnimatedContent(showStop, transitionSpec = { scaleIn() togetherWith scaleOut() }, label = "send-folded") { stop ->
                        if (stop) Icon(Icons.Rounded.Stop, "Stop") else Icon(Icons.Rounded.ArrowUpward, "Send")
                    }
                }
            }
            return@Surface
        }
        Column(Modifier.animateContentSize().padding(top = 6.dp, bottom = 6.dp)) {
            AnimatedVisibility(attachments.isNotEmpty() || attaching) {
                LazyRow(
                    contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    items(attachments, key = { it.dataUrl.hashCode() }) { a ->
                        InputChip(
                            selected = false,
                            onClick = { onRemoveAttachment(a) },
                            label = { Text(a.name, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.widthIn(max = 140.dp)) },
                            avatar = {
                                if (a.previewUri != null) {
                                    AsyncImage(a.previewUri, null, contentScale = ContentScale.Crop, modifier = Modifier.size(24.dp).clip(MaterialTheme.shapes.small))
                                } else {
                                    Icon(Icons.Rounded.Description, null, Modifier.size(18.dp))
                                }
                            },
                            trailingIcon = { Icon(Icons.Rounded.Close, "Remove ${a.name}", Modifier.size(18.dp)) },
                        )
                    }
                    if (attaching) item { LoadingIndicator(Modifier.size(32.dp)) }
                }
            }
            // The placeholder lives in the decoration box so it lines up with the
            // text, and the padding sits inside the field so the whole area takes taps.
            BasicTextField(
                value = text,
                onValueChange = onTextChange,
                textStyle = MaterialTheme.typography.bodyLarge.copy(color = MaterialTheme.colorScheme.onSurface),
                cursorBrush = SolidColor(MaterialTheme.colorScheme.primary),
                maxLines = 8,
                keyboardOptions = KeyboardOptions(
                    capitalization = KeyboardCapitalization.Sentences,
                    imeAction = if (sendOnEnter) ImeAction.Send else ImeAction.Default,
                ),
                keyboardActions = KeyboardActions(onSend = { if (canSend) onSend() }),
                modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp).focusRequester(fieldFocus),
                decorationBox = { inner ->
                    Box(
                        Modifier.padding(horizontal = 18.dp, vertical = 12.dp),
                        contentAlignment = Alignment.CenterStart,
                    ) {
                        if (text.text.isEmpty()) {
                            Text(
                                if (listening) "Listening…" else if (running) "Steer the agent…" else placeholder,
                                style = MaterialTheme.typography.bodyLarge,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                        inner()
                    }
                },
            )
            Row(Modifier.padding(horizontal = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                if (!launcher) AttachMenu(onPickImages, onPickFiles)
                if (onOpenStarters != null) {
                    IconButton(onClick = onOpenStarters, shapes = IconButtonDefaults.shapes()) { Icon(Icons.Rounded.Bolt, "Starters") }
                }
                if (!launcher) Surface(
                    onClick = onOpenModels,
                    shape = MaterialTheme.shapes.extraLarge,
                    color = MaterialTheme.colorScheme.surfaceContainerHighest,
                    modifier = Modifier.heightIn(min = 40.dp),
                ) {
                    Row(Modifier.padding(start = 12.dp, end = 8.dp, top = 8.dp, bottom = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                        Icon(Icons.Rounded.AutoAwesome, null, Modifier.size(16.dp), tint = MaterialTheme.colorScheme.primary)
                        Spacer(Modifier.size(6.dp))
                        Text(
                            modelLabel ?: "Default model",
                            style = MaterialTheme.typography.labelLarge,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.widthIn(max = if (onOpenStarters != null) 132.dp else 180.dp),
                        )
                        Icon(Icons.Rounded.ExpandMore, null, Modifier.size(18.dp))
                    }
                }
                Spacer(Modifier.weight(1f))
                voiceInput?.invoke()
                val showStop = running && !canSend
                FilledIconButton(
                    onClick = { if (showStop) onStop() else onSend() },
                    enabled = showStop || canSend,
                    shapes = IconButtonDefaults.shapes(),
                    colors = if (showStop) IconButtonDefaults.filledIconButtonColors(
                        containerColor = MaterialTheme.colorScheme.inverseSurface,
                        contentColor = MaterialTheme.colorScheme.inverseOnSurface,
                    ) else IconButtonDefaults.filledIconButtonColors(),
                    modifier = Modifier.size(48.dp),
                ) {
                    AnimatedContent(showStop, transitionSpec = { scaleIn() togetherWith scaleOut() }, label = "send") { stop ->
                        if (stop) Icon(Icons.Rounded.Stop, "Stop") else Icon(Icons.Rounded.ArrowUpward, "Send")
                    }
                }
            }
        }
    }
}

@Composable
private fun AttachMenu(onPickImages: () -> Unit, onPickFiles: () -> Unit) {
    var open by remember { mutableStateOf(false) }
    Box {
        IconButton(onClick = { open = true }, shapes = IconButtonDefaults.shapes()) { Icon(Icons.Rounded.Add, "Attach") }
        DropdownMenuPopup(expanded = open, onDismissRequest = { open = false }) {
            DropdownMenuGroup(shapes = MenuDefaults.groupShape(0, 1)) {
                DropdownMenuItem(
                    text = { Text("Photos") },
                    leadingIcon = { Icon(Icons.Rounded.Image, null) },
                    onClick = { open = false; onPickImages() },
                    shape = MenuDefaults.leadingItemShape,
                )
                DropdownMenuItem(
                    text = { Text("Files") },
                    leadingIcon = { Icon(Icons.Rounded.AttachFile, null) },
                    onClick = { open = false; onPickFiles() },
                    shape = MenuDefaults.trailingItemShape,
                )
            }
        }
    }
}
