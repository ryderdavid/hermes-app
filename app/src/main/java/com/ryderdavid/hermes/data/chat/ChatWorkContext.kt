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
private val BD_SUBCOMMAND = Regex("""\bbd\s+(update|claim)\b([^&;|\n"]*)""")
private val CLAIM_FLAG = Regex("""--claim\b|--status[= ]in_progress\b|-s\s+in_progress\b""")

/**
 * Bead ids this chat claimed, in first-claim order: `bd update <id> --claim`,
 * `bd update <id> --status in_progress`, `bd claim <id>`, and the `beads_claim` tool.
 */
fun claimedBeadIds(tools: List<ToolActivity>): List<String> {
    val out = LinkedHashSet<String>()
    for (tool in tools) {
        val args = tool.args ?: continue
        if (tool.name.endsWith("beads_claim")) {
            val o = runCatching { Json.parseToJsonElement(args) as? JsonObject }.getOrNull()
            listOf("id", "bead_id", "issue_id").firstNotNullOfOrNull { o?.get(it)?.str() }
                ?.takeIf { BEAD_ID.matches(it) }?.let(out::add)
            continue
        }
        for (m in BD_SUBCOMMAND.findAll(args)) {
            val (sub, rest) = m.destructured
            if (sub == "update" && !CLAIM_FLAG.containsMatchIn(rest)) continue
            rest.trim().split(Regex("""\s+""")).firstOrNull { !it.startsWith("-") && BEAD_ID.matches(it) }?.let(out::add)
        }
    }
    return out.toList()
}

private val WORKTREE_REF = Regex("""([^\s"'=(:]*)\.worktrees/([A-Za-z0-9._-]+)""")

/**
 * Worktree folders the chat's tool calls touched, ordered by their last mention (newest last).
 * Relative `.worktrees/<name>` resolves against [folder].
 */
fun worktreeMentions(tools: List<ToolActivity>, folder: String?): List<String> {
    val order = LinkedHashSet<String>()
    for (tool in tools) {
        val args = tool.args ?: continue
        for (m in WORKTREE_REF.findAll(args)) {
            val (prefix, name) = m.destructured
            val path = when {
                prefix.startsWith("/") || prefix.startsWith("~") -> "${prefix.trimEnd('/')}/.worktrees/$name"
                folder != null -> {
                    val rel = prefix.trimStart('.', '/').trimEnd('/')
                    "${folder.trimEnd('/')}${if (rel.isEmpty()) "" else "/$rel"}/.worktrees/$name"
                }
                else -> continue
            }
            order.remove(path)
            order.add(path)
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
