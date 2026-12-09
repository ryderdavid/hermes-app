package com.ryderdavid.hermes.data.files

import com.ryderdavid.hermes.core.json.arrAt
import com.ryderdavid.hermes.core.json.bool
import com.ryderdavid.hermes.core.json.obj
import com.ryderdavid.hermes.core.json.objAt
import com.ryderdavid.hermes.core.json.str
import com.ryderdavid.hermes.core.network.DashboardApi
import com.ryderdavid.hermes.core.network.HttpException
import com.ryderdavid.hermes.data.workspace.Workspace
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonArray
import kotlinx.serialization.json.add
import java.security.SecureRandom

/**
 * Makes a fresh folder for a project created by name only, as the Flutter
 * `DashboardFolderProvisioner` does: under the dashboard's locked root (or
 * `~/Projects`), an unguessable `<slug>-<nonce>` folder, claimed by writing
 * an owner marker and checking it is the folder's only entry.
 */
class ProjectFolderProvisioner(private val dashboard: DashboardIo) {

    /** The few dashboard calls the provisioner makes; [DashboardApi] answers them. */
    interface DashboardIo {
        suspend fun get(endpoint: String, query: Map<String, Any?> = emptyMap()): JsonElement
        suspend fun post(endpoint: String, body: JsonElement): JsonElement
    }

    enum class Probe { Missing, Present, Forbidden, Occupied, Unknown }

    suspend fun provision(slug: String): String? {
        val base = sanitize(slug)
        if (base.isEmpty()) return null
        val root = projectsRoot() ?: return null
        val nonce = ownerToken().take(16)
        var consecutiveUnknown = 0
        for (suffix in 0 until MAX_CANDIDATES) {
            val candidate = if (suffix == 0) "$root/$base-$nonce" else "$root/$base-$nonce-$suffix"
            when (probe(candidate)) {
                Probe.Forbidden -> return null
                Probe.Present, Probe.Occupied -> { consecutiveUnknown = 0; continue }
                Probe.Unknown -> { if (++consecutiveUnknown >= MAX_UNKNOWN) return null; continue }
                Probe.Missing -> Unit
            }
            try {
                dashboard.post("files/mkdir", buildJsonObject { put("path", candidate) })
            } catch (e: HttpException) {
                if (e.code == 403) return null
                consecutiveUnknown = 0
                continue
            } catch (e: Exception) {
                if (e is kotlinx.coroutines.CancellationException) throw e
                consecutiveUnknown = 0
                continue
            }
            if (claimOwnership(candidate)) return candidate
            consecutiveUnknown = 0
        }
        return null
    }

    private suspend fun claimOwnership(path: String): Boolean {
        val token = ownerToken()
        val markerName = "hermes-provision-$token.owner"
        val markerPath = "$path/$markerName"
        return try {
            dashboard.post("fs/write-text", buildJsonObject { put("path", markerPath); put("content", token) })
            val entries = dashboard.get("files", mapOf("path" to path)).obj?.arrAt("entries") ?: return false
            if (entries.size != 1 || entries.first().obj?.str("name") != markerName) return false
            val marker = dashboard.get("fs/read-text", mapOf("path" to markerPath)).obj ?: return false
            marker.str("text") == token && marker.bool("binary") != true
        } catch (e: Exception) {
            if (e is kotlinx.coroutines.CancellationException) throw e
            false
        }
    }

    private suspend fun projectsRoot(): String? = try {
        val o = dashboard.get("files").obj
        o?.str("locked_root")?.trim()?.takeIf { it.isNotEmpty() }?.let(::trimSeparators)
            ?: o?.str("path")?.trim()?.takeIf { it.isNotEmpty() }?.let { "${trimSeparators(it)}/Projects" }
    } catch (e: Exception) {
        if (e is kotlinx.coroutines.CancellationException) throw e
        null
    }

    private suspend fun probe(path: String): Probe = try {
        dashboard.get("files", mapOf("path" to path))
        Probe.Present
    } catch (e: HttpException) {
        when (e.code) {
            404 -> Probe.Missing
            403 -> Probe.Forbidden
            400 -> Probe.Occupied
            else -> Probe.Unknown
        }
    } catch (e: Exception) {
        if (e is kotlinx.coroutines.CancellationException) throw e
        Probe.Unknown
    }

    companion object {
        private const val MAX_CANDIDATES = 50
        private const val MAX_UNKNOWN = 3
        private val random = SecureRandom()

        fun forDashboard(api: DashboardApi) = ProjectFolderProvisioner(object : DashboardIo {
            override suspend fun get(endpoint: String, query: Map<String, Any?>) = api.request("GET", endpoint, query)
            override suspend fun post(endpoint: String, body: JsonElement) = api.request("POST", endpoint, body = body)
        })

        fun sanitize(slug: String): String = slug.trim().lowercase()
            .replace(Regex("[^a-z0-9._-]+"), "-")
            .replace(Regex("-{2,}"), "-")
            .replace(Regex("^[.\\-]+"), "")
            .replace(Regex("[.\\-]+$"), "")

        fun ownerToken(): String = buildString { repeat(32) { append(Integer.toHexString(random.nextInt(16))) } }
    }
}

/** A project as `projects.create` returned it: what the folder steps need. */
data class CreatedProject(val id: String, val slug: String, val name: String, val folders: List<String>)

private fun parseCreated(json: JsonElement?, fallbackName: String): CreatedProject? {
    val root = json.obj ?: return null
    val o = root.objAt("project") ?: root
    val id = o.str("id") ?: return null
    val folders = o.arrAt("folders")?.mapNotNull { f -> f.obj?.str("path") ?: (f as? kotlinx.serialization.json.JsonPrimitive)?.content }
        .orEmpty().ifEmpty { listOfNotNull(o.str("primary_path")) }
    return CreatedProject(id, o.str("slug") ?: fallbackName.lowercase().replace(Regex("\\s+"), "-"), o.str("name") ?: fallbackName, folders)
}

/**
 * Creates a project bound to [folderPath] when one was picked, else asks the
 * gateway to create it and, when the gateway made no folder, provisions one
 * (as the Flutter projects repository does). A failed folder step leaves the
 * project in place, folderless; it is never undone.
 */
suspend fun Workspace.createProjectWithFolder(name: String, description: String?, folderPath: String?): CreatedProject? {
    val s = socket ?: return null
    s.awaitReady()
    val chosen = folderPath?.trim().orEmpty()
    val result = s.call("projects.create", buildJsonObject {
        put("name", name.trim())
        description?.takeIf { it.isNotBlank() }?.let { put("description", it.trim()) }
        if (chosen.isNotEmpty()) {
            put("primary_path", chosen)
            putJsonArray("folders") { add(chosen) }
        }
    })
    var created = parseCreated(result, name.trim()) ?: return null
    val folder = when {
        created.folders.isNotEmpty() -> null
        chosen.isNotEmpty() -> chosen
        else -> runCatching { ProjectFolderProvisioner.forDashboard(dashboard).provision(created.slug) }.getOrNull()
    }
    if (folder != null) {
        val bound = s.call("projects.add_folder", buildJsonObject {
            put("id", created.id); put("path", folder); put("label", created.name); put("is_primary", true)
        })
        created = parseCreated(bound, created.name) ?: created.copy(folders = listOf(folder))
    }
    return created
}

/** The primary folder of one project, from `projects.list`, for opening Files there. */
suspend fun Workspace.projectFolder(projectId: String): String? =
    runCatching { projects()?.firstOrNull { it.id == projectId }?.primaryPath }.getOrNull()
