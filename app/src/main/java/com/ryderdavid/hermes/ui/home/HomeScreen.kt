package com.ryderdavid.hermes.ui.home

import com.ryderdavid.hermes.ui.components.belowHeader
import androidx.compose.foundation.clickable
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.automirrored.rounded.ArrowForward
import androidx.compose.material.icons.rounded.MoreHoriz
import androidx.compose.material3.SnackbarHostState
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import com.ryderdavid.hermes.ui.theme.LocalHermesColors
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.input.TextFieldValue
import com.ryderdavid.hermes.data.chat.RequestAnswer
import com.ryderdavid.hermes.core.model.TranscriptItem
import com.ryderdavid.hermes.core.model.ModelOption
import com.ryderdavid.hermes.core.network.friendlyMessage
import com.ryderdavid.hermes.data.extensions.Kickoffs
import com.ryderdavid.hermes.data.extensions.StarterEntry
import com.ryderdavid.hermes.ui.chat.Composer
import com.ryderdavid.hermes.ui.chat.RequestCard
import com.ryderdavid.hermes.ui.components.LocalBottomBarInset
import com.ryderdavid.hermes.ui.components.ReadableWidth
import com.ryderdavid.hermes.ui.extensions.LocalExtensions
import com.ryderdavid.hermes.ui.extensions.StartersSheet
import com.ryderdavid.hermes.ui.extensions.extensionIcon
import com.ryderdavid.hermes.ui.extensions.plainPrompt
import com.ryderdavid.hermes.ui.threads.threadsSummary
import com.ryderdavid.hermes.ui.util.LocalHaptics
import com.ryderdavid.hermes.ui.voice.DictationButton
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.AutoGraph
import androidx.compose.material.icons.rounded.ChatBubbleOutline
import androidx.compose.material.icons.rounded.Dashboard
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import androidx.compose.material.icons.rounded.HelpOutline
import androidx.compose.material.icons.rounded.Key
import androidx.compose.material.icons.rounded.FolderOpen
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Shield
import androidx.compose.material.icons.rounded.WifiOff
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.LoadingIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.setValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.navigation3.runtime.NavKey
import com.ryderdavid.hermes.core.model.PendingRequest
import com.ryderdavid.hermes.core.model.Session
import com.ryderdavid.hermes.core.network.SocketState
import com.ryderdavid.hermes.data.workspace.Workspace
import com.ryderdavid.hermes.ui.components.FluentIcons
import com.ryderdavid.hermes.ui.components.GroupRow
import com.ryderdavid.hermes.ui.components.HermesExtendedFab
import com.ryderdavid.hermes.ui.components.HermesScaffold
import com.ryderdavid.hermes.ui.components.ListGroup
import com.ryderdavid.hermes.ui.components.LoadContent
import com.ryderdavid.hermes.ui.components.LoadViewModel
import com.ryderdavid.hermes.ui.components.TooltipIconButton
import com.ryderdavid.hermes.ui.navigation.ChatRoute
import com.ryderdavid.hermes.ui.navigation.SearchRoute
import com.ryderdavid.hermes.ui.shell.ServerMenuButton
import com.ryderdavid.hermes.ui.util.LocalWorkspace
import com.ryderdavid.hermes.ui.util.relativeTime

class HomeViewModel(workspace: Workspace) : LoadViewModel<List<Session>>({ workspace.api.sessions(limit = 12).sessions })

/**
 * Home is mission control for work that mostly runs without you: what needs you (answered
 * here, with the chat's own request card), what is running, ways to start something, and
 * where to pick up. The composer at the bottom starts a new chat with what you type.
 */
@Composable
fun HomeScreen(onNavigate: (NavKey) -> Unit) {
    val workspace = LocalWorkspace.current
    val vm = viewModel(key = "home-${workspace.connection.id}") { HomeViewModel(workspace) }
    val state by vm.state.collectAsStateWithLifecycle()
    val attention by workspace.attention.collectAsStateWithLifecycle()
    // Everything Home lists under Needs you and its one count, shared with the Home tab badge.
    val needsYou by workspace.needsYouSummary.collectAsStateWithLifecycle()
    // Titles of listed chats this phone has not opened (question replies, gateway waiting).
    val needTitles = remember(needsYou) {
        needsYou.chats.filter { it.reason !is com.ryderdavid.hermes.data.needsyou.NeedsYouReason.Prompt }.mapNotNull { it.sessionId }
    }
    val questionTitles by androidx.compose.runtime.produceState(emptyMap<String, String>(), needTitles) {
        val titles = HashMap(value)
        for (id in needTitles) {
            if (id in titles) continue
            val session = try {
                workspace.api.session(id)
            } catch (e: kotlinx.coroutines.CancellationException) {
                throw e
            } catch (_: Exception) {
                null
            } ?: continue
            titles[id] = session.displayTitle
            value = HashMap(titles)
        }
    }
    val offerDevice = com.ryderdavid.hermes.ui.devloop.rememberOfferDevice()
    val devLoopError by workspace.devLoop.loopError.collectAsStateWithLifecycle()
    val running by workspace.runningChats.collectAsStateWithLifecycle()
    // Workers outlive the turn that started them: a chat whose reply is finished can still
    // have threads running, or one that waits on the person.
    val chats by workspace.openChats.collectAsStateWithLifecycle()
    val workers = chats.mapNotNull { c ->
        key(c.key) {
            val t = remember(c) { workspace.threads.forChat(c) }?.state?.collectAsStateWithLifecycle()?.value
            if (t != null && (t.needsYouCount > 0 || t.runningCount > 0)) c to t else null
        }
    }
    val autopilotCards by workspace.autopilot.cards.collectAsStateWithLifecycle()
    val socket by workspace.socketState.collectAsStateWithLifecycle()
    val extensions = LocalExtensions.current
    val starters = remember(extensions) { extensions.starters.filterNot { it.starter.ongoing } }
    val haptics = LocalHaptics.current
    val openChat = com.ryderdavid.hermes.ui.util.LocalPanes.current.openChat
    val scope = rememberCoroutineScope()
    val snackbar = remember { SnackbarHostState() }
    // Refresh when the last running turn finishes, so the digest shows its result.
    var hadRunning by remember { mutableStateOf(false) }
    LaunchedEffect(running.isEmpty()) {
        if (running.isEmpty() && hadRunning) vm.refresh()
        hadRunning = running.isNotEmpty()
    }
    // Home's chat box is the shell's (unify-frame-and-dock): null on rail layouts, where Home
    // keeps its own New chat button.
    val shellComposer = com.ryderdavid.hermes.ui.shell.LocalShellComposer.current
    var startersOpen by remember { mutableStateOf(false) }
    var starterForm by remember { mutableStateOf<StarterEntry?>(null) }
    val pluginApi = com.ryderdavid.hermes.ui.pluginui.rememberPluginUiApi()
    var recentVisuals by remember(workspace.connection.id) {
        mutableStateOf<List<com.ryderdavid.hermes.ui.artifacts.ArtifactEntry>>(emptyList())
    }
    var selectedCanvas by remember { mutableStateOf<com.ryderdavid.hermes.data.pluginui.AtlasCanvasSummary?>(null) }
    var selectedRichCard by remember { mutableStateOf<com.ryderdavid.hermes.data.pluginui.RichCard?>(null) }
    var loadingRichId by remember { mutableStateOf<String?>(null) }
    LaunchedEffect(pluginApi) {
        val combined = coroutineScope {
            val c = async { pluginApi.atlasCanvases() }
            val v = async { pluginApi.richViews() }
            val canvases = c.await()
            val views = v.await()
            buildList<com.ryderdavid.hermes.ui.artifacts.ArtifactEntry> {
                if (canvases is com.ryderdavid.hermes.data.pluginui.PluginFetch.Ok) {
                    canvases.value.forEach { add(com.ryderdavid.hermes.ui.artifacts.ArtifactEntry.Canvas(it)) }
                }
                if (views is com.ryderdavid.hermes.data.pluginui.PluginFetch.Ok) {
                    views.value.forEach { add(com.ryderdavid.hermes.ui.artifacts.ArtifactEntry.Rich(it)) }
                }
            }.sortedByDescending { it.updatedAt ?: "" }.take(4)
        }
        recentVisuals = combined
    }
    LaunchedEffect(workspace) {
        workspace.loadDefaultModel()
        workspace.loadSubscriptionUsage()
    }
    val focus = LocalFocusManager.current
    // The chat box's Starters button asks for the sheet; Home owns it.
    LaunchedEffect(shellComposer?.startersRequested) {
        if (shellComposer?.startersRequested == true) {
            shellComposer.startersRequested = false
            starterForm = null
            startersOpen = true
        }
    }
    // A new chat that sends [prompt] as it opens, or holds it in its chat box to edit.
    val start: (String, Boolean) -> Unit = { prompt, send ->
        val model = shellComposer?.model
        val outgoing = if (send) VisualModePrompt.apply(prompt, shellComposer?.visualMode ?: true) else prompt
        // The model picked in the box goes with the new chat either way: sent at once, or held to edit.
        onNavigate(
            if (send) ChatRoute(kickoff = Kickoffs.put(outgoing, model))
            else ChatRoute(prefill = outgoing, kickoff = model?.let { Kickoffs.put("", it, send = false) }),
        )
        shellComposer?.model = null
    }
    val useStarter: (StarterEntry) -> Unit = { e ->
        if (e.starter.fields.isEmpty()) start(e.plainPrompt(), e.starter.send) else {
            starterForm = e
            startersOpen = true
        }
    }

    HermesScaffold(
        title = greeting(),
        subtitle = workspace.connection.label,
        topLevel = true,
        snackbarHostState = snackbar,
        leading = { ServerMenuButton(onNavigate) },
        actions = {
            com.ryderdavid.hermes.ui.settings.DevMarker(onClick = { onNavigate(com.ryderdavid.hermes.ui.navigation.AboutRoute) })
            TooltipIconButton(FluentIcons.Search, "Search chats", { onNavigate(SearchRoute) })
        },
    ) { padding ->
        Box(Modifier.fillMaxSize().padding(padding)) {
            LoadContent(state, vm::refresh) { sessions ->
                LazyColumn(
                    Modifier.fillMaxSize().pointerInput(Unit) {
                        detectTapGestures {
                            if (shellComposer != null && !shellComposer.folded) {
                                shellComposer.folded = true
                                focus.clearFocus()
                            }
                        }
                    },
                    contentPadding = PaddingValues(start = 16.dp, top = 8.dp, end = 16.dp).belowHeader(),
                    verticalArrangement = Arrangement.spacedBy(20.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    val column = Modifier.widthIn(max = ReadableWidth.dp)
                    if (socket == SocketState.Failed || socket == SocketState.Reconnecting) {
                        item(key = "offline") { OfflineCard(workspace.socket?.lastError, column) }
                    }
                    // What needs the person (spec chat-needs-you): one row per item of the shared
                    // summary, whose count is also the Home tab badge. A chat holding a request shows
                    // its own request cards, so an answer given here is the answer given there.
                    if (!needsYou.isEmpty) {
                        item(key = "attention") {
                            NeedsYouSection(
                                summary = needsYou,
                                modifier = column,
                                isAutopilot = { chat -> chatRequestHolder(chat, attention) == null && attention.any { it.autopilot != null && it.sessionId == chat.sessionId } },
                                chatRow = { chat ->
                                    val holder = chatRequestHolder(chat, attention)?.let { workspace.chatByKey(it) }
                                    val auto = attention.firstOrNull { it.autopilot != null && it.sessionId == chat.sessionId }
                                    when {
                                        holder != null -> {
                                            val s by holder.state.collectAsStateWithLifecycle()
                                            NeedsYou(
                                                title = s.displayTitle ?: "New chat",
                                                requests = s.pendingRequests,
                                                canAnswer = s.canAnswerRequests,
                                                onAnswer = { item, answer, label -> holder.answer(item, answer, label) },
                                                onOpen = { onNavigate(ChatRoute(sessionId = s.sessionId, chatKey = holder.key)) },
                                            )
                                        }
                                        auto != null -> WorkerNeedsYou(
                                            title = auto.title ?: "Autopilot",
                                            detail = com.ryderdavid.hermes.ui.chat.autopilotNeedLine(auto.autopilot),
                                            onOpen = { onNavigate(ChatRoute(sessionId = auto.sessionId)) },
                                        )
                                        else -> WorkerNeedsYou(
                                            title = chat.sessionId?.let { questionTitles[it] } ?: "Chat",
                                            detail = when (val r = chat.reason) {
                                                is com.ryderdavid.hermes.data.needsyou.NeedsYouReason.Question -> r.text
                                                is com.ryderdavid.hermes.data.needsyou.NeedsYouReason.Prompt -> r.text ?: "Waiting for your answer"
                                                com.ryderdavid.hermes.data.needsyou.NeedsYouReason.Waiting -> "Waiting for your answer"
                                            },
                                            onOpen = { onNavigate(ChatRoute(sessionId = chat.sessionId, chatKey = chat.chatKey)) },
                                        )
                                    }
                                },
                                pendingRow = { state ->
                                    com.ryderdavid.hermes.ui.devloop.PendingBuildCard(
                                        state, workspace.devLoop, offerDevice,
                                        onOpenDevelopment = { onNavigate(com.ryderdavid.hermes.ui.navigation.DevelopmentRoute) },
                                        onWrapUp = { prompt -> onNavigate(ChatRoute(kickoff = com.ryderdavid.hermes.data.extensions.Kickoffs.put(prompt))) },
                                    )
                                },
                                offerRow = { card -> com.ryderdavid.hermes.ui.devloop.OfferApprovalCard(card, workspace.devLoop, offerDevice) },
                                workerRow = { w ->
                                    val c = workspace.chatByKey(w.chatKey)
                                    val title = c?.state?.collectAsStateWithLifecycle()?.value?.displayTitle
                                    WorkerNeedsYou(
                                        title = title ?: "New chat",
                                        detail = if (w.questions == 1) "A worker has a question" else "${w.questions} workers have questions",
                                        onOpen = { onNavigate(ChatRoute(sessionId = w.sessionId, chatKey = w.chatKey)) },
                                    )
                                },
                            )
                        }
                    }
                    // A dev-loop read failed: say so instead of silently showing no build card.
                    devLoopError?.let { e ->
                        item(key = "devloop-error") {
                            Text(
                                e, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error,
                                modifier = column.fillMaxWidth().padding(horizontal = 16.dp),
                            )
                        }
                    }
                    val runningChats = running.mapNotNull { workspace.chatByKey(it) }
                    val workersRunning = workers.filter { (c, t) -> t.runningCount > 0 && c.key !in running }
                    // Autopilot cards a worker is on: the chat's own turn is usually over by now.
                    val listedSessions = (runningChats + workersRunning.map { it.first })
                        .mapNotNull { it.state.value.sessionId }.toSet()
                    val autopilotRunning = homeRunningAutopilot(autopilotCards, listedSessions)
                    if (runningChats.isNotEmpty() || workersRunning.isNotEmpty() || autopilotRunning.isNotEmpty()) {
                        item(key = "running") {
                            ListGroup(column, title = "Running") {
                                autopilotRunning.forEach { card ->
                                    item {
                                        val title = sessions.firstOrNull { it.id == card.link.sessionId }?.title?.takeIf { it.isNotBlank() }
                                        RunningRow(
                                            title = title ?: card.link.title,
                                            status = autopilotRunningStatus(card),
                                            startedAt = card.link.createdAt,
                                            workers = null,
                                            waiting = false,
                                            onClick = { onNavigate(ChatRoute(sessionId = card.link.sessionId)) },
                                        )
                                    }
                                }
                                workersRunning.forEach { (c, t) ->
                                    item {
                                        val s by c.state.collectAsStateWithLifecycle()
                                        RunningRow(
                                            title = s.displayTitle ?: "New chat",
                                            status = threadsSummary(t) ?: "Workers running",
                                            startedAt = null,
                                            workers = null,
                                            waiting = false,
                                            onClick = { onNavigate(ChatRoute(sessionId = s.sessionId, chatKey = c.key)) },
                                        )
                                    }
                                }
                                runningChats.forEach { c ->
                                    item {
                                        val s by c.state.collectAsStateWithLifecycle()
                                        val threads = remember(c) { workspace.threads.forChat(c) }?.state?.collectAsStateWithLifecycle()?.value
                                        RunningRow(
                                            title = s.displayTitle ?: "New chat",
                                            status = s.status?.takeIf { it.isNotBlank() } ?: "Working",
                                            startedAt = s.turnStartedAt,
                                            workers = threads?.let { threadsSummary(it) },
                                            waiting = s.pendingRequests.isNotEmpty(),
                                            onClick = { onNavigate(ChatRoute(sessionId = s.sessionId, chatKey = c.key)) },
                                        )
                                    }
                                }
                            }
                        }
                    }
                    item(key = "knowledge-starters") {
                        KnowledgeStartersSection(
                            modifier = column,
                            onPick = { starter ->
                                if (shellComposer != null) shellComposer.prefill(starter.prefill)
                                else onNavigate(ChatRoute(prefill = starter.prefill))
                            },
                        )
                    }
                    if (recentVisuals.isNotEmpty()) {
                        item(key = "recent-visuals") {
                            RecentVisualsSection(
                                entries = recentVisuals,
                                loadingRichId = loadingRichId,
                                modifier = column,
                                onSeeAll = { onNavigate(com.ryderdavid.hermes.ui.navigation.ArtifactsRoute) },
                                onClick = { entry ->
                                    when (entry) {
                                        is com.ryderdavid.hermes.ui.artifacts.ArtifactEntry.Canvas -> selectedCanvas = entry.summary
                                        is com.ryderdavid.hermes.ui.artifacts.ArtifactEntry.Rich -> {
                                            loadingRichId = entry.summary.id
                                            scope.launch {
                                                val fetched = pluginApi.richCard(entry.summary.id)
                                                loadingRichId = null
                                                if (fetched is com.ryderdavid.hermes.data.pluginui.PluginFetch.Ok) {
                                                    selectedRichCard = fetched.value
                                                } else if (fetched is com.ryderdavid.hermes.data.pluginui.PluginFetch.Failed) {
                                                    snackbar.showSnackbar(fetched.message)
                                                }
                                            }
                                        }
                                        is com.ryderdavid.hermes.ui.artifacts.ArtifactEntry.Review -> Unit
                                        is com.ryderdavid.hermes.ui.artifacts.ArtifactEntry.Design -> Unit
                                    }
                                },
                            )
                        }
                    }
                    if (starters.isNotEmpty()) {
                        item(key = "starters") {
                            Column(column) {
                                SectionTitle("Start something")
                                StarterRow(starters, useStarter, onAll = { starterForm = null; startersOpen = true })
                            }
                        }
                    }
                }
            }
            // Rail layouts: no dock, so Home keeps its own New chat button.
            if (shellComposer == null && !com.ryderdavid.hermes.ui.components.LocalHasFloatingBottomBar.current) {
                androidx.compose.material3.FloatingActionButton(
                    onClick = { onNavigate(ChatRoute()) },
                    shape = androidx.compose.foundation.shape.RoundedCornerShape(20.dp),
                    containerColor = MaterialTheme.colorScheme.primary,
                    contentColor = MaterialTheme.colorScheme.onPrimary,
                    modifier = Modifier
                        .align(Alignment.BottomEnd)
                        .padding(end = 16.dp, bottom = LocalBottomBarInset.current + 16.dp),
                ) {
                    Icon(FluentIcons.ChatAddFilled, contentDescription = "Start a new chat")
                }
            }
        }
    }
    if (startersOpen) {
        StartersSheet(
            starters = starters,
            onUse = start,
            onManage = { onNavigate(com.ryderdavid.hermes.ui.navigation.ExtensionsRoute) },
            onDismiss = { startersOpen = false },
            initial = starterForm,
        )
    }
    selectedCanvas?.let { canvas ->
        @OptIn(androidx.compose.material3.ExperimentalMaterial3Api::class)
        androidx.compose.material3.ModalBottomSheet(onDismissRequest = { selectedCanvas = null }) {
            Column(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp)) {
                Text(canvas.title, style = MaterialTheme.typography.titleMedium)
                Spacer(Modifier.size(12.dp))
                com.ryderdavid.hermes.ui.pluginui.AtlasInlineCard(
                    canvasId = canvas.id,
                    revision = canvas.revision,
                    raw = canvas.title,
                    modifier = Modifier.fillMaxWidth(),
                )
                Spacer(Modifier.size(24.dp))
            }
        }
    }
    selectedRichCard?.let { card ->
        @OptIn(androidx.compose.material3.ExperimentalMaterial3Api::class)
        androidx.compose.material3.ModalBottomSheet(onDismissRequest = { selectedRichCard = null }) {
            Column(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp)) {
                com.ryderdavid.hermes.ui.pluginui.RichCardView(card = card, modifier = Modifier.fillMaxWidth())
                Spacer(Modifier.size(24.dp))
            }
        }
    }
}

@Composable
private fun KnowledgeStartersSection(
    modifier: Modifier = Modifier,
    onPick: (KnowledgeStarter) -> Unit,
) {
    Column(modifier, verticalArrangement = Arrangement.spacedBy(10.dp)) {
        SectionTitle("Knowledge work")
        DefaultKnowledgeStarters.chunked(2).forEach { row ->
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                row.forEach { starter ->
                    val (badgeBg, badgeFg) = when (starter.tone) {
                        KnowledgeStarterTone.Primary -> MaterialTheme.colorScheme.primaryContainer to MaterialTheme.colorScheme.onPrimaryContainer
                        KnowledgeStarterTone.Secondary -> MaterialTheme.colorScheme.secondaryContainer to MaterialTheme.colorScheme.onSecondaryContainer
                        KnowledgeStarterTone.Tertiary -> MaterialTheme.colorScheme.tertiaryContainer to MaterialTheme.colorScheme.onTertiaryContainer
                    }
                    Surface(
                        onClick = { onPick(starter) },
                        shape = androidx.compose.foundation.shape.RoundedCornerShape(18.dp),
                        color = MaterialTheme.colorScheme.surfaceContainerLow,
                        modifier = Modifier.weight(1f),
                    ) {
                        Column(
                            modifier = Modifier.padding(14.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            Surface(
                                shape = androidx.compose.foundation.shape.RoundedCornerShape(10.dp),
                                color = badgeBg,
                                contentColor = badgeFg,
                                modifier = Modifier.size(32.dp),
                            ) {
                                Box(contentAlignment = Alignment.Center) {
                                    Icon(starter.icon, contentDescription = null, modifier = Modifier.size(18.dp))
                                }
                            }
                            Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                Text(
                                    starter.title,
                                    style = MaterialTheme.typography.titleSmall,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                                Text(
                                    starter.hint,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun RecentVisualsSection(
    entries: List<com.ryderdavid.hermes.ui.artifacts.ArtifactEntry>,
    loadingRichId: String?,
    modifier: Modifier = Modifier,
    onSeeAll: () -> Unit,
    onClick: (com.ryderdavid.hermes.ui.artifacts.ArtifactEntry) -> Unit,
) {
    Column(modifier, verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Row(
            modifier = Modifier.fillMaxWidth().padding(start = 16.dp, end = 8.dp, top = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Text("Recent visuals", style = MaterialTheme.typography.labelLargeEmphasized, color = MaterialTheme.colorScheme.primary)
            androidx.compose.material3.TextButton(onClick = onSeeAll) {
                Text("See all")
            }
        }
        entries.forEach { entry ->
            val busy = entry is com.ryderdavid.hermes.ui.artifacts.ArtifactEntry.Rich && loadingRichId == entry.summary.id
            val isCanvas = entry is com.ryderdavid.hermes.ui.artifacts.ArtifactEntry.Canvas
            val badgeBg = if (isCanvas) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.secondaryContainer
            val badgeFg = if (isCanvas) MaterialTheme.colorScheme.onPrimaryContainer else MaterialTheme.colorScheme.onSecondaryContainer
            Surface(
                onClick = { onClick(entry) },
                shape = androidx.compose.foundation.shape.RoundedCornerShape(18.dp),
                color = MaterialTheme.colorScheme.surfaceContainerLow,
                modifier = Modifier.fillMaxWidth(),
            ) {
                Row(
                    modifier = Modifier.padding(12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    Surface(
                        shape = androidx.compose.foundation.shape.RoundedCornerShape(12.dp),
                        color = badgeBg,
                        contentColor = badgeFg,
                        modifier = Modifier.size(38.dp),
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            if (busy) {
                                LoadingIndicator(Modifier.size(18.dp))
                            } else {
                                Icon(
                                    imageVector = if (isCanvas) Icons.Rounded.Dashboard else Icons.Rounded.AutoGraph,
                                    contentDescription = null,
                                    modifier = Modifier.size(18.dp),
                                )
                            }
                        }
                    }
                    Column(Modifier.weight(1f)) {
                        Text(
                            entry.title,
                            style = MaterialTheme.typography.titleSmall,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                        Text(
                            entry.subtitle,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                    Surface(
                        shape = androidx.compose.foundation.shape.RoundedCornerShape(999.dp),
                        color = MaterialTheme.colorScheme.surfaceContainerHigh,
                    ) {
                        Text(
                            text = if (isCanvas) "Canvas" else "Card",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun SectionTitle(text: String, count: Int = 0, countTag: String? = null) {
    Row(Modifier.padding(start = 16.dp, bottom = 8.dp, top = 8.dp), verticalAlignment = Alignment.CenterVertically) {
        Text(text, style = MaterialTheme.typography.labelLargeEmphasized, color = MaterialTheme.colorScheme.primary)
        if (count > 0) {
            Spacer(Modifier.size(8.dp))
            Text(
                "$count", style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = if (countTag != null) Modifier.testTag(countTag) else Modifier,
            )
        }
    }
}

/** Test tag of the count beside the Needs you header. */
internal const val NEEDS_YOU_COUNT_TAG = "needs-you-count"

/**
 * The controller key of the open chat that holds [chat]'s pending request, if this phone holds one.
 */
private fun chatRequestHolder(chat: com.ryderdavid.hermes.data.needsyou.NeedsYouChat, attention: List<com.ryderdavid.hermes.data.workspace.AttentionItem>): String? {
    if (chat.reason !is com.ryderdavid.hermes.data.needsyou.NeedsYouReason.Prompt) return null
    return attention.firstOrNull { a ->
        a.request != null && (a.chatKey == chat.chatKey || (chat.sessionId != null && a.sessionId == chat.sessionId))
    }?.chatKey
}

/**
 * Home's Needs you section: the header with the shared count (the Home tab badge's number) and
 * one row per item of [summary], drawn by the row slots. Order: autopilot chats, the pending
 * build, build offers, worker questions, question replies, gateway waiting, then requests.
 */
@Composable
internal fun NeedsYouSection(
    summary: com.ryderdavid.hermes.data.needsyou.NeedsYouSummary,
    modifier: Modifier = Modifier,
    isAutopilot: (com.ryderdavid.hermes.data.needsyou.NeedsYouChat) -> Boolean = { false },
    chatRow: @Composable (com.ryderdavid.hermes.data.needsyou.NeedsYouChat) -> Unit,
    pendingRow: @Composable (com.ryderdavid.hermes.data.devloop.PendingCardState) -> Unit,
    offerRow: @Composable (com.ryderdavid.hermes.data.devloop.OfferCard) -> Unit,
    workerRow: @Composable (com.ryderdavid.hermes.data.needsyou.WorkerAsk) -> Unit,
) {
    val (autopilots, others) = summary.chats.partition(isAutopilot)
    val rest = others.sortedBy { c ->
        when (c.reason) {
            is com.ryderdavid.hermes.data.needsyou.NeedsYouReason.Question -> 0
            com.ryderdavid.hermes.data.needsyou.NeedsYouReason.Waiting -> 1
            is com.ryderdavid.hermes.data.needsyou.NeedsYouReason.Prompt -> 2
        }
    }
    Column(modifier, verticalArrangement = Arrangement.spacedBy(12.dp)) {
        SectionTitle("Needs you", count = summary.count, countTag = NEEDS_YOU_COUNT_TAG)
        autopilots.forEach { key(it.id) { chatRow(it) } }
        summary.pending?.let { pendingRow(it) }
        summary.offers.forEach { key(it.offer.id) { offerRow(it) } }
        summary.workers.forEach { key(it.chatKey) { workerRow(it) } }
        rest.forEach { key(it.id) { chatRow(it) } }
    }
}

/** One chat that waits on the person: its request cards, each naming the chat in its header (tap it to open the chat). */
@Composable
private fun NeedsYou(
    title: String,
    requests: List<TranscriptItem.Request>,
    canAnswer: Boolean,
    onAnswer: (TranscriptItem.Request, RequestAnswer, String) -> Unit,
    onOpen: () -> Unit,
) {
    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        requests.forEach { item ->
            RequestCard(item, canAnswer, { answer, label -> onAnswer(item, answer, label) }, context = title, onOpenContext = onOpen)
        }
    }
}

@Composable
private fun RunningRow(title: String, status: String, startedAt: Long?, workers: String?, waiting: Boolean, onClick: () -> Unit) {
    var now by remember { mutableLongStateOf(System.currentTimeMillis()) }
    LaunchedEffect(Unit) {
        while (true) {
            now = System.currentTimeMillis()
            delay(1000)
        }
    }
    val seconds = ((now - (startedAt ?: now)) / 1000).coerceAtLeast(0)
    val elapsed = if (startedAt == null) "" else if (seconds < 60) "${seconds}s" else "${seconds / 60}m ${seconds % 60}s"
    Row(
        Modifier.fillMaxWidth().heightIn(min = 72.dp).clickable(onClick = onClick).padding(horizontal = 16.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(Modifier.size(40.dp), contentAlignment = Alignment.Center) { LoadingIndicator(Modifier.size(36.dp)) }
        Spacer(Modifier.size(16.dp))
        Column(Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.titleMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(
                listOfNotNull(if (waiting) "Waiting for you" else status, workers).joinToString(" · "),
                style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1, overflow = TextOverflow.Ellipsis,
            )
        }
        Spacer(Modifier.size(12.dp))
        Text(elapsed, style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

/** A chat whose worker asks something: said in the attention tone, and one tap from the chat that holds the question. */
@Composable
private fun WorkerNeedsYou(title: String, detail: String, onOpen: () -> Unit) {
    val colors = LocalHermesColors.current
    Surface(
        onClick = onOpen,
        color = colors.warningContainer,
        contentColor = colors.onWarningContainer,
        shape = MaterialTheme.shapes.extraLarge,
        modifier = Modifier.fillMaxWidth(),
    ) {
        Row(Modifier.heightIn(min = 72.dp).padding(horizontal = 20.dp, vertical = 12.dp), verticalAlignment = Alignment.CenterVertically) {
            Icon(Icons.Rounded.HelpOutline, null, Modifier.size(24.dp))
            Spacer(Modifier.size(16.dp))
            Column(Modifier.weight(1f)) {
                Text(title, style = MaterialTheme.typography.titleMedium, maxLines = 2, overflow = TextOverflow.Ellipsis)
                Text(detail, style = MaterialTheme.typography.bodyMedium, maxLines = 3, overflow = TextOverflow.Ellipsis)
            }
            Spacer(Modifier.size(12.dp))
            Icon(Icons.AutoMirrored.Rounded.ArrowForward, null, Modifier.size(20.dp))
        }
    }
}

/** Starters as a row of tonal tiles that scrolls sideways; the last tile opens the whole list. */
@Composable
private fun StarterRow(starters: List<StarterEntry>, onStarter: (StarterEntry) -> Unit, onAll: () -> Unit) {
    LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        items(starters.take(8), key = { it.key }) { e ->
            StarterTile(e.starter.label, extensionIcon(e.starter.icon ?: e.extension.manifest.icon)) { onStarter(e) }
        }
        if (starters.size > 3) item(key = "all") { StarterTile("All starters", Icons.Rounded.MoreHoriz, quiet = true, onClick = onAll) }
    }
}

@Composable
private fun StarterTile(label: String, icon: ImageVector, quiet: Boolean = false, onClick: () -> Unit) {
    Surface(
        onClick = onClick,
        color = if (quiet) MaterialTheme.colorScheme.surfaceContainer else MaterialTheme.colorScheme.secondaryContainer,
        contentColor = if (quiet) MaterialTheme.colorScheme.onSurfaceVariant else MaterialTheme.colorScheme.onSecondaryContainer,
        shape = MaterialTheme.shapes.extraLarge,
        modifier = Modifier.size(width = 132.dp, height = 96.dp),
    ) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.SpaceBetween) {
            Icon(icon, null, Modifier.size(24.dp))
            Text(label, style = MaterialTheme.typography.labelLarge, maxLines = 2, overflow = TextOverflow.Ellipsis)
        }
    }
}

private fun greeting(): String {
    val hour = java.util.Calendar.getInstance().get(java.util.Calendar.HOUR_OF_DAY)
    return when (hour) {
        in 5..11 -> "Good morning"
        in 12..17 -> "Good afternoon"
        else -> "Good evening"
    }
}

@Composable
private fun OfflineCard(error: String?, modifier: Modifier = Modifier) {
    Card(modifier.fillMaxWidth(), colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.errorContainer), shape = MaterialTheme.shapes.extraLarge) {
        Row(Modifier.padding(16.dp), verticalAlignment = Alignment.CenterVertically) {
            Icon(Icons.Rounded.WifiOff, null, tint = MaterialTheme.colorScheme.onErrorContainer)
            Spacer(Modifier.size(12.dp))
            Column {
                Text("Reconnecting to the gateway", style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.onErrorContainer)
                if (error != null) Text(error, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onErrorContainer, maxLines = 2, overflow = TextOverflow.Ellipsis)
            }
        }
    }
}

@Composable
private fun WelcomeCard(modifier: Modifier = Modifier, onStart: () -> Unit) {
    Surface(
        onClick = onStart,
        color = MaterialTheme.colorScheme.primaryContainer,
        shape = MaterialTheme.shapes.extraLarge,
        modifier = modifier.fillMaxWidth(),
    ) {
        Column(Modifier.padding(24.dp)) {
            Text("Start your first chat", style = MaterialTheme.typography.headlineSmallEmphasized, color = MaterialTheme.colorScheme.onPrimaryContainer)
            Spacer(Modifier.size(8.dp))
            Text(
                "Ask Hermes to research, write code, run commands or check on your machines.",
                style = MaterialTheme.typography.bodyLarge,
                color = MaterialTheme.colorScheme.onPrimaryContainer,
            )
        }
    }
}
