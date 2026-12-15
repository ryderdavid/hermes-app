package com.ryderdavid.hermes.ui.chat

import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.platform.testTag
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.SizeTransform
import androidx.compose.animation.core.snap
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.indication
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.ArrowUpward
import androidx.compose.material.icons.rounded.AttachFile
import androidx.compose.material.icons.rounded.Bolt
import androidx.compose.material.icons.rounded.GridView
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Description
import androidx.compose.material.icons.rounded.ExpandMore
import androidx.compose.material.icons.rounded.Image
import androidx.compose.material.icons.rounded.Stop
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.RocketLaunch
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
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.semantics.Role
import androidx.compose.foundation.selection.toggleable
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntSize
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
    modelProvider: String? = null,
    listening: Boolean = false,
    folded: Boolean = false,
    onUnfold: () -> Unit = {},
    voiceInput: (@Composable () -> Unit)? = null,
    onOpenStarters: (() -> Unit)? = null,
    /** On Home the composer starts a new chat: no attachments yet; the model pill picks the new chat's model. */
    launcher: Boolean = false,
    placeholder: String = "Message Hermes",
    subscriptionUsage: com.ryderdavid.hermes.data.usage.ProviderUsage? = null,
    /** Share of the chat's context left (0..100), drawn as the ring around the provider icon. */
    contextPercentLeft: Int? = null,
    visualMode: Boolean? = null,
    onToggleVisualMode: (() -> Unit)? = null,
    /** Autopilot (project-chat-autopilot): null hides the pill; true sends to a worker on [autopilotBoard]. */
    autopilot: Boolean? = null,
    onToggleAutopilot: (() -> Unit)? = null,
    autopilotBoard: String? = null,
    /** False hides the model pill (the live worker's Steer composer steers a worker whose model is fixed). */
    showModelPill: Boolean = true,
) {
    val isFolded = folded && !listening
    val showStop = running && !canSend
    val autopilotOn = autopilot == true && !showStop
    val sendColors = when {
        showStop -> IconButtonDefaults.filledIconButtonColors(
            containerColor = MaterialTheme.colorScheme.inverseSurface,
            contentColor = MaterialTheme.colorScheme.inverseOnSurface,
        )
        autopilotOn -> IconButtonDefaults.filledIconButtonColors(
            containerColor = MaterialTheme.colorScheme.tertiary,
            contentColor = MaterialTheme.colorScheme.onTertiary,
        )
        else -> IconButtonDefaults.filledIconButtonColors()
    }
    val sendState = if (showStop) 2 else if (autopilotOn) 1 else 0
    val sendIcon: @Composable (Int) -> Unit = { state ->
        when (state) {
            2 -> Icon(Icons.Rounded.Stop, "Stop")
            1 -> Icon(Icons.Rounded.RocketLaunch, "Send to a worker")
            else -> Icon(Icons.Rounded.ArrowUpward, "Send")
        }
    }
    // One tap on the folded pill both unfolds it and puts the cursor in the field:
    // the tap arms this flag, and the expanded field claims focus once it is composed.
    val fieldFocus = remember { FocusRequester() }
    val pillPress = remember { MutableInteractionSource() }
    val keyboard = LocalSoftwareKeyboardController.current
    var focusOnUnfold by remember { mutableStateOf(false) }
    LaunchedEffect(isFolded, focusOnUnfold) {
        if (!isFolded && focusOnUnfold) {
            // The expanded field enters through AnimatedContent: give it a frame to attach.
            withFrameNanos { }
            fieldFocus.requestFocus()
            keyboard?.show()
            focusOnUnfold = false
        }
    }
    val slashCommands = remember {
        listOf(
            Triple("/model", "Session", "Switch the active model or provider for this chat."),
            Triple("/new", "Session", "Start a fresh conversation in the current project."),
            Triple("/clear", "Session", "Clear the transcript while keeping session settings."),
            Triple("/kanban", "Boards", "Inspect, create, or subscribe to project Kanban tasks."),
            Triple("/mockreview", "UI", "List, open, close, or configure live mock-review boards."),
            Triple("/skin", "Theme", "Change the active Hermes theme across surfaces."),
            Triple("/stop", "Session", "Stop the currently running turn or background work."),
            Triple("/help", "General", "Show all available slash commands for this session."),
        )
    }
    var slashOpen by remember { mutableStateOf(false) }
    LaunchedEffect(text.text) {
        if (text.text.startsWith("/")) slashOpen = true
        else if (text.text.isEmpty() && slashOpen) slashOpen = false
    }
    val filteredSlash = remember(text.text, slashOpen) {
        val q = text.text.removePrefix("/").trim().lowercase()
        slashCommands.filter { (cmd, _, desc) ->
            q.isEmpty() || cmd.lowercase().contains(q) || desc.lowercase().contains(q)
        }
    }
    Column(modifier.widthIn(max = 840.dp).fillMaxWidth()) {
    // Autopilot's one-line explainer sits above the composer while the pill is on.
    AnimatedVisibility(autopilotOn && !isFolded) {
        AutopilotHint(autopilotBoard, Modifier.padding(bottom = 8.dp))
    }
    Surface(
        color = com.ryderdavid.hermes.ui.components.floatingChromeColor(),
        // One shape in both states: extraLarge's 28 dp clamps to a stadium on the 52 dp pill, so the
        // outline stays continuous while the height springs between them.
        shape = MaterialTheme.shapes.extraLarge,
        // Keep animateContentSize() off the outer Surface so its clipToBounds() never slices
        // the drop shadow into a rectangular box.
        shadowElevation = com.ryderdavid.hermes.ui.components.floatingChromeShadow(),
        // Dictation outlines the composer in primary so the listening state reads at a glance;
        // Autopilot gives it a tertiary edge.
        border = if (listening) BorderStroke(2.dp, MaterialTheme.colorScheme.primary)
            else if (autopilotOn) BorderStroke(2.dp, MaterialTheme.colorScheme.tertiary)
            else com.ryderdavid.hermes.ui.components.floatingChromeBorder(),
        modifier = Modifier.fillMaxWidth(),
    ) {
        // The pill's press is drawn on this wrapper, not on the folded row: a tap unfolds the
        // composer at once, and the sparkle keeps spreading across the opening composer instead
        // of vanishing with the row. The Surface clips it to the current shape.
        Box(Modifier.indication(pillPress, com.ryderdavid.hermes.ui.components.sparkleRipple())) {
            // Fold and unfold: height on the expressive spatial spring, the two layouts cross-fading
            // on the effects spring, bottom-anchored so the controls row stays put while the field
            // grows above it. Interrupting turns around from the current size. Reduced motion snaps.
            val reduced = com.ryderdavid.hermes.ui.components.reducedMotion()
            val motion = MaterialTheme.motionScheme
            AnimatedContent(
                targetState = isFolded,
                contentAlignment = Alignment.BottomCenter,
                transitionSpec = {
                    val fade = if (reduced) snap() else motion.defaultEffectsSpec<Float>()
                    val size = if (reduced) snap() else motion.defaultSpatialSpec<IntSize>()
                    (fadeIn(fade) togetherWith fadeOut(fade)) using SizeTransform(clip = true) { _, _ -> size }
                },
                label = "composer-fold",
            ) { foldedNow ->
                if (foldedNow) {
                    Row(
                        // The whole pill takes the tap; attach, mic and send keep their own taps.
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = 52.dp)
                            .clickable(
                                interactionSource = pillPress,
                                indication = null,
                                onClickLabel = "Expand composer",
                            ) {
                                focusOnUnfold = true
                                onUnfold()
                            }
                            .padding(horizontal = 6.dp, vertical = 4.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        if (launcher) Spacer(Modifier.size(10.dp)) else AttachMenu(onPickImages, onPickFiles)
                        val preview = text.text.replace('\n', ' ').trim()
                        Box(
                            modifier = Modifier
                                .weight(1f)
                                .heightIn(min = 48.dp)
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
                            colors = sendColors,
                            modifier = Modifier.size(44.dp),
                        ) {
                            AnimatedContent(sendState, transitionSpec = { scaleIn() togetherWith scaleOut() }, label = "send-folded") { sendIcon(it) }
                        }
                    }
                } else {
                    Column(Modifier.animateContentSize().padding(top = 6.dp, bottom = 6.dp)) {
                        AnimatedVisibility(slashOpen && !launcher) {
                            Column(
                                Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 10.dp, vertical = 6.dp),
                                verticalArrangement = Arrangement.spacedBy(4.dp),
                            ) {
                                Text(
                                    "Slash commands (${filteredSlash.size})",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp),
                                )
                                filteredSlash.take(5).forEach { (cmd, cat, desc) ->
                                    Surface(
                                        onClick = {
                                            val next = "$cmd "
                                            onTextChange(TextFieldValue(next, androidx.compose.ui.text.TextRange(next.length)))
                                            slashOpen = false
                                        },
                                        shape = androidx.compose.foundation.shape.RoundedCornerShape(14.dp),
                                        color = MaterialTheme.colorScheme.surfaceContainerHighest.copy(alpha = 0.7f),
                                        modifier = Modifier.fillMaxWidth(),
                                    ) {
                                        Column(Modifier.padding(horizontal = 12.dp, vertical = 8.dp)) {
                                            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                                                Text(
                                                    cmd,
                                                    style = MaterialTheme.typography.labelLarge.copy(fontFamily = androidx.compose.ui.text.font.FontFamily.Monospace),
                                                    color = MaterialTheme.colorScheme.primary,
                                                )
                                                Text(cat, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                            }
                                            Text(
                                                desc,
                                                style = MaterialTheme.typography.bodySmall,
                                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                                maxLines = 2,
                                                overflow = TextOverflow.Ellipsis,
                                            )
                                        }
                                    }
                                }
                            }
                        }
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
                            // A Row measures unweighted children first, in order, so a pill measured before
                            // the mic and send buttons left them whatever was over: on a narrow pane (the
                            // unfolded Fold's split view) send was squeezed into a sliver. The weighted box
                            // is measured last, so the buttons keep their size and the pill gets the rest,
                            // ellipsizing the model name when space runs short.
                            Box(Modifier.weight(1f), contentAlignment = Alignment.CenterStart) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                                ) {
                                    Box(Modifier.weight(1f, fill = false)) {
                                        if (showModelPill) ModelPill(modelLabel, modelProvider, compact = modelPillCompact(starters = onOpenStarters != null, toggles = listOfNotNull(visualMode?.takeIf { onToggleVisualMode != null }, autopilot?.takeIf { onToggleAutopilot != null }).size), subscriptionUsage = subscriptionUsage, contextPercentLeft = contextPercentLeft, onOpenModels = onOpenModels)
                                    }
                                    if (visualMode != null && onToggleVisualMode != null) {
                                        VisualModePill(enabled = visualMode, onClick = onToggleVisualMode)
                                    }
                                    if (autopilot != null && onToggleAutopilot != null) {
                                        AutopilotPill(enabled = autopilot, onClick = onToggleAutopilot)
                                    }
                                }
                            }
                            voiceInput?.invoke()
                            FilledIconButton(
                                onClick = { if (showStop) onStop() else onSend() },
                                enabled = showStop || canSend,
                                shapes = IconButtonDefaults.shapes(),
                                colors = sendColors,
                                modifier = Modifier.size(48.dp),
                            ) {
                                AnimatedContent(sendState, transitionSpec = { scaleIn() togetherWith scaleOut() }, label = "send") { sendIcon(it) }
                            }
                        }
                    }
                }
            }
        }
    }
    }
}

/** The round toggle that turns Autopilot on: tertiary container when on. */
@Composable
private fun AutopilotPill(enabled: Boolean, onClick: () -> Unit) {
    ToggleCircle(
        enabled = enabled,
        onClick = onClick,
        icon = Icons.Rounded.RocketLaunch,
        label = if (enabled) "Autopilot on" else "Autopilot off",
        onColor = MaterialTheme.colorScheme.tertiaryContainer,
        onContent = MaterialTheme.colorScheme.onTertiaryContainer,
    )
}

/**
 * Whether the model pill caps its label short. The toggles beside it are 40dp icon circles,
 * so it only needs to when the row is crowded: starters plus a toggle, or two toggles.
 */
internal fun modelPillCompact(starters: Boolean, toggles: Int): Boolean = toggles >= 2 || (starters && toggles >= 1)

/**
 * A 40dp icon-only circle (the model pill's height) that switches a composer mode on and off.
 * Off is surfaceContainerHighest; on uses [onColor]. TalkBack reads [label] as a switch.
 */
@Composable
private fun ToggleCircle(
    enabled: Boolean,
    onClick: () -> Unit,
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    label: String,
    onColor: androidx.compose.ui.graphics.Color,
    onContent: androidx.compose.ui.graphics.Color,
) {
    Surface(
        shape = CircleShape,
        color = if (enabled) onColor else MaterialTheme.colorScheme.surfaceContainerHighest,
        contentColor = if (enabled) onContent else MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = Modifier
            .size(40.dp)
            .clip(CircleShape)
            .toggleable(value = enabled, role = Role.Switch, onValueChange = { onClick() })
            .semantics { contentDescription = label },
    ) {
        Box(contentAlignment = Alignment.Center) {
            Icon(icon, contentDescription = null, modifier = Modifier.size(20.dp))
        }
    }
}

/** One line above the composer saying what Autopilot does with the message. */
@Composable
private fun AutopilotHint(board: String?, modifier: Modifier = Modifier) {
    Surface(
        color = MaterialTheme.colorScheme.tertiaryContainer,
        contentColor = MaterialTheme.colorScheme.onTertiaryContainer,
        shape = MaterialTheme.shapes.large,
        modifier = modifier.fillMaxWidth(),
    ) {
        Row(Modifier.padding(horizontal = 14.dp, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
            Icon(Icons.Rounded.RocketLaunch, null, Modifier.size(16.dp))
            Spacer(Modifier.width(8.dp))
            Text(
                autopilotHintText(board),
                style = MaterialTheme.typography.bodySmall,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

internal fun autopilotHintText(board: String?): String =
    "Autopilot: a worker on the ${board ?: "project"} board plans, specs and builds this, makes the small calls itself, and comes back when there's a build to test."

/**
 * Whether the composer shows as the folded pill. The chat folds it when the
 * transcript scrolls; a workspace over the chat (a canvas) never does, so it
 * is always ready to type in.
 */
internal fun composerFolds(chatFolded: Boolean, inWorkspace: Boolean): Boolean = chatFolded && !inWorkspace

/** Round toggle for visual-first answers (defaults ON on Home); primary container when on. */
@Composable
private fun VisualModePill(
    enabled: Boolean,
    onClick: () -> Unit,
) {
    ToggleCircle(
        enabled = enabled,
        onClick = onClick,
        icon = Icons.Rounded.GridView,
        label = if (enabled) "Visual mode on" else "Visual mode off",
        onColor = MaterialTheme.colorScheme.primaryContainer,
        onContent = MaterialTheme.colorScheme.onPrimaryContainer,
    )
}

/**
 * The model pill (Option 4, OpenDesign `model-pill-option-4-hybrid`): the provider icon inside a
 * micro ring showing context left, the short model name, and a cap dot after it that appears only
 * from 75% subscription use (warning; error from 90%). No usage bar; the picker has the details.
 */
@Composable
private fun ModelPill(
    modelLabel: String?,
    modelProvider: String?,
    compact: Boolean,
    subscriptionUsage: com.ryderdavid.hermes.data.usage.ProviderUsage? = null,
    contextPercentLeft: Int? = null,
    onOpenModels: () -> Unit,
) {
    val warning = com.ryderdavid.hermes.ui.theme.LocalHermesColors.current.warning
    val dot = com.ryderdavid.hermes.data.chat.capDotTier(subscriptionUsage)
    val label = modelLabel ?: "Default model"
    val mark = " (default)"
    val name = label.removeSuffix(mark)
    val spoken = buildList {
        add("Model $name")
        contextPercentLeft?.let { add("$it percent of context left") }
        subscriptionUsage?.takeIf { dot != null }?.let { add("${it.effectiveRemainingInt} percent of plan left") }
    }.joinToString(", ")
    Surface(
        onClick = onOpenModels,
        shape = MaterialTheme.shapes.extraLarge,
        color = MaterialTheme.colorScheme.surfaceContainerHighest,
        modifier = Modifier
            .heightIn(min = 40.dp)
            .semantics(mergeDescendants = true) { contentDescription = spoken },
    ) {
        Row(
            Modifier.padding(start = 7.dp, end = 8.dp, top = 6.dp, bottom = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Box(Modifier.size(26.dp), contentAlignment = Alignment.Center) {
                if (contextPercentLeft != null) {
                    val ring = when (contextRingTier(contextPercentLeft)) {
                        RingTier.Primary -> MaterialTheme.colorScheme.primary
                        RingTier.Warning -> warning
                        RingTier.Error -> MaterialTheme.colorScheme.error
                    }
                    val track = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.12f)
                    androidx.compose.foundation.Canvas(Modifier.matchParentSize().testTag("context-ring")) {
                        val w = 1.8.dp.toPx()
                        val inset = androidx.compose.ui.geometry.Offset(w / 2, w / 2)
                        val arc = androidx.compose.ui.geometry.Size(size.width - w, size.height - w)
                        drawArc(track, 0f, 360f, false, inset, arc, style = androidx.compose.ui.graphics.drawscope.Stroke(w))
                        drawArc(
                            ring, -90f, 360f * contextPercentLeft / 100f, false, inset, arc,
                            style = androidx.compose.ui.graphics.drawscope.Stroke(w, cap = androidx.compose.ui.graphics.StrokeCap.Round),
                        )
                    }
                }
                ProviderIcon(modelProvider, modelLabel, Modifier.size(14.dp), tint = MaterialTheme.colorScheme.primary)
            }
            Spacer(Modifier.size(6.dp))
            // Weighted so that, when the pill itself is squeezed, the label gives way and the chevron stays.
            Row(Modifier.weight(1f, fill = false).widthIn(max = if (compact) 132.dp else 180.dp)) {
                Text(
                    name,
                    style = MaterialTheme.typography.labelLarge,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f, fill = false),
                )
                if (name != label) {
                    Text(mark, style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1)
                }
            }
            if (dot != null) {
                Spacer(Modifier.size(6.dp))
                Box(
                    Modifier
                        .size(7.dp)
                        .testTag(if (dot == com.ryderdavid.hermes.data.chat.CapDot.Error) "cap-dot-error" else "cap-dot-warning")
                        .background(if (dot == com.ryderdavid.hermes.data.chat.CapDot.Error) MaterialTheme.colorScheme.error else warning, CircleShape),
                )
            }
            Spacer(Modifier.size(2.dp))
            Icon(Icons.Rounded.ExpandMore, null, Modifier.size(18.dp))
        }
    }
}

/** Target rotation in degrees for the composer (+) button when the attachment menu opens. */
internal fun attachButtonRotation(expanded: Boolean): Float = if (expanded) 45f else 0f

/** Declarative row spec for the M3E composer attachment menu. */
internal data class AttachMenuOption(
    val title: String,
    val subtitle: String,
)

internal val ComposerAttachOptions: List<AttachMenuOption> = listOf(
    AttachMenuOption(title = "Photos", subtitle = "Pick images from gallery"),
    AttachMenuOption(title = "Files", subtitle = "Attach documents or code"),
)

@Composable
private fun AttachMenu(onPickImages: () -> Unit, onPickFiles: () -> Unit) {
    var open by remember { mutableStateOf(false) }
    val rotation by animateFloatAsState(
        targetValue = attachButtonRotation(open),
        animationSpec = spring(dampingRatio = 0.72f, stiffness = 480f),
        label = "attach-plus-rotate",
    )
    Box {
        IconButton(
            onClick = { open = !open },
            shapes = IconButtonDefaults.shapes(),
            colors = if (open) {
                IconButtonDefaults.filledTonalIconButtonColors(
                    containerColor = MaterialTheme.colorScheme.secondaryContainer,
                    contentColor = MaterialTheme.colorScheme.onSecondaryContainer,
                )
            } else {
                IconButtonDefaults.iconButtonColors()
            },
        ) {
            Icon(
                Icons.Rounded.Add,
                contentDescription = if (open) "Close attach menu" else "Attach",
                modifier = Modifier.graphicsLayer { rotationZ = rotation },
            )
        }
        DropdownMenuPopup(expanded = open, onDismissRequest = { open = false }) {
            val scaleAnim = remember { Animatable(0.92f) }
            LaunchedEffect(Unit) {
                scaleAnim.animateTo(1f, spring(dampingRatio = 0.76f, stiffness = 460f))
            }
            Surface(
                shape = RoundedCornerShape(24.dp),
                color = MaterialTheme.colorScheme.surfaceContainerHigh,
                tonalElevation = 6.dp,
                shadowElevation = 8.dp,
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.35f)),
                modifier = Modifier
                    .widthIn(min = 240.dp, max = 280.dp)
                    .graphicsLayer {
                        val s = scaleAnim.value
                        scaleX = s
                        scaleY = s
                        alpha = ((s - 0.88f) / 0.12f).coerceIn(0f, 1f)
                    },
            ) {
                Column(
                    modifier = Modifier.padding(vertical = 8.dp, horizontal = 8.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    AttachMenuRow(
                        icon = Icons.Rounded.Image,
                        option = ComposerAttachOptions[0],
                        badgeContainer = MaterialTheme.colorScheme.primaryContainer,
                        badgeContent = MaterialTheme.colorScheme.onPrimaryContainer,
                        onClick = { open = false; onPickImages() },
                    )
                    AttachMenuRow(
                        icon = Icons.Rounded.AttachFile,
                        option = ComposerAttachOptions[1],
                        badgeContainer = MaterialTheme.colorScheme.secondaryContainer,
                        badgeContent = MaterialTheme.colorScheme.onSecondaryContainer,
                        onClick = { open = false; onPickFiles() },
                    )
                }
            }
        }
    }
}

@Composable
private fun AttachMenuRow(
    icon: ImageVector,
    option: AttachMenuOption,
    badgeContainer: androidx.compose.ui.graphics.Color,
    badgeContent: androidx.compose.ui.graphics.Color,
    onClick: () -> Unit,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 52.dp)
            .clip(RoundedCornerShape(16.dp))
            .clickable(role = Role.Button, onClick = onClick)
            .padding(horizontal = 10.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(
            modifier = Modifier
                .size(36.dp)
                .background(badgeContainer, CircleShape),
            contentAlignment = Alignment.Center,
        ) {
            Icon(icon, contentDescription = null, tint = badgeContent, modifier = Modifier.size(18.dp))
        }
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            Text(
                text = option.title,
                style = MaterialTheme.typography.titleSmall,
                color = MaterialTheme.colorScheme.onSurface,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                text = option.subtitle,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}
