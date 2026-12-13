package com.ryderdavid.hermes.data.pluginui

/**
 * What the stock Hermes extensions leave in an assistant reply for a client to draw (see
 * openspec/changes/app-on-stock-hermes/notes/extensions.md):
 *
 * - hermes-rich-ui writes `::richui{id="ru-…"}` on its own line;
 * - atlas-intelligent-ui writes `::atlas{id="canvas-…" rev="N"}`, usually on its own paragraph;
 * - mock-review writes the board's link, `http(s)://host:port[/prefix]/r/<review id>`.
 *
 * The directive grammar follows upstream Hermes Desktop (`transcript-directives.ts`): a name of
 * lowercase letters, digits and dashes, attributes `key="value"` or `key='value'`. Markers inside
 * fenced code blocks are text. Pure Kotlin.
 */
sealed interface TranscriptSegment {
    data class Text(val text: String) : TranscriptSegment

    /** A rich-ui card; [raw] is the marker as written, shown as plain text when the plugin is absent. */
    data class RichUi(val cardId: String, val raw: String) : TranscriptSegment

    /** An Atlas canvas at revision [revision] (null when the marker gave none). */
    data class Atlas(val canvasId: String, val revision: Int?, val raw: String) : TranscriptSegment
}

/** A mock-review board link: [base] is everything before `/r/`, the board server's own origin and prefix. */
data class MockReviewLink(val url: String, val base: String, val reviewId: String) {
    /** The live board page. */
    val boardUrl: String get() = "$base/r/$reviewId/"
}

object TranscriptMarkers {
    private val directive = Regex("""::([a-z][a-z0-9-]{0,63})\{([^{}\n]{0,1024})\}""")
    private val attribute = Regex("""([a-zA-Z][\w-]{0,63})=(?:"([^"]*)"|'([^']*)')""")
    private val ident = Regex("""^[A-Za-z0-9_.:-]{1,128}$""")
    private val fence = Regex("""^\s{0,3}(```|~~~)""")

    /** The review id grammar of mock-review (`store.ID_RE`). */
    private val reviewId = "[a-z0-9](?:[a-z0-9-]{0,62}[a-z0-9])?"
    private val boardLink = Regex("""(https?://[A-Za-z0-9.\-]+(?::\d{1,5})?|https?://\[[0-9A-Fa-f:.]+](?::\d{1,5})?)((?:/[A-Za-z0-9._~%-]+)*?)/r/($reviewId)(?=[/?#\s)\]>"'`*_,;:!]|$)/?""")

    /** Quick check before any parsing: whether [text] could hold a marker at all. */
    fun mayHaveMarkers(text: String): Boolean = text.contains("::richui{") || text.contains("::atlas{")

    /** The attributes of one directive's `{…}` body. */
    fun attributes(body: String): Map<String, String> =
        attribute.findAll(body).associate { m -> m.groupValues[1].lowercase() to (m.groups[2]?.value ?: m.groups[3]?.value ?: "") }

    /**
     * [text] cut into prose and the cards its markers name, in order. A line that held only a
     * marker leaves no blank line behind. Unknown directives and markers without a valid id stay
     * prose. Adjacent prose is joined.
     */
    fun segments(text: String): List<TranscriptSegment> {
        if (!mayHaveMarkers(text)) return listOf(TranscriptSegment.Text(text))
        val out = mutableListOf<TranscriptSegment>()
        val prose = StringBuilder()
        fun flush() {
            val t = prose.toString().trim('\n')
            if (t.isNotBlank()) out += TranscriptSegment.Text(t)
            prose.setLength(0)
        }
        var inFence = false
        for (line in text.split('\n')) {
            if (fence.containsMatchIn(line)) {
                inFence = !inFence
                prose.append(line).append('\n')
                continue
            }
            if (inFence) {
                prose.append(line).append('\n')
                continue
            }
            var cursor = 0
            var found = false
            for (m in directive.findAll(line)) {
                val segment = toSegment(m.groupValues[1], m.groupValues[2], m.value) ?: continue
                found = true
                val before = line.substring(cursor, m.range.first)
                if (before.isNotBlank()) prose.append(before.trimEnd())
                flush()
                out += segment
                cursor = m.range.last + 1
            }
            val rest = line.substring(cursor)
            if (!found) prose.append(line).append('\n')
            else if (rest.isNotBlank()) prose.append(rest.trimStart()).append('\n')
        }
        flush()
        return out.ifEmpty { listOf(TranscriptSegment.Text("")) }
    }

    private fun toSegment(name: String, body: String, raw: String): TranscriptSegment? {
        val attrs = attributes(body)
        val id = attrs["id"]?.takeIf { ident.matches(it) } ?: return null
        return when (name) {
            "richui" -> TranscriptSegment.RichUi(id, raw)
            "atlas" -> TranscriptSegment.Atlas(id, attrs["rev"]?.toIntOrNull()?.takeIf { it >= 1 }, raw)
            else -> null
        }
    }

    /** [text] with every marker line removed: for a reply still streaming, and for notification text. */
    fun withoutMarkers(text: String): String {
        // A marker still being written ("::richui{id=\"ab") would flash as text: drop a last line that starts one.
        val lastLine = text.substringAfterLast('\n')
        val trimmed = if (PARTIAL.matches(lastLine.trim())) text.dropLast(lastLine.length).trimEnd() else text
        if (!mayHaveMarkers(trimmed)) return trimmed
        return segments(trimmed).filterIsInstance<TranscriptSegment.Text>().joinToString("\n\n") { it.text }
    }

    private val PARTIAL = Regex("^::(r|ri|ric|rich|richu|richui|a|at|atl|atla|atlas)(\\{[^}]*)?$")

    /** The mock-review board links in [text], in order, one per review id. */
    fun mockReviewLinks(text: String): List<MockReviewLink> {
        if (!text.contains("/r/")) return emptyList()
        return boardLink.findAll(text).map { m ->
            val base = m.groupValues[1] + m.groupValues[2]
            MockReviewLink(m.value.trimEnd('/'), base, m.groupValues[3])
        }.distinctBy { it.reviewId }.toList()
    }
}
