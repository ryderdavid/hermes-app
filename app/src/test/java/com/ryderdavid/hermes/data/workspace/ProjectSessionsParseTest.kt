package com.ryderdavid.hermes.data.workspace

import com.ryderdavid.hermes.core.json.HermesJson
import kotlinx.serialization.json.JsonObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class ProjectSessionsParseTest {
    private fun obj(json: String): JsonObject = HermesJson.parseToJsonElement(json) as JsonObject

    @Test fun parsesSessionsFromReposAndLanesTree() {
        val payload = obj(
            """
            {
              "project": {
                "id": "p_1",
                "name": "hermes-compose",
                "repos": [
                  {
                    "id": "/Users/ryder/Code/hermes-compose",
                    "lanes": [
                      {
                        "id": "main",
                        "sessions": [
                          {"id": "s1", "title": "Google Photos nav", "model": "gemini-4-neon", "last_active": 1796000000},
                          {"id": "s2", "title": "Inline HTML previews", "last_active": 1795999000}
                        ]
                      },
                      {
                        "id": "feat/inline-html-preview",
                        "sessions": [
                          {"id": "s3", "title": "Branch work", "last_active": 1795998000}
                        ]
                      }
                    ]
                  }
                ],
                "unassigned_sessions": [
                  {"id": "s4", "title": "Unassigned lane chat", "last_active": 1795997000}
                ]
              }
            }
            """.trimIndent(),
        )

        val sessions = Workspace.parseProjectSessions(payload)
        assertEquals(listOf("s1", "s2", "s3", "s4"), sessions.map { it.id })
        assertEquals("Google Photos nav", sessions.first().title)
        assertEquals("gemini-4-neon", sessions.first().model)
    }

    @Test fun parsesFlatProjectSessionsAndDedupesPreferringHydratedRow() {
        val payload = obj(
            """
            {
              "project": {
                "sessions": [
                  {"id": "s1"}
                ],
                "preview_sessions": [
                  {"id": "s1", "title": "Hydrated title", "last_active": 1796000000},
                  {"id": "s2", "title": "Preview only", "last_active": 1795999000}
                ]
              }
            }
            """.trimIndent(),
        )

        val sessions = Workspace.parseProjectSessions(payload)
        assertEquals(listOf("s1", "s2"), sessions.map { it.id })
        assertEquals("Hydrated title", sessions.first().title)
    }

    @Test fun emptyOrNullReturnsEmptyList() {
        assertTrue(Workspace.parseProjectSessions(null).isEmpty())
        assertTrue(Workspace.parseProjectSessions(obj("""{"project":{"repos":[]}}""")).isEmpty())
    }
}
