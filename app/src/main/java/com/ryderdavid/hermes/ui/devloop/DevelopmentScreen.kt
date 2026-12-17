package com.ryderdavid.hermes.ui.devloop

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.clickable
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.repeatOnLifecycle
import androidx.navigation3.runtime.NavKey
import com.ryderdavid.hermes.data.devloop.DevOffer
import com.ryderdavid.hermes.data.devloop.DevRequest
import com.ryderdavid.hermes.data.devloop.DevRequestCard
import com.ryderdavid.hermes.data.devloop.MAX_REQUEST_CHARS
import com.ryderdavid.hermes.data.devloop.OfferState
import com.ryderdavid.hermes.data.extensions.Kickoffs
import com.ryderdavid.hermes.ui.boards.statusColors
import com.ryderdavid.hermes.ui.boards.statusLabel
import com.ryderdavid.hermes.ui.components.HermesScaffold
import com.ryderdavid.hermes.ui.components.HermesTextField
import com.ryderdavid.hermes.ui.components.ListGroup
import com.ryderdavid.hermes.ui.components.ReadableWidth
import com.ryderdavid.hermes.ui.components.belowHeader
import com.ryderdavid.hermes.ui.navigation.ChatRoute
import com.ryderdavid.hermes.ui.navigation.KanbanCardRoute
import com.ryderdavid.hermes.ui.theme.LocalHermesColors
import com.ryderdavid.hermes.ui.util.LocalWorkspace
import com.ryderdavid.hermes.ui.util.relativeTime
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/** How often the open screen re-reads requests and offers. */
private const val POLL_MS = 5_000L

/**
 * More > Development, the dev-loop's entry point: describe a change, and a new chat asks Hermes to
 * route it (skill, extension or this app) and to say why before it starts. Below: build offers
 * waiting for approval, the requests with their Kanban cards, and every offer with its state.
 */
@Composable
fun DevelopmentScreen(onNavigate: (NavKey) -> Unit, onBack: () -> Unit) {
    val workspace = LocalWorkspace.current
    val devLoop = workspace.devLoop
    val cards by devLoop.cards.collectAsStateWithLifecycle()
    val pendingCard by devLoop.pendingCard.collectAsStateWithLifecycle()
    val pendingListed by devLoop.pendingNeedsYou.collectAsStateWithLifecycle()
    val offers by devLoop.offers.collectAsStateWithLifecycle()
    val requests by devLoop.requests.collectAsStateWithLifecycle()
    val error by devLoop.error.collectAsStateWithLifecycle()
    val loopError by devLoop.loopError.collectAsStateWithLifecycle()
    val device = rememberOfferDevice()
    val scope = rememberCoroutineScope()
    var text by rememberSaveable { mutableStateOf("") }
    var sending by rememberSaveable { mutableStateOf(false) }

    // Polled only while this screen is in front; there is no background work.
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    LaunchedEffect(lifecycle, devLoop) {
        lifecycle.repeatOnLifecycle(Lifecycle.State.STARTED) {
            while (true) {
                devLoop.refreshAll()
                delay(POLL_MS)
            }
        }
    }

    val send: () -> Unit = {
        val wanted = text.trim()
        if (wanted.isNotEmpty() && !sending) {
            sending = true
            scope.launch {
                val message = devLoop.chatMessage(wanted)
                sending = false
                text = ""
                // The app's normal new chat, which sends this as its first message.
                onNavigate(ChatRoute(kickoff = Kickoffs.put(message)))
            }
        }
    }
    val openCard: (DevRequestCard) -> Unit = { c ->
        scope.launch { onNavigate(KanbanCardRoute(devLoop.board(), c.card, c.title)) }
    }

    HermesScaffold(title = "Development", onBack = onBack) { padding ->
        LazyColumn(
            Modifier.fillMaxSize().padding(padding),
            contentPadding = PaddingValues(start = 16.dp, top = 8.dp, end = 16.dp).belowHeader(),
            verticalArrangement = Arrangement.spacedBy(20.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            val column = Modifier.widthIn(max = ReadableWidth.dp).fillMaxWidth()
            // The release card in every state; never dismissed here (Home's Needs you may have let it go).
            pendingCard?.let { state ->
                item(key = "pending-build") {
                    PendingBuildCard(
                        state, devLoop, device,
                        onWrapUp = { prompt -> onNavigate(ChatRoute(kickoff = Kickoffs.put(prompt))) },
                        modifier = column,
                        listed = pendingListed != null,
                    )
                }
            }
            loopError?.let { e ->
                item(key = "loop-error") {
                    Text(e, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error, modifier = column.padding(horizontal = 16.dp))
                }
            }
            // Leftover hand-release offers keep the old approval card until answered.
            cards.forEach { card ->
                item(key = "card-${card.offer.id}") { OfferApprovalCard(card, devLoop, device, column) }
            }
            item(key = "ask") {
                Column(column, verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    HermesTextField(
                        value = text,
                        onValueChange = { if (it.length <= MAX_REQUEST_CHARS) text = it },
                        label = { Text("Describe a change") },
                        supportingText = { Text("Hermes says where it belongs (a skill, an extension or this app) and waits for your go.") },
                        minLines = 2,
                        maxLines = 6,
                        modifier = Modifier.fillMaxWidth(),
                    )
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
                        Button(onClick = send, enabled = text.isNotBlank() && !sending, shapes = ButtonDefaults.shapes()) { Text("Send") }
                    }
                }
            }
            error?.let { e ->
                item(key = "error") {
                    Text(e, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = column.padding(horizontal = 16.dp))
                }
            }
            val list = requests
            if (list != null) {
                item(key = "requests") {
                    if (list.isEmpty()) {
                        Text(
                            "No requests yet.", style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = column.padding(horizontal = 16.dp),
                        )
                    } else {
                        ListGroup(column, title = "Requests") {
                            list.forEach { r -> item { RequestRow(r, openCard) } }
                        }
                    }
                }
            }
            if (offers.isNotEmpty()) {
                item(key = "offers") {
                    ListGroup(column, title = "Builds") {
                        offers.forEach { o -> item { OfferRow(o) } }
                    }
                }
            }
        }
    }
}

@Composable
private fun RequestRow(r: DevRequest, openCard: (DevRequestCard) -> Unit) {
    Column(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Text(
            listOfNotNull(r.targets.joinToString(" + ").ifEmpty { "no target yet" }, r.createdAt?.let { relativeTime(it) }).joinToString(" · "),
            style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.primary,
        )
        r.reason?.let { Text(it, style = MaterialTheme.typography.bodyMedium, maxLines = 4, overflow = TextOverflow.Ellipsis) }
        r.cards.forEach { c ->
            Row(
                Modifier.fillMaxWidth().heightIn(min = 48.dp).clickable(onClickLabel = "Open the card") { openCard(c) },
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column(Modifier.weight(1f)) {
                    Text(c.title, style = MaterialTheme.typography.titleSmall, maxLines = 2, overflow = TextOverflow.Ellipsis)
                    Text(
                        listOfNotNull(c.card, c.target, c.bead, c.lastFailureError?.let { "last run failed: $it" }).joinToString(" · "),
                        style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 2, overflow = TextOverflow.Ellipsis,
                    )
                }
                Spacer(Modifier.size(8.dp))
                val (container, content) = statusColors(c.status)
                Chip(statusLabel(c.status), container, content)
            }
        }
    }
}

@Composable
private fun OfferRow(o: DevOffer) {
    Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 14.dp), verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(versionLine(o.version, o.versionCode), style = MaterialTheme.typography.titleSmall)
            Text(
                listOfNotNull(o.shortCommit, o.decidedBy, o.createdAt?.let { relativeTime(it) }).joinToString(" · "),
                style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1, overflow = TextOverflow.Ellipsis,
            )
            if (o.summary.isNotBlank()) Text(o.summary, style = MaterialTheme.typography.bodySmall, maxLines = 2, overflow = TextOverflow.Ellipsis)
        }
        Spacer(Modifier.size(8.dp))
        val scheme = MaterialTheme.colorScheme
        val hermes = LocalHermesColors.current
        val (container, content) = when (o.state) {
            OfferState.Offered -> hermes.warningContainer to hermes.onWarningContainer
            OfferState.Approved -> hermes.successContainer to hermes.onSuccessContainer
            OfferState.Refused, OfferState.Withdrawn -> scheme.errorContainer to scheme.onErrorContainer
            else -> scheme.surfaceContainerHighest to scheme.onSurfaceVariant
        }
        Chip(o.state.label, container, content)
    }
}

@Composable
private fun Chip(text: String, container: Color, content: Color) {
    Surface(shape = CircleShape, color = container, contentColor = content) {
        Text(text, style = MaterialTheme.typography.labelMedium, maxLines = 1, modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp))
    }
}
