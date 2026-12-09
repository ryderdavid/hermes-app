package com.ryderdavid.hermes.data.surfaces

/**
 * `MEDIA:/path.html` deliverables in an assistant reply: the HTML files the
 * agent wrote for the owner to look at (Flutter `media_tags.dart`, limited
 * to HTML). A mention of anything that is not a path stays prose.
 */
object HtmlArtifacts {
    private val pattern = Regex(
        "MEDIA:\\s*(?:`([^`\\n]+)`|\"([^\"\\n]+)\"|'([^'\\n]+)'|((?:~/|/|[A-Za-z]:[/\\\\])\\S+?\\.html?))(?=[\\s`\"'*_,;:)\\]}]|MEDIA:|$)",
        RegexOption.IGNORE_CASE,
    )

    /** The HTML paths named by `MEDIA:` tags in [text], in order, without repeats. */
    fun paths(text: String): List<String> {
        if (!text.contains("MEDIA:", ignoreCase = true)) return emptyList()
        return pattern.findAll(text).mapNotNull { m ->
            val raw = m.groupValues.drop(1).firstOrNull { it.isNotEmpty() }?.trim()?.trimEnd('.', ',', ';', ':', '!', '?') ?: return@mapNotNull null
            raw.takeIf { (it.endsWith(".html", true) || it.endsWith(".htm", true)) && (it.contains('/') || it.contains('\\')) }
        }.distinct().toList()
    }

    /**
     * [text] without the `MEDIA:` tags that became cards, so the reply does
     * not repeat the path above its own card (Flutter `_proseOf`).
     */
    fun prose(text: String): String {
        if (!text.contains("MEDIA:", ignoreCase = true)) return text
        val kept = paths(text).toSet()
        if (kept.isEmpty()) return text
        // Line by line: a line that held only a tag goes, rather than leaving a gap.
        return text.lines().mapNotNull { line ->
            val out = pattern.replace(line) { m ->
                val raw = m.groupValues.drop(1).firstOrNull { it.isNotEmpty() }?.trim()?.trimEnd('.', ',', ';', ':', '!', '?')
                if (raw in kept) "" else m.value
            }
            out.takeUnless { it.isBlank() && line.isNotBlank() }?.trimEnd()
        }.joinToString("\n").trim()
    }

    fun fileName(path: String): String = path.substringAfterLast('/').substringAfterLast('\\')
}
