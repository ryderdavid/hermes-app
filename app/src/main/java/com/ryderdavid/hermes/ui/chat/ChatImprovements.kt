package com.ryderdavid.hermes.ui.chat

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AutoFixHigh
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Icon
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.LifecycleResumeEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation3.runtime.NavKey
import com.ryderdavid.hermes.core.model.Role
import com.ryderdavid.hermes.core.model.TranscriptItem
import com.ryderdavid.hermes.data.chat.ChatController
import com.ryderdavid.hermes.data.selfbuild.SelfBuildCard
import com.ryderdavid.hermes.data.selfbuild.SelfBuildDecoration
import com.ryderdavid.hermes.data.selfbuild.SelfBuildQuote
import com.ryderdavid.hermes.data.selfbuild.SelfBuildTranscript
import com.ryderdavid.hermes.ui.improvements.ImprovementActions
import com.ryderdavid.hermes.ui.improvements.ImprovementChip
import com.ryderdavid.hermes.ui.improvements.ImprovementOverlays
import com.ryderdavid.hermes.ui.improvements.PendingImprovementChip
import com.ryderdavid.hermes.ui.improvements.cueText
import com.ryderdavid.hermes.ui.improvements.rememberImprovementActions
import com.ryderdavid.hermes.ui.util.LocalAppContainer
import com.ryderdavid.hermes.ui.util.LocalHaptics
import com.ryderdavid.hermes.ui.util.LocalWorkspace
import kotlinx.coroutines.delay

/*
 * Self-build in a chat (openspec: self-build), kept out of ChatScreen: a tagged message carries
 * its run's chip, the gateway's rows for that run are left out, and a long press on any
 * message offers to report it. The chip is drawn under the user's message from the
 * repository's state; a run of this chat that no message carries gets a card of its own
 * (a display-only row, never stored).
 */
@Stable
class ChatImprovements internal constructor(
    /** True when this gateway takes "@Hermes" requests now: the mention, the hint and reporting show. */
    val enabled: Boolean,
    /** True when this gateway knows self-build at all: chips of earlier runs still show with the feature off. */
    private val shown: Boolean,
    private val onResend: (TranscriptItem.Message) -> Unit,
    val decoration: SelfBuildDecoration,
    val actions: ImprovementActions,
    private val offer: androidx.compose.runtime.MutableState<String?>,
    private val onReport: (String) -> Unit,
    private val onLongPress: () -> Unit,
) {
    /** [rows] as drawn: without the gateway rows the cards already say, with the cards no message carries. */
    fun visible(rows: List<TranscriptItem>): List<TranscriptItem> = SelfBuildTranscript.layout(rows, decoration)

    fun dismissOffer() {
        offer.value = null
    }

    private fun reportable(item: TranscriptItem.Message): Boolean =
        enabled && !item.streaming && item.key !in decoration.runs && item.key !in decoration.pending && item.key !in decoration.missed

    /** Watches for a long press without taking it, so text selection still starts as before. */
    fun longPress(item: TranscriptItem.Message): Modifier =
        if (!reportable(item)) Modifier else Modifier.pointerInput(item.key) {
            awaitEachGesture {
                val down = awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial)
                val ended = withTimeoutOrNull(viewConfiguration.longPressTimeoutMillis) {
                    while (true) {
                        val event = awaitPointerEvent(PointerEventPass.Initial)
                        if (event.changes.none { it.pressed }) break
                        if (event.changes.any { (it.position - down.position).getDistance() > viewConfiguration.touchSlop }) break
                    }
                    true
                }
                if (ended == null) {
                    onLongPress()
                    offer.value = item.key
                }
            }
        }

    /** "Report to Hermes…" under a long-pressed message: one tap starts a tagged draft that quotes it. */
    @Composable
    fun Offer(item: TranscriptItem.Message) {
        if (!reportable(item)) return
        AnimatedVisibility(offer.value == item.key, enter = fadeIn() + scaleIn(initialScale = 0.9f), exit = fadeOut()) {
            AssistChip(
                onClick = { offer.value = null; onReport(SelfBuildQuote.draft(item.text)) },
                label = { Text("Report to Hermes…") },
                leadingIcon = { Icon(Icons.Rounded.AutoFixHigh, null, Modifier.size(18.dp)) },
                modifier = Modifier.heightIn(min = 40.dp),
            )
        }
    }

    /** A user's message with what self-build adds under it: the run's chip, or the offer to report. */
    @Composable
    fun UserRow(item: TranscriptItem.Message, modifier: Modifier, message: @Composable () -> Unit) {
        if (!shown) {
            androidx.compose.foundation.layout.Box(modifier) { message() }
            return
        }
        Column(modifier.then(longPress(item)), horizontalAlignment = Alignment.End, verticalArrangement = Arrangement.spacedBy(8.dp)) {
            message()
            val chip = Modifier.widthIn(max = 560.dp).padding(start = 24.dp)
            val run = decoration.runs[item.key]
            if (run != null) ImprovementChip(run, actions, chip)
            else if (item.key in decoration.pending) PendingImprovementChip(chip)
            else if (item.key in decoration.missed) PendingImprovementChip(chip, missed = true, onSendAgain = { onResend(item) })
            Offer(item)
        }
    }

    /** The card of a run of this chat that no message carries (its request row never reached the transcript). */
    @Composable
    fun StandaloneCard(item: SelfBuildCard, modifier: Modifier) {
        if (!shown) return
        androidx.compose.foundation.layout.Box(modifier.fillMaxWidth(), contentAlignment = Alignment.CenterEnd) {
            ImprovementChip(item.run, actions, Modifier.widthIn(max = 560.dp).padding(start = 24.dp))
        }
    }

    /** The review sheet and the confirmations. */
    @Composable
    fun Overlays(onNavigate: (NavKey) -> Unit) = ImprovementOverlays(actions, onNavigate)
}

/**
 * [onDraft] receives a tagged draft and where its cursor goes ("Report to Hermes…").
 */
@Composable
fun rememberChatImprovements(
    controller: ChatController,
    items: List<TranscriptItem>,
    sessionId: String?,
    snackbar: SnackbarHostState,
    onDraft: (text: String, cursor: Int) -> Unit,
): ChatImprovements {
    val workspace = LocalWorkspace.current
    val container = LocalAppContainer.current
    val haptics = LocalHaptics.current
    val repo = workspace.selfBuild
    val shown by repo.supported.collectAsStateWithLifecycle()
    val switchedOn by repo.enabled.collectAsStateWithLifecycle()
    val enabled = shown && switchedOn && repo.canAct
    // Messages sent again from "Send again": their old row stops offering it.
    val resent = remember { androidx.compose.runtime.mutableStateListOf<String>() }
    val runs by repo.runs.collectAsStateWithLifecycle()
    val binding by controller.gatewayBinding.collectAsStateWithLifecycle()
    // A run names the stored session; this chat may know it by its runtime id too.
    val chatIds = remember(sessionId, binding?.sessionId) { setOfNotNull(sessionId, binding?.sessionId) }
    val actions = rememberImprovementActions(snackbar)
    var clock by remember { mutableLongStateOf(System.currentTimeMillis()) }
    val decoration = remember(items, runs, chatIds, clock, shown, enabled, resent.size) {
        if (!shown) SelfBuildDecoration.None
        else SelfBuildTranscript.decorate(items, runs, chatIds, clock, awaiting = enabled).let { d -> d.copy(missed = d.missed - resent.toSet()) }
    }
    LaunchedEffect(decoration.pending) {
        // A tag just sent shows "Filing" until its run arrives; the clock decides when it was missed.
        while (decoration.pending.isNotEmpty()) {
            delay(1_000)
            clock = System.currentTimeMillis()
        }
    }
    // While this chat is in front, news about its runs is a snackbar here, not a notification.
    LifecycleResumeEffect(chatIds) {
        chatIds.forEach { container.improvementNotifier.chatVisible(it, true) }
        onPauseOrDispose { chatIds.forEach { container.improvementNotifier.chatVisible(it, false) } }
    }
    LaunchedEffect(chatIds) {
        container.improvementNotifier.cues.collect { cue ->
            if (cue.run.origin?.sessionId in chatIds) snackbar.showSnackbar(cueText(cue))
        }
    }
    val offer = remember { mutableStateOf<String?>(null) }
    val draft by rememberUpdatedState(onDraft)
    return remember(enabled, shown, decoration, actions) {
        ChatImprovements(
            enabled, shown,
            onResend = { item -> resent += item.key; controller.send(item.text) },
            decoration, actions, offer,
            onReport = { draft(it, SelfBuildQuote.CURSOR) },
            onLongPress = { haptics.longPress() },
        )
    }
}
