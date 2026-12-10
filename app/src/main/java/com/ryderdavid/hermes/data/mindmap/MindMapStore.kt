package com.ryderdavid.hermes.data.mindmap

import java.io.File
import java.security.MessageDigest
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** One map in a list. [name] is its key in the store (the note's file name without `.md`). */
data class MindMapInfo(
    val name: String,
    /** The root node's text. */
    val title: String,
    val nodeCount: Int,
    /** Last change, epoch milliseconds. */
    val modified: Long,
    val hash: String,
)

/** A stored map: its Markdown and the hash that names this version of it. */
data class MindMapDoc(val name: String, val content: String, val hash: String)

sealed interface MindMapPut {
    /** Stored; [hash] is the base for the next save. */
    data class Saved(val hash: String) : MindMapPut
    /** The stored map is not the version the caller started from. Nothing was written. */
    data class Conflict(val current: MindMapDoc) : MindMapPut
}

/**
 * Where mind maps are kept. Content is the Markdown of [MindMapMarkdown]; a store never
 * looks inside it beyond what [list] reports.
 */
interface MindMapStore {
    suspend fun list(): List<MindMapInfo>

    /** The map named [name], or null when there is none. */
    suspend fun get(name: String): MindMapDoc?

    /**
     * Writes [content] as [name]. With [baseHash], the write only happens when the stored
     * version still has that hash (or does not exist yet); otherwise it returns
     * [MindMapPut.Conflict] with the stored version. Null [baseHash] always writes.
     */
    suspend fun put(name: String, content: String, baseHash: String? = null): MindMapPut

    suspend fun delete(name: String)
}

/** The hash stores use for a version: SHA-256 of the UTF-8 content, lowercase hex. */
fun mindMapHash(content: String): String =
    MessageDigest.getInstance("SHA-256").digest(content.toByteArray(Charsets.UTF_8)).joinToString("") { "%02x".format(it) }

/** A file-safe store name from a title: path separators and control characters out, trimmed, never empty. */
fun mindMapFileName(title: String): String =
    title.replace(Regex("""[\\/:*?"<>|#^\[\]\p{Cntrl}]"""), " ").replace(Regex("\\s+"), " ").trim().trim('.').take(80).trim().ifEmpty { "Mind map" }

/** [wanted] if free, else "wanted 2", "wanted 3"… ([taken] is compared without case, as file systems do). */
fun uniqueMindMapName(wanted: String, taken: Collection<String>): String {
    val lower = taken.mapTo(HashSet()) { it.lowercase() }
    if (wanted.lowercase() !in lower) return wanted
    var n = 2
    while ("$wanted $n".lowercase() in lower) n++
    return "$wanted $n"
}

/** Maps as `.md` files in one folder on this phone (`filesDir/mindmaps`). */
class LocalMindMapStore(private val dir: File) : MindMapStore {

    override suspend fun list(): List<MindMapInfo> = withContext(Dispatchers.IO) {
        (dir.listFiles { f -> f.isFile && f.name.endsWith(".md") } ?: emptyArray())
            .mapNotNull { f ->
                val content = runCatching { f.readText() }.getOrNull() ?: return@mapNotNull null
                val name = f.name.removeSuffix(".md")
                val map = MindMapMarkdown.parse(content, name)
                MindMapInfo(name, map.root.text.ifBlank { name }, map.nodeCount, f.lastModified(), mindMapHash(content))
            }
            .sortedByDescending { it.modified }
    }

    override suspend fun get(name: String): MindMapDoc? = withContext(Dispatchers.IO) {
        val f = file(name)
        if (!f.isFile) null else f.readText().let { MindMapDoc(name, it, mindMapHash(it)) }
    }

    override suspend fun put(name: String, content: String, baseHash: String?): MindMapPut = withContext(Dispatchers.IO) {
        val f = file(name)
        if (baseHash != null && f.isFile) {
            val current = f.readText()
            val hash = mindMapHash(current)
            if (hash != baseHash) return@withContext MindMapPut.Conflict(MindMapDoc(name, current, hash))
        }
        dir.mkdirs()
        // Written beside the target and moved over it, so a crash never leaves half a note.
        val tmp = File(dir, ".${f.name}.tmp")
        tmp.writeText(content)
        if (!tmp.renameTo(f)) {
            f.writeText(content)
            tmp.delete()
        }
        MindMapPut.Saved(mindMapHash(content))
    }

    override suspend fun delete(name: String) {
        withContext(Dispatchers.IO) { file(name).delete() }
    }

    /** Names are taken as given (a note made in Obsidian keeps its name); only path separators are refused. */
    private fun file(name: String): File = File(dir, name.replace('/', '_').replace('\\', '_').trimStart('.').ifEmpty { "Mind map" } + ".md")
}
