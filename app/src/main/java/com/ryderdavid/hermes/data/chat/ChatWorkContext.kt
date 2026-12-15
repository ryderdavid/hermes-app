package com.ryderdavid.hermes.data.chat

import com.ryderdavid.hermes.core.model.ToolActivity
import com.ryderdavid.hermes.data.usage.ProviderUsage
import com.ryderdavid.hermes.data.usage.UsageThreshold
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.contentOrNull

/**
 * Where a chat works: the git tree (a linked worktree the chat used, else the project's main tree)
 * and the beads it claimed. Shown on the chat's title pill (chat-title-context-pill).
 */
data class ChatWorkContext(
    val worktree: GitWorktree? = null,
    val beads: List<ChatBead> = emptyList(),
) {
    /** Beads still open (or of unknown status, when the bridge is absent), for the pill. */
    val activeBeadIds: List<String> get() = beads.filterNot { it.closed }.map { it.id }
}

/** One `git worktree list` entry (`GET /api/git/worktrees`). */
data class GitWorktree(val path: String, val branch: String?, val isMain: Boolean, val detached: Boolean) {
    val name: String get() = path.trimEnd('/').substringAfterLast('/')

    /** The branch, or the tree's folder name when HEAD is detached. */
    val label: String get() = branch ?: "$name (detached)"
}

/** A bead the chat claimed; [status] and [title] are null until the beads bridge answers. */
data class ChatBead(val id: String, val title: String? = null, val status: String? = null) {
    val closed: Boolean get() = status.equals("closed", ignoreCase = true)
}

/** The model pill's usage-cap dot (Option 4): hidden below 75% used. */
enum class CapDot { Warning, Error }

fun capDotTier(usage: ProviderUsage?): CapDot? = when (usage?.effectiveStatus) {
    UsageThreshold.Watch -> CapDot.Warning
    UsageThreshold.NearCap, UsageThreshold.Exhausted -> CapDot.Error
    else -> null
}

private val BEAD_ID = Regex("""^[A-Za-z][\w.-]*-[A-Za-z0-9.]+$""")
private val BD_SUBCOMMAND = Regex("""\bbd\s+(update|claim)\b([^&;|\n]*)""")
private val CLAIM_FLAG = Regex("""--claim\b|--status[= ]in_progress\b|-s\s+in_progress\b""")

/** Whether [tool] can carry a claim or a worktree mention (kept from older history pages). */
fun isWorkContextTool(tool: ToolActivity): Boolean {
    val args = tool.args ?: return false
    return tool.name.substringAfterLast("__").endsWith("beads_claim") || WORKTREES in args ||
        (tool.name.substringAfterLast("__") in SHELL_TOOLS && "bd " in args)
}

/** Tools whose `command` argument is a shell command line. */
private val SHELL_TOOLS = setOf("terminal", "shell", "bash", "run_command", "exec_command", "execute_command")

/**
 * Bead ids this chat claimed, in first-claim order: `bd update <id> --claim`,
 * `bd update <id> --status in_progress`, `bd claim <id>` in a shell tool's command, and the
 * `beads_claim` tool. Only commands are read, never file contents a tool wrote.
 */
fun claimedBeadIds(tools: List<ToolActivity>): List<String> {
    val out = LinkedHashSet<String>()
    for (tool in tools) {
        val args = tool.args ?: continue
        val name = tool.name.substringAfterLast("__")
        val isClaimTool = name.endsWith("beads_claim")
        if (!isClaimTool && name !in SHELL_TOOLS) continue
        val o = runCatching { Json.parseToJsonElement(args) as? JsonObject }.getOrNull()
        if (isClaimTool) {
            listOf("id", "bead_id", "issue_id").firstNotNullOfOrNull { o?.get(it)?.str() }
                ?.takeIf { BEAD_ID.matches(it) }?.let(out::add)
            continue
        }
        val command = o?.get("command")?.str() ?: continue
        for (m in BD_SUBCOMMAND.findAll(command)) {
            val (sub, rest) = m.destructured
            if (sub == "update" && !CLAIM_FLAG.containsMatchIn(rest)) continue
            rest.trim().split(Regex("""\s+""")).firstOrNull { !it.startsWith("-") && BEAD_ID.matches(it) }?.let(out::add)
        }
    }
    return out.toList()
}

private const val WORKTREES = ".worktrees/"
private val TOKEN_STOP = setOf(' ', '\t', '\n', '\r', '"', '\'', '=', '(', ':', ',', '`')

/**
 * Worktree folders the chat's tool calls touched, ordered by their last mention (newest last).
 * Relative `.worktrees/<name>` resolves against [folder]. Linear in the size of the arguments:
 * tool arguments can be whole files, so no backtracking regex runs over them.
 */
fun worktreeMentions(tools: List<ToolActivity>, folder: String?): List<String> {
    val order = LinkedHashSet<String>()
    for (tool in tools) {
        val args = tool.args ?: continue
        var at = args.indexOf(WORKTREES)
        while (at >= 0) {
            var end = at + WORKTREES.length
            while (end < args.length && (args[end].isLetterOrDigit() || args[end] in "._-")) end++
            val name = args.substring(at + WORKTREES.length, end)
            var start = at
            while (start > 0 && args[start - 1] !in TOKEN_STOP && at - start < 512) start--
            val prefix = args.substring(start, at)
            val path = when {
                name.isEmpty() -> null
                prefix.startsWith("/") || prefix.startsWith("~") -> "${prefix.trimEnd('/')}/.worktrees/$name"
                folder != null -> {
                    val rel = prefix.trimStart('.', '/').trimEnd('/')
                    "${folder.trimEnd('/')}${if (rel.isEmpty()) "" else "/$rel"}/.worktrees/$name"
                }
                else -> null
            }
            if (path != null) {
                order.remove(path)
                order.add(path)
            }
            at = args.indexOf(WORKTREES, end)
        }
    }
    return order.toList()
}

/** The newest mentioned worktree that still exists, else the main tree; null outside git. */
fun pickWorktree(trees: List<GitWorktree>, mentions: List<String>, folder: String?): GitWorktree? {
    if (trees.isEmpty()) return null
    for (mention in mentions.asReversed()) {
        trees.firstOrNull { t ->
            !t.isMain && (t.path.trimEnd('/') == mention || (mention.startsWith("~") && t.path.trimEnd('/').endsWith(mention.removePrefix("~"))))
        }?.let { return it }
    }
    return trees.firstOrNull { it.path.trimEnd('/') == folder?.trimEnd('/') } ?: trees.firstOrNull { it.isMain }
}

fun parseWorktrees(raw: JsonElement): List<GitWorktree> =
    ((raw as? JsonObject)?.get("worktrees") as? JsonArray).orEmpty().mapNotNull { el ->
        val o = el as? JsonObject ?: return@mapNotNull null
        val path = o["path"]?.str() ?: return@mapNotNull null
        GitWorktree(
            path = path,
            branch = o["branch"]?.str(),
            isMain = (o["isMain"] as? JsonPrimitive)?.booleanOrNull ?: false,
            detached = (o["detached"] as? JsonPrimitive)?.booleanOrNull ?: false,
        )
    }

private fun JsonElement.str(): String? = (this as? JsonPrimitive)?.takeIf { it.isString }?.contentOrNull?.takeIf { it.isNotBlank() }
