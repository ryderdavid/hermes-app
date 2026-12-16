package com.ryderdavid.hermes.ui.shell

import androidx.compose.runtime.Composable
import androidx.compose.runtime.MutableState
import androidx.compose.runtime.Stable
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.input.TextFieldValue
import androidx.navigation3.runtime.NavKey
import com.ryderdavid.hermes.core.model.ModelOption
import com.ryderdavid.hermes.data.chat.Attachment
import com.ryderdavid.hermes.data.extensions.Kickoffs
import com.ryderdavid.hermes.ui.chat.Composer
import com.ryderdavid.hermes.ui.home.VisualModePrompt
import com.ryderdavid.hermes.ui.navigation.ChatRoute
import com.ryderdavid.hermes.ui.navigation.HomeRoute
import com.ryderdavid.hermes.ui.navigation.ProjectRoute
import com.ryderdavid.hermes.ui.navigation.TopLevel

/** Home's chat box placeholder (it was Home's own box before unify-frame-and-dock). */
const val HomeComposerPlaceholder = "Ask anything or look something up…"

/**
 * Which chat box the shell's dock shows for a route. [key] names the box's state, so a draft
 * typed on one route never appears on another: `home`, `chats` or `project:<id>`.
 */
data class ShellComposerConfig(
    val key: String,
    val placeholder: String = "Message Hermes",
    val launcher: Boolean = false,
    val visualModeToggle: Boolean = false,
    val starters: Boolean = false,
    val projectId: String? = null,
)

/** The shell's chat box for [top], or null where the dock holds none. */
fun shellComposerConfig(top: NavKey?, current: TopLevel): ShellComposerConfig? = when {
    !shouldShowShellComposer(top, current) -> null
    top is ProjectRoute -> ShellComposerConfig(key = "project:${top.id}", projectId = top.id)
    current == HomeRoute -> ShellComposerConfig(
        key = "home",
        placeholder = HomeComposerPlaceholder,
        launcher = true,
        visualModeToggle = true,
        starters = true,
    )
    else -> ShellComposerConfig(key = "chats")
}

/** One route's chat box state, kept by the shell while the app runs. */
@Stable
class ShellComposerState(draft: MutableState<TextFieldValue> = mutableStateOf(TextFieldValue())) {
    var draft by draft
    var folded by mutableStateOf(true)
    var attachments by mutableStateOf<List<Attachment>>(emptyList())
    var attaching by mutableStateOf(false)
    var model by mutableStateOf<ModelOption?>(null)
    var visualMode by mutableStateOf(true)
    var autopilot by mutableStateOf(false)

    /** Set by the box's Starters button; the screen that owns the starters sheet opens it and clears this. */
    var startersRequested by mutableStateOf(false)

    /** Puts [text] in the box, unfolded, cursor at the end (Home's Knowledge work cards). */
    fun prefill(text: String) {
        draft = TextFieldValue(text, TextRange(text.length))
        folded = false
    }
}

/** Chat box states by [ShellComposerConfig.key]; [draftFor] supplies a persisted draft where a key has one. */
class ShellComposerStates(private val draftFor: (String) -> MutableState<TextFieldValue>?) {
    private val states = HashMap<String, ShellComposerState>()

    fun forKey(key: String): ShellComposerState =
        states.getOrPut(key) { ShellComposerState(draftFor(key) ?: mutableStateOf(TextFieldValue())) }
}

/**
 * The chat box of the current route as the screen under the dock sees it (Home pre-fills it from
 * its starter cards and reads its model and visual mode); null where the shell shows none, as on
 * rail layouts, where screens keep their own launcher.
 */
val LocalShellComposer = compositionLocalOf<ShellComposerState?> { null }

/** The new chat a Send from [config]'s box opens, or null when there is nothing to send. */
fun shellComposerSend(config: ShellComposerConfig, state: ShellComposerState, autopilotAvailable: Boolean): ChatRoute? {
    val prompt = state.draft.text.trim()
    if (prompt.isEmpty() && state.attachments.isEmpty()) return null
    val outgoing = if (config.visualModeToggle) VisualModePrompt.apply(prompt, state.visualMode) else prompt
    return ChatRoute(
        projectId = config.projectId,
        kickoff = Kickoffs.put(
            prompt = outgoing,
            model = state.model,
            attachments = state.attachments,
            autopilot = state.autopilot && autopilotAvailable,
        ),
    )
}

/**
 * The shell's chat box for one route. Send opens a new chat through [onStartChat] and clears
 * the box; the model picked for it goes with that chat only.
 */
@Composable
internal fun ShellComposerBox(
    config: ShellComposerConfig,
    state: ShellComposerState,
    onStartChat: (ChatRoute) -> Unit,
    onPickImages: () -> Unit,
    onPickFiles: () -> Unit,
    onOpenModels: () -> Unit,
    modifier: Modifier = Modifier,
    modelLabel: String? = null,
    modelProvider: String? = null,
    subscriptionUsage: com.ryderdavid.hermes.data.usage.ProviderUsage? = null,
    autopilotBoard: String? = null,
    hasStarters: Boolean = false,
    onSent: () -> Unit = {},
) {
    Composer(
        text = state.draft,
        onTextChange = {
            state.draft = it
            if (it.text.isNotEmpty()) state.folded = false
        },
        attachments = state.attachments,
        attaching = state.attaching,
        running = false,
        canSend = state.draft.text.isNotBlank() || state.attachments.isNotEmpty(),
        sendOnEnter = false,
        modelLabel = modelLabel,
        modelProvider = modelProvider,
        subscriptionUsage = subscriptionUsage,
        onSend = {
            val route = shellComposerSend(config, state, autopilotAvailable = autopilotBoard != null)
            if (route != null) {
                state.draft = TextFieldValue()
                state.attachments = emptyList()
                state.autopilot = false
                state.model = null
                state.folded = true
                onSent()
                onStartChat(route)
            }
        },
        onStop = {},
        onPickImages = onPickImages,
        onPickFiles = onPickFiles,
        onRemoveAttachment = { a -> state.attachments = state.attachments - a },
        onOpenModels = onOpenModels,
        listening = false,
        folded = state.folded && state.draft.text.isEmpty() && state.attachments.isEmpty(),
        onUnfold = { state.folded = false },
        autopilot = if (autopilotBoard != null) state.autopilot else null,
        onToggleAutopilot = { state.autopilot = !state.autopilot },
        autopilotBoard = autopilotBoard,
        onOpenStarters = if (config.starters && hasStarters) {
            { state.startersRequested = true }
        } else {
            null
        },
        launcher = config.launcher,
        placeholder = config.placeholder,
        visualMode = if (config.visualModeToggle) state.visualMode else null,
        onToggleVisualMode = if (config.visualModeToggle) {
            { state.visualMode = !state.visualMode }
        } else {
            null
        },
        modifier = modifier,
    )
}
