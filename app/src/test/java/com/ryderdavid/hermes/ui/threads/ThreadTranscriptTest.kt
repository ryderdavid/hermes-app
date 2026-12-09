package com.ryderdavid.hermes.ui.threads

import com.ryderdavid.hermes.core.model.Role
import com.ryderdavid.hermes.core.model.ToolActivity
import com.ryderdavid.hermes.core.model.TranscriptItem
import com.ryderdavid.hermes.data.threads.AgentThread
import com.ryderdavid.hermes.data.threads.AgentThreadState
import com.ryderdavid.hermes.data.threads.ThreadMessageAnnotation
import com.ryderdavid.hermes.data.threads.ThreadMessageKind
import com.ryderdavid.hermes.data.threads.ThreadTailLine
import com.ryderdavid.hermes.data.threads.ThreadsState
import org.junit.Assert.assertEquals
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test

class ThreadTranscriptTest {
    private fun user(key: String, text: String, ts: Long) = TranscriptItem.Message(key, Role.User, text, timestamp = ts)
    private fun reply(key: String) = TranscriptItem.Message(key, Role.Assistant, "ok", timestamp = 0)
    private fun tools(key: String) = TranscriptItem.Tools(key, listOf(ToolActivity("t", "delegate_task")))

    @Test fun noThreadsLeavesItemsAlone() {
        val items = listOf(user("u1", "hi", 1))
        assertSame(items, decorateTranscript(items, null))
    }

    @Test fun startedCardFollowsTheTurnsLastToolGroup() {
        val items = listOf(user("u1", "first", 100), reply("a1"), user("u2", "second", 200), tools("t2"), reply("a2"))
        val state = ThreadsState(
            threads = linkedMapOf(
                "s1" to AgentThread("s1", "One", AgentThreadState.Running, spawnedAt = 210),
                "s2" to AgentThread("s2", "Two", AgentThreadState.Done, spawnedAt = 220),
            ),
        )
        val out = decorateTranscript(items, state)
        assertEquals(listOf("u1", "a1", "u2", "t2", "threads-started-u2", "a2"), out.map { it.key })
        assertEquals(listOf("s1", "s2"), (out[4] as ThreadsStartedRow).threadIds)
    }

    @Test fun scaffoldRowsBecomeCardsAndLiveDuplicatesAreDropped() {
        val scaffold = "[THREAD QUESTION — s1, question q1]\n--- QUESTION ---\nWhich?"
        val items = listOf(user("u1", "go", 100), user("u2", scaffold, 300))
        val live = listOf(
            ThreadMessageAnnotation("m1", ThreadMessageKind.Question, "Which?", "s1", questionId = "q1"),
            ThreadMessageAnnotation("m2", ThreadMessageKind.Update, "Halfway", "s1"),
        )
        val out = decorateTranscript(items, ThreadsState(liveMessages = live))
        assertEquals(3, out.size)
        assertTrue(out[1] is ThreadMessageRow)
        assertEquals("Halfway", (out[2] as ThreadMessageRow).message.text)
    }

    @Test fun reportRowIsNotATurn() {
        val items = listOf(
            user("u1", "go", 100),
            user("u2", "[ASYNC DELEGATION COMPLETE — d1]\nStatus: completed\n--- RESULT ---\nDone", 300),
        )
        val state = ThreadsState(threads = linkedMapOf("s1" to AgentThread("s1", "One", AgentThreadState.Done, spawnedAt = 400)))
        val out = decorateTranscript(items, state)
        // The thread spawned after the report still belongs to the person's turn u1.
        assertEquals(listOf("u1", "threads-started-u1", "thread-report-u2"), out.map { it.key })
    }

    @Test fun tailBecomesMessagesAndTools() {
        val lines = ThreadTailLine.parseAll(
            """
            10:00:00 user      | kickoff: Read the repo
            10:00:01 tool      | -> read_file(path=README.md)
            10:00:02 result    | read_file ok 0.4s: 120 lines
            10:00:03 think     | I should summarise
            10:00:04 assistant | The repo has 3 modules.
            """.trimIndent(),
        )
        val items = ThreadViewModel.tailToItems(lines)
        assertEquals("Read the repo", (items[0] as TranscriptItem.Message).text)
        val tool = (items[1] as TranscriptItem.Tools).tools.single()
        assertEquals("read_file", tool.name)
        assertEquals(com.ryderdavid.hermes.core.model.ToolState.Done, tool.state)
        assertEquals("The repo has 3 modules.", (items[2] as TranscriptItem.Message).text)
        assertEquals(3, items.size)
    }

    @Test fun summaryLine() {
        assertEquals(null, threadsSummary(ThreadsState()))
        val s = ThreadsState(
            threads = linkedMapOf(
                "a" to AgentThread("a", "", AgentThreadState.Running),
                "b" to AgentThread("b", "", AgentThreadState.NeedsYou),
            ),
        )
        assertEquals("1 needs you · 1 running", threadsSummary(s))
        assertEquals("3m 05s", formatDuration(185_000))
    }
}
