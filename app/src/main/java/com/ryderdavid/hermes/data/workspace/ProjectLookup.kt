package com.ryderdavid.hermes.data.workspace

/** What the app knows about the project a chat belongs to (chat-no-project-move). */
sealed interface ProjectLookup {
    /** The lookup has not answered yet. */
    data object Pending : ProjectLookup

    /** No answer can be given: no desktop gateway, no projects there, a failed read, or a draft. */
    data object Unknown : ProjectLookup

    /** The lookup finished and the chat belongs to no project. */
    data object None : ProjectLookup

    /** The chat belongs to project [id], whose primary folder is [path] (null when it has none). */
    data class Found(val id: String, val path: String?) : ProjectLookup
}
