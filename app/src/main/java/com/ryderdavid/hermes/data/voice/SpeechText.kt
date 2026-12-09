package com.ryderdavid.hermes.data.voice

/**
 * Turns a markdown reply into text worth hearing: no asterisks, hashes,
 * backticks, table pipes or raw URLs read out letter by letter. Fenced code
 * is replaced by a short spoken marker, since reading code aloud helps nobody.
 */
object SpeechText {
    private val fence = Regex("(?ms)^\\s*(```|~~~)[^\\n]*\\n.*?(?:^\\s*\\1\\s*$|\\z)")
    private val image = Regex("""!\[([^\]]*)]\([^)]*\)""")
    private val link = Regex("""\[([^\]]+)]\([^)]*\)""")
    private val refLink = Regex("""\[([^\]]+)]\[[^\]]*]""")
    private val autoLink = Regex("""<(https?://[^>]+)>""")
    private val bareUrl = Regex("""https?://\S+""")
    private val html = Regex("""</?[A-Za-z][^>]*>""")
    private val heading = Regex("""(?m)^\s{0,3}#{1,6}\s+""")
    private val quote = Regex("""(?m)^\s{0,3}>\s?""")
    private val bullet = Regex("""(?m)^\s*[-*+]\s+(\[[ xX]]\s+)?""")
    private val rule = Regex("""(?m)^\s*([-*_])(\s*\1){2,}\s*$""")
    private val tableSeparator = Regex("""(?m)^\s*\|?\s*:?-{2,}:?\s*(\|\s*:?-{2,}:?\s*)*\|?\s*$""")
    private val strong = Regex("""(\*\*|__)(.+?)\1""")
    private val emphasis = Regex("""(?<![\w*])([*_])(?!\s)(.+?)(?<!\s)\1(?![\w*])""")
    private val strike = Regex("""~~(.+?)~~""")
    private val inlineCode = Regex("""`+([^`]+)`+""")

    fun fromMarkdown(markdown: String): String {
        var s = markdown.replace("\r\n", "\n")
        s = fence.replace(s) { "\nCode block.\n" }
        s = image.replace(s) { it.groupValues[1] }
        s = link.replace(s) { it.groupValues[1] }
        s = refLink.replace(s) { it.groupValues[1] }
        s = autoLink.replace(s) { "link" }
        s = bareUrl.replace(s) { "link" }
        s = html.replace(s, "")
        s = tableSeparator.replace(s, "")
        s = rule.replace(s, "")
        s = heading.replace(s, "")
        s = quote.replace(s, "")
        s = bullet.replace(s, "")
        s = strong.replace(s) { it.groupValues[2] }
        s = strike.replace(s) { it.groupValues[1] }
        s = emphasis.replace(s) { it.groupValues[2] }
        s = inlineCode.replace(s) { it.groupValues[1] }
        // Table rows: cells become a spoken list.
        s = s.lines().joinToString("\n") { line ->
            if (line.count { it == '|' } >= 2) line.trim().trim('|').split('|').joinToString(", ") { it.trim() } else line
        }
        // Each line (a list item, a paragraph) ends in a pause; lines that already
        // end in punctuation keep theirs.
        val lines = s.lines().map { it.replace(Regex("""\s+"""), " ").trim() }.filter { it.isNotEmpty() }
        return buildString {
            lines.forEachIndexed { i, line ->
                append(line)
                if (i < lines.lastIndex) append(if (line.last() in ".!?:;,") " " else ". ")
            }
        }
    }
}
