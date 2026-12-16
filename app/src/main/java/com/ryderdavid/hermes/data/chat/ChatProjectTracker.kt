package com.ryderdavid.hermes.data.chat

import com.ryderdavid.hermes.data.workspace.ProjectLookup
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

/**
 * A chat's project (chat-no-project-move): looked up for each session id the chat has, starting
 * from [ProjectLookup.Pending], and looked up again after [moveTo] without passing through
 * Pending, so the pill does not flash.
 *
 * [lookup] reads the project of a session id; [apply] sends the move (a project id, or null for
 * no project) and throws when the gateway refuses it; [note] records an accepted move in the
 * lookup's cache before the read again.
 */
class ChatProjectTracker(
    scope: CoroutineScope,
    sessionIds: Flow<String?>,
    private val lookup: suspend (String?) -> ProjectLookup,
    private val apply: suspend (String?) -> Unit,
    private val note: (String, String?) -> Unit,
) {
    private val _state = MutableStateFlow<ProjectLookup>(ProjectLookup.Pending)
    val state: StateFlow<ProjectLookup> = _state.asStateFlow()

    private val reread = MutableStateFlow(0)

    init {
        scope.launch {
            var looked = false
            var last: String? = null
            combine(sessionIds.distinctUntilChanged(), reread) { sid, _ -> sid }.collectLatest { sid ->
                if (!looked || sid != last) _state.value = ProjectLookup.Pending
                looked = true
                last = sid
                _state.value = try {
                    lookup(sid)
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    ProjectLookup.Unknown
                }
            }
        }
    }

    /** Files chat [sessionId] under [projectId] (null: no project), then reads its project again. */
    suspend fun moveTo(sessionId: String, projectId: String?) {
        apply(projectId)
        note(sessionId, projectId)
        reread.update { it + 1 }
    }
}
