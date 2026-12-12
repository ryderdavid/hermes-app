package com.ryderdavid.hermes.ui.improvements

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Dns
import androidx.compose.material.icons.rounded.PhoneAndroid
import androidx.compose.material.icons.rounded.SystemUpdate
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.LoadingIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation3.runtime.NavKey
import com.ryderdavid.hermes.data.selfbuild.Build
import com.ryderdavid.hermes.data.selfbuild.BuildTarget
import com.ryderdavid.hermes.data.selfbuild.Channel
import com.ryderdavid.hermes.data.selfbuild.ChannelPair
import com.ryderdavid.hermes.data.selfbuild.NoticeKind
import com.ryderdavid.hermes.data.selfbuild.Run
import com.ryderdavid.hermes.data.selfbuild.RunAction
import com.ryderdavid.hermes.data.selfbuild.RunState
import com.ryderdavid.hermes.data.selfbuild.SelfBuildNotice
import com.ryderdavid.hermes.data.selfbuild.SelfBuildTag
import com.ryderdavid.hermes.data.selfbuild.SelfBuildWire
import com.ryderdavid.hermes.data.update.ApkInstaller
import com.ryderdavid.hermes.data.update.InstallState
import com.ryderdavid.hermes.data.update.InstallStatus
import com.ryderdavid.hermes.service.ImprovementNotifications
import com.ryderdavid.hermes.ui.components.GroupRow
import com.ryderdavid.hermes.ui.components.HermesExtendedFab
import com.ryderdavid.hermes.ui.components.HermesScaffold
import com.ryderdavid.hermes.ui.components.ListGroup
import com.ryderdavid.hermes.ui.components.LoadingState
import com.ryderdavid.hermes.ui.components.MessageState
import com.ryderdavid.hermes.ui.components.ReadableWidth
import com.ryderdavid.hermes.ui.components.ReconnectingNote
import com.ryderdavid.hermes.ui.components.belowHeader
import com.ryderdavid.hermes.ui.navigation.ChatRoute
import com.ryderdavid.hermes.ui.navigation.ImprovementsRoute
import com.ryderdavid.hermes.ui.util.LocalAppContainer
import com.ryderdavid.hermes.ui.util.LocalWorkspace
import com.ryderdavid.hermes.ui.util.relativeTime
import kotlinx.coroutines.launch

/** The words a snackbar uses for news about a run that is already on screen. */
fun cueText(notice: SelfBuildNotice): String = when (notice.kind) {
    NoticeKind.Ready -> "Dev build ready · ${notice.run.displayTitle}"
    NoticeKind.Failed -> "Failed · ${notice.run.displayTitle}"
    NoticeKind.NeedsInput -> "Hermes has a question · ${notice.run.displayTitle}"
    NoticeKind.Promoted -> "Now on main · ${notice.run.displayTitle}"
}

/**
 * Hermes improving itself: what each channel runs, what waits on the person, what is under way,
 * and everything that came before, failures included.
 */
@Composable
fun ImprovementsScreen(route: ImprovementsRoute, onNavigate: (NavKey) -> Unit, onBack: () -> Unit) {
    val workspace = LocalWorkspace.current
    val container = LocalAppContainer.current
    val repo = workspace.selfBuild
    val runs by repo.runs.collectAsStateWithLifecycle()
    val channels by repo.channels.collectAsStateWithLifecycle()
    val supported by repo.supported.collectAsStateWithLifecycle()
    val refreshing by repo.refreshing.collectAsStateWithLifecycle()
    val error by repo.error.collectAsStateWithLifecycle()
    val enabled by repo.enabled.collectAsStateWithLifecycle()
    val listActions by repo.listActions.collectAsStateWithLifecycle()
    val onDevGateway by repo.onDevGateway.collectAsStateWithLifecycle()
    val listState = rememberLazyListState()
    // The extended button collapses to its icon once the list has moved, as Material lists do.
    val fabExpanded by remember { derivedStateOf { listState.firstVisibleItemIndex == 0 && listState.firstVisibleItemScrollOffset < 24 } }
    val snackbar = remember { SnackbarHostState() }
    val actions = rememberImprovementActions(snackbar)
    val scope = rememberCoroutineScope()
    var composing by rememberSaveable { mutableStateOf(false) }
    var loadedOnce by remember { mutableStateOf(supported) }

    LaunchedEffect(Unit) {
        repo.refresh()
        loadedOnce = true
    }
    // While this page is in front its runs' news stays here, as a snackbar, not in the shade.
    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) {
        container.improvementNotifier.improvementsVisible = true
        container.installer.refreshInstalled()
    }
    LifecycleEventEffect(Lifecycle.Event.ON_PAUSE) { container.improvementNotifier.improvementsVisible = false }
    DisposableEffect(Unit) { onDispose { container.improvementNotifier.improvementsVisible = false } }
    LaunchedEffect(Unit) { container.improvementNotifier.cues.collect { snackbar.showSnackbar(cueText(it)) } }

    // A notification's request: open that run, start its install, or ask about rolling main back.
    var handled by rememberSaveable(route.runId, route.op) { mutableStateOf(false) }
    LaunchedEffect(route.runId, route.op, runs.isNotEmpty()) {
        if (handled) return@LaunchedEffect
        val run = route.runId?.let { id -> runs.firstOrNull { it.id == id } } ?: return@LaunchedEffect
        handled = true
        container.improvementNotifier.cancel(run.id)
        when (route.op) {
            ImprovementNotifications.OP_ROLLBACK_MAIN -> run.target?.let { actions.askRollback(it, SelfBuildWire.CHANNEL_STABLE) }
            ImprovementNotifications.OP_INSTALL -> {
                actions.sheetRunId = run.id
                run.build?.takeIf { it.installable }?.let(actions::install)
            }
            else -> actions.sheetRunId = run.id
        }
    }

    HermesScaffold(
        title = "Improvements",
        onBack = onBack,
        snackbarHostState = snackbar,
        floatingActionButton = {
            if (supported && enabled && repo.canAct) HermesExtendedFab("New improvement", Icons.Rounded.Add, onClick = { composing = true }, expanded = fabExpanded)
        },
    ) { padding ->
        PullToRefreshBox(
            isRefreshing = refreshing && loadedOnce,
            onRefresh = { scope.launch { repo.refresh() } },
            modifier = Modifier.fillMaxSize().padding(padding),
        ) {
            when {
                !loadedOnce && !supported -> LoadingState()
                !supported -> MessageState(
                    Icons.Rounded.SystemUpdate,
                    if (error != null) "Can't reach the gateway" else "Not on this gateway yet",
                    body = error ?: "This gateway cannot build improvements to Hermes. Update the gateway, then pull down to check again.",
                    actionLabel = "Check again",
                    onAction = { scope.launch { repo.refresh() } },
                    isError = error != null,
                    modifier = Modifier.belowHeader(),
                )
                else -> {
                    val release by container.installer.installedRelease.collectAsStateWithLifecycle()
                    val groups = remember(runs, release) { groupRuns(runs, release) }
                    // One Update finishes every fix that is on main and missing only here.
                    val behind = remember(runs, release) { waitingForUpdate(runs, release) }
                    val newest = channels.app.stable.current?.takeIf { it.installable }
                    val readyCount = remember(runs) { readyTogether(runs).size }
                    val releaseNote = remember(runs, actions.releasedTogether) { releaseResult(runs, actions.releasedTogether) }
                    LazyColumn(
                        Modifier.fillMaxSize(),
                        state = listState,
                        // The last card's buttons scroll clear of the floating button.
                        contentPadding = PaddingValues(16.dp, 8.dp, 16.dp, 120.dp).belowHeader(),
                        verticalArrangement = Arrangement.spacedBy(12.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                    ) {
                        val column = Modifier.widthIn(max = ReadableWidth.dp)
                        if (error != null) item(key = "error") {
                            ReconnectingNote("Showing what was last heard", column, detail = error, onTryNow = { scope.launch { repo.refresh() } })
                        }
                        if (!enabled) item(key = "off") {
                            ReconnectingNote("Self-build is turned off on this gateway", column, detail = "You can still see what was built. New requests are not taken until it is turned on.", onTryNow = { scope.launch { repo.refresh() } })
                        }
                        // A dev gateway shows the main gateway's fixes and releases none of them.
                        if (onDevGateway) item(key = "dev-gateway") {
                            val ready = readyForMain(runs)
                            GatewaySwitchNote(
                                listOfNotNull(DEV_GATEWAY_NOTE, readyOnMainText(ready).takeIf { ready > 0 }).joinToString(" "),
                                OPEN_MAIN_GATEWAY.takeIf { actions.knowsMainGateway }, onClick = actions::openMainGateway,
                                modifier = column, title = DEV_GATEWAY_TITLE,
                            )
                        }
                        if (runs.isEmpty() && enabled) {
                            item(key = "empty") {
                                EmptyImprovements(column) { onNavigate(ChatRoute(prefill = SelfBuildTag.MENTION + " ")) }
                            }
                        }
                        if (behind > 0 && newest != null) item(key = "bar-update") {
                            UpdateBar(behind, newest, firstInstall = release == null, actions = actions, modifier = column)
                        }
                        if (offersReleaseTogether(readyCount, listActions)) item(key = "bar-release") {
                            ReleaseTogetherBar(readyCount, busy = actions.working.containsKey(ImprovementActions.RELEASE_TOGETHER), onClick = actions::askReleaseTogether, modifier = column)
                        }
                        if (releaseNote != null) item(key = "release-note") {
                            Text(releaseNote, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = column.fillMaxWidth().padding(horizontal = 16.dp).semantics { liveRegion = androidx.compose.ui.semantics.LiveRegionMode.Polite })
                        }
                        if (groups.needsYou.isNotEmpty()) {
                            item(key = "h-needs") { GroupTitle("Needs you", groups.needsYou.size, column) }
                            items(groups.needsYou, key = { it.id }) { run -> ImprovementChip(run, actions, column.animateItem()) }
                        }
                        if (groups.inProgress.isNotEmpty()) {
                            item(key = "h-progress") { GroupTitle("In progress", groups.inProgress.size, column) }
                            items(groups.inProgress, key = { it.id }) { run -> ImprovementChip(run, actions, column.animateItem()) }
                        }
                        // What waits and what is under way come first; what each channel runs is reference.
                        item(key = "channels") { ChannelsSection(channels.app, channels.gateway, actions, column) }
                        if (groups.done.isNotEmpty()) {
                            item(key = "done") {
                                ListGroup(column, title = "Done") {
                                    groups.done.forEach { run -> item { progressMarks(run, release)?.let { DoneRow(run, it, actions) } } }
                                }
                            }
                        }
                        // What ended another way keeps its own badge, below the fixes that are done.
                        if (groups.closed.isNotEmpty()) {
                            item(key = "closed") {
                                ListGroup(column, title = "Not on main") {
                                    groups.closed.forEach { run -> item { HistoryRow(run, actions) } }
                                }
                            }
                        }
                    }
                }
            }
        }
    }
    ImprovementOverlays(actions, onNavigate)
    if (composing) {
        NewImprovementSheet(
            busy = actions.working["new"] != null,
            onSend = { text, target -> actions.start(text, target) { run -> composing = false; actions.sheetRunId = run.id } },
            onDismiss = { composing = false },
        )
    }
}

@Composable
private fun GroupTitle(text: String, count: Int, modifier: Modifier = Modifier) {
    Row(modifier.fillMaxWidth().padding(start = 16.dp, top = 12.dp), verticalAlignment = Alignment.CenterVertically) {
        Text(text, style = MaterialTheme.typography.labelLargeEmphasized, color = MaterialTheme.colorScheme.primary, modifier = Modifier.semantics { heading() })
        if (count > 1) {
            Spacer(Modifier.width(8.dp))
            Text("$count", style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

/** The App and Gateway channel cards: side by side when there is room, stacked on a narrow window. */
@Composable
private fun ChannelsSection(app: ChannelPair, gateway: ChannelPair, actions: ImprovementActions, modifier: Modifier = Modifier) {
    Column(modifier.fillMaxWidth()) {
        Text(
            "Channels", style = MaterialTheme.typography.labelLargeEmphasized, color = MaterialTheme.colorScheme.primary,
            modifier = Modifier.padding(start = 16.dp, bottom = 8.dp, top = 8.dp).semantics { heading() },
        )
        BoxWithConstraints {
            if (maxWidth >= 600.dp) {
                Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    ChannelCard(BuildTarget.App, app, actions, Modifier.weight(1f))
                    ChannelCard(BuildTarget.Gateway, gateway, actions, Modifier.weight(1f))
                }
            } else {
                Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    ChannelCard(BuildTarget.App, app, actions)
                    ChannelCard(BuildTarget.Gateway, gateway, actions)
                }
            }
        }
    }
}

@Composable
private fun ChannelCard(target: BuildTarget, pair: ChannelPair, actions: ImprovementActions, modifier: Modifier = Modifier) {
    val icon: ImageVector = if (target == BuildTarget.App) Icons.Rounded.PhoneAndroid else Icons.Rounded.Dns
    Surface(shape = MaterialTheme.shapes.extraLarge, color = MaterialTheme.colorScheme.surfaceContainer, modifier = modifier.fillMaxWidth()) {
        Column(Modifier.padding(start = 16.dp, end = 8.dp, top = 12.dp, bottom = 8.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(bottom = 4.dp)) {
                Icon(icon, null, Modifier.size(20.dp), tint = MaterialTheme.colorScheme.primary)
                Spacer(Modifier.width(8.dp))
                Text(target.label, style = MaterialTheme.typography.titleSmallEmphasized)
            }
            ChannelRow("Main", target, SelfBuildWire.CHANNEL_STABLE, pair.stable, actions)
            ChannelRow("Dev", target, SelfBuildWire.CHANNEL_DEV, pair.dev, actions)
        }
    }
}

/**
 * One channel as one compact row: its name and version on a line, what this phone has of it
 * under that, and to the right the one thing to do (update, open) and the way back when there
 * is one. A rollback that has started shows as progress until the channel changes.
 */
@Composable
private fun ChannelRow(name: String, target: BuildTarget, channel: String, state: Channel, actions: ImprovementActions) {
    val installer = LocalAppContainer.current.installer
    val states by installer.states.collectAsStateWithLifecycle()
    val installed by installer.installed.collectAsStateWithLifecycle()
    val pending by LocalWorkspace.current.selfBuild.pendingRollbacks.collectAsStateWithLifecycle()
    val self = LocalContext.current.packageName
    val current = state.current
    val rollingBack = "${target.wire}:$channel" in pending
    val rollbackBusy = rollingBack || actions.working[ImprovementActions.rollbackKey(target, channel)] != null
    val runs by LocalWorkspace.current.selfBuild.runs.collectAsStateWithLifecycle()
    val onDevGateway by LocalWorkspace.current.selfBuild.onDevGateway.collectAsStateWithLifecycle()
    val wayBack = rollbackTarget(state, runs)
    // A dev gateway rolls nothing back (§10): the row says where that is done.
    val back = wayBack?.takeIf { actions.canAct && !onDevGateway }
    // The dev gateway itself, from the main gateway: one tap, with its own sign-in (§15).
    val listActions by LocalWorkspace.current.selfBuild.listActions.collectAsStateWithLifecycle()
    val opensDevGateway = actions.canAct && offersOpenDevGateway(target, channel, listActions, onDevGateway)
    val note = when {
        rollingBack -> "Rolling back…"
        current == null -> null
        current.installable -> installNote(current, installed[current.apk!!.packageName], states[current.id] ?: InstallState.Idle, current.apk.packageName == self)
        current.gateway != null -> listOfNotNull(current.gateway.url, current.gateway.healthy?.let { if (it) "Healthy" else "Not answering" }).joinToString(" · ").takeIf { it.isNotBlank() }
        else -> null
    }
    Column {
        Row(Modifier.fillMaxWidth().heightIn(min = 56.dp), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f).padding(vertical = 6.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(name, style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.width(44.dp))
                    // No line limit: beside Update and Roll back on a wide card the version
                    // wraps rather than losing its build number to an ellipsis.
                    Text(
                        current?.version?.takeIf { it.isNotBlank() } ?: "Nothing published yet",
                        style = MaterialTheme.typography.bodyLarge,
                        color = if (current == null) MaterialTheme.colorScheme.onSurfaceVariant else MaterialTheme.colorScheme.onSurface,
                    )
                }
                val supporting = listOfNotNull(
                    note,
                    back?.version?.takeIf { it.isNotBlank() && !rollingBack }?.let { "Roll back returns to $it" },
                    ROLLBACK_ON_MAIN.takeIf { onDevGateway && wayBack != null },
                )
                supporting.forEach {
                    Text(it, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 2, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(start = 44.dp))
                }
            }
            if (rollbackBusy) {
                LoadingIndicator(Modifier.padding(horizontal = 12.dp).size(28.dp))
            } else {
                if (current != null && current.installable) {
                    val pkg = current.apk!!.packageName
                    val install = states[current.id] ?: InstallState.Idle
                    val status = remember(current, installed) { installer.status(current) }
                    when {
                        install.busy -> LoadingIndicator(Modifier.padding(horizontal = 12.dp).size(28.dp))
                        install == InstallState.NeedsPermission -> TextButton(onClick = actions::allowInstalls, modifier = Modifier.heightIn(min = 48.dp)) { Text("Allow") }
                        status == InstallStatus.Installed && pkg != self -> TextButton(onClick = { actions.open(pkg) }, modifier = Modifier.heightIn(min = 48.dp)) { Text("Open") }
                        status == InstallStatus.Installed -> Unit
                        else -> TextButton(onClick = { actions.install(current) }, modifier = Modifier.heightIn(min = 48.dp)) {
                            Text(if (status == InstallStatus.Update) "Update" else "Install")
                        }
                    }
                }
                if (opensDevGateway) {
                    if (actions.working.containsKey(ImprovementActions.DEV_GATEWAY)) LoadingIndicator(Modifier.padding(horizontal = 12.dp).size(28.dp))
                    else TextButton(
                        onClick = { actions.openDevGateway(current?.gateway) },
                        modifier = Modifier.heightIn(min = 48.dp).semantics { contentDescription = OPEN_DEV_GATEWAY },
                    ) { Text("Open") }
                }
                if (back != null) {
                    val label = "Roll back $name to ${back.version}"
                    TextButton(
                        onClick = { actions.askRollback(target, channel) },
                        modifier = Modifier.heightIn(min = 48.dp).semantics { contentDescription = label },
                    ) { Text("Roll back") }
                }
            }
        }
    }
}

private fun installNote(build: Build, installedVersion: String?, install: InstallState, isSelf: Boolean): String = when (install) {
    is InstallState.Downloading -> install.fraction?.let { "Downloading ${(it * 100).toInt()}%" } ?: "Downloading"
    InstallState.Verifying -> "Checking the build"
    InstallState.AwaitingConfirmation -> "Confirm the install in Android's dialog"
    InstallState.NeedsPermission -> "Android needs your OK before Hermes can install updates."
    is InstallState.Failed -> install.reason
    else -> when {
        installedVersion == null -> "${ApkInstaller.appName(build.apk?.packageName)} is not installed on this phone"
        installedVersion == build.version -> if (isSelf) "You are on this build" else "Installed on this phone"
        else -> "This phone has $installedVersion"
    }
}

/** A closed run as one row: what happened, to what, when. Failures stay in view, with Retry. */
@Composable
private fun HistoryRow(run: Run, actions: ImprovementActions) {
    val model = rememberChipModel(run)
    val busy = actions.working[run.id] != null
    Row(
        Modifier.fillMaxWidth().heightIn(min = 72.dp).padding(start = 16.dp, end = 8.dp, top = 10.dp, bottom = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        StateBadge(model)
        Spacer(Modifier.width(16.dp))
        Column(Modifier.weight(1f)) {
            Text(run.displayTitle, style = MaterialTheme.typography.titleMedium, maxLines = 2, overflow = TextOverflow.Ellipsis)
            Text(
                listOfNotNull(model.headline, model.meta.takeIf { it.isNotBlank() }, relativeTime(run.updatedAt).takeIf { it.isNotBlank() }).joinToString(" · "),
                style = MaterialTheme.typography.bodyMedium,
                color = if (run.state == RunState.Failed) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 2, overflow = TextOverflow.Ellipsis,
            )
            if (run.state == RunState.Failed) run.error?.summary?.takeIf { it.isNotBlank() }?.let {
                Text(it, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 2, overflow = TextOverflow.Ellipsis)
            }
        }
        if (run.can(RunAction.RETRY)) {
            TextButton(onClick = { actions.retry(run) }, enabled = !busy, modifier = Modifier.heightIn(min = 48.dp)) { Text("Retry") }
        }
        TextButton(onClick = { actions.review(run) }, modifier = Modifier.heightIn(min = 48.dp)) { Text("Details") }
    }
}

/** Nothing filed yet: teach the gesture, and offer to try it. */
@Composable
private fun EmptyImprovements(modifier: Modifier = Modifier, onTry: () -> Unit) {
    Surface(shape = MaterialTheme.shapes.extraLarge, color = MaterialTheme.colorScheme.secondaryContainer, contentColor = MaterialTheme.colorScheme.onSecondaryContainer, modifier = modifier.fillMaxWidth()) {
        Column(Modifier.padding(24.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Text("Ask Hermes to fix itself", style = MaterialTheme.typography.titleLargeEmphasized)
            Text(
                "Type \"@Hermes\" at the start of any message to report a bug or ask for a feature. Hermes files it, makes the change and puts a build on dev for you to try.",
                style = MaterialTheme.typography.bodyLarge,
            )
            Button(onClick = onTry, shapes = ButtonDefaults.shapes(), modifier = Modifier.heightIn(min = 48.dp)) { Text("Try it") }
        }
    }
}

/** A small composer that files an improvement without a chat. */
@Composable
private fun NewImprovementSheet(busy: Boolean, onSend: (String, BuildTarget?) -> Unit, onDismiss: () -> Unit) {
    var text by rememberSaveable { mutableStateOf("") }
    var target by rememberSaveable { mutableStateOf<BuildTarget?>(null) }
    val focus = remember { FocusRequester() }
    ModalBottomSheet(onDismissRequest = onDismiss, sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)) {
        Column(
            Modifier.padding(horizontal = 20.dp).navigationBarsPadding().imePadding().padding(bottom = 16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Text("New improvement", style = MaterialTheme.typography.titleLargeEmphasized, modifier = Modifier.semantics { heading() })
            Text("Say what is wrong or what you want. Hermes builds it on dev and tells you when it is ready.", style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            OutlinedTextField(
                text, { text = it },
                placeholder = { Text("The send button is misaligned") },
                shape = MaterialTheme.shapes.large,
                minLines = 3, maxLines = 8,
                keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences),
                modifier = Modifier.fillMaxWidth().focusRequester(focus),
            )
            TargetChips(target, onChange = { target = it })
            Row(verticalAlignment = Alignment.CenterVertically) {
                Spacer(Modifier.weight(1f))
                TextButton(onClick = onDismiss, modifier = Modifier.heightIn(min = 48.dp)) { Text("Cancel") }
                Spacer(Modifier.width(8.dp))
                Button(
                    onClick = { onSend(text.trim(), target) },
                    enabled = text.isNotBlank() && !busy,
                    shapes = ButtonDefaults.shapes(),
                    modifier = Modifier.heightIn(min = 48.dp),
                ) {
                    if (busy) {
                        LoadingIndicator(Modifier.size(20.dp), color = MaterialTheme.colorScheme.onSurface)
                        Spacer(Modifier.width(8.dp))
                    }
                    Text("File it")
                }
            }
        }
    }
    LaunchedEffect(Unit) { runCatching { focus.requestFocus() } }
}

/** "App" and "Gateway": neither chosen leaves the choice to Hermes. */
@Composable
fun TargetChips(target: BuildTarget?, onChange: (BuildTarget?) -> Unit, modifier: Modifier = Modifier) {
    FlowRow(modifier, horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.Center) {
        BuildTarget.entries.forEach { t ->
            FilterChip(
                selected = target == t,
                onClick = { onChange(if (target == t) null else t) },
                label = { Text(t.label) },
            )
        }
    }
}
