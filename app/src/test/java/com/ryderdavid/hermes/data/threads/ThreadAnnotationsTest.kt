package com.ryderdavid.hermes.data.threads

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ThreadAnnotationsTest {
    @Test fun updateScaffold() {
        val text = """
            [THREAD UPDATE — sa_1]
            Thread task: Survey the repo
            --- UPDATE ---
            Found 3 modules.
            Moving on.
        """.trimIndent()
        val a = ThreadMessageAnnotation.fromScaffold(text, rowId = "r1")!!
        assertEquals(ThreadMessageKind.Update, a.kind)
        assertEquals("sa_1", a.subagentId)
        assertEquals("Survey the repo", a.goal)
        assertEquals("Found 3 modules.\nMoving on.", a.text)
        assertEquals("row:r1", a.messageId)
    }

    @Test fun questionScaffoldWithOptions() {
        val text = """
            [THREAD QUESTION — sa_2, question q7]
            --- QUESTION ---
            Which branch?
            Options: main | dev
        """.trimIndent()
        val a = ThreadMessageAnnotation.fromScaffold(text)!!
        assertTrue(a.isQuestion)
        assertEquals("q7", a.questionId)
        assertEquals(listOf("main", "dev"), a.options)
        assertEquals("Which branch?", a.text)
    }

    @Test fun quotedHeaderIsLeftAlone() {
        assertNull(ThreadMessageAnnotation.fromScaffold("Look at this: [THREAD UPDATE — sa_1]"))
        assertNull(ThreadReportAnnotation.classify("He said [ASYNC DELEGATION COMPLETE — d1]"))
    }

    @Test fun messagePayload() {
        val a = ThreadMessageAnnotation.parse(
            json("""{"subagent_id":"sa","kind":"question","question_id":"q","text":"Ok?","sent_at":100,"timeout_seconds":30,"options":["Yes"]}"""),
        )!!
        assertEquals("sa:q", a.messageId)
        assertEquals(130_000L, a.expiresAt)
        assertNull(ThreadMessageAnnotation.parse(json("""{"subagent_id":"sa","kind":"chat"}""")))
    }

    @Test fun singleCompletionReport() {
        val text = """
            [ASYNC DELEGATION COMPLETE — d42]
            Original goal: Write the tests
            Status: completed  Duration: 12.5s
            --- RESULT ---
            All green.
            Full live transcript at /tmp/x
        """.trimIndent()
        val r = ThreadReportAnnotation.classify(text)!!
        assertEquals("d42", r.delegationId)
        val e = r.entries.single()
        assertEquals("Write the tests", e.goal)
        assertEquals("completed", e.status)
        assertEquals(12.5, e.durationSeconds!!, 0.0)
        assertEquals("All green.", e.summary)
    }

    @Test fun batchReport() {
        val text = listOf(
            "[ASYNC DELEGATION BATCH COMPLETE — d5]",
            "--- SUBAGENT TASK 1/2: Lint  (status=completed, api_calls=3, 2.0s) ---",
            "Clean.",
            "--- SUBAGENT TASK 2/2: Test  (status=failed) ---",
            "Two failures.",
        ).joinToString("\n")
        val r = ThreadReportAnnotation.classify(text)!!
        assertEquals(2, r.entries.size)
        assertEquals(0, r.entries[0].taskIndex)
        assertEquals("Lint", r.entries[0].goal)
        assertEquals(2.0, r.entries[0].durationSeconds!!, 0.0)
        assertEquals("failed", r.entries[1].status)
        assertEquals("Two failures.", r.entries[1].summary)
    }

    @Test fun earlyFailure() {
        val r = ThreadReportAnnotation.classify("[ASYNC DELEGATION TASK FAILED — d5, task 2/3]\nTask: Deploy\nError: no creds")!!
        assertTrue(r.earlyFailure)
        assertEquals(1, r.entries.single().taskIndex)
        assertEquals("failed", r.entries.single().status)
        assertEquals("no creds", r.entries.single().summary)
    }

    @Test fun metadataWinsAndTextFillsGaps() {
        val r = ThreadReportAnnotation.classify(
            "[ASYNC DELEGATION COMPLETE — d1]\nStatus: completed\n--- RESULT ---\nDone it.",
            displayKind = ThreadDisplayKind.COMPLETE,
            displayMetadata = json("""{"delegation_id":"d1","threads":[{"subagent_id":"sa9","goal":"Fix","tool_count":4}]}"""),
        )!!
        val e = r.entries.single()
        assertEquals("sa9", e.subagentId)
        assertEquals(4, e.toolCount)
        assertEquals("Done it.", e.summary)
        assertNull(ThreadReportAnnotation.classify("[ASYNC DELEGATION COMPLETE — d1]", displayKind = "something_else"))
    }
}
