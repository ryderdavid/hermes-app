package com.ryderdavid.hermes.data.chat

import com.ryderdavid.hermes.core.model.Session

/** What the branch map needs to know about a chat the server lists. Times are epoch seconds. */
data class BranchChat(
    val id: String,
    val title: String?,
    val lastActive: Double? = null,
    val running: Boolean = false,
    val messageCount: Int = 0,
)

fun Session.toBranchChat(nowSeconds: Double = System.currentTimeMillis() / 1000.0) =
    BranchChat(id, displayTitle, sortTime.takeIf { it > 0 }, isActive(nowSeconds), messageCount)

/** One piece of rail in a row. Lanes count from 0 (the trunk) to the right. */
enum class RailKind {
    /** A lane passing straight through the row, top to bottom. */
    Through,
    /** The row's own lane from the top edge down to its node. */
    Above,
    /** The row's own lane from its node down to the bottom edge. */
    Below,
    /** A branch leaving: from [BranchRail.lane] at the top edge, curving into the node on [BranchRail.toLane]. */
    Fork,
    /** A branch rejoining: from [BranchRail.lane] curving into [BranchRail.toLane] at the bottom edge. */
    Merge,
}

data class BranchRail(
    val kind: RailKind,
    val lane: Int,
    val toLane: Int = lane,
    /** For [RailKind.Merge]: the curve starts at the row's node; otherwise the lane first runs down from the top edge. */
    val fromNode: Boolean = false,
    /** The rail belongs to the chat that is open, so it wears the accent colour. */
    val current: Boolean = false,
    /** For [RailKind.Fork]: the lane the branch leaves belongs to the open chat. */
    val parentCurrent: Boolean = false,
)

enum class BranchRowKind { Chat, Stub }

/**
 * One row of the map: a chat, or a "+n" stub standing for the branches nested deeper than
 * the lanes can show. For a stub, [sessionId] is the chat whose nested branches are hidden
 * and [hiddenCount] says how many.
 */
data class BranchRow(
    val kind: BranchRowKind,
    val sessionId: String,
    val title: String,
    /** The link that made this chat; null for the root. */
    val link: BranchLink?,
    val parentTitle: String?,
    val lane: Int,
    val parentLane: Int?,
    /** Generations below the root. More than [lane] when the row sits in an expanded stub. */
    val depth: Int,
    val rails: List<BranchRail>,
    val isCurrent: Boolean = false,
    val auto: Boolean = false,
    val running: Boolean = false,
    /** The chat is no longer on the server. */
    val missing: Boolean = false,
    val lastActive: Double? = null,
    val messageCount: Int = 0,
    val hiddenCount: Int = 0,
) {
    val key: String get() = if (kind == BranchRowKind.Stub) "stub:$sessionId" else sessionId
    val mergedBackAt: Long? get() = link?.mergedBackAt
    /** What the branch is about: its summary, else what started it, else where it left. */
    val about: String? get() = link?.let { l -> listOf(l.summary, l.trigger, l.excerpt).firstOrNull { !it.isNullOrBlank() }?.trim() }
}

data class BranchGraph(
    val rows: List<BranchRow>,
    /** Lanes the rows use (1..maxLanes); 0 when there are no rows. */
    val laneCount: Int,
    /** Every chat in the family, hidden ones included. */
    val chatCount: Int,
    val runningCount: Int,
    /** The row of the open chat, or -1. */
    val currentIndex: Int,
) {
    /** A chat with no parent and no branches has no map to draw. */
    val isEmpty: Boolean get() = rows.isEmpty()

    companion object {
        val Empty = BranchGraph(emptyList(), 0, 0, 0, -1)
    }
}

const val BRANCH_MAP_MAX_LANES = 3

/**
 * The family tree that contains [sessionId], laid out as a vertical rail. The walk goes up
 * to the oldest ancestor, then down through every descendant. Rows are depth-first: the
 * root, then each branch in the order it was made, each followed by its own branches. A
 * branch takes the first free lane to the right of its parent and gives it back after its
 * last descendant. Branches that would need a lane past [maxLanes] hide behind a stub row,
 * unless their owner is in [expanded] or the open chat is among them.
 *
 * [chats] is what the server lists; a chat in a link but not in [chats] is marked missing
 * when [chatsComplete] is true (leave it false while the list is only partly loaded).
 * Bad data cannot hang this: a chat is visited once, so a cycle is cut where it closes.
 */
fun buildBranchGraph(
    links: List<BranchLink>,
    connectionId: String,
    sessionId: String?,
    chats: List<BranchChat>,
    expanded: Set<String> = emptySet(),
    maxLanes: Int = BRANCH_MAP_MAX_LANES,
    chatsComplete: Boolean = true,
): BranchGraph {
    if (sessionId == null) return BranchGraph.Empty
    val lanes = maxLanes.coerceAtLeast(1)
    val mine = links.filter { it.connectionId == connectionId && it.childId != it.parentId }
    // A chat has one origin; if bad data gives it several, the newest wins.
    val parentLink = HashMap<String, BranchLink>()
    for (l in mine.sortedBy { it.createdAt }) parentLink[l.childId] = l

    var rootId: String = sessionId
    val seenUp = hashSetOf(rootId)
    while (true) {
        val up = parentLink[rootId]?.parentId ?: break
        if (!seenUp.add(up)) break
        rootId = up
    }

    // The tree below the root. A chat already placed is not placed again (cycles, duplicates).
    val childLinks = parentLink.values.groupBy { it.parentId }
    val placed = hashSetOf(rootId)
    val kids = HashMap<String, List<BranchLink>>()
    val queue = ArrayDeque(listOf(rootId))
    while (queue.isNotEmpty()) {
        val id = queue.removeFirst()
        val own = childLinks[id].orEmpty().sortedWith(compareBy({ it.createdAt }, { it.childId })).filter { placed.add(it.childId) }
        if (own.isNotEmpty()) kids[id] = own
        own.forEach { queue.addLast(it.childId) }
    }
    if (placed.size == 1) return BranchGraph.Empty

    val known = chats.associateBy { it.id }
    val parentTitles = HashMap<String, String>()
    for (l in mine) l.parentTitle?.takeIf { it.isNotBlank() }?.let { parentTitles[l.parentId] = it }
    fun titleOf(id: String): String =
        known[id]?.title?.takeIf { it.isNotBlank() }
            ?: parentLink[id]?.childTitle?.takeIf { it.isNotBlank() }
            ?: parentTitles[id]
            ?: "Untitled chat"

    val subtreeSize = HashMap<String, Int>()
    fun measure(id: String): Int {
        // Iterative post-order: families are small, but depth is whatever the data says.
        val stack = ArrayDeque<Pair<String, Boolean>>().apply { addLast(id to false) }
        while (stack.isNotEmpty()) {
            val (n, done) = stack.removeLast()
            if (done) subtreeSize[n] = kids[n].orEmpty().sumOf { 1 + (subtreeSize[it.childId] ?: 0) }
            else { stack.addLast(n to true); kids[n].orEmpty().forEach { stack.addLast(it.childId to false) } }
        }
        return subtreeSize[id] ?: 0
    }
    measure(rootId)

    // The open chat's ancestors: a stub that would hide the open chat is opened for it.
    val currentPath = HashSet<String>().apply {
        var at: String? = sessionId
        while (at != null && add(at)) at = parentLink[at]?.parentId
    }

    class Node(val id: String, val link: BranchLink?, val parent: Node?, val lane: Int, val depth: Int, val stubOf: Node? = null) {
        var row = -1
        var lastChildRow = -1
        /** The last row of this chat's part of the map. */
        var lastRow = -1
        val merged get() = link?.mergedBackAt != null && parent != null && parent.lane != lane
    }

    val nodes = ArrayList<Node>()
    val occupied = HashSet<Int>()

    // Depth-first, without recursion. A frame is a node plus how many of its children are placed.
    class Frame(val node: Node, val children: List<BranchLink>, val ownsLane: Boolean, val unfolded: Boolean, var next: Int = 0)

    fun open(node: Node, ownsLane: Boolean, unfolded: Boolean = false): Frame {
        node.row = nodes.size
        node.lastRow = node.row
        nodes += node
        if (ownsLane) occupied += node.lane
        return Frame(node, kids[node.id].orEmpty(), ownsLane, unfolded)
    }

    val stack = ArrayDeque<Frame>()
    stack.addLast(open(Node(rootId, null, null, 0, 0), ownsLane = true))
    while (stack.isNotEmpty()) {
        val frame = stack.last()
        val parent = frame.node
        if (frame.next >= frame.children.size) {
            stack.removeLast()
            if (frame.ownsLane) occupied -= parent.lane
            stack.lastOrNull()?.node?.let { it.lastRow = maxOf(it.lastRow, parent.lastRow) }
            continue
        }
        val free = generateSequence(parent.lane + 1) { it + 1 }.first { it !in occupied }
        val holdsCurrent = sessionId != parent.id && parent.id in currentPath
        if (free >= lanes && !frame.unfolded && parent.id !in expanded && !holdsCurrent) {
            // Everything below this chat needs a lane that is not there: one stub stands for it.
            frame.next = frame.children.size
            val stub = Node(parent.id, null, parent, parent.lane, parent.depth + 1, stubOf = parent)
            stub.row = nodes.size
            stub.lastRow = stub.row
            nodes += stub
            parent.lastChildRow = stub.row
            parent.lastRow = stub.row
            continue
        }
        val link = frame.children[frame.next++]
        // Past the last lane an opened stub's chats line up on that lane, one under the other.
        val lane = minOf(free, lanes - 1)
        val child = Node(link.childId, link, parent, lane, parent.depth + 1)
        parent.lastChildRow = nodes.size
        stack.addLast(open(child, ownsLane = lane != parent.lane, unfolded = frame.unfolded || free >= lanes))
    }

    // Which rails cross which rows.
    val rails = List(nodes.size) { ArrayList<BranchRail>() }
    for (n in nodes) {
        if (n.stubOf != null) continue
        val mine2 = n.id == sessionId
        // The lane lives until its last branch leaves, its last merged branch returns, or it merges itself.
        val children = nodes.filter { it.parent === n && it.stubOf == null }
        val returns = children.filter { it.merged }.maxOfOrNull { it.lastRow } ?: -1
        val mergeRow = if (n.merged) n.lastRow else -1
        val end = maxOf(n.lastChildRow, returns, mergeRow)
        val p = n.parent
        if (p != null && p.lane != n.lane) rails[n.row] += BranchRail(RailKind.Fork, p.lane, n.lane, current = mine2, parentCurrent = p.id == sessionId)
        if (end > n.row) rails[n.row] += BranchRail(RailKind.Below, n.lane, current = mine2)
        if (mergeRow == n.row && p != null) rails[n.row] += BranchRail(RailKind.Merge, n.lane, p.lane, fromNode = true, current = mine2)
        for (j in n.row + 1..end) {
            val other = nodes[j]
            val sameLane = other.lane == n.lane
            when {
                j == mergeRow && p != null -> rails[j] += BranchRail(RailKind.Merge, n.lane, p.lane, current = mine2)
                // A row on this same lane (an opened stub's chain, or the stub itself) takes the rail into its node.
                sameLane -> {
                    rails[j] += BranchRail(RailKind.Above, n.lane, current = mine2)
                    if (j < end) rails[j] += BranchRail(RailKind.Below, n.lane, current = mine2)
                }
                // The last branch's curve uses up the lane, unless a merge still has to land on it.
                j == end && j == n.lastChildRow && returns < j && other.parent === n -> Unit
                else -> rails[j] += BranchRail(RailKind.Through, n.lane, current = mine2)
            }
        }
    }

    val rows = nodes.mapIndexed { i, n ->
        val chat = known[n.id]
        val distinct = rails[i].distinct()
        if (n.stubOf != null) {
            BranchRow(
                kind = BranchRowKind.Stub, sessionId = n.id, title = titleOf(n.id), link = null, parentTitle = titleOf(n.id),
                lane = n.lane, parentLane = n.lane, depth = n.depth, rails = distinct, hiddenCount = subtreeSize[n.id] ?: 0,
            )
        } else {
            BranchRow(
                kind = BranchRowKind.Chat, sessionId = n.id, title = titleOf(n.id), link = n.link,
                parentTitle = n.parent?.let { titleOf(it.id) }, lane = n.lane, parentLane = n.parent?.lane, depth = n.depth,
                rails = distinct, isCurrent = n.id == sessionId, auto = n.link?.auto == true, running = chat?.running == true,
                missing = chatsComplete && chat == null, lastActive = chat?.lastActive, messageCount = chat?.messageCount ?: 0,
            )
        }
    }
    return BranchGraph(
        rows = rows,
        laneCount = (rows.maxOfOrNull { it.lane } ?: 0) + 1,
        chatCount = placed.size,
        runningCount = placed.count { known[it]?.running == true },
        currentIndex = rows.indexOfFirst { it.isCurrent },
    )
}

/** How many other chats share a family with [sessionId]: the count for the header's branch-map button. */
fun branchFamilyCount(links: List<BranchLink>, connectionId: String, sessionId: String?): Int =
    (buildBranchGraph(links, connectionId, sessionId, emptyList(), chatsComplete = false).chatCount - 1).coerceAtLeast(0)
