package com.ryderdavid.hermes.data.spaces

import com.ryderdavid.hermes.core.model.Project

/** One local space matched (or not) against the server's active projects. */
data class SpaceMigrationEntry(val space: ChatSpace, val matchedProject: Project?, val sessionCount: Int) {
    val needsCreation: Boolean get() = matchedProject == null
}

data class SpaceMigrationResult(
    val createdProjects: Int,
    val alreadyLinked: Int,
    val linkedSessions: Int,
    val unlinkedSessions: Int,
    /** Space name, or `space/session`, to the reason it failed. */
    val failures: Map<String, String>,
) {
    val isComplete: Boolean get() = failures.isEmpty()
}

/** What the migration needs from the gateway; the workspace answers it, tests fake it. */
interface SpaceMigrationTarget {
    /** Creates a project named [name] and returns its folder (null when it got none) and id. */
    suspend fun createProject(name: String): Project
    /** `session.workspace.move`: re-homes a chat into [cwd]; the gateway derives project membership from it. */
    suspend fun moveSession(sessionId: String, cwd: String)
}

/**
 * Spaces into projects (Flutter `ProjectsRepository.planMigration` and
 * `migrateSpaces`): matched by normalized name, so a second run creates
 * nothing; the local spaces are never cleared; a failure part-way keeps what
 * succeeded and reports the rest.
 */
object SpaceMigration {
    private fun normalize(v: String) = v.trim().lowercase().replace(Regex("\\s+"), " ")

    fun plan(state: ChatSpaceState, projects: List<Project>): List<SpaceMigrationEntry> {
        // Active projects only: an archived match would land chats where the person can't see them.
        val byName = projects.filterNot { it.archived }.associateBy { normalize(it.name) }
        val counts = state.assignments.values.groupingBy { it }.eachCount()
        return state.spaces.map { SpaceMigrationEntry(it, byName[normalize(it.name)], counts[it.id] ?: 0) }
    }

    suspend fun migrate(state: ChatSpaceState, projects: List<Project>, target: SpaceMigrationTarget): SpaceMigrationResult {
        var created = 0
        var matched = 0
        var linked = 0
        var unlinked = 0
        val failures = linkedMapOf<String, String>()
        for (entry in plan(state, projects)) {
            val project = entry.matchedProject?.also { matched++ } ?: try {
                target.createProject(entry.space.name).also { created++ }
            } catch (e: Exception) {
                if (e is kotlinx.coroutines.CancellationException) throw e
                failures[entry.space.name] = e.message ?: e.javaClass.simpleName
                unlinked += entry.sessionCount
                continue
            }
            val sessionIds = state.assignments.filterValues { it == entry.space.id }.keys
            for (sid in sessionIds) {
                val folder = project.primaryPath?.trim().orEmpty()
                if (folder.isEmpty()) {
                    unlinked++
                    failures["${entry.space.name}/$sid"] = "Project ${entry.space.name} has no folder to move chats into."
                    continue
                }
                try {
                    target.moveSession(sid, folder)
                    linked++
                } catch (e: Exception) {
                    if (e is kotlinx.coroutines.CancellationException) throw e
                    unlinked++
                    failures["${entry.space.name}/$sid"] = e.message ?: e.javaClass.simpleName
                }
            }
        }
        return SpaceMigrationResult(created, matched, linked, unlinked, failures)
    }
}
