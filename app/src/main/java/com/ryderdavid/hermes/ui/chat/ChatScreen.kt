package com.ryderdavid.hermes.ui.chat

import com.ryderdavid.hermes.data.threads.withChatJobs
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.layout.heightIn
import com.ryderdavid.hermes.core.network.SocketState
import com.ryderdavid.hermes.ui.components.HermesTextField
import com.ryderdavid.hermes.ui.components.MarkConnection
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.statusBars
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.ProvideTextStyle
import androidx.compose.runtime.CompositionLocalProvider
import com.ryderdavid.hermes.ui.components.FloatingHeaderRow
import com.ryderdavid.hermes.ui.components.HeaderScrim
import android.content.Intent
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.background
import androidx.compose.ui.layout.boundsInWindow
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.foundation.layout.Box
import androidx.compose.material3.Surface
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.ChatBubbleOutline
import androidx.compose.material.icons.rounded.CloudOff
import androidx.compose.material.icons.rounded.CloseFullscreen
import androidx.compose.material.icons.rounded.OpenInFull
import androidx.compose.material.icons.rounded.DriveFileRenameOutline
import androidx.compose.material.icons.rounded.KeyboardArrowDown
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material.icons.rounded.FolderOpen
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.DropdownMenuGroup
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.DropdownMenuPopup
import androidx.compose.material3.Icon
import androidx.compose.material3.LoadingIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.MenuDefaults
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SmallFloatingActionButton
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.SnackbarResult
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.material3.adaptive.currentWindowAdaptiveInfo
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.navigation3.runtime.NavKey
import androidx.window.core.layout.WindowSizeClass
import com.ryderdavid.hermes.core.model.Role
import com.ryderdavid.hermes.core.model.TranscriptItem
import com.ryderdavid.hermes.data.chat.toBranchChat
import com.ryderdavid.hermes.data.prefs.Settings
import com.ryderdavid.hermes.data.prefs.ChatDensity
import com.ryderdavid.hermes.data.prefs.ClientPreferences
import com.ryderdavid.hermes.data.prefs.ClientSettings
import com.ryderdavid.hermes.ui.voice.DictationButton
import com.ryderdavid.hermes.ui.components.LoadingState
import com.ryderdavid.hermes.ui.components.MessageState
import com.ryderdavid.hermes.ui.components.TooltipIconButton
import com.ryderdavid.hermes.ui.navigation.ChatRoute
import com.ryderdavid.hermes.ui.util.LocalAppContainer
import com.ryderdavid.hermes.ui.util.LocalWorkspace
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/** Standard bottom padding above the floating composer. */
fun chatListBottomPaddingDp(composerAreaDp: Float): Float = composerAreaDp + 8f

@Composable
fun ChatScreen(route: ChatRoute, onBack: () -> Unit, onNavigate: (NavKey) -> Unit) {
    val workspace = LocalWorkspace.current
    val container = LocalAppContainer.current
    val vm = viewModel(key = "chat-${route.sessionId ?: route.chatKey ?: route.hashCode()}") {
        ChatViewModel(workspace, route.sessionId, route.chatKey, route.projectId)
    }
    val state by vm.chat.collectAsStateWithLifecycle()
    val composer by vm.composer.collectAsStateWithLifecycle()
    val models by vm.models.collectAsStateWithLifecycle()
    LaunchedEffect(workspace) {
        workspace.loadDefaultModel()
        workspace.loadSubscriptionUsage()
    }
    val defaultModel by workspace.defaultModel.collectAsStateWithLifecycle()
    val subscriptionUsage by workspace.subscriptionUsage.collectAsStateWithLifecycle()
    val defaultName = com.ryderdavid.hermes.data.models.ModelPicker.defaultName(defaultModel, models.providers)
    val settings by container.preferences.settings.collectAsStateWithLifecycle(initialValue = Settings())
    val context = LocalContext.current
    val client by remember { ClientPreferences(context) }.settings.collectAsStateWithLifecycle(initialValue = ClientSettings())
    var listening by remember { mutableStateOf(false) }
    val snackbar = remember { SnackbarHostState() }
    val scope = rememberCoroutineScope()

    val draft by vm.draft.collectAsStateWithLifecycle()
    LaunchedEffect(route.prefill) {
        route.prefill?.let(vm::initDraftIfEmpty)
    }
    // "Work in chat" opened this chat for a bead: once it has a session, later taps reopen it.
    LaunchedEffect(route.beadId, state.sessionId) {
        val bead = route.beadId ?: return@LaunchedEffect
        val sid = state.sessionId ?: return@LaunchedEffect
        com.ryderdavid.hermes.data.chat.BeadChatLinks.installed.put(workspace.connection.id, bead, sid)
    }
    // The field keeps its own value (with the keyboard's composing range); the
    // draft only stores text and cursor. See syncDraftField (hc-qsv).
    var text by remember(vm) { mutableStateOf(draft.toFieldValue()) }
    LaunchedEffect(draft) { text = syncDraftField(text, draft) }
    val onTextChange: (TextFieldValue) -> Unit = {
        text = it
        vm.updateDraft(it.text, it.selection.start, it.selection.end)
    }
    var composerFolded by rememberSaveable { mutableStateOf(true) }
    val focusManager = androidx.compose.ui.platform.LocalFocusManager.current
    var showModels by remember { mutableStateOf(false) }
    // Branching: a branch asked for here (queued while the chat is busy, queued-branch), and this chat's place in its family.
    var pendingBranch by remember(vm) { mutableStateOf<com.ryderdavid.hermes.data.chat.PendingBranch>(com.ryderdavid.hermes.data.chat.PendingBranch.None) }
    val branchingKey = com.ryderdavid.hermes.data.chat.pinnedReply(state.items, pendingBranch.pending?.item)?.key
    val liveActivity by LocalWorkspace.current.activity.collectAsStateWithLifecycle()
    val haptics = com.ryderdavid.hermes.ui.util.LocalHaptics.current
    val branchLinks by container.branchLinks.links.collectAsStateWithLifecycle(initialValue = emptyList())
    val family = remember(branchLinks, state.sessionId, workspace.connection.id) {
        com.ryderdavid.hermes.data.chat.branchFamily(branchLinks, workspace.connection.id, state.sessionId)
    }
    val listState = rememberLazyListState()
    val panes = com.ryderdavid.hermes.ui.util.LocalPanes.current
    val extensions = com.ryderdavid.hermes.ui.extensions.LocalExtensions.current
    // Starters: the sheet, optionally opened straight at one starter's form.
    var startersOpen by remember { mutableStateOf(false) }
    var threadsSheetOpen by remember { mutableStateOf(false) }
    var starterForm by remember { mutableStateOf<com.ryderdavid.hermes.data.extensions.StarterEntry?>(null) }
    val putInBox: (String) -> Unit = { prompt ->
        val current = vm.draft.value.text
        val next = if (current.isBlank()) prompt else current.trimEnd() + "\n\n" + prompt
        vm.updateDraft(next, next.length, next.length)
        composerFolded = false
    }
    // A prompt handed over by the screen that opened this chat (a starter on Home, a
    // follow-up asked in a new branch) is sent once, as the chat opens.
    LaunchedEffect(route.kickoff) {
        route.kickoff?.let { com.ryderdavid.hermes.data.extensions.Kickoffs.take(it) }?.let(vm::kickoff)
    }
    val assistChoices by container.assistChoices.collectAsStateWithLifecycle()
    val assistAvailable by workspace.assist.available.collectAsStateWithLifecycle()
    val assistSettings by workspace.assist.settings.collectAsStateWithLifecycle()
    val autoRouteOn = assistAvailable == true && assistChoices.autoRoute
    // A message that left for a chat of its own (the person took the offer, or auto-branch
    // moved it): remember the link, then open the branch and ask it there.
    LaunchedEffect(vm.controller) {
        vm.controller.topicMoves.collect { move ->
            container.branchLinks.add(
                com.ryderdavid.hermes.data.chat.BranchLink(
                    connectionId = workspace.connection.id,
                    childId = move.childId,
                    parentId = vm.chat.value.sessionId.orEmpty(),
                    parentTitle = vm.chat.value.title?.takeIf { it.isNotBlank() }
                        ?: vm.chat.value.items.firstNotNullOfOrNull { (it as? TranscriptItem.Message)?.takeIf { m -> m.role == Role.User }?.text }?.take(48),
                    childTitle = move.title,
                    excerpt = move.excerpt,
                    createdAt = System.currentTimeMillis(),
                    auto = move.auto,
                    summary = move.summary,
                    trigger = move.text.take(160),
                ),
            )
            onNavigate(
                com.ryderdavid.hermes.ui.navigation.ChatRoute(
                    sessionId = move.childId,
                    kickoff = com.ryderdavid.hermes.data.extensions.Kickoffs.put(move.text),
                ),
            )
        }
    }
    // The branch map: this chat's family, drawn from the links kept on this phone.
    var branchMapOpen by remember { mutableStateOf(false) }
    var mergingBack by remember { mutableStateOf(false) }
    var mappingChat by remember { mutableStateOf(false) }
    val familyCount = remember(branchLinks, state.sessionId) {
        com.ryderdavid.hermes.data.chat.branchFamilyCount(branchLinks, workspace.connection.id, state.sessionId)
    }
    var familyChats by remember { mutableStateOf<List<com.ryderdavid.hermes.data.chat.BranchChat>?>(null) }
    LaunchedEffect(branchMapOpen) {
        if (branchMapOpen) familyChats = runCatching { workspace.api.sessions(offset = 0, limit = 200).sessions.map { it.toBranchChat() } }.getOrNull() ?: familyChats
    }
    val mergeBack: (com.ryderdavid.hermes.data.chat.BranchLink) -> Unit = { link ->
        if (!mergingBack) {
            mergingBack = true
            scope.launch {
                try {
                    val branch = if (link.childId == state.sessionId) vm.controller else workspace.chat(link.childId)
                    val text = branch.conclusionsFor(link.parentId)
                    if (text == null) snackbar.showSnackbar("That branch has nothing to bring back yet.")
                    else {
                        container.branchLinks.add(link.copy(mergedBackAt = System.currentTimeMillis()))
                        val parent = if (link.parentId == state.sessionId) vm.controller else workspace.chat(link.parentId)
                        val title = link.childTitle?.takeIf { it.isNotBlank() } ?: "a branch"
                        parent.sendWhenOpen("Conclusions from the branch \"$title\":\n\n$text", judge = false)
                        if (link.parentId != state.sessionId) onNavigate(com.ryderdavid.hermes.ui.navigation.ChatRoute(sessionId = link.parentId))
                    }
                } catch (e: Exception) {
                    if (e is kotlinx.coroutines.CancellationException) throw e
                    snackbar.showSnackbar(e.message ?: "Could not bring that branch back.")
                } finally {
                    mergingBack = false
                }
            }
        }
    }
    // Stock refuses to branch a busy session, so a branch asked for then waits for idle (queued-branch).
    val chatBusy = state.running || liveActivity.isWorking(state.sessionId)
    val sendBranch: (com.ryderdavid.hermes.data.chat.BranchPin, Boolean) -> Unit = { pin, queued ->
        val item = pin.item
        scope.launch {
            try {
                val made = vm.controller.branch(item, pinned = queued)
                android.util.Log.i("HermesBranch", "branched (queued=$queued) -> ${made.sessionId}")
                pendingBranch = pendingBranch.succeeded().state
                container.branchLinks.add(
                    com.ryderdavid.hermes.data.chat.BranchLink(
                        connectionId = workspace.connection.id,
                        childId = made.sessionId,
                        parentId = state.sessionId.orEmpty(),
                        parentTitle = state.title?.takeIf { it.isNotBlank() }
                            ?: state.items.firstNotNullOfOrNull { (it as? TranscriptItem.Message)?.takeIf { m -> m.role == Role.User }?.text }?.take(48),
                        childTitle = made.title,
                        excerpt = item.text.take(120),
                        createdAt = System.currentTimeMillis(),
                    ),
                )
                onNavigate(
                    com.ryderdavid.hermes.ui.navigation.ChatRoute(
                        sessionId = made.sessionId,
                        kickoff = pin.followUp?.let { com.ryderdavid.hermes.data.extensions.Kickoffs.put(it) },
                    ),
                )
            } catch (e: Exception) {
                if (e is kotlinx.coroutines.CancellationException) {
                    pendingBranch = com.ryderdavid.hermes.data.chat.PendingBranch.None
                    throw e
                }
                val step = pendingBranch.refused(e.message ?: "Could not branch this chat.")
                android.util.Log.w("HermesBranch", "branch refused (queued=$queued, next=${step.state::class.simpleName}): ${e.message}")
                pendingBranch = step.state
                step.error?.let {
                    haptics.reject()
                    snackbar.showSnackbar(it)
                }
            }
        }
    }
    val branchFrom: (TranscriptItem.Message, String?) -> Unit = { item, followUp ->
        val step = pendingBranch.request(com.ryderdavid.hermes.data.chat.BranchPin(item, followUp), busy = chatBusy)
        pendingBranch = step.state
        step.fire?.let { sendBranch(it, false) }
    }
    // Fire a waiting branch once the chat is idle; a refused one settles first, since the
    // refusal can arrive while the chat already looks idle.
    LaunchedEffect(chatBusy, pendingBranch) {
        val waiting = pendingBranch as? com.ryderdavid.hermes.data.chat.PendingBranch.Waiting ?: return@LaunchedEffect
        if (chatBusy) return@LaunchedEffect
        if (waiting.retrying) kotlinx.coroutines.delay(1500)
        val step = waiting.idle()
        android.util.Log.i("HermesBranch", "chat idle: sending queued branch (attempt ${waiting.attempts + 1})")
        pendingBranch = step.state
        step.fire?.let { sendBranch(it, true) }
    }
    val runReplyAction: (TranscriptItem.Message, com.ryderdavid.hermes.data.extensions.ReplyActionEntry) -> Unit = { item, entry ->
        val prompt = com.ryderdavid.hermes.data.extensions.renderTemplate(
            entry.action.prompt, entry.variables + com.ryderdavid.hermes.data.extensions.replyValues(item.text),
        )
        if (entry.action.branch) branchFrom(item, prompt) else {
            vm.send(prompt)
            scope.launch { listState.animateScrollToItem(0) }
        }
    }
    // Links in replies: a prompt link lands in the chat box; anything else goes to the
    // phone, and a link nothing can open says so instead of failing silently.
    val platformUri = androidx.compose.ui.platform.LocalUriHandler.current
    val chatUri = remember(platformUri) {
        object : androidx.compose.ui.platform.UriHandler {
            override fun openUri(uri: String) {
                val prompt = com.ryderdavid.hermes.data.extensions.promptFromLink(uri)
                if (prompt != null) putInBox(prompt)
                else runCatching { platformUri.openUri(uri) }.onFailure {
                    scope.launch { snackbar.showSnackbar("Nothing on this phone can open that link.") }
                }
            }
        }
    }
    var renaming by remember { mutableStateOf(false) }

    val pickImages = rememberLauncherForActivityResult(ActivityResultContracts.PickMultipleVisualMedia(8)) { vm.attach(context, it) }
    val pickFiles = rememberLauncherForActivityResult(ActivityResultContracts.OpenMultipleDocuments()) { vm.attach(context, it) }

    LaunchedEffect(state.error) {
        val error = state.error ?: return@LaunchedEffect
        val result = snackbar.showSnackbar(error, actionLabel = if (state.sessionId == null) "Retry" else "Dismiss")
        if (result == SnackbarResult.ActionPerformed && state.sessionId == null) vm.retry()
        vm.dismissError()
    }
    LaunchedEffect(vm.controller.key) {
        // "Add to chat" in Files hands a server path back to this chat's composer.
        com.ryderdavid.hermes.data.files.FileReferences.pending.collect { pending ->
            if (vm.controller.key in pending) {
                val path = com.ryderdavid.hermes.data.files.FileReferences.take(vm.controller.key) ?: return@collect
                val next = com.ryderdavid.hermes.data.files.FileReferences.insert(vm.draft.value.text, path)
                vm.updateDraft(next, next.length, next.length)
            }
        }
    }
    LaunchedEffect(composer.attachError) {
        composer.attachError?.let { snackbar.showSnackbar(it); vm.clearAttachError() }
    }

    val compact = !currentWindowAdaptiveInfo().windowSizeClass.isWidthAtLeastBreakpoint(WindowSizeClass.WIDTH_DP_EXPANDED_LOWER_BOUND)
    val atBottom by remember { derivedStateOf { listState.firstVisibleItemIndex <= 1 } }
    // The paused card joins the list's bottom after it has laid out; the list keeps its anchor, so
    // bring the card into view when the owner was reading the end of the chat (hermes-app-awg).
    val isPaused = state.paused != null
    LaunchedEffect(isPaused) {
        if (isPaused && atBottom) listState.animateScrollToItem(0)
    }
    val threadsRaw = com.ryderdavid.hermes.ui.threads.rememberChatThreads(vm.controller, state.title, onNavigate, snackbar, sendPrompt = vm::send)
    val kanbanTaskIds = threadsRaw?.state?.kanban?.map { it.taskId }.orEmpty()
    LaunchedEffect(kanbanTaskIds) { vm.setKanbanTasks(kanbanTaskIds) }
    // Kanban jobs this chat started (kanban-jobs-in-chat): hook lines under their replies, and on
    // stock Hermes (no kanban.threads) the Threads sheet's Kanban section.
    val chatJobs by vm.jobs.collectAsStateWithLifecycle()
    val jobsByReply = remember(chatJobs) { chatJobs.filter { it.job.replyKey != null }.groupBy { it.job.replyKey!! } }
    val openJob: (com.ryderdavid.hermes.ui.navigation.KanbanCardRoute) -> Unit = { onNavigate(it) }
    val threads = remember(threadsRaw, chatJobs) { threadsRaw?.let { it.withState(it.state.withChatJobs(chatJobs)) } }
    val reversed = remember(state.items, threads?.state) {
        com.ryderdavid.hermes.ui.threads.decorateTranscript(state.items, threads?.state).asReversed()
    }

    val foldOnScrollUp = remember(focusManager) {
        object : androidx.compose.ui.input.nestedscroll.NestedScrollConnection {
            override fun onPreScroll(
                available: androidx.compose.ui.geometry.Offset,
                source: androidx.compose.ui.input.nestedscroll.NestedScrollSource,
            ): androidx.compose.ui.geometry.Offset {
                if (source == androidx.compose.ui.input.nestedscroll.NestedScrollSource.UserInput && kotlin.math.abs(available.y) > 4f && !composerFolded) {
                    composerFolded = true
                    focusManager.clearFocus()
                }
                return androidx.compose.ui.geometry.Offset.Zero
            }
        }
    }
    val surface = MaterialTheme.colorScheme.surface
    val socketState by vm.socketState.collectAsStateWithLifecycle()
    val folderPath by vm.folderPath.collectAsStateWithLifecycle()
    val chatProject by vm.project.collectAsStateWithLifecycle()
    var movingProject by remember { mutableStateOf(false) }
    LaunchedEffect(vm) { vm.projectErrors.collect { snackbar.showSnackbar(it) } }
    val work by vm.work.collectAsStateWithLifecycle()
    val offerCards by workspace.devLoop.cards.collectAsStateWithLifecycle()
    val offerDevice = com.ryderdavid.hermes.ui.devloop.rememberOfferDevice()
    val autopilotCard by vm.autopilot.collectAsStateWithLifecycle()
    val autopilotBoard by vm.autopilotBoard.collectAsStateWithLifecycle()
    val autopilotArmed by vm.autopilotArmed.collectAsStateWithLifecycle()
    val autopilotBusy by vm.autopilotBusy.collectAsStateWithLifecycle()
    val autopilotOffered = com.ryderdavid.hermes.data.autopilot.Autopilot.offered(
        projectId = vm.controller.projectId,
        board = autopilotBoard?.slug,
        hasMessages = state.items.isNotEmpty() || state.running,
        linkedTask = autopilotCard?.link?.taskId,
    ) && state.sessionId != null
    LaunchedEffect(vm) { vm.autopilotErrors.collect { snackbar.showSnackbar(it) } }
    var chatMenuOpen by remember { mutableStateOf(false) }
    val density = androidx.compose.ui.platform.LocalDensity.current
    var composerAreaPx by remember { mutableIntStateOf(0) }
    // The composer pill's top in window px: the chat menu ends above it.
    var composerTopPx by remember { mutableIntStateOf(0) }
    val composerArea = with(density) { composerAreaPx.toDp() }
    // One composer for the chat and for workspaces opened from it (a canvas): the same draft,
    // attachments and model.
    val chatComposer: @Composable (Modifier, Boolean) -> Unit = { modifier, inWorkspace ->
        Composer(
            text = text,
            onTextChange = onTextChange,
            attachments = composer.attachments,
            attaching = composer.attaching,
            running = state.running,
            canSend = text.text.isNotBlank() || composer.attachments.isNotEmpty(),
            sendOnEnter = settings.sendOnEnter,
            modelLabel = com.ryderdavid.hermes.data.models.ModelPicker.pillLabel(state.model, defaultName).let { if (autoRouteOn) "Auto · ${it ?: "Default"}" else it },
            modelProvider = com.ryderdavid.hermes.data.models.ModelPicker.pillProvider(state.model, defaultModel),
            subscriptionUsage = subscriptionUsage?.forProvider(com.ryderdavid.hermes.data.models.ModelPicker.pillProvider(state.model, defaultModel)),
            contextPercentLeft = contextPercentLeft(state.contextUsed, state.contextMax),
            onSend = {
                haptics.confirm()
                vm.send(text.text)
                scope.launch { listState.animateScrollToItem(0) }
            },
            onStop = { haptics.reject(); vm.stop() },
            onPickImages = { pickImages.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)) },
            onPickFiles = { pickFiles.launch(arrayOf("*/*")) },
            onRemoveAttachment = vm::removeAttachment,
            onOpenModels = { vm.loadModels(); showModels = true },
            modifier = modifier,
            listening = listening,
            folded = composerFolds(composerFolded, inWorkspace),
            onUnfold = { composerFolded = false },
            onOpenStarters = null,
            // The mic is hidden for now (project-chat-autopilot); DictationButton stays for later.
            placeholder = if (autopilotCard != null) "Add a note for the worker" else "Message Hermes",
            autopilot = if (autopilotOffered) autopilotArmed else null,
            onToggleAutopilot = { haptics.confirm(); vm.toggleAutopilot() },
            autopilotBoard = autopilotBoard?.name,
        )
    }
    val workspaceComposer: @Composable (Modifier) -> Unit = { modifier -> chatComposer(modifier, true) }
    // Extension cards (rich-ui, Atlas, mock-review): this chat's id, its composer, and which boards are linked already.
    val finishedReplies = state.items.filter { it is TranscriptItem.Message && it.role != Role.User && !it.streaming }
        .map { it as TranscriptItem.Message }
    // The reply "branch from the last turn" pins: while running, the one before this turn's question.
    val turnReply = lastTurnReply(state.items, state.running)
    val turnReplyKey = turnReply?.key
    // Failed file edits (the verifier footer) that a later tool call wrote: the card marks them fixed.
    val editRecoveries = remember(state.items) { com.ryderdavid.hermes.data.chat.FileMutationNotices.recoveries(state.items) }
    val linkedReviews = remember(finishedReplies.size, finishedReplies.lastOrNull()?.text) {
        com.ryderdavid.hermes.ui.pluginui.linkedReviewIds(finishedReplies.map { it.text })
    }
    val pluginContext = remember(state.sessionId, finishedReplies.lastOrNull()?.key, linkedReviews) {
        com.ryderdavid.hermes.ui.pluginui.ChatPluginContext(
            sessionId = state.sessionId,
            putInComposer = putInBox,
            latestReplyKey = finishedReplies.lastOrNull()?.key,
            linkedReviewIds = linkedReviews,
            sendToChat = { msg -> vm.send(msg) },
        )
    }
    // Notifications take over the header's title pill (toast-in-title-pill).
    val headerToast = com.ryderdavid.hermes.ui.components.rememberHeaderToast(snackbar)
    CompositionLocalProvider(com.ryderdavid.hermes.ui.components.LocalHeaderToastHost provides snackbar) {
    Scaffold(
        // Fold detection sits outside the header so it sees every drag before the header consumes it.
        modifier = Modifier.nestedScroll(foldOnScrollUp),
        contentWindowInsets = WindowInsets(0),
        containerColor = MaterialTheme.colorScheme.surface,
    ) { padding ->
        // The transcript runs edge to edge under a floating composer; fades at the
        // top (under the header) and bottom (below the composer) soften the scroll-under.
        // The header floats over the transcript (no bar): back + title share one pill, the
        // menu sits in its own, and the transcript scrolls underneath both.
        val statusTop = WindowInsets.statusBars.asPaddingValues().calculateTopPadding()
        val headerInset = com.ryderdavid.hermes.ui.components.floatingHeaderInset(statusTop)
        Box(Modifier.fillMaxSize().imePadding()) {
            Box(
                Modifier
                    .fillMaxSize()
                    .pointerInput(Unit) {
                        detectTapGestures {
                            if (!composerFolded) {
                                composerFolded = true
                                focusManager.clearFocus()
                            }
                        }
                    },
            ) {
                CompositionLocalProvider(
                    androidx.compose.ui.platform.LocalUriHandler provides chatUri,
                    com.ryderdavid.hermes.ui.surfaces.LocalChatComposer provides workspaceComposer,
                    com.ryderdavid.hermes.ui.pluginui.LocalChatPluginContext provides pluginContext,
                ) {
                when {
                    autopilotCard != null -> {
                        val card = autopilotCard!!
                        Column(
                            Modifier
                                .fillMaxSize()
                                .verticalScroll(androidx.compose.foundation.rememberScrollState())
                                .padding(start = 16.dp, end = 16.dp, top = headerInset + 8.dp, bottom = chatListBottomPaddingDp(composerArea.value).dp),
                            horizontalAlignment = Alignment.CenterHorizontally,
                        ) {
                            AutopilotThread(
                                card = card,
                                busy = autopilotBusy,
                                offer = (card.phase as? com.ryderdavid.hermes.data.autopilot.AutopilotPhase.ReadyToTest)?.let { p -> offerCards.firstOrNull { it.offer.id == p.offerId } },
                                onInstall = { haptics.confirm(); workspace.devLoop.approve(it.offer, offerDevice) },
                                onOpenThread = {
                                    onNavigate(
                                        com.ryderdavid.hermes.ui.navigation.KanbanWorkerThreadRoute(
                                            card.link.board, card.link.taskId, card.link.title, card.workerSession,
                                        ),
                                    )
                                },
                                onStop = { haptics.reject(); vm.stopAutopilot() },
                                onAnswer = { haptics.confirm(); vm.answerAutopilot(it) },
                                onSendBack = { haptics.confirm(); vm.sendBackAutopilot(it) },
                                modifier = Modifier.widthIn(max = 840.dp),
                            )
                        }
                    }
                    state.loadingHistory && state.items.isEmpty() -> Box(Modifier.padding(top = headerInset, bottom = composerArea)) { LoadingState() }
                    state.items.isEmpty() && !state.running -> Box(Modifier.padding(top = headerInset, bottom = composerArea)) {
                        EmptyChat(
                            state.connecting, state.sessionId == null && state.error != null, vm::retry,
                            starters = extensions.starters.filterNot { it.starter.ongoing },
                            onStarter = { e ->
                                if (e.starter.fields.isEmpty()) {
                                    val prompt = com.ryderdavid.hermes.data.extensions.renderTemplate(e.starter.prompt, e.variables)
                                    if (e.starter.send) vm.send(prompt) else putInBox(prompt)
                                } else {
                                    starterForm = e
                                    startersOpen = true
                                }
                            },
                            onMore = { starterForm = null; startersOpen = true },
                        )
                    }
                    else -> LazyColumn(
                        state = listState,
                        reverseLayout = true,
                        contentPadding = PaddingValues(
                            start = 16.dp,
                            end = 16.dp,
                            top = headerInset + 8.dp,
                            bottom = chatListBottomPaddingDp(composerArea.value).dp,
                        ),
                        verticalArrangement = Arrangement.spacedBy(if (client.chatDensity == ChatDensity.Compact) 6.dp else 14.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        modifier = Modifier.fillMaxSize(),
                    ) {
                        val lost = state.paused
                        if (lost != null) {
                            item(key = "paused") {
                                PausedCard(
                                    lost, state.discarding,
                                    onDiscard = vm.controller::discardLostTurn,
                                    onNewChat = { onNavigate(com.ryderdavid.hermes.ui.navigation.ChatRoute(projectId = vm.controller.projectId)) },
                                    modifier = Modifier.widthIn(max = 840.dp),
                                )
                            }
                        } else if (state.running) {
                            item(key = "status") {
                                WorkingLine(if (state.triaging) "Choosing a route" else state.status, state.turnStartedAt, Modifier.widthIn(max = 840.dp))
                            }
                        }
                        items(reversed, key = { it.key }, contentType = { it::class }) { item ->
                            val m = Modifier.widthIn(max = 840.dp)
                            when (item) {
                                is TranscriptItem.Message -> if (item.role == Role.User) Box(m) { UserMessage(item, Modifier, client.chatDensity, client.showMessageMetadata) }
                                    else Column(m, verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                        AssistantMessage(
                                            item, settings.showReasoning, Modifier, client.showMessageMetadata,
                                            branching = branchingKey == item.key,
                                            // A busy chat can branch from its last turn's reply: the branch waits for idle.
                                            onBranch = if (vm.controller.canBranch && (!state.running || item.key == turnReplyKey)) { { branchFrom(item, null) } } else null,
                                            onReplyAction = if (!state.running) { { runReplyAction(item, it) } } else null,
                                            recoveredEdits = editRecoveries[item.key].orEmpty(),
                                        )
                                        item.answeredBy?.takeIf { assistChoices.showRouteChip && it.route != null && !item.streaming }?.let { by ->
                                            RouteLine(
                                                by, state.model?.label,
                                                onRedo = if (!state.running) {
                                                    {
                                                        // Ask the chat's own model the question this reply answered.
                                                        val at = state.items.indexOfFirst { it.key == item.key }
                                                        state.items.take(at.coerceAtLeast(0))
                                                            .lastOrNull { it is TranscriptItem.Message && it.role == Role.User }
                                                            ?.let { q ->
                                                                vm.controller.send((q as TranscriptItem.Message).text, judge = false)
                                                                scope.launch { listState.animateScrollToItem(0) }
                                                            }
                                                    }
                                                } else null,
                                            )
                                        }
                                        if (branchingKey == item.key) {
                                            PendingBranchRow(
                                                pendingBranch,
                                                onCancel = { haptics.tick(); pendingBranch = pendingBranch.cancel().state },
                                            )
                                        }
                                        // Branches that left the chat at this reply: a small rail under it.
                                        family.children.filter { it.excerpt != null && item.text.startsWith(it.excerpt) }.forEach { link ->
                                            BranchRailMarker(link, onOpen = { onNavigate(com.ryderdavid.hermes.ui.navigation.ChatRoute(sessionId = it)) })
                                        }
                                        // Kanban jobs this reply started: a hook line each.
                                        jobsByReply[item.key]?.forEach { job -> JobHookLine(job, openJob) }
                                    }
                                is TranscriptItem.BranchOffer -> BranchOfferRow(
                                    item, onAccept = { vm.controller.acceptBranchOffer(item) }, onDismiss = { vm.controller.dismissBranchOffer(item) }, modifier = m,
                                )
                                is TranscriptItem.Capture -> CaptureCard(
                                    item,
                                    onSave = { vm.controller.saveCapture(item) },
                                    onDrop = { vm.controller.dropCaptureNote(item, it) },
                                    onDismiss = { vm.controller.dismissCapture(item) },
                                    modifier = m,
                                )
                                is TranscriptItem.Tools -> {
                                    Column(m, verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                        if (settings.showToolActivity) ToolGroup(item)
                                        // A job whose turn has no reply yet hangs under its tool call.
                                        jobsByReply[item.key]?.forEach { job -> JobHookLine(job, openJob) }
                                        val offerTools = item.tools.filter { tool ->
                                            if (tool.state != com.ryderdavid.hermes.core.model.ToolState.Done) return@filter false
                                            if (tool.name == "dev_offer_app_build") return@filter true
                                            val haystack = listOfNotNull(tool.args, tool.preview, tool.summary, tool.purpose, tool.purposeDone).joinToString(" ")
                                            tool.name == "tool_call" && (haystack.contains("dev_offer_app_build") || haystack.contains("off_"))
                                        }
                                        LaunchedEffect(offerTools.size) {
                                            if (offerTools.isNotEmpty()) workspace.devLoop.refreshOffers()
                                        }
                                        if (offerTools.isNotEmpty() && offerCards.isNotEmpty()) {
                                            val matched = offerTools.mapNotNull { tool ->
                                                val haystack = listOfNotNull(tool.summary, tool.preview, tool.args).joinToString(" ")
                                                val idMatch = Regex("""off_[A-Za-z0-9_]+""").find(haystack)?.value
                                                if (idMatch != null) offerCards.firstOrNull { it.offer.id == idMatch } else offerCards.firstOrNull()
                                            }.distinctBy { it.offer.id }
                                            matched.forEach { card ->
                                                com.ryderdavid.hermes.ui.devloop.OfferApprovalCard(
                                                    card = card,
                                                    devLoop = workspace.devLoop,
                                                    device = offerDevice,
                                                    onWrapUp = { prompt -> vm.send(prompt) },
                                                )
                                            }
                                        }
                                    }
                                }
                                is TranscriptItem.Notice -> NoticeRow(item, m)
                                is TranscriptItem.Request -> RequestCard(item, state.canAnswerRequests, { a, label -> vm.answer(item, a, label) }, m)
                                is TranscriptItem.Decoration -> if (threads != null) com.ryderdavid.hermes.ui.threads.ThreadDecorationRow(item, threads.state, threads.actions, m)
                                is TranscriptItem.Surface -> com.ryderdavid.hermes.ui.surfaces.ChatSurface(item, vm.controller, m)
                            }
                        }
                        family.parent?.let { link ->
                            item(key = "branch-origin") {
                                val firstAsk = state.items.filterIsInstance<TranscriptItem.Message>().filter { it.role == Role.User }
                                BranchOrigin(
                                    link, onNavigate, Modifier.widthIn(max = 840.dp),
                                    // Undo while the branch holds only the message that started it.
                                    onUndo = if (link.auto && firstAsk.size <= 1) {
                                        {
                                            val ask = firstAsk.firstOrNull()?.text ?: link.trigger
                                            vm.stop()
                                            scope.launch {
                                                container.branchLinks.remove(link.connectionId, link.childId)
                                                val parent = workspace.chat(link.parentId)
                                                parent.dismissBranchOffer()
                                                if (!ask.isNullOrBlank()) parent.sendWhenOpen(ask, judge = false)
                                                onNavigate(com.ryderdavid.hermes.ui.navigation.ChatRoute(sessionId = link.parentId))
                                            }
                                        }
                                    } else null,
                                )
                            }
                        }
                    }
                }
                }
                androidx.compose.animation.AnimatedVisibility(
                    visible = !atBottom && state.items.isNotEmpty(),
                    enter = scaleIn() + fadeIn(),
                    exit = scaleOut() + fadeOut(),
                    modifier = Modifier.align(Alignment.BottomEnd).padding(end = 16.dp, bottom = composerArea + 4.dp),
                ) {
                    // Sits at the end side, clear of the reply actions, and wears the header pills' surface.
                    Surface(
                        onClick = { scope.launch { listState.animateScrollToItem(0) } },
                        shape = androidx.compose.foundation.shape.CircleShape,
                        color = com.ryderdavid.hermes.ui.components.floatingChromeColor(),
                        shadowElevation = com.ryderdavid.hermes.ui.components.floatingChromeShadow(),
                        border = com.ryderdavid.hermes.ui.components.floatingChromeBorder(),
                        modifier = Modifier.size(44.dp),
                    ) {
                        Box(contentAlignment = Alignment.Center) { Icon(Icons.Rounded.KeyboardArrowDown, "Scroll to latest", Modifier.size(24.dp)) }
                    }
                }
            }
            // Top fade: content dissolves as it slides under the floating header.
            HeaderScrim(statusTop) { 1f }
            val chatTitle = state.title?.takeIf { it.isNotBlank() } ?: family.parent?.childTitle?.takeIf { it.isNotBlank() } ?: state.displayTitle ?: "New chat"
            val connectionWord = when (socketState) {
                SocketState.Reconnecting -> ConnectionWord.Reconnecting
                SocketState.Failed -> ConnectionWord.Disconnected
                SocketState.Connecting, SocketState.Idle -> ConnectionWord.Connecting
                SocketState.Ready -> if (state.connecting) ConnectionWord.Connecting else null
            }
            val tree = work.worktree
            val noProject = showsNoProject(state.sessionId, chatProject)
            val meta = chatHeaderMeta(
                connectionWord,
                folder = folderLabel(folderPath),
                branch = tree?.let { MetaSegment.Branch(it.label, worktree = !it.isMain) },
                noProject = noProject,
            )
            val menu = ChatMenuModel(
                title = chatTitle,
                folderPath = folderPath,
                noProject = noProject,
                inProject = chatProject is com.ryderdavid.hermes.data.workspace.ProjectLookup.Found,
                onMoveToProject = if (state.sessionId != null && vm.canMoveToProject) { { movingProject = true } } else null,
                branchLine = tree?.let { if (it.isMain) it.label else "${it.label} · worktree ${it.name}" },
                beads = work.beads,
                model = state.model?.label,
                contextLine = state.contextUsed?.let { used ->
                    state.contextMax?.takeIf { it > 0 }?.let { max -> "${used / 1000}k of ${max / 1000}k tokens used · ${100 - (used * 100 / max)}% left" }
                },
                onNewChat = { onNavigate(com.ryderdavid.hermes.ui.navigation.ChatRoute(projectId = vm.controller.projectId)) },
                onRename = if (state.sessionId != null) { { renaming = true } } else null,
                onRefresh = vm::refresh,
                onShare = {
                    val transcript = state.items.filterIsInstance<TranscriptItem.Message>().joinToString("\n\n") {
                        (if (it.role == Role.User) "You: " else "Hermes: ") + it.text
                    }
                    context.startActivity(Intent.createChooser(Intent(Intent.ACTION_SEND).apply { type = "text/plain"; putExtra(Intent.EXTRA_TEXT, transcript) }, null))
                },
                onInsertFile = { onNavigate(com.ryderdavid.hermes.ui.navigation.FilesRoute(pickForChat = vm.controller.key, sessionId = state.sessionId)) },
                onMapChat = state.sessionId?.takeIf { assistAvailable == true && !mappingChat }?.let { id ->
                    {
                        mappingChat = true
                        scope.launch {
                            try {
                                val job = launch { snackbar.showSnackbar("Drawing a map of this chat…", duration = androidx.compose.material3.SnackbarDuration.Indefinite) }
                                val drawn = runCatching { container.mindMapAssist.fromChat(id) }.getOrNull()
                                job.cancel()
                                if (drawn == null) snackbar.showSnackbar("Could not draw a map of this chat.")
                                else {
                                    val taken = runCatching { container.mindMaps.list().map { it.name } }.getOrDefault(emptyList())
                                    val name = com.ryderdavid.hermes.data.mindmap.uniqueMindMapName(com.ryderdavid.hermes.data.mindmap.mindMapFileName(drawn.first), taken)
                                    container.mindMaps.put(name, drawn.second, null)
                                    onNavigate(com.ryderdavid.hermes.ui.navigation.MindMapRoute(name))
                                }
                            } catch (e: Exception) {
                                if (e is kotlinx.coroutines.CancellationException) throw e
                                snackbar.showSnackbar(e.message ?: "Could not save the map.")
                            } finally {
                                mappingChat = false
                            }
                        }
                    }
                },
            )
            val totalThreadsBadge = threadsBadgeCount(
                branchCount = familyCount,
                activeWorkerCount = threads?.state?.active?.size ?: 0,
                kanbanCount = kanbanBadgeCount(threads?.state?.kanban.orEmpty().map { it.status }),
            )
            val threadsBlocked = threads?.state?.kanban?.any { it.status == com.ryderdavid.hermes.data.threads.KanbanThreadStatus.Blocked } == true
            SymmetricalChatTopBar(
                // Narrow: Back. Wide: the chat can take the whole window, and give the list back.
                navigationIcon = if (compact) { { TooltipIconButton(Icons.AutoMirrored.Rounded.ArrowBack, "Back", onBack) } } else {
                    {
                        if (panes.focused) TooltipIconButton(Icons.Rounded.CloseFullscreen, "Show the list", { panes.focused = false })
                        else TooltipIconButton(Icons.Rounded.OpenInFull, "Focus on this chat", { panes.focused = true })
                    }
                },
                markId = state.sessionId ?: vm.controller.key,
                title = chatTitle,
                meta = meta,
                menu = menu,
                // Also when the turn runs from another client (live-session-status).
                busy = state.running || liveActivity.isWorking(state.sessionId),
                connection = when (connectionWord) {
                    ConnectionWord.Reconnecting -> MarkConnection.Reconnecting
                    ConnectionWord.Disconnected -> MarkConnection.Disconnected
                    else -> MarkConnection.Ok
                },
                menuOpen = chatMenuOpen,
                onMenuOpenChange = { chatMenuOpen = it },
                threadsCount = totalThreadsBadge,
                threadsRunning = (threads?.state?.runningCount ?: 0) > 0,
                threadsBlocked = threadsBlocked,
                onOpenThreads = {
                    if (threads != null) threadsSheetOpen = true
                    else branchMapOpen = true
                },
                modifier = Modifier.padding(top = statusTop),
                menuFloorPx = composerTopPx,
                toast = headerToast,
            )
            // The shared bottom fade: solid behind the tab bar (or the system navigation area)
            // and the chat box's lower half, dissolving behind its upper half.
            val bottomBarInset = com.ryderdavid.hermes.ui.components.LocalBottomBarInset.current
            val fadeSolid = if (bottomBarInset > 0.dp) bottomBarInset else WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()
            com.ryderdavid.hermes.ui.components.BottomFade(
                solid = fadeSolid,
                floating = composerArea - fadeSolid,
                modifier = Modifier.align(Alignment.BottomCenter),
            )
            Column(
                Modifier
                    .align(Alignment.BottomCenter)
                    .fillMaxWidth()
                    .onSizeChanged { composerAreaPx = it.height },
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                Box(
                    Modifier
                        .fillMaxWidth()
                        .let { m -> if (bottomBarInset > 0.dp) m else m.navigationBarsPadding() }
                        .padding(
                            start = 12.dp,
                            end = 12.dp,
                            top = 6.dp,
                            bottom = if (bottomBarInset > 0.dp) bottomBarInset + 8.dp else 10.dp,
                        )
                        .onGloballyPositioned { composerTopPx = it.boundsInWindow().top.toInt() },
                    contentAlignment = Alignment.Center,
                ) {
                    chatComposer(Modifier, false)
                }
            }
        }
    }
    }

    if (startersOpen) {
        com.ryderdavid.hermes.ui.extensions.StartersSheet(
            starters = extensions.starters,
            onUse = { prompt, send ->
                if (send) {
                    vm.send(prompt)
                    scope.launch { listState.animateScrollToItem(0) }
                } else putInBox(prompt)
            },
            onManage = { onNavigate(com.ryderdavid.hermes.ui.navigation.ExtensionsRoute) },
            onDismiss = { startersOpen = false },
            initial = starterForm,
        )
    }
    state.modelConfirmation?.let { c ->
        androidx.compose.material3.AlertDialog(
            onDismissRequest = vm::cancelModelSwitch,
            title = { Text(c.title) },
            text = {
                androidx.compose.foundation.layout.Column(verticalArrangement = androidx.compose.foundation.layout.Arrangement.spacedBy(8.dp)) {
                    Text("Switch this chat to ${c.option.label}?", style = MaterialTheme.typography.bodyLarge)
                    Text(c.message, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.heightIn(max = 280.dp).verticalScroll(rememberScrollState()))
                }
            },
            confirmButton = { androidx.compose.material3.TextButton(onClick = vm::confirmModelSwitch) { Text("Switch anyway") } },
            dismissButton = { androidx.compose.material3.TextButton(onClick = vm::cancelModelSwitch) { Text("Keep current model") } },
        )
    }
    if (showModels) {
        ModelSheet(
            models, state.model, onSelect = { vm.selectModel(it); showModels = false }, onDismiss = { showModels = false },
            header = if (assistAvailable == true) {
                {
                    AutoRouteRow(
                        checked = assistChoices.autoRoute,
                        quickLabel = assistSettings.effectiveQuick?.label,
                        onChange = { on -> scope.launch { container.assistPrefs.setAutoRoute(on) } },
                    )
                }
            } else null,
        )
    }
    if (threadsSheetOpen && threads != null) {
        val lastReply = turnReply
        com.ryderdavid.hermes.ui.threads.ThreadsSheet(
            ui = threads,
            onDismiss = { threadsSheetOpen = false },
            branchCount = familyCount,
            onOpenBranchMap = { branchMapOpen = true },
            onBranchFromLastReply = if (canBranchFromLastReply(vm.controller.canBranch, pendingBranch.pending != null, lastReply != null)) {
                { lastReply?.let { branchFrom(it, null) } }
            } else null,
        )
    }
    if (branchMapOpen) {
        BranchMapSheet(
            branchLinks, workspace.connection.id, state.sessionId, familyChats.orEmpty(),
            onOpen = { id -> if (id != state.sessionId) onNavigate(com.ryderdavid.hermes.ui.navigation.ChatRoute(sessionId = id)) },
            onDismiss = { branchMapOpen = false },
            onMergeBack = if (assistAvailable == true) mergeBack else null,
            chatsComplete = false,
        )
    }
    if (renaming) {
        RenameDialog(state.title.orEmpty(), onDismiss = { renaming = false }, onConfirm = { vm.rename(it); renaming = false })
    }
    if (movingProject) {
        MoveToProjectSheet(
            current = (chatProject as? com.ryderdavid.hermes.data.workspace.ProjectLookup.Found)?.id,
            load = vm::movableProjects,
            onPick = { id -> movingProject = false; vm.moveToProject(id) },
            onDismiss = { movingProject = false },
        )
    }
}

@Composable
private fun rememberElapsed(running: Boolean, startedAt: Long?): String {
    var now by remember { mutableLongStateOf(System.currentTimeMillis()) }
    LaunchedEffect(running) {
        while (running) {
            now = System.currentTimeMillis()
            delay(1000)
        }
    }
    val seconds = ((now - (startedAt ?: now)) / 1000).coerceAtLeast(0)
    return if (seconds < 60) "${seconds}s" else "${seconds / 60}m ${seconds % 60}s"
}

/** The chat's working line: the expressive loading indicator, the status (or "Working") and the elapsed time. */
@Composable
internal fun WorkingLine(status: String?, startedAt: Long?, modifier: Modifier) {
    val elapsed = rememberElapsed(true, startedAt)
    Row(modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        LoadingIndicator(Modifier.size(32.dp))
        Spacer(Modifier.size(10.dp))
        Text(
            status?.takeIf { it.isNotBlank() } ?: "Working",
            style = MaterialTheme.typography.labelLarge,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f, fill = false),
        )
        Text(" · $elapsed", style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.outline)
    }
}

@Composable
private fun EmptyChat(
    connecting: Boolean,
    failed: Boolean,
    onRetry: () -> Unit,
    starters: List<com.ryderdavid.hermes.data.extensions.StarterEntry> = emptyList(),
    onStarter: (com.ryderdavid.hermes.data.extensions.StarterEntry) -> Unit = {},
    onMore: () -> Unit = {},
) {
    when {
        failed -> MessageState(Icons.Rounded.CloudOff, "Can't reach the gateway", body = "Check that Hermes is running, then try again.", actionLabel = "Retry", onAction = onRetry, isError = true)
        else -> MessageState(
            com.ryderdavid.hermes.ui.components.FluentIcons.ChatRegular,
            if (connecting) "Connecting…" else "What can I do for you?",
            body = "Ask anything. Hermes can run tools on your computer and will ask before risky steps.",
            extra = if (starters.isEmpty() || connecting) null else {
                { StarterChips(starters, onStarter, onMore) }
            },
        )
    }
}

@Composable
fun RenameDialog(current: String, onDismiss: () -> Unit, onConfirm: (String) -> Unit) {
    var value by remember { mutableStateOf(current) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Rename chat") },
        text = { HermesTextField(value, { value = it }, singleLine = true) },
        confirmButton = { TextButton(onClick = { onConfirm(value.trim()) }, enabled = value.isNotBlank()) { Text("Rename") } },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } },
    )
}

/** A few ways to begin, under the empty chat's greeting; the rest are behind "More". */
@Composable
private fun StarterChips(
    starters: List<com.ryderdavid.hermes.data.extensions.StarterEntry>,
    onStarter: (com.ryderdavid.hermes.data.extensions.StarterEntry) -> Unit,
    onMore: () -> Unit,
) {
    val shown = starters.take(4)
    androidx.compose.foundation.layout.FlowRow(
        horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.CenterHorizontally),
        verticalArrangement = Arrangement.spacedBy(0.dp),
        modifier = Modifier.fillMaxWidth().padding(top = 8.dp),
    ) {
        shown.forEach { e ->
            androidx.compose.material3.AssistChip(
                onClick = { onStarter(e) },
                label = { Text(e.starter.label) },
                leadingIcon = {
                    Icon(
                        com.ryderdavid.hermes.ui.extensions.extensionIcon(e.starter.icon ?: e.extension.manifest.icon), null,
                        Modifier.size(androidx.compose.material3.AssistChipDefaults.IconSize),
                    )
                },
            )
        }
        if (starters.size > shown.size) {
            androidx.compose.material3.AssistChip(onClick = onMore, label = { Text("More") })
        }
    }
}
