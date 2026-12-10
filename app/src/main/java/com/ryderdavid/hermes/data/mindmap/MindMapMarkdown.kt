package com.ryderdavid.hermes.data.mindmap

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject

/**
 * A mind map as a Markdown note, so it opens in Obsidian and in markmap plugins:
 *
 * ```
 * ---
 * hermes-mindmap: 1
 * fold: ["Root/Child A"]
 * side: {"Root/Child B": "left"}
 * ---
 * # Root title
 * - Child A
 *   - Grandchild
 * - Child B
 * ```
 *
 * Node text is kept verbatim, so wiki links (`[[Note]]`), tags and inline Markdown pass
 * through untouched. Lines indented under a bullet that are not bullets are that node's
 * note. Reading is tolerant: tabs or 2-4 space indents, `-`, `*`, `+` or numbered bullets,
 * no frontmatter, no heading, or headings used as levels.
 */
object MindMapMarkdown {
    const val MARKER = "hermes-mindmap"
    private val json = Json { isLenient = true }
    private val bullet = Regex("""^([-*+]|\d{1,9}[.)])(\s+(.*))?$""")
    private val heading = Regex("""^(#{1,6})\s+(.*?)\s*#*\s*$""")

    /** True when [content] carries this app's frontmatter marker. */
    fun isMindMap(content: String): Boolean {
        val lines = content.lineSequence().iterator()
        if (!lines.hasNext() || lines.next().trim() != "---") return false
        for (line in lines) {
            if (line.trim() == "---") return false
            if (line.startsWith("$MARKER:")) return true
        }
        return false
    }

    fun parse(content: String, fallbackTitle: String = "Mind map"): MindMap {
        val lines = content.replace("\r\n", "\n").replace('\r', '\n').split('\n')
        var i = 0
        val fold = ArrayList<String>()
        val side = LinkedHashMap<String, String>()
        val extra = ArrayList<String>()
        if (lines.firstOrNull()?.trim() == "---") {
            val end = (1 until lines.size).firstOrNull { lines[it].trim() == "---" }
            if (end != null) {
                parseFrontmatter(lines.subList(1, end), fold, side, extra)
                i = end + 1
            }
        }

        // A mutable build tree; `depth` is the outline depth, root = 0.
        class B(val text: String, val depth: Int) {
            val children = ArrayList<B>()
            val note = ArrayList<String>()
        }
        var root: B? = null
        // The chain root .. current node. Bullets hang from the last heading.
        val chain = ArrayList<B>()
        var rootHeadingLevel = 0
        var headingNode: B? = null
        // Indent columns of the open bullets, innermost last, paired with their nodes.
        val bullets = ArrayList<Pair<Int, B>>()
        var fence: String? = null

        fun ensureRoot(): B = root ?: B(fallbackTitle, 0).also { root = it; headingNode = it }

        while (i < lines.size) {
            val raw = lines[i++]
            val trimmed = raw.trim()
            // Fenced code is note text, never structure.
            if (fence != null) {
                (bullets.lastOrNull()?.second ?: headingNode)?.note?.add(trimmed)
                if (trimmed.startsWith(fence!!)) fence = null
                continue
            }
            if (trimmed.isEmpty()) continue
            val indent = indentOf(raw)
            val h = if (indent < 4) heading.matchEntire(trimmed) else null
            if (h != null) {
                val level = h.groupValues[1].length
                val text = h.groupValues[2].trim()
                bullets.clear()
                val existing = root
                if (existing == null) {
                    val r = B(text, 0)
                    root = r
                    rootHeadingLevel = level
                    chain.clear(); chain += r
                    headingNode = r
                } else {
                    // A later heading is a branch: one level under the nearest shallower heading.
                    val depth = if (rootHeadingLevel == 0) 1 else (level - rootHeadingLevel).coerceAtLeast(1)
                    if (chain.isEmpty()) chain += existing
                    while (chain.size > 1 && chain.last().depth >= depth) chain.removeAt(chain.lastIndex)
                    val parent = chain.last()
                    val n = B(text, parent.depth + 1)
                    parent.children += n
                    chain += n
                    headingNode = n
                }
                continue
            }
            val b = bullet.matchEntire(trimmed)
            if (b != null) {
                val base = headingNode ?: ensureRoot()
                while (bullets.isNotEmpty() && bullets.last().first >= indent) bullets.removeAt(bullets.lastIndex)
                val parent = bullets.lastOrNull()?.second ?: base
                val n = B(b.groupValues[3].trim(), parent.depth + 1)
                parent.children += n
                bullets += indent to n
                continue
            }
            if (trimmed.startsWith("```") || trimmed.startsWith("~~~")) fence = trimmed.take(3)
            // Plain text: a note on the bullet it sits under, else on the last heading.
            while (bullets.isNotEmpty() && bullets.last().first >= indent) bullets.removeAt(bullets.lastIndex)
            val owner = bullets.lastOrNull()?.second ?: headingNode
            if (owner != null) {
                owner.note += trimmed
            } else {
                // Text before any heading or list becomes the title when it is all there is to go on.
                ensureRoot().note += trimmed
            }
        }

        fun build(b: B): MindNode = MindNode(
            id = MindIds.next(),
            text = b.text,
            note = b.note.takeIf { it.isNotEmpty() }?.joinToString("\n"),
            children = b.children.map(::build),
        )
        var tree = build(root ?: B(fallbackTitle, 0))
        // A lone top-level bullet with no heading is the root, not a child of a made-up one.
        if (rootHeadingLevel == 0 && tree.children.size == 1 && tree.note == null) tree = tree.children[0]

        if (fold.isNotEmpty() || side.isNotEmpty()) {
            val foldSet = fold.toHashSet()
            fun mark(n: MindNode, path: String, depth: Int): MindNode {
                val keys = HashMap<String, Int>()
                val kids = n.children.map { c ->
                    val seg = segment(c.text, keys)
                    mark(c, "$path/$seg", depth + 1)
                }
                val s = if (depth == 1) when (side[path]?.lowercase()) { "left" -> MindSide.Left; "right" -> MindSide.Right; else -> null } else null
                val f = path in foldSet && kids.isNotEmpty()
                return if (kids == n.children && !f && s == null) n else n.copy(children = kids, folded = f, side = s)
            }
            tree = mark(tree, escape(tree.text), 0)
        }
        return MindMap(tree, extra)
    }

    fun serialize(map: MindMap): String {
        val fold = ArrayList<String>()
        val side = LinkedHashMap<String, String>()
        fun collect(n: MindNode, path: String, depth: Int) {
            if (n.folded && n.children.isNotEmpty()) fold += path
            if (depth == 1 && n.side != null) side[path] = if (n.side == MindSide.Left) "left" else "right"
            val keys = HashMap<String, Int>()
            n.children.forEach { collect(it, "$path/${segment(it.text, keys)}", depth + 1) }
        }
        collect(map.root, escape(map.root.text), 0)

        val sb = StringBuilder()
        sb.append("---\n").append(MARKER).append(": 1\n")
        if (fold.isNotEmpty()) sb.append("fold: ").append(buildJsonArray { fold.forEach { add(JsonPrimitive(it)) } }.toString().spaced()).append('\n')
        if (side.isNotEmpty()) sb.append("side: ").append(buildJsonObject { side.forEach { (k, v) -> put(k, JsonPrimitive(v)) } }.toString().spaced()).append('\n')
        map.extraFrontmatter.forEach { sb.append(it).append('\n') }
        sb.append("---\n")
        sb.append("# ").append(oneLine(map.root.text)).append('\n')
        map.root.note?.let { note -> note.lines().filter { it.isNotBlank() }.forEach { sb.append(it.trim()).append('\n') } }
        fun write(n: MindNode, depth: Int) {
            val pad = "  ".repeat(depth)
            sb.append(pad).append("- ").append(oneLine(n.text)).append('\n')
            n.note?.let { note -> note.lines().filter { it.isNotBlank() }.forEach { sb.append(pad).append("  ").append(noteLine(it.trim())).append('\n') } }
            n.children.forEach { write(it, depth + 1) }
        }
        map.root.children.forEach { write(it, 0) }
        return sb.toString()
    }

    /** `["a","b"]` → `["a", "b"]` and `{"a":"b"}` → `{"a": "b"}`, outside strings only. */
    private fun String.spaced(): String {
        val out = StringBuilder(length + 8)
        var inString = false
        var escaped = false
        for (ch in this) {
            out.append(ch)
            if (inString) {
                if (escaped) escaped = false else if (ch == '\\') escaped = true else if (ch == '"') inString = false
            } else if (ch == '"') {
                inString = true
            } else if (ch == ',' || ch == ':') {
                out.append(' ')
            }
        }
        return out.toString()
    }

    private fun oneLine(text: String): String = text.replace('\n', ' ').replace('\r', ' ').trim()

    /** A note line must not read back as a bullet or a heading. */
    private fun noteLine(line: String): String =
        if (bullet.matches(line) || heading.matches(line)) "\\" + line else line

    private fun escape(text: String): String = oneLine(text).replace("\\", "\\\\").replace("/", "\\/").replace("#", "\\#")

    /** A path segment for a child: its text, with `#2`, `#3` on later siblings of the same text. */
    private fun segment(text: String, seen: MutableMap<String, Int>): String {
        val e = escape(text)
        val n = (seen[e] ?: 0) + 1
        seen[e] = n
        return if (n == 1) e else "$e#$n"
    }

    /** Columns of leading whitespace; a tab counts as four. */
    private fun indentOf(line: String): Int {
        var col = 0
        for (ch in line) {
            when (ch) {
                ' ' -> col++
                '\t' -> col += 4 - (col % 4)
                else -> return col
            }
        }
        return col
    }

    private fun parseFrontmatter(lines: List<String>, fold: MutableList<String>, side: MutableMap<String, String>, extra: MutableList<String>) {
        var i = 0
        while (i < lines.size) {
            val line = lines[i]
            val key = line.substringBefore(':', "").trim()
            val top = line.isNotEmpty() && !line[0].isWhitespace()
            if (!top || key !in setOf(MARKER, "fold", "side")) {
                extra += line
                i++
                continue
            }
            val value = line.substringAfter(':').trim()
            i++
            // Block-style YAML under the key (Obsidian rewrites properties this way).
            val block = ArrayList<String>()
            while (i < lines.size && (lines[i].isBlank() || lines[i][0].isWhitespace() || lines[i].startsWith("- "))) {
                if (lines[i].isNotBlank()) block += lines[i].trim()
                i++
            }
            when (key) {
                "fold" -> {
                    if (value.startsWith("[")) {
                        runCatching { json.parseToJsonElement(value) as? JsonArray }.getOrNull()
                            ?.forEach { e -> (e as? JsonPrimitive)?.content?.let(fold::add) }
                    } else if (value.isNotEmpty()) {
                        fold += unquote(value)
                    }
                    block.forEach { if (it.startsWith("-")) fold += unquote(it.removePrefix("-").trim()) }
                }
                "side" -> {
                    if (value.startsWith("{")) {
                        runCatching { json.parseToJsonElement(value) as? JsonObject }.getOrNull()
                            ?.forEach { (k, v) -> (v as? JsonPrimitive)?.content?.let { side[k] = it } }
                    }
                    block.forEach { entry ->
                        val cut = splitYamlPair(entry) ?: return@forEach
                        side[unquote(cut.first)] = unquote(cut.second)
                    }
                }
            }
        }
    }

    /** `key: value` where the key may be quoted and contain colons. */
    private fun splitYamlPair(entry: String): Pair<String, String>? {
        if (entry.startsWith("\"") || entry.startsWith("'")) {
            val q = entry[0]
            var j = 1
            while (j < entry.length) {
                if (entry[j] == '\\' && q == '"') { j += 2; continue }
                if (entry[j] == q) break
                j++
            }
            if (j >= entry.length) return null
            val rest = entry.substring(j + 1).trim()
            if (!rest.startsWith(":")) return null
            return entry.substring(0, j + 1) to rest.removePrefix(":").trim()
        }
        val at = entry.lastIndexOf(": ")
        if (at <= 0) return null
        return entry.substring(0, at).trim() to entry.substring(at + 2).trim()
    }

    private fun unquote(s: String): String {
        val t = s.trim()
        if (t.length >= 2 && t.first() == '"' && t.last() == '"') {
            return runCatching { (json.parseToJsonElement(t) as JsonPrimitive).content }.getOrDefault(t.substring(1, t.length - 1))
        }
        if (t.length >= 2 && t.first() == '\'' && t.last() == '\'') return t.substring(1, t.length - 1).replace("''", "'")
        return t
    }
}
