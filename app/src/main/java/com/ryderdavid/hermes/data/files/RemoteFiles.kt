package com.ryderdavid.hermes.data.files

import com.ryderdavid.hermes.core.json.arrAt
import com.ryderdavid.hermes.core.json.bool
import com.ryderdavid.hermes.core.json.long
import com.ryderdavid.hermes.core.json.obj
import com.ryderdavid.hermes.core.json.str
import com.ryderdavid.hermes.core.model.ResolvedConnection
import com.ryderdavid.hermes.core.network.DashboardApi
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive

/** The folder the Files screen opens at, as the dashboard resolves it. */
data class RemoteDirectory(val path: String, val branch: String?)

data class RemoteFileEntry(val name: String, val path: String, val isDirectory: Boolean)

/** `fs/read-text`: a text preview, or a note that the file is binary. */
data class RemoteTextPreview(
    val path: String,
    val text: String,
    val language: String,
    val mimeType: String,
    val byteSize: Long,
    val binary: Boolean,
    val truncated: Boolean,
)

class RemoteFileDownload(val filename: String, val bytes: ByteArray, val mimeType: String?)

/** What the Files screen needs; the dashboard client implements it, tests fake it. */
interface RemoteFilesSource {
    suspend fun defaultDirectory(): RemoteDirectory
    suspend fun listDirectory(path: String): List<RemoteFileEntry>
    suspend fun readText(path: String): RemoteTextPreview
    suspend fun download(path: String): RemoteFileDownload
}

/**
 * The dashboard files router (the `fs` endpoints) on the desktop gateway's origin, as
 * the Flutter `RemoteFilesClient` speaks it. [sessionId] scopes downloads to
 * a chat's workspace when given.
 */
class RemoteFilesClient(private val dashboard: DashboardApi, private val sessionId: String? = null) : RemoteFilesSource {

    override suspend fun defaultDirectory(): RemoteDirectory = parseDefaultDirectory(dashboard.request("GET", "fs/default-cwd"))

    override suspend fun listDirectory(path: String): List<RemoteFileEntry> =
        parseListing(dashboard.request("GET", "fs/list", mapOf("path" to path)))

    override suspend fun readText(path: String): RemoteTextPreview =
        parsePreview(dashboard.request("GET", "fs/read-text", mapOf("path" to path)), path)

    override suspend fun download(path: String): RemoteFileDownload {
        val (bytes, headers) = dashboard.bytes("fs/download", mapOf("path" to path, "session_id" to sessionId))
        return RemoteFileDownload(
            filename = filenameFromDisposition(headers["Content-Disposition"]) ?: path.substringAfterLast('/'),
            bytes = bytes,
            mimeType = headers["Content-Type"]?.substringBefore(';')?.trim(),
        )
    }

    companion object {
        /** The files router lives on the desktop gateway origin (the dashboard unless another host is set). */
        fun forConnection(resolved: ResolvedConnection, sessionId: String? = null) =
            RemoteFilesClient(DashboardApi(resolved, resolved.connection.desktopGatewayBaseUrl), sessionId)

        fun parseDefaultDirectory(json: JsonElement): RemoteDirectory {
            val o = json.obj ?: JsonObject(emptyMap())
            return RemoteDirectory(o.str("cwd") ?: "/", o.str("branch"))
        }

        /** Folders first, then files, each by name ignoring case. A listing error is thrown. */
        fun parseListing(json: JsonElement): List<RemoteFileEntry> {
            val o = json.obj ?: return emptyList()
            o.str("error")?.let { throw IllegalStateException("Could not read directory: $it") }
            return o.arrAt("entries").orEmpty().mapNotNull { e ->
                val entry = e.obj ?: return@mapNotNull null
                RemoteFileEntry(
                    name = entry.str("name").orEmpty(),
                    path = entry.str("path").orEmpty(),
                    isDirectory = entry.bool("isDirectory", "is_directory") ?: false,
                )
            }.sortedWith(compareBy<RemoteFileEntry> { !it.isDirectory }.thenBy { it.name.lowercase() })
        }

        fun parsePreview(json: JsonElement, requestedPath: String): RemoteTextPreview {
            val o = json.obj ?: JsonObject(emptyMap())
            return RemoteTextPreview(
                path = o.str("path") ?: requestedPath,
                // An empty file is still a text file: read the raw value, not str()'s non-empty rule.
                text = (o["text"] as? JsonPrimitive)?.takeIf { it.isString }?.content.orEmpty(),
                language = o.str("language") ?: "text",
                mimeType = o.str("mimeType", "mime_type") ?: "text/plain",
                byteSize = o.long("byteSize", "byte_size") ?: 0,
                binary = o.bool("binary") ?: false,
                truncated = o.bool("truncated") ?: false,
            )
        }

        private val DISPOSITION = Regex("""filename\*?=(?:UTF-8''|["'])?([^"';]+)""", RegexOption.IGNORE_CASE)

        fun filenameFromDisposition(header: String?): String? =
            header?.let { DISPOSITION.find(it)?.groupValues?.get(1)?.trim() }?.takeIf { it.isNotEmpty() }
                ?.let { runCatching { java.net.URLDecoder.decode(it, "UTF-8") }.getOrDefault(it) }

        private val IMAGE_EXTENSIONS = setOf("png", "jpg", "jpeg", "gif", "webp", "bmp", "heic", "heif")

        /** Whether the preview should fetch and draw the file as an image. */
        fun isImage(path: String, mimeType: String?): Boolean =
            mimeType?.startsWith("image/") == true && mimeType != "image/svg+xml" ||
                path.substringAfterLast('.', "").lowercase() in IMAGE_EXTENSIONS

        /** The folder above [path], or null at [root] (the Files screen never climbs above where it opened). */
        fun parentOf(path: String, root: String?): String? {
            if (root == null || trimSeparators(path) == trimSeparators(root)) return null
            val cut = trimSeparators(path).lastIndexOf('/')
            return if (cut <= 0) "/" else path.substring(0, cut)
        }
    }
}

// ---- Server folder picker (`GET /api/files`, directories only) ----

data class ServerFolderEntry(val name: String, val path: String)

/**
 * One folder on the gateway host. [parent] is null at the filesystem root or
 * at the dashboard's [lockedRoot], above which nothing may be browsed.
 */
data class ServerFolderListing(
    val path: String,
    val directories: List<ServerFolderEntry>,
    val parent: String? = null,
    val lockedRoot: String? = null,
)

interface ServerFolderSource {
    /** Lists [path], or the server's starting directory when null. */
    suspend fun list(path: String? = null): ServerFolderListing
}

/** The dashboard files router, the same one the project folder provisioner probes. */
class DashboardFolderSource(private val dashboard: DashboardApi) : ServerFolderSource {
    override suspend fun list(path: String?): ServerFolderListing {
        val requested = path?.trim().orEmpty()
        val json = dashboard.request("GET", "files", if (requested.isEmpty()) emptyMap() else mapOf("path" to requested))
        return parseFolderListing(json, requested)
    }

    companion object {
        fun parseFolderListing(json: JsonElement, requested: String): ServerFolderListing {
            val o = json.obj ?: JsonObject(emptyMap())
            val lockedRoot = o.str("locked_root")?.trim()?.takeIf { it.isNotEmpty() }
            val resolved = o.str("path")?.trim()?.takeIf { it.isNotEmpty() } ?: requested.ifEmpty { "/" }
            val directories = o.arrAt("entries").orEmpty().mapNotNull { e ->
                val entry = e.obj ?: return@mapNotNull null
                if (entry.bool("is_directory") != true) return@mapNotNull null
                val entryPath = entry.str("path")?.trim()?.takeIf { it.isNotEmpty() } ?: return@mapNotNull null
                ServerFolderEntry(entry.str("name")?.trim()?.takeIf { it.isNotEmpty() } ?: serverFolderName(entryPath), entryPath)
            }.sortedWith(compareBy<ServerFolderEntry> { it.name.startsWith(".") }.thenBy { it.name.lowercase() })
            // Never trust a parent that would step above the locked root, whatever the server said.
            var parent = o.str("parent")?.trim()?.takeIf { it.isNotEmpty() }
            if (lockedRoot != null && (trimSeparators(resolved) == trimSeparators(lockedRoot) || (parent != null && !isWithinServerFolder(parent, lockedRoot)))) {
                parent = null
            }
            return ServerFolderListing(resolved, directories, parent, lockedRoot)
        }
    }
}

fun trimSeparators(path: String): String {
    var end = path.length
    while (end > 1 && (path[end - 1] == '/' || path[end - 1] == '\\')) end--
    return path.substring(0, end)
}

/** The last segment of a server path: `/srv/code/app/` gives `app`; a bare root gives "". */
fun serverFolderName(path: String): String {
    val trimmed = trimSeparators(path.trim())
    val cut = trimmed.lastIndexOfAny(charArrayOf('/', '\\'))
    return if (cut < 0) trimmed else trimmed.substring(cut + 1)
}

/** Whether [path] is [root] itself or lies beneath it. */
fun isWithinServerFolder(path: String, root: String): Boolean {
    val cleanPath = trimSeparators(path)
    val cleanRoot = trimSeparators(root)
    if (cleanPath == cleanRoot) return true
    val prefix = if (cleanRoot.endsWith("/") || cleanRoot.endsWith("\\")) cleanRoot else "$cleanRoot/"
    return cleanPath.startsWith(prefix) || cleanPath.startsWith("$cleanRoot\\")
}

/** Breadcrumbs for a path: `/a/b` gives `/`, `/a`, `/a/b`, starting at [root] when it contains the path. */
fun breadcrumbs(path: String, root: String? = null): List<Pair<String, String>> {
    val clean = trimSeparators(path)
    val start = root?.let { trimSeparators(it) }?.takeIf { isWithinServerFolder(clean, it) }
    val crumbs = mutableListOf<Pair<String, String>>()
    if (start != null) {
        crumbs += (serverFolderName(start).ifEmpty { start }) to start
        val rest = clean.removePrefix(start).trim('/')
        var acc: String = start
        if (rest.isNotEmpty()) rest.split('/').forEach { seg ->
            acc = if (acc.endsWith("/")) "$acc$seg" else "$acc/$seg"
            crumbs += seg to acc
        }
        return crumbs
    }
    if (clean.startsWith("/")) crumbs += "/" to "/"
    var acc = if (clean.startsWith("/")) "" else null
    clean.split('/').filter { it.isNotEmpty() }.forEach { seg ->
        acc = if (acc == null) seg else "$acc/$seg"
        crumbs += seg to acc!!
    }
    return crumbs
}
