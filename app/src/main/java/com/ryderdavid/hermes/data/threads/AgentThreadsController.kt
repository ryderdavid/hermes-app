package com.ryderdavid.hermes.data.threads

import com.ryderdavid.hermes.core.network.RpcException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.Job
import kotlinx.coroutines.async
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject

private object Keep

@Suppress("UNCHECKED_CAST")
private fun <T> pick(value: Any?, current: T): T = if (value === Keep) current else value as T

/**
 * The Flutter `AgentThread.copyWith`: a null argument keeps the current value,
 * except the clearable fields (passed as [Keep] by default), where an explicit
 * null clears. Model runs merge.
 */
internal fun AgentThread.copyWith(
    goal: String? = null,
    state: AgentThreadState? = null,
    delegationId: String? = null,
    model: String? = null,
    runtime: AgentThreadRuntime? = null,
    workerState: String? = null,
    toolCount: Int? = null,
    spawnedAt: Long? = null,
    startedAt: Long? = null,
    endedAt: Any? = Keep,
    durationSeconds: Any? = Keep,
    lastTool: String? = null,
    acceptingSteer: Boolean? = null,
    childSessionId: String? = null,
    pendingQuestion: Any? = Keep,
    summary: Any? = Keep,
    outcome: Any? = Keep,
    title: String? = null,
    step: Any? = Keep,
    runningPurpose: Any? = Keep,
    resultLine: String? = null,
    modelRuns: List<ModelRun>? = null,
) = AgentThread(
    id = id,
    goal = goal ?: this.goal,
    state = state ?: this.state,
    delegationId = delegationId ?: this.delegationId,
    model = model ?: this.model,
    runtime = runtime ?: this.runtime,
    workerState = workerState ?: this.workerState,
    toolCount = toolCount ?: this.toolCount,
    spawnedAt = spawnedAt ?: this.spawnedAt,
    startedAt = startedAt ?: this.startedAt,
    endedAt = pick(endedAt, this.endedAt),
    durationSeconds = pick(durationSeconds, this.durationSeconds),
    lastTool = lastTool ?: this.lastTool,
    acceptingSteer = acceptingSteer ?: this.acceptingSteer,
    childSessionId = childSessionId ?: this.childSessionId,
    pendingQuestion = pick(pendingQuestion, this.pendingQuestion),
    summary = pick(summary, this.summary),
    outcome = pick(outcome, this.outcome),
    title = title ?: this.title,
    step = pick(step, this.step),
    runningPurpose = pick(runningPurpose, this.runningPurpose),
    resultLine = resultLine ?: this.resultLine,
    modelRuns = ModelRun.merge(this.modelRuns, modelRuns),
)

/**
 * The threads of one chat, ported from the Flutter `AgentThreadsController`.
 *
 * `subagent.list` seeds the roster when the chat binds and after every
 * reconnect; `subagent.*` events update it in between. The seed is what
 * repairs an event missed while the socket was down. Not thread-safe: call
 * it from [scope]'s (single) thread, the main thread in the app.
 */
class AgentThreadsController(
    private val gateway: ThreadsGateway?,
    private val scope: CoroutineScope,
    private val clock: () -> Long = System::currentTimeMillis,
) {
    private val threads = LinkedHashMap<String, AgentThread>()
    private val questions = LinkedHashMap<String, ThreadQuestionRecord>()
    private val liveMessages = ArrayList<ThreadMessageAnnotation>()
    private val steers = LinkedHashMap<String, ThreadSteerRecord>()
    private val queuePositions = LinkedHashMap<String, Int>()
    private var support = ThreadSupport.NONE
    private var probed = false
    private var kanban: List<KanbanThread> = emptyList()
    private var paused = false
    private var slotsInUse: Int? = null
    private var slotLimit: Int? = null
    private var slotModel: String? = null
    private var coordinatorMode: Boolean? = null
    private var rosterFailures = 0
    private var seeding: Deferred<Unit>? = null
    private var rosterRetry: Job? = null
    private var kanbanRefresh: Deferred<Unit>? = null
    private var kanbanPoll: Job? = null
    private var closed = false

    private val _state = MutableStateFlow(ThreadsState())
    val state: StateFlow<ThreadsState> = _state.asStateFlow()

    /** Called when an event ends a thread, for a notification. */
    var onThreadFinished: ((AgentThread) -> Unit)? = null

    /** Called when a thread asks a question, for a notification. */
    var onThreadQuestion: ((AgentThread, AgentThreadQuestion) -> Unit)? = null

    val now: Long get() = clock()

    private fun publish() {
        if (closed) return
        _state.value = ThreadsState(
            support = support,
            threads = LinkedHashMap(threads),
            questions = LinkedHashMap(questions),
            liveMessages = liveMessages.toList(),
            steers = LinkedHashMap(steers),
            queuePositions = LinkedHashMap(queuePositions),
            paused = paused,
            slotsInUse = slotsInUse,
            slotLimit = slotLimit,
            slotModel = slotModel,
            kanban = kanban,
            rosterStale = rosterFailures > 0,
            coordinatorMode = coordinatorMode,
        )
    }

    // ── Session binding and support ────────────────────────────────────────

    /** The chat bound (or re-bound after a reconnect) its gateway session. [info] is its `session.info`, if any. */
    fun onSessionBound(info: JsonElement? = null) {
        info?.let { applySessionInfo(it) }
        scope.launch { seed() }
    }

    private fun applySessionInfo(info: JsonElement) {
        val parsed = ThreadSessionInfo.parse(info) ?: return
        val gainedRoster = !support.roster
        if (parsed.capabilities.isNotEmpty()) support = support.merge(ThreadSupport.fromCapabilities(parsed.capabilities))
        parsed.coordinatorMode?.let { coordinatorMode = it }
        publish()
        if (gainedRoster && support.roster) scope.launch { seed() }
    }

    // ── Roster ─────────────────────────────────────────────────────────────

    /** Loads the roster and slot status. Concurrent calls share one run. */
    suspend fun seed() {
        val running = seeding
        if (running != null && running.isActive) return running.await()
        val job = scope.async { doSeed() }
        seeding = job
        try {
            job.await()
        } finally {
            if (seeding === job) seeding = null
        }
    }

    private suspend fun doSeed() {
        val gateway = gateway ?: return
        scope.launch { refreshKanban() }
        var probeRoster: ThreadRosterSnapshot? = null
        val beforeProbe = LinkedHashMap(threads)
        if (!support.roster && !probed) {
            // A gateway that advertises nothing is probed once: an answer means stock support.
            try {
                probeRoster = gateway.listThreads()
                support = support.merge(ThreadSupport.STOCK)
            } catch (e: RpcException) {
                if (e.isUnknownMethod()) {
                    probed = true
                    support = support.copy(known = true)
                }
            } catch (e: Exception) {
                if (e is kotlinx.coroutines.CancellationException) throw e
            }
        }
        if (!support.roster) {
            publish()
            return
        }
        try {
            val before = if (probeRoster != null) beforeProbe else LinkedHashMap(threads)
            val roster = probeRoster ?: gateway.listThreads()
            if (closed) return
            mergeRoster(roster, before)
            rosterFailures = 0
            rosterRetry?.cancel()
            rosterRetry = null
        } catch (e: Exception) {
            if (e is kotlinx.coroutines.CancellationException) throw e
            // Keep what the events built; read again soon.
            rosterFailures++
            scheduleRosterRetry()
        }
        refreshStatus()
        publish()
    }

    private fun scheduleRosterRetry() {
        rosterRetry?.cancel()
        val step = (rosterFailures - 1).coerceIn(0, ROSTER_RETRY_DELAYS_MS.lastIndex)
        rosterRetry = scope.launch {
            delay(ROSTER_RETRY_DELAYS_MS[step])
            rosterRetry = null
            if (!closed && rosterFailures > 0) seed()
        }
    }

    /** Reads the gateway-wide slot count, limit and pause flag. */
    suspend fun refreshStatus() {
        val gateway = gateway ?: return
        if (!support.roster) return
        try {
            val status = gateway.delegationStatus()
            paused = status.paused
            slotsInUse = status.activeCount
            slotLimit = status.maxConcurrent
            slotModel = status.model
            publish()
        } catch (e: Exception) {
            if (e is kotlinx.coroutines.CancellationException) throw e
        }
    }

    private fun mergeRoster(roster: ThreadRosterSnapshot, beforeList: Map<String, AgentThread>) {
        // A snapshot may predate events received while the call was in flight: newer local rows win.
        fun changedSinceRequest(id: String) = beforeList[id] !== threads[id]
        val now = clock()
        val liveIds = mutableSetOf<String>()
        for (row in roster.threads) {
            if ((row.depth ?: 0) > 0) continue
            liveIds += row.subagentId
            if (changedSinceRequest(row.subagentId)) {
                adoptGatewayStart(row, beforeList[row.subagentId])
                continue
            }
            val question = row.pendingQuestion?.toQuestion()
            val existing = threads[row.subagentId]
            val state = if (question != null) AgentThreadState.NeedsYou else AgentThreadState.Running
            threads[row.subagentId] = (existing ?: AgentThread(row.subagentId, row.goal ?: "", state, spawnedAt = row.startedAt ?: now)).copyWith(
                goal = row.goal,
                state = state,
                spawnedAt = earliest(existing?.spawnedAt, row.startedAt),
                delegationId = row.delegationId,
                model = row.model,
                runtime = row.runtime,
                workerState = row.workerState,
                toolCount = row.toolCount,
                startedAt = row.startedAt ?: existing?.startedAt,
                endedAt = null,
                durationSeconds = null,
                lastTool = row.lastTool,
                acceptingSteer = row.acceptingSteer,
                childSessionId = row.childSessionId,
                pendingQuestion = question,
                title = row.title,
                step = row.step ?: existing?.step,
                runningPurpose = if (row.step != null) row.runningPurpose else existing?.runningPurpose,
                summary = if (existing?.state?.isFinished == true) null else existing?.summary,
                outcome = null,
                modelRuns = row.modelRuns,
            )
            queuePositions.remove(row.subagentId)
        }

        val queuedIds = mutableSetOf<String>()
        roster.queued.forEachIndexed { index, row ->
            if (row.subagentId in liveIds) return@forEachIndexed
            queuedIds += row.subagentId
            if (changedSinceRequest(row.subagentId)) return@forEachIndexed
            val existing = threads[row.subagentId]
            threads[row.subagentId] = (existing ?: AgentThread(row.subagentId, row.goal ?: "", AgentThreadState.Queued, spawnedAt = row.queuedAt ?: now))
                .copyWith(goal = row.goal, state = AgentThreadState.Queued, pendingQuestion = null)
            queuePositions[row.subagentId] = index + 1
        }

        val finishedRows = LinkedHashMap<String, ThreadFinishedRow>()
        for (row in roster.finished) {
            if (row.subagentId in liveIds || row.subagentId in queuedIds) continue
            finishedRows.putIfAbsent(row.subagentId, row)
        }

        // Active here but no longer listed: it ended while no event could arrive.
        for (thread in threads.values.toList()) {
            if (!thread.state.isActive || changedSinceRequest(thread.id) || thread.id in liveIds || thread.id in queuedIds) continue
            val record = finishedRows[thread.id]
            if (record != null) {
                threads[thread.id] = thread.copyWith(
                    state = ThreadOutcome.finishedState(record.status),
                    endedAt = record.completedAt ?: now,
                    durationSeconds = record.durationSeconds,
                    toolCount = record.toolCount,
                    childSessionId = record.childSessionId,
                    pendingQuestion = null,
                    outcome = record.status,
                    title = record.title,
                    resultLine = record.resultLine,
                    modelRuns = record.modelRuns,
                    step = null,
                    runningPurpose = null,
                )
            } else {
                val failure = roster.failed.firstOrNull { it.subagentId == thread.id }
                    ?: roster.failed.firstOrNull { it.delegationId == thread.delegationId }
                threads[thread.id] = thread.copyWith(
                    state = if (failure == null) AgentThreadState.Done else AgentThreadState.Failed,
                    endedAt = failure?.completedAt ?: now,
                    pendingQuestion = null,
                    outcome = failure?.status,
                    summary = failure?.error ?: thread.summary,
                )
            }
            queuePositions.remove(thread.id)
            steerMissed(thread.id)
        }

        // Ended workers this device never saw finish: the record fills gaps only.
        for (row in finishedRows.values) {
            if (changedSinceRequest(row.subagentId)) continue
            val existing = threads[row.subagentId]
            if (existing != null && existing.state.isActive) continue
            threads[row.subagentId] = if (existing == null) {
                AgentThread(
                    id = row.subagentId,
                    goal = row.goal ?: "",
                    state = ThreadOutcome.finishedState(row.status),
                    delegationId = row.delegationId,
                    model = row.model,
                    toolCount = row.toolCount ?: 0,
                    spawnedAt = row.startedAt,
                    startedAt = row.startedAt,
                    endedAt = row.completedAt,
                    durationSeconds = row.durationSeconds,
                    childSessionId = row.childSessionId,
                    outcome = row.status,
                    title = row.title,
                    resultLine = row.resultLine,
                    modelRuns = row.modelRuns.orEmpty(),
                )
            } else {
                existing.copyWith(
                    title = if (existing.title == null) row.title else null,
                    resultLine = if (existing.resultLine == null) row.resultLine else null,
                    goal = if (existing.goal.isEmpty()) row.goal else null,
                    delegationId = existing.delegationId ?: row.delegationId,
                    model = existing.model ?: row.model,
                    spawnedAt = earliest(existing.spawnedAt, row.startedAt),
                    startedAt = existing.startedAt ?: row.startedAt,
                    endedAt = existing.endedAt ?: row.completedAt,
                    durationSeconds = existing.durationSeconds ?: row.durationSeconds,
                    childSessionId = existing.childSessionId ?: row.childSessionId,
                    outcome = existing.outcome ?: row.status,
                    modelRuns = row.modelRuns,
                )
            }
        }

        // Recent failures of threads this device never saw run.
        for (row in roster.failed) {
            if (row.subagentId != null && threads.containsKey(row.subagentId)) continue
            val known = threads.values.any { it.delegationId == row.delegationId && !it.id.startsWith("failed:") }
            if (known) continue
            val id = "failed:${row.delegationId}:${row.taskIndex}"
            threads[id] = AgentThread(
                id = id,
                goal = row.goal ?: "",
                state = if (ThreadOutcome.stopped(row.status)) AgentThreadState.Stopped else AgentThreadState.Failed,
                delegationId = row.delegationId,
                endedAt = row.completedAt,
                summary = row.error,
                outcome = row.status,
            )
        }

        // Question events are live-only; after a reconnect the roster is the truth.
        for ((qid, record) in questions.entries.toList()) {
            if (!record.isOpen) continue
            if (threads[record.subagentId]?.pendingQuestion?.questionId != qid) {
                questions[qid] = ThreadQuestionRecord(record.subagentId, ThreadQuestionState.Closed)
            }
        }
    }

    private fun adoptGatewayStart(row: ThreadRosterRow, before: AgentThread?) {
        val current = threads[row.subagentId] ?: return
        val start = row.startedAt ?: return
        val beforeStart = before?.startedAt
        if (beforeStart != null && beforeStart != current.startedAt) return
        threads[row.subagentId] = current.copyWith(startedAt = start, spawnedAt = earliest(current.spawnedAt, start))
    }

    // ── Events ─────────────────────────────────────────────────────────────

    /** Applies one gateway event of this chat. Returns whether it was a thread event. */
    fun applyEvent(type: String, data: JsonObject): Boolean {
        if (type == ThreadEventType.SESSION_INFO) {
            applySessionInfo(data)
            return true
        }
        if (!type.startsWith("subagent.")) return false
        when (type) {
            ThreadEventType.QUESTION -> ThreadQuestionEvent.parse(data)?.let(::applyQuestion)
            ThreadEventType.MESSAGE -> ThreadMessageAnnotation.parse(data)?.let(::applyMessage)
            else -> {
                val event = ThreadProgressEvent.parse(type, data)
                if (event != null && (event.depth ?: 0) == 0) applyProgress(event)
            }
        }
        publish()
        return true
    }

    private fun applyProgress(event: ThreadProgressEvent) {
        val now = clock()
        val existing = threads[event.subagentId]
        val starts = event.type == ThreadEventType.SPAWN_REQUESTED || event.type == ThreadEventType.START

        if (event.isComplete) {
            val state = ThreadOutcome.finishedState(event.status)
            val finished = (existing ?: AgentThread(event.subagentId, event.goal ?: "", state, spawnedAt = now, startedAt = now)).copyWith(
                goal = event.goal,
                // A stop the user asked for stays a stop.
                state = if (existing?.state == AgentThreadState.Stopped) AgentThreadState.Stopped else state,
                model = event.model,
                runtime = event.runtime,
                delegationId = event.delegationId,
                childSessionId = event.childSessionId,
                toolCount = event.toolCount,
                endedAt = now,
                durationSeconds = event.durationSeconds,
                pendingQuestion = null,
                summary = event.summary ?: existing?.summary,
                outcome = event.status,
                title = event.title,
                resultLine = event.resultLine,
                modelRuns = event.modelRuns,
                step = null,
                runningPurpose = null,
            )
            threads[event.subagentId] = finished
            queuePositions.remove(event.subagentId)
            steerMissed(event.subagentId)
            closeQuestionsOf(event.subagentId, ThreadQuestionState.Cancelled)
            if (existing == null || existing.state.isActive) onThreadFinished?.invoke(finished)
            return
        }

        // A progress event that arrives after the completion it belongs to.
        if (existing != null && existing.state.isFinished && !starts) return
        val restarts = existing != null && !existing.state.isLive && starts
        val base = existing ?: AgentThread(event.subagentId, event.goal ?: "", AgentThreadState.Running, spawnedAt = now, startedAt = if (starts) now else null)
        val isTool = event.type == ThreadEventType.TOOL
        threads[event.subagentId] = base.copyWith(
            goal = event.goal,
            state = if (base.state == AgentThreadState.NeedsYou && !restarts) AgentThreadState.NeedsYou else AgentThreadState.Running,
            model = event.model,
            runtime = event.runtime,
            delegationId = event.delegationId,
            childSessionId = event.childSessionId,
            toolCount = event.toolCount ?: when {
                restarts -> 0
                isTool -> base.toolCount + 1
                else -> null
            },
            startedAt = if (restarts || (starts && base.startedAt == null)) now else null,
            endedAt = if (restarts) null else base.endedAt,
            durationSeconds = if (restarts) null else base.durationSeconds,
            lastTool = if (isTool) event.toolName else null,
            summary = if (restarts) null else base.summary,
            outcome = if (restarts) null else base.outcome,
            title = event.title,
            step = event.step ?: if (restarts) null else base.step,
            runningPurpose = if (event.step != null) event.runningPurpose else if (restarts) null else base.runningPurpose,
            modelRuns = event.modelRuns,
        )
        if (existing == null && !starts) scope.launch { seed() }
        if (restarts) queuePositions.remove(event.subagentId)

        // Any step after a queued steer is the thread picking it up.
        val steer = steers[event.subagentId]
        if (!starts && steer?.status == ThreadSteerStatus.Sent) {
            steers[event.subagentId] = steer.copy(status = ThreadSteerStatus.Acknowledged)
        }
    }

    private fun steerMissed(id: String) {
        val steer = steers[id] ?: return
        if (steer.status == ThreadSteerStatus.Sent || steer.status == ThreadSteerStatus.Sending) {
            steers[id] = steer.copy(status = ThreadSteerStatus.DidNotLand)
        }
    }

    private fun closeQuestionsOf(subagentId: String, state: ThreadQuestionState) {
        for ((qid, record) in questions.entries.toList()) {
            if (record.subagentId == subagentId && record.isOpen) questions[qid] = ThreadQuestionRecord(subagentId, state)
        }
    }

    private fun applyQuestion(event: ThreadQuestionEvent) {
        val existing = threads[event.subagentId]
        when (event.status) {
            ThreadQuestionStatus.Pending -> {
                val question = event.question?.toQuestion() ?: AgentThreadQuestion(event.questionId, "")
                questions[event.questionId] = ThreadQuestionRecord(event.subagentId, ThreadQuestionState.Pending)
                if (existing == null || existing.state.isLive) {
                    val now = clock()
                    val thread = (existing ?: AgentThread(event.subagentId, event.goal ?: "", AgentThreadState.NeedsYou, spawnedAt = now, startedAt = now))
                        .copyWith(goal = event.goal, state = AgentThreadState.NeedsYou, pendingQuestion = question)
                    threads[event.subagentId] = thread
                    onThreadQuestion?.invoke(thread, question)
                }
            }
            ThreadQuestionStatus.Answered -> {
                questions[event.questionId] = ThreadQuestionRecord(
                    event.subagentId,
                    ThreadQuestionState.Answered,
                    answer = event.answer ?: questions[event.questionId]?.answer,
                    answeredBy = event.answeredBy,
                )
                resume(existing, event.questionId)
            }
            ThreadQuestionStatus.Expired, ThreadQuestionStatus.Cancelled -> {
                questions[event.questionId] = ThreadQuestionRecord(
                    event.subagentId,
                    if (event.status == ThreadQuestionStatus.Expired) ThreadQuestionState.Expired else ThreadQuestionState.Cancelled,
                )
                resume(existing, event.questionId)
            }
        }
    }

    /** The thread stops waiting on [questionId] and runs again. */
    private fun resume(thread: AgentThread?, questionId: String) {
        if (thread == null || thread.pendingQuestion?.questionId != questionId) return
        threads[thread.id] = thread.copyWith(
            state = if (thread.state == AgentThreadState.NeedsYou) AgentThreadState.Running else thread.state,
            pendingQuestion = null,
        )
    }

    private fun applyMessage(message: ThreadMessageAnnotation) {
        if (liveMessages.any { it.messageId == message.messageId }) return
        liveMessages += message
        if (liveMessages.size > 50) liveMessages.removeAt(0)
        // A checkpoint can reach a chat that missed the start event: ask the roster.
        if (!threads.containsKey(message.subagentId) || rosterFailures > 0) scope.launch { seed() }
        val questionId = message.questionId
        if (message.isQuestion && questionId != null && !questions.containsKey(questionId)) {
            val thread = threads[message.subagentId]
            if (thread != null && thread.state.isLive && thread.pendingQuestion == null) {
                threads[thread.id] = thread.copyWith(
                    state = AgentThreadState.NeedsYou,
                    pendingQuestion = AgentThreadQuestion(questionId, message.text, message.options, message.sentAt, message.expiresAt),
                )
                questions[questionId] = ThreadQuestionRecord(message.subagentId, ThreadQuestionState.Pending)
            }
        }
    }

    // ── Kanban cards ───────────────────────────────────────────────────────

    /** Re-reads the chat's Kanban cards. Concurrent calls share one read; a failure keeps what is shown. */
    suspend fun refreshKanban() {
        val running = kanbanRefresh
        if (running != null && running.isActive) return running.await()
        val job = scope.async { doRefreshKanban() }
        kanbanRefresh = job
        try {
            job.await()
        } finally {
            if (kanbanRefresh === job) kanbanRefresh = null
        }
    }

    private suspend fun doRefreshKanban() {
        val gateway = gateway ?: return
        val rows = try {
            gateway.listKanbanThreads()
        } catch (e: Exception) {
            if (e is kotlinx.coroutines.CancellationException) throw e
            scheduleKanbanPoll()
            return
        }
        kanban = sortKanban(rows.orEmpty())
        scheduleKanbanPoll()
        publish()
    }

    private fun scheduleKanbanPoll() {
        val unfinished = kanban.any { it.status != KanbanThreadStatus.Done }
        if (!unfinished) {
            kanbanPoll?.cancel()
            kanbanPoll = null
            return
        }
        if (kanbanPoll?.isActive == true) return
        kanbanPoll = scope.launch {
            while (isActive && !closed) {
                delay(KANBAN_POLL_MS)
                refreshKanban()
            }
        }
    }

    fun kanbanThread(key: String): KanbanThread? = kanban.firstOrNull { it.key == key }

    suspend fun kanbanTranscript(thread: KanbanThread, runId: Int? = null): KanbanTranscriptSnapshot =
        gateway?.kanbanTranscript(thread.board, thread.taskId, runId) ?: KanbanTranscriptSnapshot(available = false)

    // ── Actions ────────────────────────────────────────────────────────────

    /** Interrupts one thread. Returns whether the gateway found it running. */
    suspend fun stop(id: String): Boolean {
        val gateway = gateway ?: return false
        val found = gateway.interrupt(id)
        val thread = threads[id]
        if (found && thread != null && thread.state.isActive) {
            threads[id] = thread.copyWith(state = AgentThreadState.Stopped, endedAt = clock(), pendingQuestion = null)
            steerMissed(id)
            closeQuestionsOf(id, ThreadQuestionState.Cancelled)
            publish()
        } else if (!found) {
            scope.launch { seed() }
        }
        return found
    }

    /** Interrupts every running thread of this chat. Returns how many the gateway confirmed. */
    suspend fun stopAll(): Int {
        var stopped = 0
        for (thread in _state.value.active) {
            if (!thread.state.isLive) continue
            try {
                if (stop(thread.id)) stopped++
            } catch (e: Exception) {
                if (e is kotlinx.coroutines.CancellationException) throw e
            }
        }
        scope.launch { refreshStatus() }
        return stopped
    }

    /** Pauses or resumes new threads for the whole gateway. */
    suspend fun setPaused(paused: Boolean) {
        val gateway = gateway ?: return
        this.paused = gateway.setPaused(paused)
        publish()
    }

    suspend fun setCoordinatorMode(on: Boolean) {
        val gateway = gateway ?: return
        coordinatorMode = gateway.setCoordinatorMode(on)
        publish()
    }

    suspend fun tail(id: String): ThreadTailSnapshot = gateway?.tail(id) ?: ThreadTailSnapshot(available = false)

    val transcriptSupported: Boolean get() = support.transcript

    suspend fun transcript(id: String): ThreadTranscriptSnapshot = gateway?.transcript(id) ?: ThreadTranscriptSnapshot(available = false)

    /** Sends steer text to one thread; the returned record says whether the gateway queued it. */
    suspend fun steer(id: String, text: String): ThreadSteerRecord {
        val trimmed = text.trim()
        val gateway = gateway
        if (gateway == null || trimmed.isEmpty()) return ThreadSteerRecord(trimmed, ThreadSteerStatus.DidNotLand)
        steers[id] = ThreadSteerRecord(trimmed, ThreadSteerStatus.Sending)
        publish()
        var status = try {
            if (gateway.steer(id, trimmed)) ThreadSteerStatus.Sent else ThreadSteerStatus.DidNotLand
        } catch (e: Exception) {
            steers.remove(id)
            publish()
            throw e
        }
        // The thread may have finished while the call was in flight.
        if (status == ThreadSteerStatus.Sent && threads[id]?.state?.isLive == false) status = ThreadSteerStatus.DidNotLand
        val record = ThreadSteerRecord(trimmed, status)
        steers[id] = record
        publish()
        return record
    }

    fun clearSteer(id: String) {
        if (steers.remove(id) != null) publish()
    }

    /** Answers a thread question as the user. Throws [ThreadQuestionClosedException] when it is no longer open. */
    suspend fun reply(subagentId: String, questionId: String, text: String) {
        val gateway = gateway ?: throw IllegalStateException("The gateway is not connected")
        try {
            gateway.reply(subagentId, questionId, text)
        } catch (e: RpcException) {
            if (e.code != ThreadReplyWire.CLOSED_CODE) throw e
            val current = questions[questionId]
            if (current == null || current.isOpen) questions[questionId] = ThreadQuestionRecord(subagentId, ThreadQuestionState.Closed)
            resume(threads[subagentId], questionId)
            publish()
            throw ThreadQuestionClosedException(e.message ?: "No longer waiting for an answer.")
        }
        val current = questions[questionId]
        if (current?.state != ThreadQuestionState.Answered) {
            questions[questionId] = ThreadQuestionRecord(subagentId, ThreadQuestionState.Answered, text, ThreadAnsweredBy.User, clock())
        } else if (current.answeredBy != ThreadAnsweredBy.Coordinator && current.answeredAt == null) {
            questions[questionId] = ThreadQuestionRecord(subagentId, ThreadQuestionState.Answered, current.answer ?: text, ThreadAnsweredBy.User, clock())
        }
        resume(threads[subagentId], questionId)
        publish()
    }

    /** Records that the coordinator was asked to answer. */
    fun markCoordinatorDeciding(subagentId: String, questionId: String) {
        if (_state.value.questionRecord(subagentId, questionId).state != ThreadQuestionState.Pending) return
        questions[questionId] = ThreadQuestionRecord(subagentId, ThreadQuestionState.Deciding)
        publish()
    }

    /** The coordinator prompt could not be sent: the question is open again. */
    fun clearCoordinatorDeciding(questionId: String) {
        val current = questions[questionId] ?: return
        if (current.state != ThreadQuestionState.Deciding) return
        questions[questionId] = ThreadQuestionRecord(current.subagentId, ThreadQuestionState.Pending)
        publish()
    }

    /** Sends a follow-up to a finished thread. */
    suspend fun continueThread(id: String, text: String): ThreadContinueResult {
        val gateway = gateway ?: throw IllegalStateException("The gateway is not connected")
        val result = gateway.continueThread(id, text.trim())
        val now = clock()
        val thread = threads[id] ?: AgentThread(id, "", AgentThreadState.Queued, spawnedAt = now)
        when (result.status) {
            ThreadContinueStatus.Dispatched -> {
                threads[id] = thread.copyWith(
                    state = AgentThreadState.Running,
                    delegationId = result.delegationId,
                    childSessionId = result.childSessionId,
                    toolCount = 0,
                    startedAt = now,
                    endedAt = null,
                    durationSeconds = null,
                    summary = null,
                    outcome = null,
                )
                queuePositions.remove(id)
            }
            ThreadContinueStatus.Queued -> {
                threads[id] = thread.copyWith(state = AgentThreadState.Queued)
                result.position?.let { queuePositions[id] = it }
            }
            ThreadContinueStatus.Rejected -> Unit
        }
        publish()
        scope.launch { refreshStatus() }
        return result
    }

    /** Makes a finished thread known by what its report card says, so the card can open it. */
    fun rememberFinished(id: String, goal: String?, status: String?, toolCount: Int?, durationSeconds: Double?, summary: String?, childSessionId: String?) {
        val existing = threads[id]
        if (existing != null) {
            if (existing.childSessionId == null && childSessionId != null) {
                threads[id] = existing.copyWith(childSessionId = childSessionId)
                publish()
            }
            return
        }
        threads[id] = AgentThread(
            id = id,
            goal = goal ?: "",
            state = ThreadOutcome.finishedState(status),
            toolCount = toolCount ?: 0,
            durationSeconds = durationSeconds,
            childSessionId = childSessionId,
            summary = summary,
            outcome = status,
        )
        publish()
    }

    fun close() {
        closed = true
        kanbanPoll?.cancel()
        rosterRetry?.cancel()
    }

    companion object {
        /** How long after a failed roster read it is read again; the last delay repeats. */
        val ROSTER_RETRY_DELAYS_MS = listOf(5_000L, 15_000L, 30_000L, 60_000L)

        /** How often a chat with an unfinished Kanban card re-reads them. */
        const val KANBAN_POLL_MS = 30_000L

        private fun earliest(a: Long?, b: Long?): Long? = when {
            a == null -> b
            b == null -> a
            else -> minOf(a, b)
        }

        private fun kanbanRank(status: KanbanThreadStatus) = when (status) {
            KanbanThreadStatus.Running -> 0
            KanbanThreadStatus.Blocked -> 1
            KanbanThreadStatus.Review -> 2
            KanbanThreadStatus.Queued -> 3
            KanbanThreadStatus.Done -> 4
        }

        /** Running first, then blocked, in review, queued and done, each newest update first; one row per card. */
        fun sortKanban(rows: List<KanbanThread>): List<KanbanThread> {
            val unique = LinkedHashMap<String, KanbanThread>()
            rows.forEach { unique[it.key] = it }
            return unique.values.sortedWith { a, b ->
                val rank = kanbanRank(a.status).compareTo(kanbanRank(b.status))
                val aTime = a.updatedAt
                val bTime = b.updatedAt
                when {
                    rank != 0 -> rank
                    aTime != null && bTime != null -> bTime.compareTo(aTime)
                    else -> a.key.compareTo(b.key)
                }
            }
        }
    }
}
