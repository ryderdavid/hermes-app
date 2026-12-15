package com.ryderdavid.hermes.data.chat

import com.ryderdavid.hermes.core.model.Role
import com.ryderdavid.hermes.core.model.ToolActivity
import com.ryderdavid.hermes.core.model.ToolState
import com.ryderdavid.hermes.core.model.TranscriptItem
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class FileMutationNoticeTest {
    // Exactly what stock Hermes appends (locales/en.yaml explainer.file_mutation.*).
    private val footer = "⚠️ File-mutation verifier: 2 file edit(s) FAILED this turn despite any wording above that may suggest otherwise. " +
        "Run `git status` or `read_file` to confirm what actually landed.\n" +
        "  • `app/src/Main.kt` — [patch] Could not find old_string in `app/src/Main.kt`\n" +
        "  • `/Users/r/Code/x/README.md` — [write_file] Permission denied"

    @Test fun splitsFooterFromProse() {
        val split = FileMutationNotices.split("I updated both files.\n\n$footer")
        assertEquals("I updated both files.", split.prose)
        assertNotNull(split.notice)
        val n = split.notice!!
        assertEquals(2, n.count)
        assertEquals(listOf("app/src/Main.kt", "/Users/r/Code/x/README.md"), n.failures.map { it.path })
        assertEquals("patch", n.failures[0].tool)
        assertEquals("Could not find old_string in app/src/Main.kt", n.failures[0].error)
        assertEquals("write_file", n.failures[1].tool)
        assertEquals(0, n.more)
    }

    @Test fun replyWithoutFooterIsUntouched() {
        val text = "⚠️ Careful: this is just a warning.\n- a list\n- items"
        val split = FileMutationNotices.split(text)
        assertNull(split.notice)
        assertEquals(text, split.prose)
    }

    @Test fun readsOverflowLine() {
        val text = "Done.\n\n⚠️ File-mutation verifier: 12 file edit(s) FAILED this turn.\n" +
            (1..10).joinToString("\n") { "  • `f$it.txt` — [patch] failed" } + "\n  • … and 2 more"
        val n = FileMutationNotices.split(text).notice!!
        assertEquals(12, n.count)
        assertEquals(10, n.failures.size)
        assertEquals(2, n.more)
    }

    @Test fun matchesLocalizedFooterByShape() {
        val text = "完了しました。\n\n⚠️ ファイル変更検証: このターンで 1 件のファイル編集が失敗しました。\n  • `a.py` — [patch] 失敗"
        val split = FileMutationNotices.split(text)
        assertEquals("完了しました。", split.prose)
        assertEquals(1, split.notice!!.count)
        assertEquals("a.py", split.notice!!.failures.single().path)
    }

    @Test fun matchesChineseDoubleDash() {
        val text = "⚠️ 文件修改校验器：本回合有 1 处文件编辑失败。\n  • `a.py`——[patch] 失败"
        val split = FileMutationNotices.split(text)
        assertEquals("", split.prose)
        assertEquals("a.py", split.notice!!.failures.single().path)
    }

    private fun msg(key: String, text: String) = TranscriptItem.Message(key, Role.Assistant, text)
    private fun tools(key: String, vararg t: ToolActivity) = TranscriptItem.Tools(key, t.toList())
    private fun tool(name: String, args: String, state: ToolState = ToolState.Done) = ToolActivity("id-$name-$args", name, args = args, state = state)

    @Test fun laterSuccessfulWriteRecoversPath() {
        val items = listOf(
            msg("m1", "Done.\n\n$footer"),
            tools("t2", tool("write_file", """{"path":"app/src/Main.kt","content":"x"}""")),
        )
        val rec = FileMutationNotices.recoveries(items)
        assertEquals(setOf("app/src/Main.kt"), rec["m1"])
    }

    @Test fun earlierOrFailedOrReadOnlyToolsDoNotRecover() {
        val items = listOf(
            tools("t0", tool("patch", """{"path":"app/src/Main.kt"}""")),
            msg("m1", "Done.\n\n$footer"),
            tools(
                "t2",
                tool("patch", """{"path":"app/src/Main.kt"}""", ToolState.Failed),
                tool("read_file", """{"path":"/Users/r/Code/x/README.md"}"""),
            ),
        )
        assertEquals(emptySet<String>(), FileMutationNotices.recoveries(items)["m1"])
    }

    @Test fun absolutePathMatchesRelativeFailureAndV4aPatch() {
        val items = listOf(
            msg("m1", "Done.\n\n$footer"),
            tools(
                "t2",
                tool("patch", """{"path":"/Users/r/Code/x/app/src/Main.kt","old_string":"a","new_string":"b"}"""),
                tool("mcp__fs__patch", """{"mode":"patch","patch":"*** Begin Patch\n*** Update File: README.md\n@@\n-a\n+b\n*** End Patch"}"""),
            ),
        )
        assertEquals(setOf("app/src/Main.kt", "/Users/r/Code/x/README.md"), FileMutationNotices.recoveries(items)["m1"])
    }

    @Test fun messagesWithoutNoticeAreAbsent() {
        val rec = FileMutationNotices.recoveries(listOf(msg("m1", "hello")))
        assertTrue(rec.isEmpty())
    }

    @Test fun samePathRules() {
        assertTrue(FileMutationNotices.samePath("a/b.kt", "/root/a/b.kt"))
        assertTrue(FileMutationNotices.samePath("./a/b.kt", "a/b.kt"))
        assertTrue(!FileMutationNotices.samePath("b.kt", "/root/ab.kt"))
    }
}
