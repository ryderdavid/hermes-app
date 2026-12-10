package com.ryderdavid.hermes.data.mindmap

/** A node the assistant proposes. Nothing is added to a map until the person accepts it. */
data class Suggestion(val text: String, val note: String? = null)

/**
 * The assistant's part in mind mapping. The screens hide every AI control while
 * [available] is false.
 */
interface MindMapAssist {
    val available: Boolean

    /**
     * Ideas for new children of one node. [root] is the map's title, [path] the texts from
     * the root down to the node (inclusive), [siblings] the node's siblings and [children]
     * the children it already has, so suggestions do not repeat them.
     */
    suspend fun expand(root: String, path: List<String>, siblings: List<String>, children: List<String>): List<Suggestion>

    /** A map drawn from a chat: its title and its Markdown ([MindMapMarkdown]); null when none could be made. */
    suspend fun fromChat(sessionId: String): Pair<String, String>?
}

/** No assistant: nothing is suggested and the AI controls stay hidden. */
object NoMindMapAssist : MindMapAssist {
    override val available: Boolean = false
    override suspend fun expand(root: String, path: List<String>, siblings: List<String>, children: List<String>): List<Suggestion> = emptyList()
    override suspend fun fromChat(sessionId: String): Pair<String, String>? = null
}
