package com.ryderdavid.hermes.data.chat

import androidx.compose.runtime.Immutable
import com.ryderdavid.hermes.core.model.ToolActivity
import com.ryderdavid.hermes.core.model.ToolState
import com.ryderdavid.hermes.core.model.TranscriptItem
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive

/** One file edit the gateway's file-mutation verifier reported as failed. */
@Immutable
data class FileMutationFailure(val path: String, val tool: String, val error: String)

/**
 * The stock Hermes file-mutation verifier footer (`agent/turn_finalizer.py`,
 * `explainer.file_mutation.*`): a `⚠️` header line, then ``  • `path` — [tool] error`` per file
 * (at most ten) and an optional ``  • … and N more`` line.
 */
@Immutable
data class FileMutationNotice(val count: Int, val failures: List<FileMutationFailure>, val more: Int)

/** A reply split into its prose and the verifier footer that was appended to it, if any. */
data class SplitReply(val prose: String, val notice: FileMutationNotice?)

object FileMutationNotices {
    // Matched by shape, not wording, so every locale's footer is found (zh uses "——").
    private val ENTRY = Regex("""^\s*•\s*`([^`]+)`\s*[—–-]+\s*\[([^\]]+)]\s*(.*)$""")
    private val MORE = Regex("""^\s*•\s*…\D*?(\d+)""")
    private val NUMBER = Regex("""\d+""")
    private val V4A_FILE = Regex("""^\*\*\*\s*(?:Update|Add|Delete)\s+File:\s*(.+)$""", RegexOption.MULTILINE)
    private val V4A_MOVE = Regex("""^\*\*\*\s*Move\s+File:\s*(.+?)\s*->\s*(.+)$""", RegexOption.MULTILINE)

    /** Tools that write files: a later success with one of these on a failed path fixes it. */
    private val EDIT_TOOLS = setOf(
        "write_file", "patch", "edit_file", "create_file", "apply_patch", "str_replace_editor", "str_replace", "multi_edit",
    )

    /** Cheap pre-check before [split]: the footer always starts with this sign. */
    fun mayContain(text: String): Boolean = "⚠" in text && "•" in text

    fun split(text: String): SplitReply {
        if (!mayContain(text)) return SplitReply(text, null)
        val lines = text.lines()
        // The footer is appended last, so take the last header that has entry lines under it.
        for (h in lines.indices.reversed()) {
            if (!lines[h].trimStart().startsWith("⚠")) continue
            val failures = mutableListOf<FileMutationFailure>()
            var more = 0
            var i = h + 1
            while (i < lines.size) {
                val entry = ENTRY.find(lines[i])
                val overflow = if (entry == null) MORE.find(lines[i]) else null
                when {
                    entry != null -> {
                        val (path, tool, error) = entry.destructured
                        failures += FileMutationFailure(path.trim(), tool.trim(), error.replace("`", "").trim())
                    }
                    overflow != null -> more = overflow.groupValues[1].toInt()
                    else -> break
                }
                i++
            }
            if (failures.isEmpty()) continue
            val count = NUMBER.find(lines[h])?.value?.toIntOrNull()?.takeIf { it >= failures.size } ?: (failures.size + more)
            val prose = (lines.subList(0, h) + lines.subList(i, lines.size)).joinToString("\n").trim()
            return SplitReply(prose, FileMutationNotice(count, failures, more))
        }
        return SplitReply(text, null)
    }

    /**
     * For each finished reply that carries a verifier footer, the failed paths that a later
     * successful file-editing tool call in [items] wrote. Replies without a footer are absent.
     */
    fun recoveries(items: List<TranscriptItem>): Map<String, Set<String>> {
        val out = HashMap<String, Set<String>>()
        items.forEachIndexed { index, item ->
            if (item !is TranscriptItem.Message || item.streaming || !mayContain(item.text)) return@forEachIndexed
            val notice = split(item.text).notice ?: return@forEachIndexed
            val written = items.subList(index + 1, items.size).asSequence()
                .filterIsInstance<TranscriptItem.Tools>()
                .flatMap { it.tools.asSequence() }
                .filter { it.state == ToolState.Done && isEditTool(it.name) }
                .flatMap { targets(it).asSequence() }
                .toList()
            out[item.key] = notice.failures.map { it.path }.filter { p -> written.any { samePath(p, it) } }.toSet()
        }
        return out
    }

    private fun isEditTool(name: String): Boolean = name.substringAfterLast("__").substringAfterLast('.') in EDIT_TOOLS

    /** The paths a file-editing call targets: its `path` argument, or a V4A patch's file headers. */
    private fun targets(tool: ToolActivity): List<String> {
        val args = tool.args ?: return emptyList()
        val o = runCatching { Json.parseToJsonElement(args) as? JsonObject }.getOrNull()
            ?: return listOf(args.trim()) // live events may carry only the path as context
        val paths = mutableListOf<String>()
        for (key in listOf("path", "file_path", "filename", "target_file")) {
            (o[key] as? JsonPrimitive)?.takeIf { it.isString }?.content?.let(paths::add)
        }
        (o["patch"] as? JsonPrimitive)?.takeIf { it.isString }?.content?.let { body ->
            V4A_FILE.findAll(body).forEach { paths += it.groupValues[1].trim() }
            V4A_MOVE.findAll(body).forEach { paths += it.groupValues[1].trim(); paths += it.groupValues[2].trim() }
        }
        return paths
    }

    /** Equal paths, or one is the other with leading folders (an absolute vs a relative form). */
    fun samePath(a: String, b: String): Boolean {
        val x = a.trim().removePrefix("./")
        val y = b.trim().removePrefix("./")
        if (x.isEmpty() || y.isEmpty()) return false
        return x == y || x.endsWith("/$y") || y.endsWith("/$x")
    }
}
