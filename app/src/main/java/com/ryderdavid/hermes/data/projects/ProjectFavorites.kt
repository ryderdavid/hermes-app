package com.ryderdavid.hermes.data.projects

import android.content.Context
import com.ryderdavid.hermes.core.model.Project
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update

/**
 * Projects marked as favorites, per server (hermes-agent-bs1). Favorites live on this
 * phone; the Projects page shows them as square cards in a row above the other projects.
 */
interface ProjectFavoriteStore {
    val favorites: StateFlow<Map<String, Set<String>>>
    fun toggle(connectionId: String, projectId: String)
}

object ProjectFavorites {
    @Volatile var installed: ProjectFavoriteStore? = null
}

private fun Map<String, Set<String>>.toggled(connectionId: String, projectId: String): Map<String, Set<String>> {
    val current = this[connectionId].orEmpty()
    return this + (connectionId to if (projectId in current) current - projectId else current + projectId)
}

class SharedPrefsProjectFavoriteStore(context: Context) : ProjectFavoriteStore {
    private val prefs = context.applicationContext.getSharedPreferences("hermes_project_favorites", Context.MODE_PRIVATE)
    private val _favorites = MutableStateFlow(prefs.all.mapNotNull { (k, v) -> (v as? Set<*>)?.let { k to it.filterIsInstance<String>().toSet() } }.toMap())
    override val favorites: StateFlow<Map<String, Set<String>>> = _favorites.asStateFlow()

    override fun toggle(connectionId: String, projectId: String) {
        _favorites.update { all ->
            all.toggled(connectionId, projectId).also { prefs.edit().putStringSet(connectionId, it[connectionId]).apply() }
        }
    }
}

class MemoryProjectFavoriteStore : ProjectFavoriteStore {
    private val _favorites = MutableStateFlow<Map<String, Set<String>>>(emptyMap())
    override val favorites: StateFlow<Map<String, Set<String>>> = _favorites.asStateFlow()
    override fun toggle(connectionId: String, projectId: String) = _favorites.update { it.toggled(connectionId, projectId) }
}

/** The Projects page's three groups, each in the order the server lists them. */
data class ProjectSections(val favorites: List<Project>, val active: List<Project>, val archived: List<Project>) {
    companion object {
        /**
         * Favorites are the active projects marked as such; they leave the main grid, as
         * pinned chats do in Google Messages. An archived project stays under Archived even
         * when marked, and comes back to Favorites when restored.
         */
        fun of(projects: List<Project>, favoriteIds: Set<String>): ProjectSections {
            val (archived, live) = projects.partition { it.archived }
            val (favorites, active) = live.partition { it.id in favoriteIds }
            return ProjectSections(favorites, active, archived)
        }
    }
}
