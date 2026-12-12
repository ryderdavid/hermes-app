package com.ryderdavid.hermes.data.selfbuild

import com.ryderdavid.hermes.core.json.HermesJson
import com.ryderdavid.hermes.core.network.RpcException
import com.ryderdavid.hermes.data.update.ApkInstaller
import com.ryderdavid.hermes.ui.improvements.devMarkerLabel
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.emptyFlow
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.boolean
import kotlinx.serialization.json.jsonPrimitive
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** The release status object as the gateway sends it (`hermes release status --json`, cut short). */
private const val STATUS = """
{"generated_at": 1796967299.4, "headline": "Gateway: 2 change(s) waiting.", "enabled": true, "text": "…",
 "gateway": {"branch": "local/epic-runner", "branch_commit": "56e7", "live_path": "/h/.hermes/hermes-agent",
  "live": {"commit": "02fcaf34ca16", "short": "02fcaf34ca", "tags": ["deploy/20261210-release-control"], "subject": "Merge", "deployed_at": 1796965940},
  "waiting": [{"commit": "aa", "short": "aa", "at": 1796966863, "subject": "feat(release): one command each"},
              {"commit": "bb", "short": "bb", "at": 1796966000, "subject": "feat(release): status call"}],
  "waiting_count": 2, "live_not_on_branch": 0, "problem": null},
 "app": {"branch": "local/epic-runner",
  "latest_release": {"version": "3.0.0-compose.25", "tag": "v3.0.0-compose.25", "commit": "ec32", "short": "ec32d0108e", "at": 1796964897, "apk": "/x.apk"},
  "waiting": [], "waiting_count": 0, "source_version": "3.0.0-compose.25",
  "devices": [{"name": "SM-F971U", "app": "com.ryderdavid.hermes_you.compose", "seen_at": 1796944910.3}],
  "dev_build": {"id": "app-dev-0002", "version": "3.0.0-compose.23-dev.2", "commit": "bbe3"}, "runner_knows": false, "problem": null},
 "not_merged": {"count": 8, "shown": 1, "branches": [
  {"branch": "fix/kanban-worker-cwd-shadow", "commit": "5416", "short": "5416711cae", "at": 1796946961, "subject": "fix(kanban): python -P",
   "ahead": 1, "halves": ["gateway"], "pushed": "yes", "worktree": "/w", "run": null}]},
 "runs": {"working": [], "needs_input": [], "ready": [], "failed": []},
 "health": {"gateway": "ok", "dashboard": "not answering on port 9119", "dev_gateway": "ok", "dev_gateway_commit": "da85"},
 "main_checkout": {"path": "/Users/ryder/Code/hermes-agent", "branch": "local/epic-runner", "expected": "local/epic-runner", "dirty": 0, "ok": true},
 "cut_off": [{"session_id": "s1", "started_at": 1.0, "cwd": "/w", "at": 1796960000.0, "reason": "shutdown"}],
 "deploy_waiting": null, "paused": null,
 "actions": [{"id": "act_2", "kind": "deploy_gateway", "state": "held", "text": "Not deployed: 1 chat is working.", "started_at": 1796967000.0, "when_idle": false, "pid": 7},
             {"id": "act_1", "kind": "release_app", "state": "done", "text": "Released 3.0.0-compose.25.", "started_at": 1796960000.0}],
 "a_field_from_the_future": {"x": 1}}
"""

@OptIn(ExperimentalCoroutinesApi::class)
class ReleaseStatusTest {
    private fun status(text: String = STATUS) = ReleaseWire.status(HermesJson.parseToJsonElement(text))

    @Test fun `reads the gateway's object, unknown fields and all`() {
        val s = status()!!
        assertEquals("02fcaf34ca", s.gateway.live?.short)
        assertEquals(2, s.gateway.waitingCount)
        assertEquals("feat(release): one command each", s.gateway.waiting.first().subject)
        assertEquals("3.0.0-compose.25", s.app.latestRelease?.version)
        assertEquals(false, s.app.runnerKnows)
        assertEquals(8, s.notMerged.count)
        assertEquals(listOf("gateway"), s.notMerged.branches.single().halves)
        assertEquals("s1", s.cutOff.single().sessionId)
        assertNull(s.paused)
    }

    @Test fun `says whether dev is trued up with main, and an older gateway says nothing`() {
        assertNull(status()!!.dev)
        val s = status("""{"generated_at": 1.0, "dev": {
            "gateway": {"trued_up": false, "text": "behind: 2 commit(s) behind the release branch. A true-up is due.",
                        "commit": "da85", "commits": 2, "settings": ["model.default"], "last": null},
            "app": {"trued_up": null, "text": "no dev build has been made yet", "commit": null, "commits": 0, "settings": []}}}""")!!
        assertTrue(s.dev!!.behind)
        assertTrue(s.dev!!.gateway.behind)
        assertEquals(2, s.dev!!.gateway.commits)
        assertEquals(listOf("model.default"), s.dev!!.gateway.settings)
        assertFalse(s.dev!!.app.behind)
        assertEquals("no dev build has been made yet", s.dev!!.app.text)
    }

    @Test fun `an answer without a time is no answer`() {
        assertNull(status("""{"headline": "x"}"""))
        assertNull(ReleaseWire.status(null))
    }

    @Test fun `the section belongs to the project whose folder is the repository`() {
        val s = status()!!
        assertTrue(s.isFor("/Users/ryder/Code/hermes-agent"))
        assertTrue(s.isFor("/Users/ryder/Code/hermes-agent/"))
        assertFalse(s.isFor("/Users/ryder/Code/hermes-agent-2"))
        assertFalse(s.isFor("/Users/ryder/Code"))
        assertFalse(s.isFor(null))
        // A gateway that does not say where the repository is owns no project.
        assertFalse(s.copy(mainCheckout = ReleaseMainCheckout()).isFor(""))
    }

    @Test fun `a held deploy is trouble until the next command starts`() {
        val s = status()!!
        assertNull(s.runningAction)
        assertTrue(s.lastTrouble!!.held)
        val running = s.copy(actions = listOf(ReleaseAction("act_3", ReleaseAction.DEPLOY_GATEWAY, ReleaseAction.STATE_RUNNING)) + s.actions)
        assertEquals("act_3", running.runningAction?.id)
        assertNull(running.lastTrouble)
    }

    @Test fun `Home is told what waits, worst first, and nothing when nothing does`() {
        val s = status()!!
        assertEquals(
            "The dashboard is down, a deploy is waiting for you, 1 chat was cut off by a restart, 2 improvements are ready to promote, 2 changes waiting for a deploy",
            s.needsYou(readyRuns = 2),
        )
        val calm = s.copy(health = ReleaseHealth("ok", "ok", "ok"), actions = emptyList(), cutOff = emptyList(), gateway = s.gateway.copy(waitingCount = 0))
        assertNull(calm.needsYou(readyRuns = 0))
        // "unknown" is not "down": a check that could not run raises no alarm.
        assertNull(calm.copy(health = ReleaseHealth()).needsYou(0))
    }

    private class Backend(var answer: suspend (String, JsonObject) -> JsonElement) : SelfBuildBackend {
        val sent = mutableListOf<Pair<String, JsonObject>>()
        override val hasSocket = true
        override val socketReady = true
        override suspend fun rpc(method: String, params: JsonObject): JsonElement { sent += method to params; return answer(method, params) }
        override suspend fun restList(limit: Int): JsonElement = JsonObject(emptyMap())
    }

    @Test fun `the repository asks, keeps the answer, and forgets it on an older gateway`() = runTest {
        val backend = Backend { _, _ -> HermesJson.parseToJsonElement(STATUS) }
        val repo = SelfBuildRepository(backgroundScope, backend, emptyFlow(), emptyFlow(), MemorySelfBuildStore(), "c1")
        assertNull(repo.release.value)
        assertEquals(2, repo.refreshRelease()?.gateway?.waitingCount)
        assertNotNull(repo.release.value)
        backend.answer = { _, _ -> throw java.io.IOException("socket closed") }
        assertNotNull("a dropped call keeps the last answer", repo.refreshRelease())
        backend.answer = { _, _ -> throw RpcException(-32601, "Method not found", null) }
        assertNull(repo.refreshRelease())
    }

    @Test fun `a button sends the command with its choices and shows it running at once`() = runTest {
        val backend = Backend { method, _ ->
            if (method == "selfbuild.release_status") HermesJson.parseToJsonElement(STATUS)
            else HermesJson.parseToJsonElement("""{"action": {"id": "act_9", "kind": "land", "state": "running", "text": "", "when_idle": true}}""")
        }
        val repo = SelfBuildRepository(backgroundScope, backend, emptyFlow(), emptyFlow(), MemorySelfBuildStore(), "c1")
        repo.refreshRelease()
        val action = repo.releaseAction(ReleaseAction.LAND, whenIdle = true, branch = "fix/x")
        assertEquals("act_9", action.id)
        val (method, params) = backend.sent.last()
        assertEquals("selfbuild.release_action", method)
        assertEquals("land", params["kind"]!!.jsonPrimitive.content)
        assertEquals("fix/x", params["branch"]!!.jsonPrimitive.content)
        assertTrue(params["when_idle"]!!.jsonPrimitive.boolean)
        assertNull("force is sent only when chosen", params["force"])
        assertEquals("act_9", repo.release.value?.runningAction?.id)
    }

    @Test fun `promote passes when-idle only when asked`() = runTest {
        val backend = Backend { _, _ -> HermesJson.parseToJsonElement("""{"run": {"id": "sb_1", "state": "promoting"}}""") }
        val repo = SelfBuildRepository(backgroundScope, backend, emptyFlow(), emptyFlow(), MemorySelfBuildStore(), "c1")
        repo.promote("sb_1")
        assertNull(backend.sent.last().second["when_idle"])
        repo.promote("sb_1", whenIdle = true)
        assertTrue(backend.sent.last().second["when_idle"]!!.jsonPrimitive.boolean)
    }

    @Test fun `the sign-in goes only to a dev build the main app installed, and is taken only from the main app`() {
        val main = ApkInstaller.MAIN_PACKAGE
        val dev = ApkInstaller.DEV_PACKAGE
        assertTrue(DevHandoff.mayHandTo(dev, installedBy = main, self = main))
        assertFalse("installed by adb or a store", DevHandoff.mayHandTo(dev, installedBy = "com.android.shell", self = main))
        assertFalse(DevHandoff.mayHandTo(dev, installedBy = null, self = main))
        assertFalse("another app", DevHandoff.mayHandTo("com.example.other", installedBy = main, self = main))
        assertFalse("a dev build hands nothing on", DevHandoff.mayHandTo(dev, installedBy = dev, self = dev))

        assertTrue(DevHandoff.accepts(DevHandoff.ACTION, fromPackage = main, self = dev))
        assertFalse(DevHandoff.accepts(DevHandoff.ACTION, fromPackage = "com.android.shell", self = dev))
        assertFalse(DevHandoff.accepts(DevHandoff.ACTION, fromPackage = null, self = dev))
        assertFalse("the main app takes no server from anyone", DevHandoff.accepts(DevHandoff.ACTION, fromPackage = main, self = main))
        assertFalse(DevHandoff.accepts("android.intent.action.MAIN", fromPackage = main, self = dev))
    }

    @Test fun `a cut-off chat says when, and Home does not say it twice`() {
        val utc = java.time.ZoneId.of("UTC")
        val cut = ReleaseCutOff("s1", at = 1796960000.0, reason = "shutdown")   // 2026-12-11 03:33:20 UTC
        assertEquals("Cut off by a restart at 03:33", com.ryderdavid.hermes.ui.projects.cutOffLine(cut, now = 1796967000_000, zone = utc))
        assertEquals("Cut off by a restart at 11 Dec, 03:33", com.ryderdavid.hermes.ui.projects.cutOffLine(cut, now = 1797100000_000, zone = utc).replace("Dec.", "Dec"))
        assertEquals("Cut off by a restart", com.ryderdavid.hermes.ui.projects.cutOffLine(ReleaseCutOff("s1")))
        assertFalse("cut off" in status()!!.needsYou(readyRuns = 0, withCutOff = false)!!)
    }

    @Test fun `a failed run shows the gateway's reason only when it adds something`() {
        val told = HermesJson.decodeFromString(RunError.serializer(), """{"phase":"checking","summary":"A check failed (exit 1)","reason":"e: Foo.kt:1 Unresolved reference","next":"Retry."}""")
        assert(told.plainReason == "e: Foo.kt:1 Unresolved reference" && told.next == "Retry.")
        assertNull(RunError(summary = "It stopped", reason = "It stopped").plainReason)
        assertNull(RunError(summary = "From an older gateway").plainReason)
        assertEquals("unknown", ReleaseHealth().buildReady)
    }

    @Test fun `a dev build names its number and commit`() {
        assertEquals("Dev 7 · 2b8b0fa", devMarkerLabel(7, "2b8b0fa830"))
        assertEquals("Dev", devMarkerLabel(0, ""))
    }
}
