package com.ryderdavid.hermes.ui.navigation

import androidx.navigation3.runtime.NavKey
import kotlinx.serialization.Serializable

/** Top-level destinations shown in the navigation bar or rail. */
sealed interface TopLevel : NavKey

@Serializable data object HomeRoute : TopLevel
@Serializable data object ChatsRoute : TopLevel
@Serializable data object ProjectsRoute : TopLevel
@Serializable data object MoreRoute : TopLevel

/** A chat: an existing session, or a new draft (sessionId null) with optional prefilled text. */
@Serializable data class ChatRoute(val sessionId: String? = null, val chatKey: String? = null, val prefill: String? = null) : NavKey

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
