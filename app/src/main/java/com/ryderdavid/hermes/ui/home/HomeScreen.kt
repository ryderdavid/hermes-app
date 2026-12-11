package com.ryderdavid.hermes.ui.home

import com.ryderdavid.hermes.ui.components.belowHeader
import androidx.compose.foundation.clickable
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
import com.ryderdavid.hermes.ui.components.SoftEdge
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
import androidx.compose.material.icons.rounded.ChatBubbleOutline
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
    val socket by workspace.socketState.collectAsStateWithLifecycle()
    // Self-build: runs that wait on the person, and the last day's failures, sit beside "Needs you".
    val improvements by workspace.selfBuild.supported.collectAsStateWithLifecycle()
    val improvementRuns by workspace.selfBuild.runs.collectAsStateWithLifecycle()
    val improvementsOn by workspace.selfBuild.enabled.collectAsStateWithLifecycle()
    val installer = com.ryderdavid.hermes.ui.util.LocalAppContainer.current.installer
    val installedApps by installer.installed.collectAsStateWithLifecycle()
    val extensions = LocalExtensions.current
    val starters = remember(extensions) { extensions.starters.filterNot { it.starter.ongoing } }
    val haptics = LocalHaptics.current
    val openChat = com.ryderdavid.hermes.ui.util.LocalPanes.current.openChat
    val scope = rememberCoroutineScope()
    val snackbar = remember { SnackbarHostState() }
    val improvementActions = com.ryderdavid.hermes.ui.improvements.rememberImprovementActions(snackbar)
    // Release: what waits, failed or was cut off, with the project page that acts on it.
    val release by workspace.selfBuild.release.collectAsStateWithLifecycle()
    var releaseProject by remember(workspace) { mutableStateOf<com.ryderdavid.hermes.core.model.Project?>(null) }
    val releasePath = release?.mainCheckout?.path
    LaunchedEffect(workspace, releasePath) {
        if (releasePath.isNullOrBlank()) return@LaunchedEffect
        releaseProject = runCatching { workspace.projects() }.getOrNull()?.firstOrNull { !it.archived && release?.isFor(it.primaryPath) == true } ?: releaseProject
    }
    // Refresh when the last running turn finishes, so the digest shows its result.
    var hadRunning by remember { mutableStateOf(false) }
    LaunchedEffect(running.isEmpty()) {
        if (running.isEmpty() && hadRunning) vm.refresh()
        hadRunning = running.isNotEmpty()
    }
    var text by com.ryderdavid.hermes.ui.components.rememberPersistedDraft(
        com.ryderdavid.hermes.data.chat.Drafts.key(workspace.connection.id, "home"),
    )
    var composerFolded by rememberSaveable { mutableStateOf(true) }
    var listening by remember { mutableStateOf(false) }
    var startersOpen by remember { mutableStateOf(false) }
    var starterForm by remember { mutableStateOf<StarterEntry?>(null) }
    // The model for the next chat started here; null is the gateway's default. It applies to one chat.
    var model by remember(workspace.connection.id) { mutableStateOf<ModelOption?>(null) }
    var models by remember(workspace.connection.id) { mutableStateOf(com.ryderdavid.hermes.ui.chat.ModelsState()) }
    var showModels by remember { mutableStateOf(false) }
    LaunchedEffect(workspace) { workspace.loadDefaultModel() }
    val defaultModel by workspace.defaultModel.collectAsStateWithLifecycle()
    val focus = LocalFocusManager.current
    // A new chat that sends [prompt] as it opens, or holds it in its chat box to edit.
    val start: (String, Boolean) -> Unit = { prompt, send ->
        // The model picked here goes with the new chat either way: sent at once, or held to edit.
        onNavigate(
            if (send) ChatRoute(kickoff = Kickoffs.put(prompt, model))
            else ChatRoute(prefill = prompt, kickoff = model?.let { Kickoffs.put("", it, send = false) }),
        )
        model = null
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
        actions = {
            com.ryderdavid.hermes.ui.improvements.DevMarker(onClick = { onNavigate(com.ryderdavid.hermes.ui.navigation.AboutRoute) })
            TooltipIconButton(FluentIcons.Search, "Search chats", { onNavigate(SearchRoute) })
            ServerMenuButton(onNavigate)
        },
    ) { padding ->
        val bottomBar = LocalBottomBarInset.current
        val ime = WindowInsets.ime.asPaddingValues().calculateBottomPadding()
        var composerHeight by remember { mutableIntStateOf(0) }
        val composerSpace = with(LocalDensity.current) { composerHeight.toDp() }
        Box(Modifier.fillMaxSize().padding(padding)) {
            LoadContent(state, vm::refresh) { sessions ->
                LazyColumn(
                    Modifier.fillMaxSize().pointerInput(Unit) {
                        detectTapGestures { if (!composerFolded) { composerFolded = true; focus.clearFocus() } }
                    },
                    contentPadding = PaddingValues(16.dp, 8.dp, 16.dp, bottomBar + composerSpace + 16.dp).belowHeader(),
                    verticalArrangement = Arrangement.spacedBy(20.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    val column = Modifier.widthIn(max = ReadableWidth.dp)
                    if (socket == SocketState.Failed || socket == SocketState.Reconnecting) {
                        item(key = "offline") { OfflineCard(workspace.socket?.lastError, column) }
                    }
                    // Chats that wait on the person, each with its own request cards: the same
                    // cards the chat shows, so an answer given here is the answer given there.
                    val waiting = attention.map { it.chatKey }.distinct().mapNotNull { workspace.chatByKey(it) }
                    val workersWaiting = workers.filter { (c, t) -> t.needsYouCount > 0 && c !in waiting }
                    val releaseNote = releaseProject?.let { release?.needsYou(readyRuns = 0, withCutOff = false) }
                    val cutOff = release?.cutOff.orEmpty()
                    if (waiting.isNotEmpty() || workersWaiting.isNotEmpty() || releaseNote != null || cutOff.isNotEmpty()) {
                        item(key = "attention") {
                            Column(column, verticalArrangement = Arrangement.spacedBy(12.dp)) {
                                SectionTitle("Needs you", count = attention.size + workersWaiting.sumOf { it.second.needsYouCount } + cutOff.size + if (releaseNote != null) 1 else 0)
                                cutOff.forEach { cut ->
                                    WorkerNeedsYou(
                                        title = com.ryderdavid.hermes.ui.projects.cutOffLine(cut),
                                        detail = "Continue",
                                        onOpen = { onNavigate(ChatRoute(sessionId = cut.sessionId, prefill = com.ryderdavid.hermes.ui.projects.CONTINUE_AFTER_RESTART)) },
                                    )
                                }
                                val project = releaseProject
                                if (releaseNote != null && project != null) {
                                    WorkerNeedsYou(
                                        title = "Release",
                                        detail = releaseNote,
                                        onOpen = { onNavigate(com.ryderdavid.hermes.ui.navigation.ProjectRoute(project.id, project.name)) },
                                    )
                                }
                                workersWaiting.forEach { (c, t) ->
                                    val s by c.state.collectAsStateWithLifecycle()
                                    WorkerNeedsYou(
                                        title = s.displayTitle ?: "New chat",
                                        detail = if (t.needsYouCount == 1) "A worker has a question" else "${t.needsYouCount} workers have questions",
                                        onOpen = { onNavigate(ChatRoute(sessionId = s.sessionId, chatKey = c.key)) },
                                    )
                                }
                                waiting.forEach { c ->
                                    val s by c.state.collectAsStateWithLifecycle()
                                    NeedsYou(
                                        title = s.displayTitle ?: "New chat",
                                        requests = s.pendingRequests,
                                        canAnswer = s.canAnswerRequests,
                                        onAnswer = { item, answer, label -> c.answer(item, answer, label) },
                                        onOpen = { onNavigate(ChatRoute(sessionId = s.sessionId, chatKey = c.key)) },
                                    )
                                }
                            }
                        }
                    }
                    val shownRuns = if (improvements) com.ryderdavid.hermes.ui.improvements.homeRuns(improvementRuns, System.currentTimeMillis() / 1000.0) { run ->
                        installedApps.isNotEmpty() && run.build?.let(installer::status) == com.ryderdavid.hermes.data.update.InstallStatus.Installed
                    } else emptyList()
                    if (shownRuns.isNotEmpty()) {
                        item(key = "improvements") {
                            Column(column, verticalArrangement = Arrangement.spacedBy(12.dp)) {
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    Box(Modifier.weight(1f)) { SectionTitle("Improvements", count = shownRuns.size) }
                                    androidx.compose.material3.TextButton(onClick = { onNavigate(com.ryderdavid.hermes.ui.navigation.ImprovementsRoute()) }) { Text("See all") }
                                }
                                shownRuns.take(3).forEach { run ->
                                    key(run.id) { com.ryderdavid.hermes.ui.improvements.ImprovementChip(run, improvementActions) }
                                }
                            }
                        }
                    }
                    val runningChats = running.mapNotNull { workspace.chatByKey(it) }
                    val workersRunning = workers.filter { (c, t) -> t.runningCount > 0 && c.key !in running }
                    if (runningChats.isNotEmpty() || workersRunning.isNotEmpty()) {
                        item(key = "running") {
                            ListGroup(column, title = "Running") {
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
                    if (starters.isNotEmpty()) {
                        item(key = "starters") {
                            Column(column) {
                                SectionTitle("Start something")
                                StarterRow(starters, useStarter, onAll = { starterForm = null; startersOpen = true })
                            }
                        }
                    }
                    if (sessions.isEmpty() && attention.isEmpty()) {
                        item(key = "empty") { WelcomeCard(column) { composerFolded = false } }
                    } else {
                        item(key = "recent") {
                            ListGroup(column, title = "Pick up where you left off") {
                                sessions.take(8).forEach { s ->
                                    item(selected = openChat == s.id) {
                                        GroupRow(
                                            headline = s.displayTitle,
                                            supporting = listOfNotNull(relativeTime(s.sortTime), s.model).joinToString(" · "),
                                            icon = FluentIcons.ChatRegular,
                                            onClick = { onNavigate(ChatRoute(sessionId = s.id)) },
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }
            // The launcher: the chat composer itself, so a thought goes from Home to a running
            // chat in one step. It rides above the navigation bar, or the keyboard when that is up.
            SoftEdge(solid = maxOf(bottomBar, ime) + composerSpace * 0.5f, fromTop = false, modifier = Modifier.align(Alignment.BottomCenter))
            Box(
                Modifier
                    .align(Alignment.BottomCenter)
                    .fillMaxWidth()
                    .padding(start = 12.dp, end = 12.dp, bottom = maxOf(bottomBar, ime) + 8.dp)
                    .onSizeChanged { composerHeight = it.height },
                contentAlignment = Alignment.Center,
            ) {
                Composer(
                    text = text,
                    onTextChange = { text = it },
                    attachments = emptyList(),
                    attaching = false,
                    running = false,
                    canSend = text.text.isNotBlank(),
                    mentions = improvements && improvementsOn && workspace.selfBuild.canAct,
                    sendOnEnter = false,
                    modelLabel = com.ryderdavid.hermes.data.models.ModelPicker.pillLabel(model, com.ryderdavid.hermes.data.models.ModelPicker.defaultName(defaultModel, models.providers)),
                    onSend = {
                        val prompt = text.text.trim()
                        if (prompt.isNotEmpty()) {
                            haptics.confirm()
                            text = TextFieldValue()
                            composerFolded = true
                            focus.clearFocus()
                            start(prompt, true)
                        }
                    },
                    onStop = {},
                    onPickImages = {},
                    onPickFiles = {},
                    onRemoveAttachment = {},
                    onOpenModels = {
                        showModels = true
                        if (models.providers.isEmpty() && !models.loading) {
                            models = com.ryderdavid.hermes.ui.chat.ModelsState(loading = true)
                            scope.launch {
                                models = try {
                                    com.ryderdavid.hermes.ui.chat.ModelsState(providers = workspace.modelProviders())
                                } catch (e: Throwable) {
                                    if (e is kotlinx.coroutines.CancellationException) throw e
                                    com.ryderdavid.hermes.ui.chat.ModelsState(error = e.friendlyMessage())
                                }
                            }
                        }
                    },
                    listening = listening,
                    folded = composerFolded,
                    onUnfold = { composerFolded = false },
                    voiceInput = {
                        DictationButton(
                            text = text,
                            onTextChange = { text = it },
                            onListeningChange = { listening = it; if (it) composerFolded = false },
                            onError = { scope.launch { snackbar.showSnackbar(it) } },
                        )
                    },
                    onOpenStarters = if (starters.isNotEmpty()) { { starterForm = null; startersOpen = true } } else null,
                    launcher = true,
                    placeholder = "Start a new chat",
                    modifier = Modifier.widthIn(max = ReadableWidth.dp),
                )
            }
        }
    }
    if (showModels) {
        com.ryderdavid.hermes.ui.chat.ModelSheet(
            state = models,
            selected = model,
            onSelect = { model = it; showModels = false },
            onDismiss = { showModels = false },
            title = "Model for the new chat",
        )
    }
    com.ryderdavid.hermes.ui.improvements.ImprovementOverlays(improvementActions, onNavigate)
    if (startersOpen) {
        StartersSheet(
            starters = starters,
            onUse = start,
            onManage = { onNavigate(com.ryderdavid.hermes.ui.navigation.ExtensionsRoute) },
            onDismiss = { startersOpen = false },
            initial = starterForm,
        )
    }
}

@Composable
private fun SectionTitle(text: String, count: Int = 0) {
    Row(Modifier.padding(start = 16.dp, bottom = 8.dp, top = 8.dp), verticalAlignment = Alignment.CenterVertically) {
        Text(text, style = MaterialTheme.typography.labelLargeEmphasized, color = MaterialTheme.colorScheme.primary)
        if (count > 1) {
            Spacer(Modifier.size(8.dp))
            Text("$count", style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

/** One chat that waits on the person: which chat (tap to open it), then its request cards. */
@Composable
private fun NeedsYou(
    title: String,
    requests: List<TranscriptItem.Request>,
    canAnswer: Boolean,
    onAnswer: (TranscriptItem.Request, RequestAnswer, String) -> Unit,
    onOpen: () -> Unit,
) {
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Row(
            Modifier
                .clip(MaterialTheme.shapes.small)
                .clickable(onClickLabel = "Open the chat", role = Role.Button, onClick = onOpen)
                .heightIn(min = 40.dp)
                .padding(horizontal = 16.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                title, style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f, fill = false),
            )
            Spacer(Modifier.size(4.dp))
            Icon(Icons.AutoMirrored.Rounded.ArrowForward, null, Modifier.size(16.dp), tint = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        requests.forEach { item ->
            RequestCard(item, canAnswer, { answer, label -> onAnswer(item, answer, label) })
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
