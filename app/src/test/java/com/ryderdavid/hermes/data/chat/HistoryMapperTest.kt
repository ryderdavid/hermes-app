package com.ryderdavid.hermes.data.chat

import com.ryderdavid.hermes.core.json.HermesJson
import com.ryderdavid.hermes.core.model.Role
import com.ryderdavid.hermes.core.model.ToolState
import com.ryderdavid.hermes.core.model.TranscriptItem
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import org.junit.Assert.assertEquals
import org.junit.Test

class HistoryMapperTest {
    private fun rows(s: String) = HermesJson.parseToJsonElement(s).jsonArray.map { it.jsonObject }

    @Test fun foldsToolResultsIntoCalls() {
        val items = HistoryMapper.map(
            rows(
                """[
              {"id":"1","role":"user","content":"List files","timestamp":1.0},
              {"id":"2","role":"assistant","content":"","tool_calls":[
                 {"id":"c1","function":{"name":"terminal","arguments":"{\"cmd\":\"ls\"}"}},
                 {"id":"c2","function":{"name":"read_file","arguments":"{}"}}]},
              {"id":"3","role":"tool","tool_call_id":"c1","content":"a.txt"},
              {"id":"4","role":"tool","tool_call_id":"c2","content":"Error: missing"},
              {"id":"5","role":"assistant","content":"Here they are."}
            ]""",
            ),
        )
        assertEquals(3, items.size)
        val user = items[0] as TranscriptItem.Message
        assertEquals(Role.User, user.role)
        assertEquals(1000L, user.timestamp)
        val tools = (items[1] as TranscriptItem.Tools).tools
        assertEquals(listOf("terminal", "read_file"), tools.map { it.name })
        assertEquals(listOf(ToolState.Done, ToolState.Failed), tools.map { it.state })
        assertEquals("a.txt", tools[0].summary)
        assertEquals("Here they are.", (items[2] as TranscriptItem.Message).text)
    }

    @Test fun readsOpenAiContentParts() {
        val items = HistoryMapper.map(
            rows("""[{"id":"1","role":"user","content":[{"type":"text","text":"Look"},{"type":"image_url","image_url":{"url":"data:image/png;base64,AA"}}]}]"""),
        )
        val m = items.single() as TranscriptItem.Message
        assertEquals("Look", m.text)
        assertEquals(listOf("data:image/png;base64,AA"), m.imageUris)
    }

    @Test fun processCompleteBecomesNotice() {
        val items = HistoryMapper.map(rows("""[{"id":"1","role":"user","display_kind":"process_complete","content":"Build finished\nmore"}]"""))
        assertEquals("Build finished", (items.single() as TranscriptItem.Notice).text)
    }

    @Test fun keepsTheSelfBuildKeyWhetherMetadataIsAMapOrText() {
        val items = HistoryMapper.map(
            rows(
                """[
              {"id":"1","role":"user","content":"@Hermes fix it","display_metadata":{"selfbuild_message":"sb_A-adm-0"}},
              {"id":"2","role":"assistant","content":"Filed hc-1 (app).","display_metadata":"{\"selfbuild_message\": \"sb_A-adm-1\"}"},
              {"id":"3","role":"assistant","content":"Ordinary reply."}
            ]""",
            ),
        )
        assertEquals(listOf("sb_A-adm-0", "sb_A-adm-1", null), items.map { (it as TranscriptItem.Message).selfBuildKey })
    }
}
