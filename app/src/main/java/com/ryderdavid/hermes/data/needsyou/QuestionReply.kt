package com.ryderdavid.hermes.data.needsyou

/**
 * "Does this finished reply end with a question?" (spec chat-needs-you). The same rule as the
 * needs-you plugin's `detect()`; both are tested against `needs_you_question_cases.json`, so
 * change them together. Returns the question (the last sentence, markdown stripped, at most
 * [MAX] characters) or null.
 */
object QuestionReply {
    const val MAX = 200
    private val FENCE = Regex("```.*?(```|\\z)", RegexOption.DOT_MATCHES_ALL)
    private val SENTENCE_END = Regex("(?<=[.!?。！？])\\s+")
    private val LEAD = Regex("^(?:#{1,6}\\s+|[-*+]\\s+|\\d+[.)]\\s+|>\\s*)+")
    private const val TRAILING = " \t\r\n*_`)]\"'”’»"
    private const val WRAP = "*_`\"'“”‘’«»"

    fun detect(text: String?): String? {
        if (text == null) return null
        val body = FENCE.replace(text, "\n").trim()
        if (body.isEmpty()) return null
        val tail = body.trimEnd { it in TRAILING }
        if (!(tail.endsWith("?") || tail.endsWith("？"))) return null
        val lastLine = body.lines().last { it.isNotBlank() }.trim()
        var sentence = SENTENCE_END.split(lastLine).last { it.isNotBlank() }.trim()
        sentence = LEAD.replace(sentence, "").trim()
        while (sentence.length > 1 && sentence.first() in WRAP && sentence.last() in WRAP) {
            sentence = sentence.substring(1, sentence.length - 1).trim()
        }
        if (sentence.isNotEmpty() && sentence.last() in WRAP) sentence = sentence.trim { it in WRAP }.trim()
        if (sentence.length > MAX) sentence = sentence.take(MAX - 1) + "…"
        return sentence.ifEmpty { null }
    }
}
