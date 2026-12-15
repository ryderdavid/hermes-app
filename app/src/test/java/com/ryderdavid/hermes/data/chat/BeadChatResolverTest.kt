package com.ryderdavid.hermes.data.chat

import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class BeadChatResolverTest {
    private val conn = "c1"

    private class Fixture(
        val links: MemoryBeadChatLinkStore = MemoryBeadChatLinkStore(),
        val hits: List<BeadChatCandidate> = emptyList(),
        val claims: Map<String, List<String>> = emptyMap(),
        val gone: Set<String> = emptySet(),
        val searchFails: Boolean = false,
    ) {
        val searched = mutableListOf<String>()
        val read = mutableListOf<String>()
        fun resolver(conn: String) = BeadChatResolver(
            links = links,
            connectionId = conn,
            search = { q -> searched += q; if (searchFails) error("offline") else hits },
            claimedBeads = { sid -> read += sid; claims[sid].orEmpty() },
            exists = { sid -> sid !in gone },
        )
    }

    @Test fun savedLinkWinsWithoutSearching() = runBlocking {
        val f = Fixture(hits = listOf(BeadChatCandidate("s-server", 50.0)), claims = mapOf("s-server" to listOf("app-1")))
        f.links.put(conn, "app-1", "s-saved")
        assertEquals("s-saved", f.resolver(conn).resolve("app-1"))
        assertTrue(f.searched.isEmpty())
    }

    @Test fun savedLinksArePerConnection() = runBlocking {
        val f = Fixture()
        f.links.put("other", "app-1", "s-other")
        assertNull(f.resolver(conn).resolve("app-1"))
    }

    @Test fun goneSavedLinkIsDroppedAndServerIsAsked() = runBlocking {
        val f = Fixture(
            hits = listOf(BeadChatCandidate("s-a", 10.0)),
            claims = mapOf("s-a" to listOf("app-1")),
            gone = setOf("s-dead"),
        )
        f.links.put(conn, "app-1", "s-dead")
        assertEquals("s-a", f.resolver(conn).resolve("app-1"))
        assertEquals("s-a", f.links.get(conn, "app-1"))
    }

    @Test fun serverFallbackKeepsOnlyChatsThatClaimedTheBead() = runBlocking {
        val f = Fixture(
            hits = listOf(
                BeadChatCandidate("s-mention", 100.0),
                BeadChatCandidate("s-claim", 10.0),
            ),
            claims = mapOf("s-mention" to listOf("app-2"), "s-claim" to listOf("app-2", "app-1")),
        )
        assertEquals("s-claim", f.resolver(conn).resolve("app-1"))
        assertEquals("\"app-1\"", f.searched.single())
        assertEquals("s-claim", f.links.get(conn, "app-1"))
    }

    @Test fun mostRecentlyActiveClaimingChatWins() = runBlocking {
        val f = Fixture(
            hits = listOf(
                BeadChatCandidate("s-old", 10.0),
                BeadChatCandidate("s-new", 90.0),
                BeadChatCandidate("s-mid", 50.0),
            ),
            claims = mapOf("s-old" to listOf("app-1"), "s-new" to listOf("app-1"), "s-mid" to listOf("app-1")),
        )
        assertEquals("s-new", f.resolver(conn).resolve("app-1"))
        assertEquals(listOf("s-new"), f.read)
    }

    @Test fun workerCronSubagentAndArchivedChatsAreSkipped() = runBlocking {
        val f = Fixture(
            hits = listOf(
                BeadChatCandidate("s-worker", 90.0, source = "kanban"),
                BeadChatCandidate("s-cron", 80.0, source = "cron"),
                BeadChatCandidate("s-sub", 70.0, source = "subagent"),
                BeadChatCandidate("s-arch", 60.0, archived = true),
            ),
            claims = mapOf("s-worker" to listOf("app-1"), "s-cron" to listOf("app-1"), "s-sub" to listOf("app-1"), "s-arch" to listOf("app-1")),
        )
        assertNull(f.resolver(conn).resolve("app-1"))
        assertTrue(f.read.isEmpty())
    }

    @Test fun noneFoundMeansNewChat() = runBlocking {
        val f = Fixture(hits = listOf(BeadChatCandidate("s-a", 1.0)), claims = mapOf("s-a" to emptyList()))
        assertNull(f.resolver(conn).resolve("app-1"))
        assertNull(f.links.get(conn, "app-1"))
    }

    @Test fun failedSearchMeansNewChat() = runBlocking {
        val f = Fixture(searchFails = true)
        assertNull(f.resolver(conn).resolve("app-1"))
    }

    @Test fun unreadableChatIsSkipped() = runBlocking {
        val links = MemoryBeadChatLinkStore()
        val r = BeadChatResolver(
            links = links,
            connectionId = conn,
            search = { listOf(BeadChatCandidate("s-bad", 9.0), BeadChatCandidate("s-ok", 1.0)) },
            claimedBeads = { sid -> if (sid == "s-bad") error("500") else listOf("app-1") },
            exists = { true },
        )
        assertEquals("s-ok", r.resolve("app-1"))
    }
}
