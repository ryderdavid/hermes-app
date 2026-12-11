package com.ryderdavid.hermes.data.selfbuild

/**
 * The `@Hermes` tag (docs/self-build-protocol.md §1), read exactly as the gateway reads it: a
 * message is a self-build request when, after trimming, it starts with `@Hermes`
 * (case-insensitive) followed by end of text, whitespace, `,` or `:`. A mention anywhere else is
 * ordinary text, and text inside a code fence never counts. The next word may route the request.
 */
data class SelfBuildTag(
    /** The routing hint, if the word after the mention is one. */
    val target: BuildTarget?,
    /** What is asked, without the mention and the hint. */
    val body: String,
    /** Where the mention sits in the original text, for tinting it in the field. */
    val mentionStart: Int,
    val mentionEnd: Int,
    /** Where the hint word (with its trailing `:` or `,`) sits in the original text; -1 when there is none. */
    val hintStart: Int = -1,
    val hintEnd: Int = -1,
) {
    companion object {
        const val MENTION = "@Hermes"
        private val APP_WORDS = setOf("app", "android", "compose")
        private val GATEWAY_WORDS = setOf("gateway", "server", "agent", "dashboard")

        fun parse(text: String): SelfBuildTag? {
            val start = text.indexOfFirst { !it.isWhitespace() }
            if (start < 0) return null
            // A message that opens with a code fence is code, whatever the fence holds.
            if (text.startsWith("```", start) || text.startsWith("~~~", start)) return null
            if (!text.regionMatches(start, MENTION, 0, MENTION.length, ignoreCase = true)) return null
            val end = start + MENTION.length
            if (end < text.length) {
                val next = text[end]
                if (!(next.isWhitespace() || next == ',' || next == ':')) return null
            }
            // The hint: the next word, after the mention's own separator.
            var i = end
            if (i < text.length && (text[i] == ',' || text[i] == ':')) i++
            while (i < text.length && text[i].isWhitespace()) i++
            var j = i
            while (j < text.length && (text[j].isLetterOrDigit() || text[j] == '_')) j++
            val word = text.substring(i, j).lowercase()
            val wordEnds = j >= text.length || text[j].isWhitespace() || text[j] == ':' || text[j] == ','
            val target = when {
                !wordEnds -> null
                word in APP_WORDS -> BuildTarget.App
                word in GATEWAY_WORDS -> BuildTarget.Gateway
                else -> null
            }
            if (target == null) return SelfBuildTag(null, text.substring(i).trim(), start, end)
            var k = j
            if (k < text.length && (text[k] == ':' || text[k] == ',')) k++
            return SelfBuildTag(target, text.substring(k).trim(), start, end, i, k)
        }

        fun isTag(text: String): Boolean = parse(text) != null

        /** [text] with its routing hint set to [target], or removed when null. No-op on untagged text. */
        fun withTarget(text: String, target: BuildTarget?): String {
            val tag = parse(text) ?: return text
            val head = text.substring(0, tag.mentionEnd)
            val rest = (if (tag.hintStart >= 0) text.substring(tag.hintEnd) else text.substring(tag.mentionEnd).trimStart(',', ':'))
                .trimStart(' ', '\t')
            return if (target == null) "$head $rest" else "$head ${target.wire}: $rest"
        }

        /**
         * What the field should hold once [text] is a mention being typed: `@`, `@h` … `@hermes`
         * and nothing else. Null when the text is not the start of a mention.
         */
        fun isPartialMention(text: String): Boolean {
            if (text.isEmpty() || text.length > MENTION.length || text[0] != '@') return false
            return MENTION.regionMatches(0, text, 0, text.length, ignoreCase = true)
        }

        /** `@her` + space or Enter completes to `@Hermes `; null when [text] is not that. */
        fun completeOnSeparator(text: String): String? {
            if (text.length < 3) return null // "@h" + separator at the least
            val last = text.last()
            if (last != ' ' && last != '\n') return null
            val typed = text.dropLast(1)
            return if (typed.length >= 2 && isPartialMention(typed)) "$MENTION " else null
        }
    }
}

/**
 * Transcript rows the gateway writes for clients that know nothing of self-build (§1). When this
 * app shows a run's chip they would say the same thing twice, so a row is hidden only when it
 * begins with one of these prefixes and names the bead of a run whose chip is on screen.
 */
object SelfBuildAck {
    /** Row openings, each followed by the bead id: `Filed hermes-agent-123 (app). I'll tell you when…`. */
    val PREFIXES = listOf("Filed ", "Dev build ready for ", "Improvement failed for ", "Promoted ")

    fun isAckFor(text: String, beadIds: Set<String>): Boolean {
        val t = text.trimStart()
        val prefix = PREFIXES.firstOrNull { t.startsWith(it) } ?: return false
        val word = t.substring(prefix.length).takeWhile { !it.isWhitespace() }.trimEnd('.', ',', ':', ';')
        return word.isNotEmpty() && word in beadIds
    }
}

/** A tagged draft that quotes a message: what "Report to Hermes…" puts in the composer. */
object SelfBuildQuote {
    const val MAX = 200
    /** Where the cursor goes: right after the mention, ready for what is wrong. */
    val CURSOR = SelfBuildTag.MENTION.length + 1

    fun draft(message: String): String {
        val flat = message.trim().replace(Regex("\\s+"), " ")
        val quote = if (flat.length > MAX) flat.take(MAX).trimEnd() + "…" else flat
        return SelfBuildTag.MENTION + " \n> " + quote
    }
}
