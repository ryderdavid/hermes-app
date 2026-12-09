package com.ryderdavid.hermes.ui.threads

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.ryderdavid.hermes.core.model.Role
import com.ryderdavid.hermes.core.model.ToolActivity
import com.ryderdavid.hermes.core.model.ToolState
import com.ryderdavid.hermes.core.model.TranscriptItem
import com.ryderdavid.hermes.core.network.friendlyMessage
import com.ryderdavid.hermes.data.chat.HistoryMapper
import com.ryderdavid.hermes.data.threads.AgentThread
import com.ryderdavid.hermes.data.threads.AgentThreadsController
import com.ryderdavid.hermes.data.threads.ThreadContinueStatus
import com.ryderdavid.hermes.data.threads.ThreadSteerRecord
import com.ryderdavid.hermes.data.threads.ThreadTailLine
import com.ryderdavid.hermes.data.workspace.Workspace
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch

/** What the thread page shows below its header. */
sealed interface ThreadBody {
    data object Loading : ThreadBody
    data class Items(val items: List<TranscriptItem>) : ThreadBody
    /** The gateway cannot show this thread's work (an older gateway, or the record is gone). */
    data class Unavailable(val reason: String) : ThreadBody
}

/** One thread's page: its live record, and its transcript polled while it runs. */
class ThreadViewModel(private val workspace: Workspace, chatKey: String, private val threadId: String) : ViewModel() {
    val controller: AgentThreadsController? = workspace.threads.byChatKey(chatKey)

    val thread: StateFlow<AgentThread?> = (controller?.state?.map { it.thread(threadId) } ?: flowOf(null))
        .stateIn(viewModelScope, SharingStarted.Eagerly, controller?.state?.value?.thread(threadId))

    val steer: StateFlow<ThreadSteerRecord?> = (controller?.state?.map { it.steers[threadId] } ?: flowOf(null))
        .stateIn(viewModelScope, SharingStarted.Eagerly, null)

    private val _body = MutableStateFlow<ThreadBody>(ThreadBody.Loading)
    val body: StateFlow<ThreadBody> = _body.asStateFlow()

    private val _messages = MutableSharedFlow<String>(extraBufferCapacity = 4)
    val messages = _messages.asSharedFlow()

    private var poll: Job? = null

    init {
        if (controller == null) {
            _body.value = ThreadBody.Unavailable("This chat is no longer open. Open the chat again to see its threads.")
        } else {
            viewModelScope.launch {
                thread.map { it?.state?.isLive == true }.distinctUntilChanged().collect { live -> restartPolling(live) }
            }
        }
    }

    private fun restartPolling(live: Boolean) {
        poll?.cancel()
        poll = viewModelScope.launch {
            if (!live) {
                load()
                return@launch
            }
            while (isActive) {
                load()
                delay(POLL_MS)
            }
        }
    }

    private suspend fun load() {
        val c = controller ?: return
        val t = thread.value
        try {
            if (c.transcriptSupported) {
                val snap = c.transcript(threadId)
                if (snap.available) {
                    val items = HistoryMapper.map(snap.messages).toMutableList()
                    if (snap.liveTools.isNotEmpty()) items += TranscriptItem.Tools("live-tools", snap.liveTools.mapNotNull(::liveTool))
                    _body.value = ThreadBody.Items(items)
                    return
                }
            }
            val child = t?.childSessionId
            if (t != null && t.state.isFinished && child != null) {
                _body.value = ThreadBody.Items(HistoryMapper.map(workspace.api.messages(child, limit = 200)))
                return
            }
            val tail = c.tail(threadId)
            _body.value = if (tail.available) {
                ThreadBody.Items(tailToItems(ThreadTailLine.parseAll(tail.text)))
            } else if (t?.summary != null) {
                ThreadBody.Items(listOf(TranscriptItem.Message("summary", Role.Assistant, t.summary)))
            } else {
                ThreadBody.Unavailable(if (t?.state?.isActive == true) "Waiting for the thread's first step…" else "This Hermes can't show this thread's work.")
            }
        } catch (e: Exception) {
            if (e is kotlinx.coroutines.CancellationException) throw e
            if (_body.value !is ThreadBody.Items) _body.value = ThreadBody.Unavailable("Couldn't load the thread: ${e.friendlyMessage()}")
        }
    }

    fun steer(text: String) = act {
        val record = controller?.steer(threadId, text) ?: return@act
        if (record.status == com.ryderdavid.hermes.data.threads.ThreadSteerStatus.DidNotLand) _messages.tryEmit("The thread finished before it could take that.")
    }

    fun stop() = act {
        val found = controller?.stop(threadId) ?: return@act
        if (!found) _messages.tryEmit("The thread had already finished.")
    }

    fun continueThread(text: String) = act {
        val result = controller?.continueThread(threadId, text) ?: return@act
        when (result.status) {
            ThreadContinueStatus.Dispatched -> _messages.tryEmit("Sent. The thread is running again.")
            ThreadContinueStatus.Queued -> _messages.tryEmit(result.position?.let { "Queued, #$it in line" } ?: "Queued")
            ThreadContinueStatus.Rejected -> _messages.tryEmit(result.error ?: "The thread can't take a follow-up.")
        }
    }

    private fun act(block: suspend () -> Unit) {
        viewModelScope.launch {
            try {
                block()
            } catch (e: Exception) {
                if (e is kotlinx.coroutines.CancellationException) throw e
                _messages.tryEmit(e.friendlyMessage())
            }
        }
    }

    companion object {
        const val POLL_MS = 2_000L

        private fun liveTool(o: kotlinx.serialization.json.JsonObject): ToolActivity? {
            val name = (o["name"] as? kotlinx.serialization.json.JsonPrimitive)?.content ?: return null
            val id = (o["id"] as? kotlinx.serialization.json.JsonPrimitive)?.content ?: name
            val purpose = (o["purpose"] as? kotlinx.serialization.json.JsonPrimitive)?.content
            return ToolActivity(id, name, purpose = purpose)
        }

        /** A live tail as transcript rows: replies as messages, tool calls grouped. */
        fun tailToItems(lines: List<ThreadTailLine>): List<TranscriptItem> {
            val items = mutableListOf<TranscriptItem>()
            var tools = mutableListOf<ToolActivity>()
            fun flush(i: Int) {
                if (tools.isNotEmpty()) {
                    items += TranscriptItem.Tools("tail-tools-$i", tools)
                    tools = mutableListOf()
                }
            }
            lines.forEachIndexed { i, line ->
                val start = line.toolStart
                val result = line.toolResult
                when {
                    line.role == "tool" && start != null -> tools += ToolActivity("tail-$i", start.first, args = start.second)
                    line.role == "result" && result != null -> {
                        val at = tools.indexOfLast { it.name == result.name && it.state == ToolState.Running }
                        val done = ToolState.Done.takeUnless { result.isError } ?: ToolState.Failed
                        if (at >= 0) {
                            tools[at] = tools[at].copy(state = done, summary = result.result.takeIf { it.isNotBlank() }, durationSeconds = result.seconds)
                        } else {
                            tools += ToolActivity("tail-$i", result.name, summary = result.result, state = done, durationSeconds = result.seconds)
                        }
                    }
                    line.role == "assistant" -> {
                        flush(i)
                        items += TranscriptItem.Message("tail-msg-$i", Role.Assistant, line.text)
                    }
                    // Reasoning that summarises the sentence said next is shown once, as that sentence.
                    line.role == "think" -> if (lines.drop(i + 1).firstOrNull { it.role != "think" }?.role != "assistant") {
                        flush(i)
                        items += TranscriptItem.Message("tail-think-$i", Role.Assistant, "", reasoning = line.text)
                    }
                    line.role == "user" -> {
                        flush(i)
                        items += TranscriptItem.Message("tail-user-$i", Role.User, line.text.removePrefix("kickoff: "))
                    }
                    else -> Unit
                }
            }
            flush(lines.size)
            return items
        }
    }
}
