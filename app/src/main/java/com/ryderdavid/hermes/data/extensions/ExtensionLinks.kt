package com.ryderdavid.hermes.data.extensions

import java.net.URLDecoder
import java.net.URLEncoder

/** A link rule ready to apply: its pattern compiled with the pack's variables filled in. */
class CompiledLinkRule(val extensionId: String, val rule: ExtensionManifest.LinkRule, val regex: Regex, val variables: Map<String, String>)

/** Link scheme for "put this prompt in the chat box"; the chat's link handler unpacks it. */
const val PROMPT_LINK_SCHEME = "hermes-prompt:"

fun promptLink(prompt: String): String = PROMPT_LINK_SCHEME + URLEncoder.encode(prompt, "UTF-8").replace("+", "%20")

/** The prompt inside a [promptLink], or null for any other address. */
fun promptFromLink(uri: String): String? =
    if (uri.startsWith(PROMPT_LINK_SCHEME)) runCatching { URLDecoder.decode(uri.removePrefix(PROMPT_LINK_SCHEME), "UTF-8") }.getOrNull() else null

/** Compiles the rules of the enabled packs; a rule whose pattern does not compile is left out. */
fun compileLinkRules(enabled: List<Pair<Extension, Map<String, String>>>): List<CompiledLinkRule> =
    enabled.flatMap { (ext, vars) ->
        ext.manifest.links.mapNotNull { rule ->
            val pattern = renderTemplate(rule.pattern, vars)
            runCatching { Regex(pattern) }.getOrNull()?.let { CompiledLinkRule(ext.id, rule, it, vars) }
        }
    }

/** Replies longer than this are shown as written: a pathological pattern must not stall a long reply. */
private const val MAX_LINKIFY_CHARS = 24_000

/**
 * Markdown [text] with each rule's matches turned into Markdown links. Fenced code, inline
 * code and existing links are left alone, and one stretch of text is claimed by the first
 * rule that matches it.
 */
fun linkify(text: String, rules: List<CompiledLinkRule>): String {
    if (rules.isEmpty() || text.length > MAX_LINKIFY_CHARS) return text
    val out = StringBuilder(text.length + 64)
    var i = 0
    val plain = StringBuilder()
    fun flush() {
        if (plain.isNotEmpty()) {
            out.append(linkifyPlain(plain.toString(), rules)); plain.setLength(0)
        }
    }
    while (i < text.length) {
        val c = text[i]
        val lineStart = i == 0 || text[i - 1] == '\n'
        when {
            // A fenced block: copy through the closing fence.
            lineStart && (text.startsWith("```", i) || text.startsWith("~~~", i)) -> {
                flush()
                val fence = text.substring(i, i + 3)
                val close = text.indexOf("\n$fence", i + 3)
                val end = if (close < 0) text.length else (text.indexOf('\n', close + 1).takeIf { it >= 0 } ?: text.length)
                out.append(text, i, end); i = end
            }
            // Inline code: copy through the matching run of backticks.
            c == '`' -> {
                flush()
                var ticks = 0
                while (i + ticks < text.length && text[i + ticks] == '`') ticks++
                val close = text.indexOf("`".repeat(ticks), i + ticks)
                val end = if (close < 0) text.length else close + ticks
                out.append(text, i, end); i = end
            }
            // An existing Markdown link or image: copy "[label](target)" whole.
            c == '[' && text.getOrNull(i + 1) != '[' -> {
                val closeLabel = text.indexOf(']', i + 1)
                val isLink = closeLabel > 0 && text.getOrNull(closeLabel + 1) == '(' && !text.substring(i, closeLabel).contains('\n')
                val closeTarget = if (isLink) text.indexOf(')', closeLabel + 2) else -1
                if (closeTarget > 0) {
                    flush(); out.append(text, i, closeTarget + 1); i = closeTarget + 1
                } else {
                    plain.append(c); i++
                }
            }
            else -> { plain.append(c); i++ }
        }
    }
    flush()
    return out.toString()
}

private fun linkifyPlain(text: String, rules: List<CompiledLinkRule>): String {
    data class Hit(val range: IntRange, val replacement: String)
    val hits = ArrayList<Hit>()
    for (rule in rules) {
        for (m in rule.regex.findAll(text)) {
            if (m.value.isEmpty() || hits.any { it.range.first <= m.range.last && m.range.first <= it.range.last }) continue
            // A bare URL already links itself; a match inside one would break it.
            if (insideUrl(text, m.range.first)) continue
            val groups = m.groupValues.mapIndexed { index, value -> index.toString() to value }.toMap() + rule.variables
            val target = rule.rule.url?.let { renderUrl(it, groups) }
                ?: promptLink(renderTemplate(rule.rule.prompt.orEmpty(), groups))
            val words = rule.rule.text.firstNotNullOfOrNull { t -> renderTemplate(t, groups).trim().takeIf { it.isNotEmpty() } } ?: m.value
            val label = words.replace("\\", "\\\\").replace("[", "\\[").replace("]", "\\]").replace("\n", " ")
            hits += Hit(m.range, "[$label](${target.replace(")", "%29").replace(" ", "%20")})")
            if (hits.size >= 200) break
        }
    }
    if (hits.isEmpty()) return text
    val sb = StringBuilder(text.length + hits.size * 32)
    var at = 0
    for (hit in hits.sortedBy { it.range.first }) {
        sb.append(text, at, hit.range.first).append(hit.replacement); at = hit.range.last + 1
    }
    return sb.append(text, at, text.length).toString()
}

private fun insideUrl(text: String, index: Int): Boolean {
    val start = text.lastIndexOfAny(charArrayOf(' ', '\n', '\t', '(', '<'), index - 1) + 1
    val word = text.substring(start, index)
    return "://" in word
}
