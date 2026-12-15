package com.ryderdavid.hermes.ui.navigation

import androidx.navigation3.runtime.NavKey
import kotlinx.serialization.Serializable

/** Top-level destinations shown in the navigation bar or rail. */
sealed interface TopLevel : NavKey

@Serializable data object HomeRoute : TopLevel
@Serializable data object ChatsRoute : TopLevel
@Serializable data object ProjectsRoute : TopLevel
@Serializable data object ArtifactsRoute : TopLevel
@Serializable data object MoreRoute : TopLevel

/** A chat: an existing session, or a new draft (sessionId null) with optional prefilled text. */
/** [projectId] starts a new chat inside that project, so the agent may work in its folders. */
/** [kickoff] is a one-time token for a prompt the chat sends as it opens (see `Kickoffs`). */
/** [beadId]: opened by "Work in chat" for that bead; the chat's session id is saved for it (work-in-chat-reopens-bead-chat). */
@Serializable data class ChatRoute(val sessionId: String? = null, val chatKey: String? = null, val prefill: String? = null, val projectId: String? = null, val kickoff: String? = null, val beadId: String? = null) : NavKey

@Serializable data class ProjectRoute(val id: String, val name: String) : NavKey
@Serializable data object SearchRoute : NavKey
@Serializable data object ArchivedRoute : NavKey
@Serializable data object CronRoute : NavKey
@Serializable data class CronEditRoute(val id: String? = null) : NavKey
@Serializable data class CronRunsRoute(val id: String, val name: String) : NavKey
@Serializable data object SkillsRoute : NavKey
@Serializable data object MemoryRoute : NavKey
@Serializable data object KeysRoute : NavKey
@Serializable data object SettingsRoute : NavKey
@Serializable data object AppearanceRoute : NavKey
@Serializable data object ServersRoute : NavKey
@Serializable data class ServerEditRoute(val id: String? = null) : NavKey
@Serializable data object AboutRoute : NavKey
@Serializable data class FilesRoute(val path: String? = null, val pickForChat: String? = null, val sessionId: String? = null) : NavKey
@Serializable data object SpacesRoute : NavKey
@Serializable data object GeminiRoute : NavKey
@Serializable data object SessionSourcesRoute : NavKey
@Serializable data object NotificationSettingsRoute : NavKey
@Serializable data object VoiceSettingsRoute : NavKey
@Serializable data object DefaultModelRoute : NavKey
@Serializable data object ProvidersRoute : NavKey

/** One agent thread of the chat keyed [chatKey] (its live controller lives in the workspace). */
@Serializable data class ThreadRoute(val chatKey: String, val threadId: String, val chatTitle: String? = null) : NavKey
/** A project's Kanban board (the stock Kanban plugin). */
@Serializable data class ProjectBoardRoute(val projectId: String, val projectName: String) : NavKey
/** One Kanban card: description, comments, live worker log, runs; comment and Stop. [board] is the board slug. */
@Serializable data class KanbanCardRoute(val board: String, val taskId: String, val title: String? = null) : NavKey
/** Live worker thread for a running Kanban card, with mid-turn Steer composer. */
@Serializable data class KanbanWorkerThreadRoute(
    val board: String,
    val taskId: String,
    val title: String? = null,
    val sessionId: String? = null,
) : NavKey
@Serializable data object SurfacesSettingsRoute : NavKey
@Serializable data object IntelligenceRoute : NavKey
@Serializable data object McpAppsRoute : NavKey
/** Packs of starters, reply actions and links. */
@Serializable data object ExtensionsRoute : NavKey
@Serializable data class ExtensionRoute(val id: String) : NavKey
/** The list of mind maps. */
@Serializable data object MindMapsRoute : NavKey
/** One mind map, by its name in the store. A name the store does not have opens a new, empty map. */
@Serializable data class MindMapRoute(val name: String) : NavKey
/** The dev-loop's entry point: describe a change, its requests and cards, build offers. */
@Serializable data object DevelopmentRoute : NavKey
