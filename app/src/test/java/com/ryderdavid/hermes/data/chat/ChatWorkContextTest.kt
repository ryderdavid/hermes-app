package com.ryderdavid.hermes.data.chat

import com.ryderdavid.hermes.core.model.ToolActivity
import com.ryderdavid.hermes.core.model.ToolState
import com.ryderdavid.hermes.data.usage.ProviderUsage
import com.ryderdavid.hermes.data.usage.UsageThreshold
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class ChatWorkContextTest {
    private fun tool(name: String, args: String) = ToolActivity(id = args.hashCode().toString(), name = name, args = args, state = ToolState.Done)

    @Test fun claimsFromBdCommandsAndTheBeadsTool() {
        val tools = listOf(
            tool("terminal", """{"command": "cd /r && bd update hermes-app-9yb --claim >/dev/null && echo ok"}"""),
            tool("terminal", """{"command": "bd update hermes-app-x1 --status in_progress"}"""),
            tool("terminal", """{"command": "bd update hermes-app-zz --priority 1"}"""),
            tool("terminal", """{"command": "bd show hermes-app-qq"}"""),
            tool("beads_claim", """{"store": "/r", "id": "hermes-agent-i48d", "actor": "hermes"}"""),
            tool("terminal", """{"command": "bd update hermes-app-9yb --claim"}"""),
        )
        assertEquals(listOf("hermes-app-9yb", "hermes-app-x1", "hermes-agent-i48d"), claimedBeadIds(tools))
    }

    @Test fun claimWithFlagsBeforeTheId() {
        val tools = listOf(tool("terminal", """{"command": "bd update --claim hermes-app-ab1"}"""))
        assertEquals(listOf("hermes-app-ab1"), claimedBeadIds(tools))
    }

    @Test fun worktreeMentionsAbsoluteAndRelative() {
        val tools = listOf(
            tool("terminal", """{"command": "cd /Users/r/Code/app && git worktree add .worktrees/one -b fix/one main"}"""),
            tool("read_file", """{"path": "/Users/r/Code/app/.worktrees/two/app/src/Main.kt"}"""),
            tool("terminal", """{"command": "ls"}"""),
        )
        assertEquals(listOf("/Users/r/Code/app/.worktrees/one", "/Users/r/Code/app/.worktrees/two"), worktreeMentions(tools, "/Users/r/Code/app"))
    }

    @Test fun picksTheMostRecentlyMentionedLiveWorktreeElseTheMainTree() {
        val trees = listOf(
            GitWorktree("/Users/r/Code/app", "main", isMain = true, detached = false),
            GitWorktree("/Users/r/Code/app/.worktrees/one", "fix/one", isMain = false, detached = false),
        )
        val mentions = listOf("/Users/r/Code/app/.worktrees/one", "/Users/r/Code/app/.worktrees/gone")
        assertEquals(trees[1], pickWorktree(trees, mentions, "/Users/r/Code/app"))
        assertEquals(trees[0], pickWorktree(trees, emptyList(), "/Users/r/Code/app"))
        assertNull(pickWorktree(emptyList(), mentions, "/Users/r/Code/app"))
    }

    @Test fun parsesWorktreeList() {
        val json = kotlinx.serialization.json.Json.parseToJsonElement(
            """{"worktrees":[{"path":"/a","branch":"main","isMain":true,"detached":false,"locked":false},
               {"path":"/a/.worktrees/x","branch":null,"isMain":false,"detached":true,"locked":false}]}""",
        )
        assertEquals(
            listOf(GitWorktree("/a", "main", true, false), GitWorktree("/a/.worktrees/x", null, false, true)),
            parseWorktrees(json),
        )
    }

    @Test fun branchLabel() {
        assertEquals("main", GitWorktree("/a", "main", true, false).label)
        assertEquals("x (detached)", GitWorktree("/a/.worktrees/x", null, false, true).label)
    }

    @Test fun capDotTiers() {
        fun usage(pct: Double) = ProviderUsage(id = "p", name = "P", usedPercent = pct, status = UsageThreshold.fromUsedPercent(pct))
        assertNull(capDotTier(null))
        assertNull(capDotTier(usage(42.0)))
        assertEquals(CapDot.Warning, capDotTier(usage(75.0)))
        assertEquals(CapDot.Warning, capDotTier(usage(89.0)))
        assertEquals(CapDot.Error, capDotTier(usage(90.0)))
        assertEquals(CapDot.Error, capDotTier(usage(100.0)))
    }
}
