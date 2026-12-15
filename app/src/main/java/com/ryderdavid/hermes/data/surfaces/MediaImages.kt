package com.ryderdavid.hermes.data.surfaces

/** One picture a reply names with `MEDIA:`: a file on the host, or an http(s) URL when [remote]. */
data class MediaImage(val source: String, val remote: Boolean) {
    val fileName: String
        get() = source.substringBefore('?').substringBefore('#').trimEnd('/').substringAfterLast('/').substringAfterLast('\\')
}

/**
 * `MEDIA:` image attachments in an assistant reply: the pictures the agent
 * made or found (stock Hermes's attachment tag, which other platforms send
 * as attachments). Host files are fetched through the gateway's own
 * `/api/fs/download`; URLs load directly. A mention that is not a path or
 * URL stays prose.
 */
object MediaImages {
    private const val EXT = "(?:png|jpe?g|gif|webp|bmp|heic|heif)"
    private val extension = Regex("\\.$EXT$", RegexOption.IGNORE_CASE)
    private val pattern = Regex(
        "MEDIA:\\s*(?:`([^`\\n]+)`|\"([^\"\\n]+)\"|'([^'\\n]+)'|" +
            "((?:https?://|~/|/|[A-Za-z]:[/\\\\])\\S+?\\.$EXT(?:\\?[^\\s`\"')\\]}]*)?))" +
            "(?=[\\s`\"'*_,;:)\\]}]|[.!?](?:\\s|$)|MEDIA:|$)",
        RegexOption.IGNORE_CASE,
    )

    private fun imageOf(m: MatchResult): MediaImage? {
        val raw = m.groupValues.drop(1).firstOrNull { it.isNotEmpty() }?.trim()?.trimEnd('.', ',', ';', ':', '!', '?') ?: return null
        val remote = raw.startsWith("http://", true) || raw.startsWith("https://", true)
        val bare = raw.substringBefore('?').substringBefore('#')
        if (!extension.containsMatchIn(bare)) return null
        if (!remote && !raw.contains('/') && !raw.contains('\\')) return null
        return MediaImage(raw, remote)
    }

    /** The images named by `MEDIA:` tags in [text], in order, without repeats. */
    fun images(text: String): List<MediaImage> {
        if (!text.contains("MEDIA:", ignoreCase = true)) return emptyList()
        return pattern.findAll(text).mapNotNull(::imageOf).distinct().toList()
    }

    /** [text] without the image tags that are shown as pictures; a line that held only a tag goes. */
    fun prose(text: String): String {
        if (images(text).isEmpty()) return text
        return text.lines().mapNotNull { line ->
            val out = pattern.replace(line) { m -> if (imageOf(m) != null) "" else m.value }
            out.takeUnless { it.isBlank() && line.isNotBlank() }?.trimEnd()
        }.joinToString("\n").trim()
    }
}
